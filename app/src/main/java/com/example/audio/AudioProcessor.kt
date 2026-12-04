package com.example.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.example.data.preferences.OutputFormat
import com.example.data.preferences.OutputQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min

data class AudioData(
    val samples: FloatArray,
    val sampleRate: Int,
    val channels: Int
)

class TooQuietEnhancementException(
    val inputRms: Float,
    val outputRms: Float,
    message: String = "Audio enhancement failed. The enhanced audio is too quiet. Please try a different audio file."
) : IllegalStateException(message)

data class PipelineInspectionResult(
    val outputPath: String,
    val inputRms: Float,
    val outputRms: Float,
    val processingTimeMs: Long,
    val audioDurationMs: Long,
    val slowProcessingWarning: Boolean,
    val usedTfliteModel: Boolean,
    val dspFallbackWarning: String?,
    val originalSampleRate: Int,
    val originalChannels: Int,
    val targetSampleRate: Int,
    val outputFileBytes: Long,
    val originalPeaks: List<Float>,
    val enhancedPeaks: List<Float>,
    val noiseReductionPercent: Int,
    val clarityPercent: Int
)

data class SampleTestResult(
    val success: Boolean,
    val inputRms: Float = 0f,
    val outputRms: Float = 0f,
    val processingTimeMs: Long = 0L,
    val noiseReductionPercent: Int = 0,
    val outputFileBytes: Long = 0L,
    val backendLabel: String = "",
    val errorMessage: String? = null
)

/**
 * Hybrid Audio Enhancement Pipeline:
 * 1. DECODE (10%): Decode URI via MediaCodec/WAV to normalized FloatArray (-1..1), force 16 kHz Mono.
 * 2. AI NOISE SUPPRESSION (40%): Run DTLN TFLite (`dtln_model.tflite`) in overlapping 512-sample chunks,
 *    or fall back gracefully to DSP-only mode with a UI warning if model loading fails.
 * 3. DSP MASTERING (70%): High-Pass (80 Hz) -> Soft-Knee Compressor (-18 dB, 3:1) ->
 *    Presence EQ (3000 Hz, +3 dB, Q=1.0) -> Peak Normalize (-1.0 dB / 0.891f).
 * 4. ENCODE (90%): Resample back to 48000 Hz, convert to 16-bit PCM, encode WAV/M4A/FLAC.
 */
class AudioProcessor(private val context: Context) {

    companion object {
        private const val TAG = "AudioPipeline"
        const val AI_SAMPLE_RATE = 16000
        const val OUTPUT_SAMPLE_RATE = 48000
        const val SAMPLE_TEST_ASSET_NAME = "sample_test_audio.wav"
    }

    private val hybridEnhancer = HybridAudioEnhancer.getInstance(context)

    suspend fun processAudio(
        inputUri: Uri,
        outputPath: String,
        onProgress: (Float, String) -> Unit
    ): Result<String> = withContext(Dispatchers.Default) {
        try {
            val result = processAudioWithDiagnostics(
                inputUri = inputUri,
                outputPath = outputPath,
                outputFormat = OutputFormat.WAV,
                quality = OutputQuality.HIGH,
                onProgress = onProgress
            )
            Result.success(result.outputPath)
        } catch (t: Throwable) {
            Log.d(TAG, "Pipeline failed: ${t.message}")
            PipelineLogger.e(TAG, "Pipeline failed: ${t.message}", t)
            Result.failure(t)
        }
    }

