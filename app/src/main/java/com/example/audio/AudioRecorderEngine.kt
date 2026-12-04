package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

data class RecordingUiState(
    val isRecording: Boolean = false,
    val elapsedMs: Long = 0L,
    val currentAmplitude: Float = 0f,
    val waveformSamples: List<Float> = List(WAVEFORM_BAR_COUNT) { 0.08f },
    val errorMessage: String? = null
) {
    companion object {
        const val WAVEFORM_BAR_COUNT = 44
    }
}

class AudioRecorderEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(RecordingUiState())
    val state: StateFlow<RecordingUiState> = _state.asStateFlow()

    private var recordJob: Job? = null
    private var activeRecorder: AudioRecord? = null
    private val pcmBufferStream = ByteArrayOutputStream(128 * 1024)
    private var recordedSampleRate = 44100

    @Volatile
    private var stopRequested = false

    @SuppressLint("MissingPermission")
    fun startRecording(): Boolean {
        if (_state.value.isRecording) return true

        val candidateRates = intArrayOf(44100, 16000)
        var recorder: AudioRecord? = null
        var chosenRate = 44100
        var chosenBufSize = 4096

        for (rate in candidateRates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) continue
            val bufSize = (minBuf * 2).coerceAtLeast(4096)
            val sources = intArrayOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
            )
            for (src in sources) {
                val candidate = runCatching {
                    AudioRecord(
                        src,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    )
                }.getOrNull()
                if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                    recorder = candidate
                    chosenRate = rate
                    chosenBufSize = bufSize
                    break
                } else {
                    runCatching { candidate?.release() }
                }
            }
            if (recorder != null) break
        }

        if (recorder == null) {
            _state.update {
                it.copy(
                    isRecording = false,
                    errorMessage = "Unable to access device microphone."
                )
            }
            return false
        }

        synchronized(pcmBufferStream) {
            pcmBufferStream.reset()
        }
        recordedSampleRate = chosenRate
        activeRecorder = recorder
        stopRequested = false

        val barCount = RecordingUiState.WAVEFORM_BAR_COUNT
        val rollingBars = FloatArray(barCount) { 0.08f }
        _state.value = RecordingUiState(
            isRecording = true,
            elapsedMs = 0L,
            currentAmplitude = 0.08f,
            waveformSamples = rollingBars.toList(),
            errorMessage = null
        )

        recordJob = scope.launch(Dispatchers.IO) {
            val readShorts = ShortArray((chosenBufSize / 2).coerceIn(512, 2048))
            val readBytes = ByteArray(readShorts.size * 2)
            val startTime = System.currentTimeMillis()
            var lastUiPush = 0L
            var peakSinceUi = 0f

            try {
                recorder.startRecording()
                while (isActive && !stopRequested) {
                    val readCount = recorder.read(readShorts, 0, readShorts.size)
                    if (readCount > 0) {
                        var sumSq = 0.0
                        var byteIdx = 0
                        for (i in 0 until readCount) {
                            val s = readShorts[i].toInt()
                            readBytes[byteIdx++] = (s and 0xFF).toByte()
                            readBytes[byteIdx++] = ((s ushr 8) and 0xFF).toByte()
                            val norm = s / 32768.0
                            sumSq += norm * norm
                        }
                        synchronized(pcmBufferStream) {
                            pcmBufferStream.write(readBytes, 0, readCount * 2)
                        }

                        val rms = sqrt(sumSq / readCount).toFloat()
                        val level = (rms * 3.8f).coerceIn(0.08f, 1.0f)
                        if (level > peakSinceUi) peakSinceUi = level

                        val now = System.currentTimeMillis()
                        if (now - lastUiPush >= 40L) {
                            System.arraycopy(rollingBars, 1, rollingBars, 0, barCount - 1)
                            rollingBars[barCount - 1] = peakSinceUi
                            _state.update {
                                it.copy(
                                    isRecording = true,
                                    elapsedMs = now - startTime,
                                    currentAmplitude = peakSinceUi,
                                    waveformSamples = rollingBars.toList()
                                )
                            }
                            peakSinceUi = 0.08f
                            lastUiPush = now
                        }
                    } else if (readCount < 0) {
                        break
                    }
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isRecording = false,
                        errorMessage = t.message ?: "Microphone recording failed."
                    )
                }
            } finally {
                runCatching {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                }
                runCatching { recorder.release() }
                if (activeRecorder === recorder) {
                    activeRecorder = null
                }
            }
        }
        return true
    }

    suspend fun stopRecordingAndSave(): Uri? {
        if (!_state.value.isRecording && recordJob == null) return null
        stopRequested = true
        runCatching {
            activeRecorder?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
        }
        recordJob?.join()
        recordJob = null

        val rawBytes = synchronized(pcmBufferStream) {
            val bytes = pcmBufferStream.toByteArray()
            pcmBufferStream.reset()
            bytes
        }

        _state.value = RecordingUiState(isRecording = false)

        if (rawBytes.size < 1600) {
            return null
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                val shorts = ShortArray(rawBytes.size / 2)
                ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
                val dir = File(context.filesDir, "recordings").apply { mkdirs() }
                val outFile = File(dir, "mic_recording_${System.currentTimeMillis()}.wav")
                WavWriter.writePcm16(outFile, shorts, recordedSampleRate, channels = 1)
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )
            }.getOrNull()
        }
    }

    fun cancelRecording() {
        stopRequested = true
        runCatching {
            activeRecorder?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
        }
        recordJob?.cancel()
        recordJob = null
        synchronized(pcmBufferStream) {
            pcmBufferStream.reset()
        }
        _state.value = RecordingUiState(isRecording = false)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }
}
