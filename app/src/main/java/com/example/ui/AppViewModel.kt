package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AudioEnhancerApplication
import com.example.audio.AudioCodecHelper
import com.example.audio.AudioEnhancer
import com.example.audio.AudioProcessor
import com.example.audio.AudioRecorderEngine
import com.example.audio.DeepFilterAudioProcessor
import com.example.audio.DualAudioPlayer
import com.example.audio.ModelStatusInfo
import com.example.audio.ModelValidationState
import com.example.audio.ModelValidator
import com.example.audio.PipelineLogEntry
import com.example.audio.PipelineLogger
import com.example.audio.PlaybackUiState
import com.example.audio.ProcessingState
import com.example.audio.RecordingUiState
import com.example.audio.SampleTestResult
import com.example.audio.SelectedAudioInfo
import com.example.audio.TooQuietEnhancementException
import com.example.data.local.EnhancementEntity
import com.example.data.local.EnhancementStats
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.OutputFormat
import com.example.data.preferences.OutputQuality
import com.example.data.preferences.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

sealed interface EnhancementAlertDialog {
    data class ModelLoadError(val message: String, val details: String?) : EnhancementAlertDialog
    data class QuietOutputError(val message: String) : EnhancementAlertDialog
    data class SlowProcessingWarning(val message: String) : EnhancementAlertDialog
    data class OriginalFallbackWarning(val message: String) : EnhancementAlertDialog
}

sealed interface SampleTestUiState {
    data object Idle : SampleTestUiState
    data object Running : SampleTestUiState
    data class Completed(val result: SampleTestResult) : SampleTestUiState
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AudioEnhancerApplication
    private val repository = app.enhancementRepository
    private val prefsRepository = app.preferencesRepository
    private val processor = DeepFilterAudioProcessor(application)
    private val diagnosticProcessor = AudioProcessor(application)
    private val audioEnhancer = AudioEnhancer.getInstance(application)
    private val modelValidator = ModelValidator(application)
    private val audioPlayer = DualAudioPlayer(viewModelScope)
    private val recorderEngine = AudioRecorderEngine(application, viewModelScope)

    val preferences: StateFlow<UserPreferences> = prefsRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val stats: StateFlow<EnhancementStats?> = repository.stats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val recentEnhancements: StateFlow<List<EnhancementEntity>?> = repository.recentEnhancements
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allEnhancements: StateFlow<List<EnhancementEntity>?> = repository.allEnhancements
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedAudio = MutableStateFlow<SelectedAudioInfo?>(null)
    val selectedAudio: StateFlow<SelectedAudioInfo?> = _selectedAudio.asStateFlow()

    private val _selectedQualityOverride = MutableStateFlow<OutputQuality?>(null)
    val selectedQualityOverride: StateFlow<OutputQuality?> = _selectedQualityOverride.asStateFlow()

    private val _processingState = MutableStateFlow<ProcessingState>(ProcessingState.Idle)
    val processingState: StateFlow<ProcessingState> = _processingState.asStateFlow()

    val playbackState: StateFlow<PlaybackUiState> = audioPlayer.state
    val recordingState: StateFlow<RecordingUiState> = recorderEngine.state
    val modelValidationState: StateFlow<ModelValidationState> = modelValidator.state
    val pipelineLogs: StateFlow<List<PipelineLogEntry>> = PipelineLogger.logs

    private val _modelStatusInfo = MutableStateFlow(audioEnhancer.getStatusInfo())
    val modelStatusInfo: StateFlow<ModelStatusInfo> = _modelStatusInfo.asStateFlow()

    private val _alertDialog = MutableStateFlow<EnhancementAlertDialog?>(null)
    val alertDialog: StateFlow<EnhancementAlertDialog?> = _alertDialog.asStateFlow()

    private val _dspFallbackNotice = MutableStateFlow<String?>(null)
    val dspFallbackNotice: StateFlow<String?> = _dspFallbackNotice.asStateFlow()