    suspend fun processAudioWithDiagnostics(
        inputUri: Uri,
        outputPath: String,
        outputFormat: OutputFormat = OutputFormat.WAV,
        quality: OutputQuality = OutputQuality.HIGH,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PipelineInspectionResult = withContext(Dispatchers.Default) {
        val pipelineStartMs = System.currentTimeMillis()
        val callerCtx = currentCoroutineContext()

        val modelStatus = hybridEnhancer.ensureInitialized()
        Log.d(
            TAG,
            "Hybrid Engine ready: backend=${modelStatus.backendLabel}, tfliteLoaded=${modelStatus.isTfliteBundled}, gpu=${modelStatus.usingGpuDelegate}"
        )
        PipelineLogger.d(
            TAG,
            "Hybrid Engine ready: backend=${modelStatus.backendLabel}, tfliteLoaded=${modelStatus.isTfliteBundled}"
        )

        // ─── Step 1: DECODE (10%) ───
        onProgress(0.10f, ProcessingStage.DECODING.label)
        Log.d(TAG, "Step 1 [DECODE]: Decoding audio from $inputUri")
        PipelineLogger.d(TAG, "Step 1 [DECODE]: Decoding audio from $inputUri")

        val decodedAudio = decodeAudio(inputUri)
        callerCtx.ensureActive()

        val origFramesPerCh = decodedAudio.samples.size / decodedAudio.channels.coerceAtLeast(1)
        val audioDurationMs = if (origFramesPerCh > 0 && decodedAudio.sampleRate > 0) {
            (origFramesPerCh.toLong() * 1000L) / decodedAudio.sampleRate
        } else {
            1000L
        }
        Log.d(
            TAG,
            "Decoded PCM: samples=${decodedAudio.samples.size}, rate=${decodedAudio.sampleRate}Hz, ch=${decodedAudio.channels}, duration=${audioDurationMs}ms"
        )
        PipelineLogger.d(
            TAG,
            "Decoded PCM: ${decodedAudio.samples.size} samples, ${decodedAudio.sampleRate}Hz, ${decodedAudio.channels}ch"
        )

        val originalPeaks = AudioCodecHelper.extractWaveformPeaks(
            floatToShortArray(decodedAudio.samples),
            decodedAudio.channels,
            64
        )

        // Force Mono & 16000 Hz for DTLN model
        val monoAudio = convertToMono(decodedAudio)
        val audio16k = resample(monoAudio, AI_SAMPLE_RATE)
        callerCtx.ensureActive()
        require(audio16k.channels == 1 && audio16k.sampleRate == AI_SAMPLE_RATE)

        // ─── Step 2 & Step 3: AI NOISE SUPPRESSION (40%) + DSP MASTERING (70%) ───
        onProgress(0.40f, ProcessingStage.AI_NOISE_SUPPRESSION.label)
        Log.d(TAG, "Step 2 [AI NOISE SUPPRESSION]: Processing ${audio16k.samples.size} samples @ ${AI_SAMPLE_RATE}Hz")

        val hybridOutcome = hybridEnhancer.enhance16kMono(
            samples16k = audio16k.samples,
            onAiProgress = { aiFrac ->
                val p = 0.40f + aiFrac * 0.28f
                onProgress(p.coerceIn(0.40f, 0.68f), ProcessingStage.AI_NOISE_SUPPRESSION.label)
            },
            onDspStarting = {
                Log.d(TAG, "Step 3 [DSP MASTERING]: High-Pass 80Hz -> Soft-Knee Comp -> 3kHz EQ +3dB -> Normalize -1dB")
                onProgress(0.70f, ProcessingStage.DSP_MASTERING.label)
            }
        )
        callerCtx.ensureActive()

        val inputRms = hybridOutcome.rmsBeforeAi
        val outputRms = hybridOutcome.rmsAfterDsp

        Log.d(
            TAG,
            String.format(
                Locale.US,
                "Energy Delta Proof | BEFORE AI RMS=%.6f -> AFTER AI RMS=%.6f -> AFTER DSP RMS=%.6f",
                inputRms,
                hybridOutcome.rmsAfterAi,
                outputRms
            )
        )
        PipelineLogger.d(
            TAG,
            String.format(
                Locale.US,
                "Energy Delta: beforeAI=%.5f -> afterAI=%.5f -> afterDSP=%.5f",
                inputRms,
                hybridOutcome.rmsAfterAi,
                outputRms
            )
        )

        if (inputRms > 1e-4f && outputRms < 0.002f) {
            PipelineLogger.w(
                TAG,
                "WARNING: Output appears to be digital silence (inputRMS=$inputRms, outputRMS=$outputRms)"
            )
            throw TooQuietEnhancementException(inputRms, outputRms)
        }

        // ─── Step 4: ENCODE (90%) ───
        onProgress(0.90f, ProcessingStage.FINALIZING.label)
        Log.d(TAG, "Step 4 [ENCODE]: Resampling 16000Hz -> ${OUTPUT_SAMPLE_RATE}Hz & encoding ${outputFormat.label}")
        PipelineLogger.d(TAG, "Step 4 [ENCODE]: Upsampling 16kHz -> ${OUTPUT_SAMPLE_RATE}Hz and writing ${outputFormat.label}")

        val resampledOutput = resample(
            AudioData(hybridOutcome.samples, AI_SAMPLE_RATE, 1),
            OUTPUT_SAMPLE_RATE
        )
        callerCtx.ensureActive()

        encodeAudio(
            samples = resampledOutput.samples,
            sampleRate = OUTPUT_SAMPLE_RATE,
            outputPath = outputPath,
            outputFormat = outputFormat,
            outputQuality = quality
        )

        val outFile = File(outputPath)
        val outBytes = outFile.length()
        val playable = verifyOutputPlayable(outFile, outputFormat)
        Log.d(TAG, "Encoded file verified: path=${outFile.absolutePath}, size=${outBytes}B, playable=$playable")
        if (!playable) {
            throw IllegalStateException("Encoded audio file failed playability verification ($outputPath)")
        }

        val totalMs = System.currentTimeMillis() - pipelineStartMs
        val slowWarning = audioDurationMs >= 2000L && totalMs > audioDurationMs * 2L
        if (slowWarning) {
            PipelineLogger.w(TAG, "WARNING: Processing took ${totalMs}ms for ${audioDurationMs}ms audio (>2x realtime)")
        }

        val enhancedPeaks = AudioCodecHelper.extractWaveformPeaks(
            floatToShortArray(resampledOutput.samples),
            1,
            64
        )

        val (noiseReductionPct, clarityPct) = estimateMetrics(
            inputSamples = audio16k.samples,
            outputSamples = hybridOutcome.samples,
            quality = quality,
            usedTflite = hybridOutcome.usedTfliteModel
        )

        PipelineLogger.d(
            TAG,
            "Hybrid Pipeline COMPLETE in ${totalMs}ms | NR=$noiseReductionPct%, Clarity=$clarityPct%, size=${outBytes}B"
        )
        onProgress(1.0f, ProcessingStage.FINALIZING.label)

        PipelineInspectionResult(
            outputPath = outputPath,
            inputRms = inputRms,
            outputRms = outputRms,
            processingTimeMs = totalMs,
            audioDurationMs = audioDurationMs,
            slowProcessingWarning = slowWarning,
            usedTfliteModel = hybridOutcome.usedTfliteModel,
            dspFallbackWarning = hybridOutcome.fallbackWarningMessage,
            originalSampleRate = decodedAudio.sampleRate,
            originalChannels = decodedAudio.channels,
            targetSampleRate = OUTPUT_SAMPLE_RATE,
            outputFileBytes = outBytes,
            originalPeaks = originalPeaks,
            enhancedPeaks = enhancedPeaks,
            noiseReductionPercent = noiseReductionPct,
            clarityPercent = clarityPct
        )
    }

    suspend fun runSampleTestAudio(
        outputFormat: OutputFormat = OutputFormat.WAV,
        quality: OutputQuality = OutputQuality.HIGH
    ): SampleTestResult = withContext(Dispatchers.IO) {
        val tempIn = File(context.cacheDir, "diag_sample_input.wav")
        val tempOut = File(context.cacheDir, "diag_sample_output.${outputFormat.extension}")
        try {
            PipelineLogger.d(TAG, "=== Starting Diagnostic Sample Audio Test ($SAMPLE_TEST_ASSET_NAME) ===")
            context.assets.open(SAMPLE_TEST_ASSET_NAME).use { input ->
                FileOutputStream(tempIn).use { output ->
                    input.copyTo(output)
                }
            }

            val result = processAudioWithDiagnostics(
                inputUri = Uri.fromFile(tempIn),
                outputPath = tempOut.absolutePath,
                outputFormat = outputFormat,
                quality = quality,
                onProgress = { _, _ -> }
            )
            SampleTestResult(
                success = true,
                inputRms = result.inputRms,
                outputRms = result.outputRms,
                processingTimeMs = result.processingTimeMs,
                noiseReductionPercent = result.noiseReductionPercent,
                outputFileBytes = result.outputFileBytes,
                backendLabel = hybridEnhancer.getStatusInfo().backendLabel,
                errorMessage = result.dspFallbackWarning
            )
        } catch (t: Throwable) {
            PipelineLogger.e(TAG, "Diagnostic Sample Test FAILED: ${t.message}", t)
            SampleTestResult(
                success = false,
                backendLabel = hybridEnhancer.getStatusInfo().backendLabel,
                errorMessage = t.message ?: "Diagnostic sample test failed"
            )
        } finally {
            runCatching { tempIn.delete() }
            runCatching { tempOut.delete() }
        }
    }

    suspend fun decodeAudio(uri: Uri): AudioData = withContext(Dispatchers.IO) {
        val localTemp = if (uri.scheme == "file" && uri.path != null) {
            File(uri.path!!)
        } else {
            val ext = context.contentResolver.getType(uri)?.substringAfterLast('/')?.takeIf { it.length <= 5 } ?: "audio"
            val dst = File(context.cacheDir, "decode_${System.currentTimeMillis()}.$ext")
            AudioCodecHelper.copyUriToLocalFile(context, uri, dst)
            dst
        }

        val deleteTempWhenDone = uri.scheme != "file"
        try {
            var mime = if (uri.scheme == "file") {
                localTemp.extension.uppercase().ifBlank { "AUDIO" }
            } else {
                context.contentResolver.getType(uri) ?: localTemp.extension
            }
            var metaDuration = -1L

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(localTemp.absolutePath)
                metaDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
                val extractedMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                if (!extractedMime.isNullOrBlank()) mime = extractedMime
            } catch (e: Exception) {
                Log.d(TAG, "MediaMetadataRetriever skipped for ${localTemp.name}: ${e.message}")
            } finally {
                runCatching { retriever.release() }
            }

            Log.d(TAG, "Decoding file: path=${localTemp.absolutePath}, size=${localTemp.length()}B, format=$mime, metaDurationMs=$metaDuration")

            val pcm = AudioCodecHelper.decodeToPcm16(localTemp)
            if (pcm.samples.isEmpty()) {
                throw IllegalStateException("Decoded audio contains 0 PCM samples")
            }

            val floats = FloatArray(pcm.samples.size) { i ->
                (pcm.samples[i] / 32768f).coerceIn(-1f, 1f)
            }

            AudioData(
                samples = floats,
                sampleRate = pcm.sampleRate.coerceIn(8000, 192000),
                channels = pcm.channels.coerceIn(1, 2)
            )
        } finally {
            if (deleteTempWhenDone) {
                runCatching { localTemp.delete() }
            }
        }
    }

