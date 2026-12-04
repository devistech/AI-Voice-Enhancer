package com.example.audio

import com.example.data.preferences.OutputFormat
import com.example.data.preferences.OutputQuality

data class SelectedAudioInfo(
    val uriString: String,
    val fileName: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val formatBadge: String,
    val sampleRate: Int = 44100,
    val channelCount: Int = 1
)

enum class ProcessingStage(val label: String, val progressMark: Float) {
    DECODING("Decoding audio...", 0.10f),
    AI_NOISE_SUPPRESSION("Removing background noise with AI...", 0.40f),
    DSP_MASTERING("Applying studio mastering...", 0.70f),
    FINALIZING("Finalizing...", 0.90f)
}

sealed interface ProcessingState {
    data object Idle : ProcessingState
    data class Running(
        val fileInfo: SelectedAudioInfo,
        val quality: OutputQuality,
        val format: OutputFormat,
        val progress: Float,
        val stage: ProcessingStage,
        val estimatedSecondsRemaining: Int,
        val liveAmplitude: Float,
        val dspFallbackNotice: String? = null
    ) : ProcessingState
    data class Completed(val enhancementId: Long) : ProcessingState
    data class Error(val message: String) : ProcessingState
}

data class PlaybackUiState(
    val isPlaying: Boolean = false,
    val isEnhancedMode: Boolean = true,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isReady: Boolean = false
)
