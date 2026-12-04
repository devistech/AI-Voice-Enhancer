package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AudioEnhancerApplication
import com.example.audio.AudioProcessor
import com.example.audio.DeepFilterAudioProcessor
import com.example.audio.HybridAudioEnhancer
import com.example.audio.ProcessingStage
import com.example.audio.ProcessingState
import com.example.audio.SelectedAudioInfo
import com.example.data.preferences.OutputFormat
import com.example.data.preferences.OutputQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Dedicated ViewModel exposing the 4-stage Hybrid Audio Pipeline progress states:
 * - "Decoding audio..." (10%)
 * - "Removing background noise with AI..." (40%)
 * - "Applying studio mastering..." (70%)
 * - "Finalizing..." (90%)
 */
class ProcessingViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AudioEnhancerApplication
    private val deepProcessor = DeepFilterAudioProcessor(application)
    private val hybridEnhancer = HybridAudioEnhancer.getInstance(application)

    private val _processingState = MutableStateFlow<ProcessingState>(ProcessingState.Idle)
    val processingState: StateFlow<ProcessingState> = _processingState.asStateFlow()

    private val _dspFallbackWarning = MutableStateFlow<String?>(null)
    val dspFallbackWarning: StateFlow<String?> = _dspFallbackWarning.asStateFlow()

    private var activeJob: Job? = null

    init {
        viewModelScope.launch {
            val status = hybridEnhancer.ensureInitialized()
            if (!status.isTfliteBundled) {
                _dspFallbackWarning.value = hybridEnhancer.getFallbackWarningMessage()
            }
        }
    }

    fun stageForProgress(progress: Float): ProcessingStage = when {
        progress < 0.35f -> ProcessingStage.DECODING
        progress < 0.68f -> ProcessingStage.AI_NOISE_SUPPRESSION
        progress < 0.88f -> ProcessingStage.DSP_MASTERING
        else -> ProcessingStage.FINALIZING
    }

    fun startProcessing(
        selectedAudio: SelectedAudioInfo,
        outputFormat: OutputFormat = OutputFormat.WAV,
        outputQuality: OutputQuality = OutputQuality.HIGH,
        autoSaveTreeUri: String? = null,
        onCompleted: (Long) -> Unit = {}
    ) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            try {
                val status = hybridEnhancer.ensureInitialized()
                val fallbackNotice = if (!status.isTfliteBundled) {
                    hybridEnhancer.getFallbackWarningMessage()
                } else null
                _dspFallbackWarning.value = fallbackNotice

                val outcome = deepProcessor.processAudio(
                    selectedAudio = selectedAudio,
                    outputFormat = outputFormat,
                    outputQuality = outputQuality,
                    autoSaveTreeUri = autoSaveTreeUri,
                    onProgress = { progress, stage, etaSec, amp ->
                        _processingState.value = ProcessingState.Running(
                            fileInfo = selectedAudio,
                            quality = outputQuality,
                            format = outputFormat,
                            progress = progress,
                            stage = stage,
                            estimatedSecondsRemaining = etaSec,
                            liveAmplitude = amp,
                            dspFallbackNotice = fallbackNotice
                        )
                    }
                )
                val insertedId = app.enhancementRepository.saveEnhancement(outcome.entity)
                app.preferencesRepository.markFirstEnhancementCompleted()
                _dspFallbackWarning.value = outcome.dspFallbackWarning
                _processingState.value = ProcessingState.Completed(insertedId)
                onCompleted(insertedId)
            } catch (_: CancellationException) {
                _processingState.value = ProcessingState.Idle
            } catch (t: Throwable) {
                _processingState.value = ProcessingState.Error(
                    t.message ?: "Audio processing failed."
                )
            }
        }
    }

    fun processUriDirect(
        inputUri: Uri,
        outputPath: String,
        onProgress: (Float, String) -> Unit,
        onFinished: (Result<String>) -> Unit
    ) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val result = AudioProcessor(getApplication()).processAudio(
                inputUri = inputUri,
                outputPath = outputPath,
                onProgress = onProgress
            )
            _dspFallbackWarning.value = hybridEnhancer.getFallbackWarningMessage()
            onFinished(result)
        }
    }

    fun cancelProcessing() {
        activeJob?.cancel()
        activeJob = null
        _processingState.value = ProcessingState.Idle
    }

    fun dismissFallbackWarning() {
        _dspFallbackWarning.value = null
    }
}