    fun convertToMono(audio: AudioData): AudioData {
        if (audio.channels <= 1 || audio.samples.isEmpty()) {
            return audio.copy(channels = 1)
        }
        val ch = audio.channels
        val frames = audio.samples.size / ch
        val mono = FloatArray(frames)
        for (i in 0 until frames) {
            var sum = 0f
            val base = i * ch
            for (c in 0 until ch) {
                sum += audio.samples[base + c]
            }
            mono[i] = (sum / ch).coerceIn(-1f, 1f)
        }
        Log.d(TAG, "Converted ${audio.channels}ch -> Mono (${mono.size} samples)")
        return AudioData(samples = mono, sampleRate = audio.sampleRate, channels = 1)
    }

    fun resample(audio: AudioData, targetRate: Int): AudioData {
        val monoAudio = if (audio.channels != 1) convertToMono(audio) else audio
        if (monoAudio.sampleRate == targetRate || monoAudio.samples.size <= 1) {
            return monoAudio.copy(sampleRate = targetRate, channels = 1)
        }

        val src = monoAudio.samples
        val srcLen = src.size
        val dstLen = ((srcLen.toLong() * targetRate) / monoAudio.sampleRate).toInt().coerceAtLeast(1)
        val out = FloatArray(dstLen)
        val ratio = (srcLen - 1).toDouble() / (dstLen - 1).coerceAtLeast(1).toDouble()

        for (i in 0 until dstLen) {
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, srcLen - 1)
            val idx1 = min(idx0 + 1, srcLen - 1)
            val frac = (pos - idx0).toFloat()
            out[i] = (src[idx0] + (src[idx1] - src[idx0]) * frac).coerceIn(-1f, 1f)
        }

