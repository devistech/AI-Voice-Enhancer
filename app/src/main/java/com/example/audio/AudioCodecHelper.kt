package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

object AudioCodecHelper {

    val SUPPORTED_EXTENSIONS = setOf("mp3", "wav", "m4a", "flac", "ogg", "mp4", "mkv", "aac")

    fun inspectUri(context: Context, uri: Uri): SelectedAudioInfo? {
        val resolver = context.contentResolver
        var displayName = "audio_track"
        var fileSize = 0L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) fileSize = cursor.getLong(sizeIdx)
            }
        }

        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        var sampleRate = 44100
        var mimeType: String? = resolver.getType(uri)

        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            sampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 44100
            if (mimeType == null) {
                mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            }
        } catch (_: Exception) {
            // Fallback handled below
        } finally {
            runCatching { retriever.release() }
        }

        val ext = displayName.substringAfterLast('.', "").lowercase()
        val formatBadge = when {
            ext in SUPPORTED_EXTENSIONS -> ext.uppercase()
            mimeType?.contains("mpeg", true) == true -> "MP3"
            mimeType?.contains("wav", true) == true -> "WAV"
            mimeType?.contains("flac", true) == true -> "FLAC"
            mimeType?.contains("ogg", true) == true -> "OGG"
            mimeType?.contains("aac", true) == true -> "AAC"
            mimeType?.contains("mp4", true) == true -> "M4A"
            mimeType?.contains("matroska", true) == true -> "MKV"
            else -> "AUDIO"
        }

        return SelectedAudioInfo(
            uriString = uri.toString(),
            fileName = displayName,
            durationMs = durationMs.coerceAtLeast(1000L),
            fileSizeBytes = fileSize,
            formatBadge = formatBadge,
            sampleRate = sampleRate
        )
    }

    fun copyUriToLocalFile(context: Context, uri: Uri, destFile: File): Long {
        destFile.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                val buffer = ByteArray(16384)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    total += read
                }
                return total
            }
        }
        throw IllegalStateException("Unable to read selected audio file.")
    }

    fun decodeToPcm16(file: File): WavReader.DecodedPcm {
        WavReader.tryReadWav(file)?.let { return it }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var codecStarted = false
        try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = format
                    break
                }
            }
            require(audioTrackIndex >= 0 && trackFormat != null) {
                "No supported audio stream found in file."
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            var channels = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 1

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()
            codecStarted = true

            val pcmOut = ByteArrayOutputStream(256 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false

            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inputBuffer = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = codec.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        }
                    }
                }
            }

            val bytes = pcmOut.toByteArray()
            val shorts = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            return WavReader.DecodedPcm(shorts, sampleRate, channels)
        } finally {
            if (codecStarted) {
                runCatching { codec?.stop() }
            }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun encodeAacM4a(
        outFile: File,
        samples: ShortArray,
        sampleRate: Int,
        channels: Int,
        bitRate: Int = 192_000
    ) {
        require(samples.isNotEmpty()) { "Audio contains no samples to encode." }
        val safeChannels = channels.coerceIn(1, 2)
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val encoder = MediaCodec.createEncoderByType(mime)
        var encoderStarted = false
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var muxerStopped = false
        var trackIndex = -1
        var samplesWritten = 0

        try {
            val audioCaps = runCatching {
                encoder.codecInfo.getCapabilitiesForType(mime).audioCapabilities
            }.getOrNull()

            val targetSampleRate = if (audioCaps == null || audioCaps.isSampleRateSupported(sampleRate)) {
                sampleRate
            } else {
                44100
            }
            val encodeSamples = if (targetSampleRate == sampleRate) {
                samples
            } else {
                resampleInterleavedPcm(samples, safeChannels, sampleRate, targetSampleRate)
            }

            val maxSafeBitRate = (targetSampleRate * safeChannels * 6).coerceAtLeast(64_000)
            var safeBitRate = bitRate.coerceIn(32_000, maxSafeBitRate)
            if (audioCaps != null) {
                safeBitRate = audioCaps.bitrateRange.clamp(safeBitRate)
            }

            val format = MediaFormat.createAudioFormat(mime, targetSampleRate, safeChannels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, safeBitRate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }

            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            encoderStarted = true

            val bufferInfo = MediaCodec.BufferInfo()
            val writeInfo = MediaCodec.BufferInfo()
            var pendingOutputFormat: MediaFormat? = null
            var sampleCursor = 0
            val chunkShorts = 1024 * safeChannels
            var inputDone = false
            var outputDone = false
            var lastPtsUs = -1L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (sampleCursor >= encodeSamples.size) {
                            val ptsUs = (sampleCursor.toLong() * 1_000_000L) / (targetSampleRate * safeChannels)
                            encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxShorts = (inBuf.remaining() / 2).let { it - (it % safeChannels) }.coerceAtLeast(safeChannels)
                            val count = (encodeSamples.size - sampleCursor).coerceAtMost(chunkShorts).coerceAtMost(maxShorts)
                            val ptsUs = (sampleCursor.toLong() * 1_000_000L) / (targetSampleRate * safeChannels)
                            val byteBuf = ByteArray(count * 2)
                            var b = 0
                            for (i in 0 until count) {
                                val s = encodeSamples[sampleCursor + i].toInt()
                                byteBuf[b++] = (s and 0xFF).toByte()
                                byteBuf[b++] = ((s ushr 8) and 0xFF).toByte()
                            }
                            inBuf.put(byteBuf)
                            sampleCursor += count
                            encoder.queueInputBuffer(inIdx, 0, byteBuf.size, ptsUs, 0)
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        pendingOutputFormat = encoder.outputFormat
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (!isConfig && bufferInfo.size > 0 && outBuf != null) {
                            if (!muxerStarted) {
                                val trackFmt = pendingOutputFormat ?: encoder.outputFormat
                                muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                                trackIndex = muxer.addTrack(trackFmt)
                                muxer.start()
                                muxerStarted = true
                            }
                            val safePts = if (bufferInfo.presentationTimeUs <= lastPtsUs) {
                                lastPtsUs + 1L
                            } else {
                                bufferInfo.presentationTimeUs
                            }
                            lastPtsUs = safePts
                            writeInfo.set(
                                bufferInfo.offset,
                                bufferInfo.size,
                                safePts,
                                bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
                            )
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer!!.writeSampleData(trackIndex, outBuf, writeInfo)
                            samplesWritten++
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (samplesWritten == 0) {
                throw IllegalStateException("AAC encoder produced no audio frames.")
            }

            if (muxerStarted && !muxerStopped) {
                muxerStopped = true
                muxer?.stop()
            }
        } finally {
            if (encoderStarted) {
                runCatching { encoder.stop() }
            }
            runCatching { encoder.release() }
            if (muxerStarted && !muxerStopped && samplesWritten > 0) {
                muxerStopped = true
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
        }
    }

    private fun resampleInterleavedPcm(
        samples: ShortArray,
        channels: Int,
        srcRate: Int,
        dstRate: Int
    ): ShortArray {
        val srcFrames = samples.size / channels
        if (srcFrames <= 1 || srcRate == dstRate) return samples
        val dstFrames = ((srcFrames.toLong() * dstRate) / srcRate).toInt().coerceAtLeast(1)
        val out = ShortArray(dstFrames * channels)
        val ratio = (srcFrames - 1).toDouble() / (dstFrames - 1).coerceAtLeast(1).toDouble()
        for (i in 0 until dstFrames) {
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, srcFrames - 1)
            val idx1 = (idx0 + 1).coerceAtMost(srcFrames - 1)
            val frac = (pos - idx0).toFloat()
            for (ch in 0 until channels) {
                val s0 = samples[idx0 * channels + ch].toFloat()
                val s1 = samples[idx1 * channels + ch].toFloat()
                out[i * channels + ch] = (s0 + (s1 - s0) * frac)
                    .toInt()
                    .coerceIn(-32768, 32767)
                    .toShort()
            }
        }
        return out
    }

    fun extractWaveformPeaks(samples: ShortArray, channels: Int, barCount: Int = 64): List<Float> {
        if (samples.isEmpty()) return List(barCount) { 0.15f }
        val frames = samples.size / channels.coerceAtLeast(1)
        val step = (frames / barCount).coerceAtLeast(1)
        val rawPeaks = FloatArray(barCount)
        var maxPeak = 1f

        for (b in 0 until barCount) {
            val start = b * step
            val end = ((b + 1) * step).coerceAtMost(frames)
            var peak = 0f
            val stride = ((end - start) / 64).coerceAtLeast(1)
            var i = start
            while (i < end) {
                val idx = i * channels
                val v = abs(samples[idx].toFloat()) / 32768f
                if (v > peak) peak = v
                i += stride
            }
            rawPeaks[b] = peak
            if (peak > maxPeak) maxPeak = peak
        }

        return rawPeaks.map { p ->
            ((p / maxPeak) * 0.9f + 0.08f).coerceIn(0.08f, 1.0f)
        }
    }
}
