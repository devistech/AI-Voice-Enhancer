package com.example.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class DualAudioPlayer(private val scope: CoroutineScope) {

    private var originalPath: String? = null
    private var enhancedPath: String? = null
    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun load(originalFilePath: String, enhancedFilePath: String, startEnhanced: Boolean = true) {
        if (originalPath == originalFilePath && enhancedPath == enhancedFilePath && mediaPlayer != null) {
            return
        }
        releasePlayer()
        originalPath = originalFilePath
        enhancedPath = enhancedFilePath
        _state.value = PlaybackUiState(isEnhancedMode = startEnhanced)
        prepareActiveSource(seekToMs = 0L, autoPlay = false)
    }

    fun togglePlayPause() {
        val player = mediaPlayer ?: run {
            prepareActiveSource(seekToMs = _state.value.currentPositionMs, autoPlay = true)
            return
        }
        if (player.isPlaying) {
            player.pause()
            stopTicker()
            _state.update { it.copy(isPlaying = false, currentPositionMs = player.currentPosition.toLong()) }
        } else {
            player.start()
            _state.update { it.copy(isPlaying = true) }
            startTicker()
        }
    }

    fun setEnhancedMode(enhanced: Boolean) {
        if (_state.value.isEnhancedMode == enhanced) return
        val wasPlaying = mediaPlayer?.isPlaying == true
        val currentPos = mediaPlayer?.currentPosition?.toLong() ?: _state.value.currentPositionMs
        _state.update { it.copy(isEnhancedMode = enhanced) }
        prepareActiveSource(seekToMs = currentPos, autoPlay = wasPlaying)
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        mediaPlayer?.seekTo(clamped.toInt())
        _state.update { it.copy(currentPositionMs = clamped) }
    }

    private fun prepareActiveSource(seekToMs: Long, autoPlay: Boolean) {
        releasePlayer()
        val targetPath = if (_state.value.isEnhancedMode) enhancedPath else originalPath
        if (targetPath.isNullOrBlank() || !File(targetPath).exists()) return

        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(targetPath)
                setOnPreparedListener { prepared ->
                    val dur = prepared.duration.toLong().coerceAtLeast(1L)
                    val safeSeek = seekToMs.coerceIn(0L, dur)
                    if (safeSeek > 0L) prepared.seekTo(safeSeek.toInt())
                    _state.update {
                        it.copy(
                            durationMs = dur,
                            currentPositionMs = safeSeek,
                            isReady = true,
                            isPlaying = autoPlay
                        )
                    }
                    if (autoPlay) {
                        prepared.start()
                        startTicker()
                    }
                }
                setOnCompletionListener {
                    stopTicker()
                    _state.update { it.copy(isPlaying = false, currentPositionMs = 0L) }
                    runCatching { seekTo(0) }
                }
                prepareAsync()
            }
            mediaPlayer = mp
        }
    }

    private fun startTicker() {
        stopTicker()
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && mp.isPlaying) {
                    _state.update { it.copy(currentPositionMs = mp.currentPosition.toLong()) }
                }
                delay(33L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun pause() {
        mediaPlayer?.let {
            if (it.isPlaying) {
                it.pause()
                stopTicker()
                _state.update { s -> s.copy(isPlaying = false) }
            }
        }
    }

    fun releasePlayer() {
        stopTicker()
        if (_state.value.isReady) {
            runCatching { mediaPlayer?.stop() }
        }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        _state.update { it.copy(isPlaying = false, isReady = false) }
    }
}