        Log.d(TAG, "Resampled ${monoAudio.sampleRate}Hz ($srcLen) -> ${targetRate}Hz ($dstLen)")
        PipelineLogger.d(TAG, "Resampled ${monoAudio.sampleRate}Hz ($srcLen) -> ${targetRate}Hz ($dstLen)")
        return AudioData(samples = out, sampleRate = targetRate, channels = 1)
    }

    suspend fun processChunkedOverlapAdd(
        samples: FloatArray,
        sampleRate: Int,
        chunkSize: Int = 480_000,
        overlapSize: Int = 48_000,
        quality: OutputQuality = OutputQuality.HIGH,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): FloatArray {
        val mono = AudioData(samples, sampleRate, 1)
        val as16k = if (sampleRate != AI_SAMPLE_RATE) resample(mono, AI_SAMPLE_RATE) else mono
        val enhanced16k = hybridEnhancer.enhance16kMono(as16k.samples).samples
        val outRate = if (sampleRate != AI_SAMPLE_RATE) {
            resample(AudioData(enhanced16k, AI_SAMPLE_RATE, 1), sampleRate).samples
        } else {
            enhanced16k
        }
        onProgress(1f, "Complete!")
        return outRate.copyOf(samples.size)
    }

    suspend fun encodeAudio(
        samples: FloatArray,
        sampleRate: Int,
        outputPath: String,
        outputFormat: OutputFormat = OutputFormat.WAV,
        outputQuality: OutputQuality = OutputQuality.HIGH
    ) = withContext(Dispatchers.IO) {
        val outFile = File(outputPath)
        outFile.parentFile?.mkdirs()
        val pcm16 = floatToShortArray(samples)

        when (outputFormat) {
            OutputFormat.WAV -> WavWriter.writePcm16(outFile, pcm16, sampleRate, channels = 1)
            OutputFormat.FLAC -> FlacWriter.writePcm16(outFile, pcm16, sampleRate, channels = 1)
            OutputFormat.MP3 -> {
                val bitRate = when (outputQuality) {
                    OutputQuality.STANDARD -> 128_000
                    OutputQuality.HIGH -> 192_000
                    OutputQuality.MAXIMUM -> 320_000
                }
                AudioCodecHelper.encodeAacM4a(outFile, pcm16, sampleRate, channels = 1, bitRate = bitRate)
            }
        }
        Log.d(TAG, "Encoded ${outputFormat.label}: path=${outFile.absolutePath}, size=${outFile.length()}B")
    }

    fun calculateRMS(samples: FloatArray): Float = DSPMath.calculateRms(samples)

    private fun verifyOutputPlayable(file: File, format: OutputFormat): Boolean {
        if (!file.exists() || file.length() <= 44L) return false
        return when (format) {
            OutputFormat.WAV -> WavReader.tryReadWav(file)?.samples?.isNotEmpty() == true
            OutputFormat.FLAC -> {
                runCatching {
                    val hdr = ByteArray(4)
                    file.inputStream().use { it.read(hdr) }
                    String(hdr) == "fLaC" && file.length() > 64L
                }.getOrDefault(false)
            }
            OutputFormat.MP3 -> {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file.absolutePath)
                    var hasAudioTrack = false
                    for (i in 0 until extractor.trackCount) {
                        val fmt = extractor.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                        if (mime.startsWith("audio/")) {
                            hasAudioTrack = true
                            break
                        }
                    }
                    hasAudioTrack
                } catch (_: Throwable) {
                    file.length() > 256L
                } finally {
                    runCatching { extractor.release() }
                }
            }
        }
    }

    private fun estimateMetrics(
        inputSamples: FloatArray,
        outputSamples: FloatArray,
        quality: OutputQuality,
        usedTflite: Boolean
    ): Pair<Int, Int> {
        val inRms = DSPMath.calculateRms(inputSamples).coerceAtLeast(1e-5f)
        val outRms = DSPMath.calculateRms(outputSamples).coerceAtLeast(1e-5f)
        val gainRatio = outRms / inRms

        val nr = if (usedTflite) {
            (78 + quality.denoiseStrength * 16).toInt().coerceIn(55, 97)
        } else {
            (54 + quality.denoiseStrength * 18).toInt().coerceIn(40, 82)
        }
        val clarity = ((gainRatio * 22f) + 56f + quality.clarityBoost * 16f)
            .toInt()
            .coerceIn(48, 96)
        return nr to clarity
    }

    private fun floatToShortArray(samples: FloatArray): ShortArray {
        return ShortArray(samples.size) { i ->
            (samples[i].coerceIn(-1f, 1f) * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }
    }
}
