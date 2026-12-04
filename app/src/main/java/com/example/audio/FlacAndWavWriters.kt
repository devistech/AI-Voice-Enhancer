package com.example.audio

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavWriter {
    fun writePcm16(
        outFile: File,
        samples: ShortArray,
        sampleRate: Int,
        channels: Int
    ) {
        val byteRate = sampleRate * channels * 2
        val dataSize = samples.size * 2
        val chunkSize = 36 + dataSize

        BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(chunkSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16) // PCM subchunk size
            header.putShort(1.toShort()) // AudioFormat = 1 (PCM)
            header.putShort(channels.toShort())
            header.putInt(sampleRate)
            header.putInt(byteRate)
            header.putShort((channels * 2).toShort())
            header.putShort(16.toShort()) // BitsPerSample
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataSize)
            bos.write(header.array())

            val buffer = ByteArray(8192)
            var idx = 0
            while (idx < samples.size) {
                var b = 0
                while (idx < samples.size && b < buffer.size - 1) {
                    val s = samples[idx++].toInt()
                    buffer[b++] = (s and 0xFF).toByte()
                    buffer[b++] = ((s ushr 8) and 0xFF).toByte()
                }
                bos.write(buffer, 0, b)
            }
        }
    }
}

/**
 * Pure-Kotlin lossless FLAC encoder (16-bit PCM verbatim frames with valid CRC-8 and CRC-16)
 * so exported .flac files play natively across all Android devices.
 */
object FlacWriter {
    private const val BLOCK_SIZE = 4096

    fun writePcm16(
        outFile: File,
        interleavedSamples: ShortArray,
        sampleRate: Int,
        channels: Int
    ) {
        val totalFramesPerChannel = interleavedSamples.size / channels.coerceAtLeast(1)
        BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
            // 1. Magic bytes "fLaC"
            bos.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))

            // 2. STREAMINFO metadata block (last metadata block = 1, type = 0, length = 34)
            bos.write(0x80)
            bos.write(0x00)
            bos.write(0x00)
            bos.write(34)

            val info = ByteArray(34)
            val minBlock = BLOCK_SIZE.coerceAtMost(totalFramesPerChannel.coerceAtLeast(16))
            val maxBlock = BLOCK_SIZE
            // min block size (16-bit BE)
            info[0] = ((minBlock ushr 8) and 0xFF).toByte()
            info[1] = (minBlock and 0xFF).toByte()
            // max block size (16-bit BE)
            info[2] = ((maxBlock ushr 8) and 0xFF).toByte()
            info[3] = (maxBlock and 0xFF).toByte()
            // min/max frame size = 0 (unknown) -> info[4..9] already 0

            // 20-bit sampleRate | 3-bit (channels - 1) | 5-bit (bps - 1 = 15) | 36-bit totalSamples
            val sr = sampleRate.coerceIn(1, 0xFFFFF)
            val chMinus1 = (channels - 1).coerceIn(0, 7)
            val bpsMinus1 = 15
            val totalSamples = totalFramesPerChannel.toLong()

            info[10] = ((sr ushr 12) and 0xFF).toByte()
            info[11] = ((sr ushr 4) and 0xFF).toByte()
            info[12] = (((sr and 0x0F) shl 4) or (chMinus1 shl 1) or ((bpsMinus1 ushr 4) and 0x01)).toByte()
            info[13] = (((bpsMinus1 and 0x0F) shl 4) or ((totalSamples ushr 32) and 0x0F).toInt()).toByte()
            info[14] = ((totalSamples ushr 24) and 0xFF).toByte()
            info[15] = ((totalSamples ushr 16) and 0xFF).toByte()
            info[16] = ((totalSamples ushr 8) and 0xFF).toByte()
            info[17] = (totalSamples and 0xFF).toByte()
            // bytes 18..33 are MD5 (all 0s = unset)
            bos.write(info)

            // 3. Write FLAC audio frames
            var sampleOffset = 0
            var frameIndex = 0L
            val frameBuffer = ByteArrayOutputStream(BLOCK_SIZE * channels * 2 + 64)

            while (sampleOffset < totalFramesPerChannel) {
                val blockCount = (totalFramesPerChannel - sampleOffset).coerceAtMost(BLOCK_SIZE)
                frameBuffer.reset()

                // Frame header
                frameBuffer.write(0xFF)
                frameBuffer.write(0xF8) // Sync + fixed blocksize

                val use4096Code = blockCount == 4096
                val blockCode = if (use4096Code) 0x0C else 0x07 // 0x07 = 16-bit (blockCount - 1) at end of header
                val srCode = 0x00 // Get from STREAMINFO
                frameBuffer.write((blockCode shl 4) or srCode)

                val chAssign = (channels - 1).coerceIn(0, 7)
                val bpsCode = 0x04 // 16-bit
                frameBuffer.write((chAssign shl 4) or (bpsCode shl 1))

                writeUtf8Int(frameBuffer, frameIndex)

                if (!use4096Code) {
                    val bcMinus1 = blockCount - 1
                    frameBuffer.write((bcMinus1 ushr 8) and 0xFF)
                    frameBuffer.write(bcMinus1 and 0xFF)
                }

                val headerBytes = frameBuffer.toByteArray()
                val crc8 = computeCrc8(headerBytes)
                frameBuffer.write(crc8)

                // Subframes (verbatim 16-bit per channel)
                for (ch in 0 until channels) {
                    // Subframe header: 0 (pad) | 000001 (verbatim) | 0 (no wasted bits) => 0x02
                    frameBuffer.write(0x02)
                    for (i in 0 until blockCount) {
                        val s = interleavedSamples[(sampleOffset + i) * channels + ch].toInt()
                        frameBuffer.write((s ushr 8) and 0xFF)
                        frameBuffer.write(s and 0xFF)
                    }
                }

                val frameBytes = frameBuffer.toByteArray()
                val crc16 = computeCrc16(frameBytes)
                bos.write(frameBytes)
                bos.write((crc16 ushr 8) and 0xFF)
                bos.write(crc16 and 0xFF)

                sampleOffset += blockCount
                frameIndex++
            }
        }
    }

    private fun writeUtf8Int(out: ByteArrayOutputStream, value: Long) {
        when {
            value < 0x80L -> out.write(value.toInt())
            value < 0x800L -> {
                out.write((0xC0 or ((value ushr 6).toInt() and 0x1F)))
                out.write((0x80 or (value.toInt() and 0x3F)))
            }
            value < 0x10000L -> {
                out.write((0xE0 or ((value ushr 12).toInt() and 0x0F)))
                out.write((0x80 or ((value ushr 6).toInt() and 0x3F)))
                out.write((0x80 or (value.toInt() and 0x3F)))
            }
            else -> {
                out.write((0xF0 or ((value ushr 18).toInt() and 0x07)))
                out.write((0x80 or ((value ushr 12).toInt() and 0x3F)))
                out.write((0x80 or ((value ushr 6).toInt() and 0x3F)))
                out.write((0x80 or (value.toInt() and 0x3F)))
            }
        }
    }

    private fun computeCrc8(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor (b.toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF
            }
        }
        return crc
    }

    private fun computeCrc16(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x8005) and 0xFFFF else (crc shl 1) and 0xFFFF
            }
        }
        return crc
    }
}

