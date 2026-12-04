package com.example.audio

import android.content.Context
import com.example.data.preferences.OutputQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

sealed interface ModelValidationState {
    data object Idle : ModelValidationState
    data object Validating : ModelValidationState
    data class Valid(
        val status: ModelStatusInfo,
        val inputRms: Float,
        val outputRms: Float,
        val validationTimeMs: Long,
        val isDspFallback: Boolean = false,
        val fallbackNotice: String? = null
    ) : ModelValidationState

    data class Failed(
        val userMessage: String,
        val technicalReason: String
    ) : ModelValidationState
}

/**
 * Loads the hybrid enhancement engine on startup (attempting `dtln_model.tflite` with graceful DSP-only fallback)
 * and runs a synthetic 1 kHz 1-second sine-wave test to verify non-silent, non-corrupted output.
 */
class ModelValidator(private val context: Context) {

    private val enhancer = AudioEnhancer.getInstance(context)
    private val _state = MutableStateFlow<ModelValidationState>(ModelValidationState.Idle)
    val state: StateFlow<ModelValidationState> = _state.asStateFlow()

    companion object {
        private const val TAG = "AudioPipeline"
        private const val TEST_SAMPLE_RATE = HybridAudioEnhancer.MODEL_SAMPLE_RATE
        private const val TEST_FREQ_HZ = 1000.0
    }

    suspend fun validateOnStartup(): ModelValidationState = withContext(Dispatchers.Default) {
        _state.value = ModelValidationState.Validating
        PipelineLogger.d(TAG, "Starting model validation with 1kHz 1-second synthetic sine wave at ${TEST_SAMPLE_RATE}Hz")
        val startMs = System.currentTimeMillis()

        try {
            val status = enhancer.ensureLoaded()
            if (!status.isLoaded) {
                val reason = status.lastError ?: "Enhancement engine did not initialize."
                val failed = ModelValidationState.Failed(
                    userMessage = "Audio enhancement engine failed to initialize.",
                    technicalReason = reason
                )
                _state.value = failed
                return@withContext failed
            }

            // Generate 1 second of 1 kHz synthetic sine wave @ 16 kHz (16,000 samples)
            val testSignal = FloatArray(TEST_SAMPLE_RATE) { i ->
                (0.45 * sin(2.0 * PI * TEST_FREQ_HZ * i / TEST_SAMPLE_RATE)).toFloat()
            }
            val inputRms = calculateRms(testSignal)
            val output = enhancer.enhance(
                samples = testSignal,
                sampleRate = TEST_SAMPLE_RATE,
                quality = OutputQuality.HIGH
            )

            if (output.size != testSignal.size) {
                throw IllegalStateException("Output length mismatch: expected ${testSignal.size}, got ${output.size}")
            }

            var maxAbs = 0f
            for (v in output) {
                if (!v.isFinite()) {
                    throw IllegalStateException("Inference output contains NaN or Infinite values")
                }
                val a = abs(v)
                if (a > maxAbs) maxAbs = a
            }

            val outputRms = calculateRms(output)
            val elapsedMs = System.currentTimeMillis() - startMs

            if (outputRms < 0.005f) {
                val msg = String.format(
                    Locale.US,
                    "Validation output appears to be digital silence (inputRMS=%.4f, outputRMS=%.4f)",
                    inputRms,
                    outputRms
                )
                PipelineLogger.e(TAG, msg)
                val failed = ModelValidationState.Failed(
                    userMessage = "Audio enhancement failed validation. Please restart the app.",
                    technicalReason = msg
                )
                _state.value = failed
                return@withContext failed
            }

            val isDspFallback = !status.isTfliteBundled
            val fallbackNotice = if (isDspFallback) enhancer.getFallbackWarningMessage() else null

            PipelineLogger.d(
                TAG,
                String.format(
                    Locale.US,
                    "Validation PASSED in %dms | backend=%s | dspFallback=%s | inRMS=%.4f -> outRMS=%.4f",
                    elapsedMs,
                    status.backendLabel,
                    isDspFallback,
                    inputRms,
                    outputRms
                )
            )
            val valid = ModelValidationState.Valid(
                status = status,
                inputRms = inputRms,
                outputRms = outputRms,
                validationTimeMs = elapsedMs,
                isDspFallback = isDspFallback,
                fallbackNotice = fallbackNotice
            )
            _state.value = valid
            valid
        } catch (t: Throwable) {
            PipelineLogger.e(TAG, "Model validation crashed", t)
            val failed = ModelValidationState.Failed(
                userMessage = "Audio enhancement engine failed to initialize.",
                technicalReason = t.message ?: "Unknown validation failure"
            )
            _state.value = failed
            failed
        }
    }

    private fun calculateRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) sum += (s * s).toDouble()
        return sqrt(sum / samples.size).toFloat()
    }
}
