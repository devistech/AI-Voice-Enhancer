package com.example.audio

import android.content.Context
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.LiteRtException
import com.google.ai.edge.litert.TensorBuffer
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class HybridEnhancementResult(
    val samples: FloatArray,
    val rmsBeforeAi: Float,
    val rmsAfterAi: Float,
    val rmsAfterDsp: Float,
    val usedTfliteModel: Boolean,
    val fallbackWarningMessage: String?
)

/**
 * Hybrid DTLN (2-stage `.tflite` via LiteRT [CompiledModel]) + Pure-Kotlin DSP Studio Mastering Engine.
 *
 * Pretrained DTLN weights in `assets/`:
 *  - Stage 1 (`dtln_model.tflite`): STFT Magnitude `[1, 1, 257]` + LSTM States `[1, 2, 128, 2]` -> Magnitude Mask `[1, 1, 257]` + Next States
 *  - Stage 2 (`dtln_model_2.tflite`): Masked Time Frame `[1, 1, 512]` + LSTM States `[1, 2, 128, 2]` -> Clean Block `[1, 1, 512]` + Next States
 *  - Fixed DTLN constants: `16,000 Hz`, `block_len = 512`, `block_shift = 128`
 *
 * If model initialization or inference fails on a device, logs diagnostics and falls back gracefully
 * to DSP-only Studio Mastering while surfacing a non-blocking UI warning.
 */
class HybridAudioEnhancer private constructor(context: Context) {

    private val appContext = context.applicationContext