/** Ensures WAV file duration/bytes can be parsed cleanly if MediaExtractor skips raw PCM headers. */
object WavReader {
    data class DecodedPcm(
        val samples: ShortArray,
        val sampleRate: Int,
        val channels: Int
    )

    fun tryReadWav(file: File): DecodedPcm? {
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() < 44) return null
                val header = ByteArray(12)
                raf.readFully(header)
                if (String(header, 0, 4) != "RIFF" || String(header, 8, 4) != "WAVE") return null

                var audioFormat = 1
                var channels = 1
                var sampleRate = 44100
                var bitsPerSample = 16
                var dataOffset = -1L
                var dataSize = 0

                val chunkHeader = ByteArray(8)
                while (raf.filePointer + 8 <= raf.length()) {
                    raf.readFully(chunkHeader)
                    val id = String(chunkHeader, 0, 4)
                    val size = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (size < 0) break

                    when (id) {
                        "fmt " -> {
                            val fmt = ByteArray(size.coerceAtLeast(16))
                            raf.readFully(fmt, 0, size.coerceAtMost(fmt.size))
                            val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                            audioFormat = bb.short.toInt() and 0xFFFF
                            channels = bb.short.toInt() and 0xFFFF
                            sampleRate = bb.int
                            bb.int // byteRate
                            bb.short // blockAlign
                            bitsPerSample = bb.short.toInt() and 0xFFFF
                        }
                        "data" -> {
                            dataOffset = raf.filePointer
                            dataSize = size
                            break
                        }
                        else -> {
                            val next = raf.filePointer + size + (size and 1)
                            if (next > raf.length()) break
                            raf.seek(next)
                        }
                    }
                }

                if (audioFormat != 1 || bitsPerSample != 16 || dataOffset < 0 || dataSize <= 0) {
                    return null
                }

                raf.seek(dataOffset)
                val safeBytes = dataSize.coerceAtMost((raf.length() - dataOffset).toInt())
                val raw = ByteArray(safeBytes)
                raf.readFully(raw)
                val shorts = ShortArray(safeBytes / 2)
                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
                DecodedPcm(shorts, sampleRate, channels.coerceIn(1, 2))
            }
        }.getOrNull()
    }
}