    private val _sampleTestState = MutableStateFlow<SampleTestUiState>(SampleTestUiState.Idle)
    val sampleTestState: StateFlow<SampleTestUiState> = _sampleTestState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var activeProcessingJob: Job? = null

    init {
        viewModelScope.launch {
            prefsRepository.recordAppLaunch()
        }
        viewModelScope.launch {
            val validation = modelValidator.validateOnStartup()
            _modelStatusInfo.value = audioEnhancer.getStatusInfo()
            when (validation) {
                is ModelValidationState.Failed -> {
                    _alertDialog.value = EnhancementAlertDialog.ModelLoadError(
                        message = validation.userMessage,
                        details = validation.technicalReason
                    )
                }
                is ModelValidationState.Valid -> {
                    if (validation.isDspFallback) {
                        _dspFallbackNotice.value = validation.fallbackNotice
                            ?: "AI model (dtln_model.tflite) could not be loaded. Running in DSP Studio Mastering mode."
                    }
                }
                else -> Unit
            }
        }
        viewModelScope.launch {
            recorderEngine.state.collect { rec ->
                val err = rec.errorMessage
                if (err != null) {
                    _snackbarMessage.value = err
                    recorderEngine.clearError()
                }
            }
        }
    }

    fun getEnhancementFlow(id: Long): Flow<EnhancementEntity?> = repository.getEnhancementById(id)

    fun startMicRecording() {
        audioPlayer.pause()
        val started = recorderEngine.startRecording()
        if (!started) {
            _snackbarMessage.value = "Unable to start microphone recording."
        }
    }

    fun stopMicRecording() {
        viewModelScope.launch {
            val recordedUri = recorderEngine.stopRecordingAndSave()
            if (recordedUri != null) {
                onAudioUriPicked(recordedUri)
                _snackbarMessage.value = "Recording captured and ready for enhancement"
            } else {
                _snackbarMessage.value = "Recording too short. Hold and speak briefly before stopping."
            }
        }
    }

    fun cancelMicRecording() {
        recorderEngine.cancelRecording()
    }

    fun onMicPermissionDenied() {
        _snackbarMessage.value = "Microphone permission is required to record live audio."
    }