    private val inferenceDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "HybridAudioEnhancer-LiteRT").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private var model1: CompiledModel? = null
    private var inBufs1: List<TensorBuffer> = emptyList()
    private var outBufs1: List<TensorBuffer> = emptyList()

    private var model2: CompiledModel? = null
    private var inBufs2: List<TensorBuffer> = emptyList()
    private var outBufs2: List<TensorBuffer> = emptyList()

    private var stage1FeatureLen = DTLN_BINS
    private var stage1StateLen = 512
    private var stage2BlockLen = BLOCK_LEN
    private var stage2StateLen = 512

    private var initialized = false
    private var modelLoadedSuccessfully = false
    private var usingGpuDelegate = false
    private var fallbackWarning: String? = null
    private var totalModelBytes: Long = 0L
    private var inputTensorDescription: String = "[1, 1, $DTLN_BINS] FLOAT32"
    private var outputTensorDescription: String = "[1, 1, $BLOCK_LEN] FLOAT32"

    companion object {
        private const val TAG = "AudioPipeline"
        const val MODEL_ASSET_NAME = "dtln_model.tflite"
        const val MODEL_STAGE2_ASSET_NAME = "dtln_model_2.tflite"
        const val MODEL_SAMPLE_RATE = 16000
        const val BLOCK_LEN = 512
        const val BLOCK_SHIFT = 128
        const val DTLN_BINS = BLOCK_LEN / 2 + 1 // 257
        const val TARGET_PEAK_MINUS_1DB = 0.891f
        private const val CPU_THREADS = 2

        @Volatile
        private var INSTANCE: HybridAudioEnhancer? = null

        fun getInstance(context: Context): HybridAudioEnhancer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: HybridAudioEnhancer(context).also { INSTANCE = it }
            }
        }
    }

    suspend fun ensureInitialized(): ModelStatusInfo = withContext(inferenceDispatcher) {
        if (!initialized) {
            initializeModelInternal()
        }
        buildStatusInfo()
    }

    suspend fun reloadModel(): ModelStatusInfo = withContext(inferenceDispatcher) {
        closeInternal()
        initializeModelInternal()
        buildStatusInfo()
    }

    fun getStatusInfo(): ModelStatusInfo = buildStatusInfo()

    fun getFallbackWarningMessage(): String? = fallbackWarning

    private fun buildStatusInfo(): ModelStatusInfo {
        return ModelStatusInfo(
            modelPath = if (modelLoadedSuccessfully) "$MODEL_ASSET_NAME + $MODEL_STAGE2_ASSET_NAME" else "dsp-fallback://$MODEL_ASSET_NAME",
            modelFileSizeBytes = totalModelBytes,
            isTfliteBundled = modelLoadedSuccessfully,
            isLoaded = initialized,
            backendLabel = if (modelLoadedSuccessfully) {
                if (usingGpuDelegate) "DTLN 2-Stage TFLite (GPU+CPU) + DSP"
                else "DTLN 2-Stage TFLite (CPU) + DSP"
            } else {
                "DSP-Only Mastering Fallback (HPF + Comp + EQ + Norm)"
            },
            usingGpuDelegate = usingGpuDelegate,
            inputTensorShape = inputTensorDescription,
            outputTensorShape = outputTensorDescription,
            lastError = fallbackWarning
        )
    }

    private fun createCompiledModel(assetName: String): Pair<CompiledModel, Boolean> {
        return try {
            val gpuModel = CompiledModel.create(
                appContext.assets,
                assetName,
                CompiledModel.Options(Accelerator.GPU, Accelerator.CPU)
            )
            gpuModel to true
        } catch (gpuEx: Throwable) {
            Log.d(TAG, "GPU delegate unavailable for $assetName (${gpuEx.javaClass.simpleName}); using CPU ($CPU_THREADS threads)")
            PipelineLogger.w(TAG, "GPU delegate unavailable for $assetName; falling back to CPU", gpuEx)
            val cpuModel = CompiledModel.create(
                appContext.assets,
                assetName,
                CompiledModel.Options(Accelerator.CPU).apply {
                    cpuOptions = CompiledModel.CpuOptions(numThreads = CPU_THREADS)
                }
            )
            cpuModel to false
        }
    }

    private fun initializeModelInternal() {
        Log.d(TAG, "Initializing DTLN 2-stage TFLite models: $MODEL_ASSET_NAME & $MODEL_STAGE2_ASSET_NAME")
        PipelineLogger.d(TAG, "Loading DTLN 2-stage TFLite models from assets")

        try {
            val size1 = appContext.assets.open(MODEL_ASSET_NAME).use { it.readBytes().size.toLong() }
            val size2 = appContext.assets.open(MODEL_STAGE2_ASSET_NAME).use { it.readBytes().size.toLong() }
            totalModelBytes = size1 + size2
            Log.d(TAG, "Found DTLN assets: $MODEL_ASSET_NAME ($size1 B), $MODEL_STAGE2_ASSET_NAME ($size2 B)")

            val (m1, gpu1) = createCompiledModel(MODEL_ASSET_NAME)
            val (m2, gpu2) = createCompiledModel(MODEL_STAGE2_ASSET_NAME)

            val i1 = m1.createInputBuffers()
            val o1 = m1.createOutputBuffers()
            val i2 = m2.createInputBuffers()
            val o2 = m2.createOutputBuffers()

            if (i1.size < 2 || o1.size < 2 || i2.size < 2 || o2.size < 2) {
                i1.forEach { runCatching { it.close() } }
                o1.forEach { runCatching { it.close() } }
                i2.forEach { runCatching { it.close() } }
                o2.forEach { runCatching { it.close() } }
                runCatching { m1.close() }
                runCatching { m2.close() }
                throw IllegalStateException("Unexpected DTLN tensor count: m1=${i1.size}/${o1.size}, m2=${i2.size}/${o2.size}")
            }

            // Query exact tensor sizes from allocated TensorBuffers
            val featLen1 = i1[0].readFloat().size.takeIf { it > 0 } ?: DTLN_BINS
            val stateLen1 = i1[1].readFloat().size.takeIf { it > 0 } ?: BLOCK_LEN
            val blkLen2 = i2[0].readFloat().size.takeIf { it > 0 } ?: BLOCK_LEN
            val stateLen2 = i2[1].readFloat().size.takeIf { it > 0 } ?: BLOCK_LEN

            // Warm-up run for both DTLN stages with zero tensors
            i1[0].writeFloat(FloatArray(featLen1))
            i1[1].writeFloat(FloatArray(stateLen1))
            m1.run(i1, o1)
            val warmMask = o1[0].readFloat()

            i2[0].writeFloat(FloatArray(blkLen2))
            i2[1].writeFloat(FloatArray(stateLen2))
            m2.run(i2, o2)
            val warmOut = o2[0].readFloat()

            model1 = m1
            inBufs1 = i1
            outBufs1 = o1
            model2 = m2
            inBufs2 = i2
            outBufs2 = o2
            stage1FeatureLen = featLen1
            stage1StateLen = stateLen1
            stage2BlockLen = blkLen2
            stage2StateLen = stateLen2

            usingGpuDelegate = gpu1 && gpu2
            modelLoadedSuccessfully = true
            fallbackWarning = null
            initialized = true

            inputTensorDescription = "m1=[1,1,$featLen1]+state[$stateLen1], m2=[1,1,$blkLen2]+state[$stateLen2]"
            outputTensorDescription = "mask[${warmMask.size}], block[${warmOut.size}]"
            val okMsg = "DTLN 2-stage TFLite loaded ($totalModelBytes B) | $inputTensorDescription -> $outputTensorDescription"
            Log.d(TAG, okMsg)
            PipelineLogger.d(TAG, okMsg)
        } catch (t: Throwable) {
            closeInternal()
            modelLoadedSuccessfully = false
            usingGpuDelegate = false
            totalModelBytes = 0L
            initialized = true
            val reason = t.message ?: t.javaClass.simpleName
            val warnMsg = "DTLN TFLite model ($MODEL_ASSET_NAME) unavailable ($reason). Running in DSP Studio Mastering mode."
            fallbackWarning = warnMsg
            Log.d(TAG, "WARNING: $warnMsg")
            PipelineLogger.w(TAG, warnMsg, t)
        }
    }

    private fun closeInternal() {
        inBufs1.forEach { runCatching { it.close() } }
        outBufs1.forEach { runCatching { it.close() } }
        inBufs2.forEach { runCatching { it.close() } }
        outBufs2.forEach { runCatching { it.close() } }
        inBufs1 = emptyList()
        outBufs1 = emptyList()
        inBufs2 = emptyList()
        outBufs2 = emptyList()
        runCatching { model1?.close() }
        runCatching { model2?.close() }
        model1 = null
        model2 = null
        modelLoadedSuccessfully = false
        usingGpuDelegate = false
        initialized = false
    }

    suspend fun enhance16kMono(
        samples16k: FloatArray,
        onAiProgress: (Float) -> Unit = {},
        onDspStarting: () -> Unit = {}
    ): HybridEnhancementResult = withContext(inferenceDispatcher) {
        if (!initialized) {
            initializeModelInternal()
        }

        val rmsBeforeAi = DSPMath.calculateRms(samples16k)
        Log.d(TAG, String.format(Locale.US, "RMS BEFORE AI step: %.6f (%d samples @ %dHz)", rmsBeforeAi, samples16k.size, MODEL_SAMPLE_RATE))
        PipelineLogger.d(TAG, String.format(Locale.US, "RMS BEFORE AI step: %.6f", rmsBeforeAi))

        var usedTflite = false
        val afterAiSamples = if (modelLoadedSuccessfully && model1 != null && model2 != null) {
            try {
                val aiOut = runDtlnTwoStageInference(
                    m1 = model1!!,
                    i1 = inBufs1,
                    o1 = outBufs1,
                    m2 = model2!!,
                    i2 = inBufs2,
                    o2 = outBufs2,
                    input = samples16k,
                    onProgress = onAiProgress
                )
                usedTflite = true
                aiOut
            } catch (inferEx: Throwable) {
                val errMsg = "DTLN inference failed (${inferEx.message}); falling back cleanly to DSP-only mode"
                Log.d(TAG, errMsg)
                PipelineLogger.w(TAG, errMsg, inferEx)
                fallbackWarning = "DTLN inference encountered an issue ($errMsg). Running in DSP Studio Mastering mode."
                onAiProgress(1f)
                samples16k.copyOf()
            }
        } else {
            Log.d(TAG, "Skipping AI TFLite step (DSP-only fallback active); forwarding signal to DSP mastering")
            PipelineLogger.d(TAG, "AI step skipped (DSP-only fallback active); applying studio DSP mastering")
            onAiProgress(1f)
            samples16k.copyOf()
        }

        val rmsAfterAi = DSPMath.calculateRms(afterAiSamples)
        Log.d(TAG, String.format(Locale.US, "RMS AFTER AI step: %.6f (usedTflite=%s)", rmsAfterAi, usedTflite))
        PipelineLogger.d(TAG, String.format(Locale.US, "RMS AFTER AI step: %.6f (usedTflite=%s)", rmsAfterAi, usedTflite))

        // Step 3: DSP Mastering
        onDspStarting()
        val mastered = applyDspMastering(afterAiSamples, MODEL_SAMPLE_RATE)
        val rmsAfterDsp = DSPMath.calculateRms(mastered)

        Log.d(TAG, String.format(Locale.US, "RMS AFTER DSP step: %.6f (peakTarget=%.3f)", rmsAfterDsp, TARGET_PEAK_MINUS_1DB))
        PipelineLogger.d(TAG, String.format(Locale.US, "RMS AFTER DSP step: %.6f", rmsAfterDsp))

        HybridEnhancementResult(
            samples = mastered,
            rmsBeforeAi = rmsBeforeAi,
            rmsAfterAi = rmsAfterAi,
            rmsAfterDsp = rmsAfterDsp,
            usedTfliteModel = usedTflite,
            fallbackWarningMessage = if (usedTflite) null else fallbackWarning
        )
    }

    /**
     * Exact two-stage DTLN frame-by-frame processing matching `breizhn/DTLN`:
     * block_len = 512, block_shift = 128, fs = 16 kHz, with 384-sample algorithmic delay compensation
     * so output[0..input.size-1] stays phase-aligned with input for A/B dual comparison.
     */
    private fun runDtlnTwoStageInference(
        m1: CompiledModel,
        i1: List<TensorBuffer>,
        o1: List<TensorBuffer>,
        m2: CompiledModel,
        i2: List<TensorBuffer>,
        o2: List<TensorBuffer>,
        input: FloatArray,
        onProgress: (Float) -> Unit
    ): FloatArray {
        if (input.isEmpty()) return FloatArray(0)

        val delaySamples = BLOCK_LEN - BLOCK_SHIFT // 384 samples
        // Pad input to multiple of BLOCK_SHIFT plus delay tail so the final samples drain completely
        val numInputShifts = (input.size + BLOCK_SHIFT - 1) / BLOCK_SHIFT
        val delayShifts = delaySamples / BLOCK_SHIFT // 3 shifts
        val totalShifts = numInputShifts + delayShifts
        val paddedInput = FloatArray(totalShifts * BLOCK_SHIFT)
        input.copyInto(paddedInput, destinationOffset = 0)

        val inBuffer = FloatArray(BLOCK_LEN)
        val outBuffer = FloatArray(BLOCK_LEN)
        val outputAligned = FloatArray(input.size)

        var states1 = FloatArray(stage1StateLen)
        var states2 = FloatArray(stage2StateLen)

        val fftReal = FloatArray(BLOCK_LEN)
        val fftImag = FloatArray(BLOCK_LEN)
        val mag = FloatArray(stage1FeatureLen)
        val estBlock = FloatArray(stage2BlockLen)

        val progressStep = (totalShifts / 24).coerceAtLeast(1)

        for (idx in 0 until totalShifts) {
            // Shift input sliding window left by BLOCK_SHIFT (128) and insert next 128 samples
            System.arraycopy(inBuffer, BLOCK_SHIFT, inBuffer, 0, BLOCK_LEN - BLOCK_SHIFT)
            val srcOffset = idx * BLOCK_SHIFT
            System.arraycopy(paddedInput, srcOffset, inBuffer, BLOCK_LEN - BLOCK_SHIFT, BLOCK_SHIFT)

            // Forward real FFT (unnormalized, matches np.fft.rfft)
            for (k in 0 until BLOCK_LEN) {
                fftReal[k] = inBuffer[k]
                fftImag[k] = 0f
            }
            fft(fftReal, fftImag, inverse = false)

            for (b in 0 until stage1FeatureLen) {
                mag[b] = sqrt(fftReal[b] * fftReal[b] + fftImag[b] * fftImag[b])
            }

            // Stage 1 DTLN: [in_mag, states_1] -> [out_mask, next_states_1]
            i1[0].writeFloat(mag)
            i1[1].writeFloat(states1)
            m1.run(i1, o1)
            val mask = o1[0].readFloat()
            states1 = o1[1].readFloat()

            // Apply predicted spectral magnitude mask while preserving noisy phase
            for (b in 0 until min(stage1FeatureLen, mask.size)) {
                val g = if (mask[b].isFinite()) mask[b].coerceIn(0f, 2.0f) else 1f
                fftReal[b] *= g
                fftImag[b] *= g
                if (b in 1 until BLOCK_LEN / 2) {
                    val mirror = BLOCK_LEN - b
                    fftReal[mirror] *= g
                    fftImag[mirror] *= g
                }
            }
            fft(fftReal, fftImag, inverse = true)

            val copyLen = min(stage2BlockLen, BLOCK_LEN)
            for (k in 0 until copyLen) {
                estBlock[k] = if (fftReal[k].isFinite()) fftReal[k] else 0f
            }

            // Stage 2 DTLN: [estimated_block, states_2] -> [out_block, next_states_2]
            i2[0].writeFloat(estBlock)
            i2[1].writeFloat(states2)
            m2.run(i2, o2)
            val outBlock = o2[0].readFloat()
            states2 = o2[1].readFloat()

            // Overlap-add output synthesis buffer
            System.arraycopy(outBuffer, BLOCK_SHIFT, outBuffer, 0, BLOCK_LEN - BLOCK_SHIFT)
            outBuffer.fill(0f, BLOCK_LEN - BLOCK_SHIFT, BLOCK_LEN)
            val addLen = min(outBlock.size, BLOCK_LEN)
            for (k in 0 until addLen) {
                val v = outBlock[k]
                if (v.isFinite()) outBuffer[k] += v
            }

            // Compensate 384-sample (3-shift) DTLN delay when writing aligned output
            val writeStart = idx * BLOCK_SHIFT - delaySamples
            if (writeStart >= 0 && writeStart < input.size) {
                val writeCount = min(BLOCK_SHIFT, input.size - writeStart)
                for (k in 0 until writeCount) {
                    outputAligned[writeStart + k] = outBuffer[k].coerceIn(-1.0f, 1.0f)
                }
            }

            if (idx % progressStep == 0) {
                onProgress((idx.toFloat() / totalShifts).coerceIn(0f, 1f))
            }
        }

        onProgress(1f)
        return outputAligned
    }

    fun applyDspMastering(samples: FloatArray, sampleRate: Int): FloatArray {
        Log.d(TAG, "DSP Mastering 1/4: Applying 80 Hz High-Pass IIR filter")
        val highPassed = DSPMath.applyHighPass(samples, sampleRate, cutoff = 80f)

        Log.d(TAG, "DSP Mastering 2/4: Applying Soft-Knee Compressor (Threshold=-18dB, Ratio=3:1)")
        val compressed = DSPMath.applyCompressor(highPassed, thresholdDb = -18f, ratio = 3.0f)

        Log.d(TAG, "DSP Mastering 3/4: Applying Presence Boost EQ (3000 Hz, +3 dB, Q=1.0)")
        val eqed = DSPMath.applyPeakingEQ(compressed, sampleRate, freq = 3000f, gainDb = 3.0f, q = 1.0f)

        Log.d(TAG, "DSP Mastering 4/4: Normalizing Peak to -1.0 dB (0.891f)")
        val normalized = DSPMath.normalizeAudio(eqed, targetPeak = TARGET_PEAK_MINUS_1DB)

        PipelineLogger.d(
            TAG,
            String.format(
                Locale.US,
                "DSP Mastering complete: HP(80Hz) -> Comp(-18dB, 3:1) -> EQ(3kHz +3dB Q=1.0) -> Norm(0.891f) | peakRMS=%.5f",
                DSPMath.calculateRms(normalized)
            )
        )
        return normalized
    }

    private fun fft(real: FloatArray, imag: FloatArray, inverse: Boolean) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        var len = 2
        val sign = if (inverse) 1.0 else -1.0
        while (len <= n) {
            val ang = sign * 2.0 * PI / len
            val wlenR = cos(ang).toFloat()
            val wlenI = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var wR = 1f
                var wI = 0f
                for (k in 0 until len / 2) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val idx2 = i + k + len / 2
                    val vR = real[idx2] * wR - imag[idx2] * wI
                    val vI = real[idx2] * wI + imag[idx2] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[idx2] = uR - vR
                    imag[idx2] = uI - vI
                    val nextWR = wR * wlenR - wI * wlenI
                    wI = wR * wlenI + wI * wlenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }

        if (inverse) {
            val invN = 1f / n
            for (i in 0 until n) {
                real[i] *= invN
                imag[i] *= invN
            }
        }
    }
}
