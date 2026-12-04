package com.example.audio

import android.content.Context
import com.example.data.preferences.OutputQuality

data class ModelStatusInfo(
    val modelPath: String,
    val modelFileSizeBytes: Long,
    val isTfliteBundled: Boolean,
    val isLoaded: Boolean,
    val backendLabel: String,
    val usingGpuDelegate: Boolean,
    val inputTensorShape: String,
    val outputTensorShape: String,
    val lastError: String? = null
)

/**
 * Facade bridging [ModelValidator], [DebugScreen], and [HybridAudioEnhancer]
 * so status inspection, model cache reloads, and calibration checks stay unified.
 */
class AudioEnhancer private constructor(context: Context) {

    private val hybridEnhancer = HybridAudioEnhancer.getInstance(context)

    companion object {
        @Volatile
        private var INSTANCE: AudioEnhancer? = null

        fun getInstance(context: Context): AudioEnhancer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AudioEnhancer(context).also { INSTANCE = it }
            }
        }
    }

    suspend fun ensureLoaded(): ModelStatusInfo = hybridEnhancer.ensureInitialized()

    suspend fun reloadModel(): ModelStatusInfo = hybridEnhancer.reloadModel()

    suspend fun resetModelCache(): ModelStatusInfo = reloadModel()

    fun getStatusInfo(): ModelStatusInfo = hybridEnhancer.getStatusInfo()

    fun getFallbackWarningMessage(): String? = hybridEnhancer.getFallbackWarningMessage()

    suspend fun enhance(
        samples: FloatArray,
        sampleRate: Int = HybridAudioEnhancer.MODEL_SAMPLE_RATE,
        quality: OutputQuality = OutputQuality.HIGH,
        onProgress: (Float, Float) -> Unit = { _, _ -> }
    ): FloatArray {
        val result = hybridEnhancer.enhance16kMono(
            samples16k = samples,
            onAiProgress = { p -> onProgress(p, 0.4f) },
            onDspStarting = {}
        )
        return result.samples
    }
}