    fun onAudioUriPicked(uri: Uri) {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                AudioCodecHelper.inspectUri(getApplication(), uri)
            }
            if (info == null) {
                _snackbarMessage.value = "Could not read selected audio file."
            } else {
                _selectedAudio.value = info
                _selectedQualityOverride.value = preferences.value.outputQuality
            }
        }
    }

    fun clearSelectedAudio() {
        _selectedAudio.value = null
    }

    fun setQualityOverride(quality: OutputQuality) {
        _selectedQualityOverride.value = quality
    }

    fun startEnhancement(onNavigateToProcessing: () -> Unit, onCompleted: (Long) -> Unit) {
        val audio = _selectedAudio.value ?: return
        val prefs = preferences.value
        val quality = _selectedQualityOverride.value ?: prefs.outputQuality
        val format = prefs.outputFormat

        activeProcessingJob?.cancel()
        recorderEngine.cancelRecording()
        audioPlayer.releasePlayer()
        onNavigateToProcessing()

        activeProcessingJob = viewModelScope.launch {
            try {
                val activeFallback = audioEnhancer.getFallbackWarningMessage()
                if (activeFallback != null) {
                    _dspFallbackNotice.value = activeFallback
                }

                val outcome = processor.processAudio(
                    selectedAudio = audio,
                    outputFormat = format,
                    outputQuality = quality,
                    autoSaveTreeUri = prefs.autoSaveTreeUri,
                    onProgress = { progress, stage, etaSec, amp ->
                        _processingState.value = ProcessingState.Running(
                            fileInfo = audio,
                            quality = quality,
                            format = format,
                            progress = progress,
                            stage = stage,
                            estimatedSecondsRemaining = etaSec,
                            liveAmplitude = amp,
                            dspFallbackNotice = outcomeFallbackOrCached(activeFallback)
                        )
                    }
                )
                _modelStatusInfo.value = audioEnhancer.getStatusInfo()
                _dspFallbackNotice.value = outcome.dspFallbackWarning
                val insertedId = repository.saveEnhancement(outcome.entity)
                prefsRepository.markFirstEnhancementCompleted()
                _selectedAudio.value = null
                _processingState.value = ProcessingState.Completed(insertedId)

                if (outcome.slowProcessingWarning) {
                    _alertDialog.value = EnhancementAlertDialog.SlowProcessingWarning(
                        "Processing is slower than expected. Consider using a shorter audio file."
                    )
                } else if (!outcome.usedTfliteModel && outcome.dspFallbackWarning != null) {
                    _snackbarMessage.value = "Enhanced with DSP Studio Mastering (AI model unavailable)"
                }
                onCompleted(insertedId)
            } catch (_: CancellationException) {
                _processingState.value = ProcessingState.Idle
            } catch (quietEx: TooQuietEnhancementException) {
                val msg = quietEx.message
                    ?: "Audio enhancement failed. The enhanced audio is too quiet. Please try a different audio file."
                _processingState.value = ProcessingState.Error(msg)
                _alertDialog.value = EnhancementAlertDialog.QuietOutputError(msg)
            } catch (e: Exception) {
                _processingState.value = ProcessingState.Error(
                    e.message ?: "Audio processing failed. Please try another file."
                )
            }
        }
    }

    fun cancelEnhancement() {
        activeProcessingJob?.cancel()
        activeProcessingJob = null
        _processingState.value = ProcessingState.Idle
    }

    fun resetProcessingState() {
        _processingState.value = ProcessingState.Idle
    }

    fun loadForPlayback(entity: EnhancementEntity) {
        audioPlayer.load(entity.originalFilePath, entity.outputFilePath, startEnhanced = true)
    }

    fun togglePlayPause() = audioPlayer.togglePlayPause()

    fun setEnhancedMode(enhanced: Boolean) = audioPlayer.setEnhancedMode(enhanced)

    fun seekToFraction(fraction: Float) {
        val dur = playbackState.value.durationMs
        if (dur > 0) {
            audioPlayer.seekTo((fraction.coerceIn(0f, 1f) * dur).toLong())
        }
    }

    fun seekToMs(ms: Long) = audioPlayer.seekTo(ms)

    fun pausePlayback() = audioPlayer.pause()

    fun releasePlayback() = audioPlayer.releasePlayer()

    fun shareEnhancement(context: Context, entity: EnhancementEntity) {
        val file = File(entity.outputFilePath)
        if (!file.exists()) {
            _snackbarMessage.value = "Enhanced file is no longer available."
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val mime = when (entity.outputFormat.uppercase()) {
                "WAV" -> "audio/wav"
                "FLAC" -> "audio/flac"
                else -> "audio/mp4"
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, entity.outputFileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share enhanced audio"))
        }.onFailure {
            _snackbarMessage.value = "Unable to open share sheet."
        }
    }

    fun saveEnhancementToDocument(entity: EnhancementEntity, destUri: Uri) {
        viewModelScope.launch {
            val source = File(entity.outputFilePath)
            if (!source.exists()) {
                _snackbarMessage.value = "Enhanced file not found."
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(destUri)?.use { out ->
                        FileInputStream(source).use { input ->
                            input.copyTo(out)
                        }
                    } ?: error("Failed to open destination stream")
                }
            }
            _snackbarMessage.value = if (result.isSuccess) {
                "Saved ${entity.outputFileName}"
            } else {
                "Could not save file."
            }
        }
    }

    fun deleteEnhancement(entity: EnhancementEntity) {
        viewModelScope.launch {
            audioPlayer.releasePlayer()
            repository.deleteEnhancement(entity)
            _snackbarMessage.value = "Deleted ${entity.originalFileName}"
        }
    }

    fun setOutputFormat(format: OutputFormat) {
        viewModelScope.launch { prefsRepository.setOutputFormat(format) }
    }

    fun setOutputQuality(quality: OutputQuality) {
        viewModelScope.launch { prefsRepository.setOutputQuality(quality) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setDynamicColorEnabled(enabled) }
    }

    fun setAutoSaveTreeUri(context: Context, treeUri: Uri?) {
        viewModelScope.launch {
            if (treeUri == null) {
                prefsRepository.setAutoSaveLocation(null, null)
                return@launch
            }
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val label = docId?.substringAfterLast(':')?.ifBlank { "Selected Folder" } ?: "Selected Folder"
            prefsRepository.setAutoSaveLocation(treeUri.toString(), label)
            _snackbarMessage.value = "Auto-save folder set to $label"
        }
    }

    fun resetAllStats() {
        viewModelScope.launch {
            audioPlayer.releasePlayer()
            repository.resetAll(getApplication<Application>().filesDir)
            _snackbarMessage.value = "All enhancement history cleared"
        }
    }

    fun runDiagnosticSampleTest() {
        viewModelScope.launch {
            _sampleTestState.value = SampleTestUiState.Running
            val prefs = preferences.value
            val result = diagnosticProcessor.runSampleTestAudio(
                outputFormat = prefs.outputFormat,
                quality = prefs.outputQuality
            )
            _modelStatusInfo.value = audioEnhancer.getStatusInfo()
            _sampleTestState.value = SampleTestUiState.Completed(result)
        }
    }

    fun runDiagnosticTestSuite() {
        viewModelScope.launch {
            _sampleTestState.value = SampleTestUiState.Running
            val validation = modelValidator.validateOnStartup()
            _modelStatusInfo.value = audioEnhancer.getStatusInfo()
            val prefs = preferences.value
            val result = diagnosticProcessor.runSampleTestAudio(
                outputFormat = prefs.outputFormat,
                quality = prefs.outputQuality
            )
            _sampleTestState.value = SampleTestUiState.Completed(result)
            if (validation is ModelValidationState.Failed) {
                _snackbarMessage.value = "Model validation failed: ${validation.technicalReason}"
            } else if (result.success) {
                _snackbarMessage.value = "Diagnostic test passed in ${result.processingTimeMs}ms"
            }
        }
    }

    fun resetModelCache() {
        viewModelScope.launch {
            runCatching {
                audioEnhancer.resetModelCache()
                modelValidator.validateOnStartup()
            }.onSuccess {
                _modelStatusInfo.value = audioEnhancer.getStatusInfo()
                _snackbarMessage.value = "Model cache reloaded and validated"
            }.onFailure { err ->
                _modelStatusInfo.value = audioEnhancer.getStatusInfo()
                _snackbarMessage.value = "Model reload failed: ${err.message}"
            }
        }
    }

    fun exportLogsToUri(destUri: Uri) {
        viewModelScope.launch {
            val content = PipelineLogger.exportAllText().ifBlank { "No audio pipeline logs recorded yet." }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(destUri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output stream")
                }
            }
            _snackbarMessage.value = if (result.isSuccess) {
                "Pipeline logs exported"
            } else {
                "Failed to export logs"
            }
        }
    }

    fun clearPipelineLogs() {
        PipelineLogger.clearLogs()
        _snackbarMessage.value = "Pipeline logs cleared"
    }

    private fun outcomeFallbackOrCached(cached: String?): String? =
        audioEnhancer.getFallbackWarningMessage() ?: cached

    fun dismissDspFallbackNotice() {
        _dspFallbackNotice.value = null
    }

    fun dismissAlertDialog() {
        _alertDialog.value = null
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        recorderEngine.cancelRecording()
        audioPlayer.releasePlayer()
    }
}
