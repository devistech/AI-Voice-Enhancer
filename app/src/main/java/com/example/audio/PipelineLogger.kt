package com.example.audio

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel {
    DEBUG, WARN, ERROR
}

data class PipelineLogEntry(
    val timestampMillis: Long,
    val formattedTime: String,
    val tag: String,
    val level: LogLevel,
    val message: String
)

object PipelineLogger {
    private const val MAX_IN_MEMORY = 150
    private const val MAX_FILE_BYTES = 512 * 1024L

    private val lock = Any()
    private var logFile: File? = null
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _logs = MutableStateFlow<List<PipelineLogEntry>>(emptyList())
    val logs: StateFlow<List<PipelineLogEntry>> = _logs.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (logFile == null) {
                val logDir = File(context.applicationContext.filesDir, "logs").apply { mkdirs() }
                logFile = File(logDir, "audio_pipeline.log")
            }
        }
    }

    fun d(tag: String, message: String) {
        Log.d(tag, message)
        record(tag, LogLevel.DEBUG, message, null)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
        record(tag, LogLevel.WARN, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
        record(tag, LogLevel.ERROR, message, throwable)
    }

    private fun record(tag: String, level: LogLevel, message: String, throwable: Throwable?) {
        val now = System.currentTimeMillis()
        val timeStr = synchronized(lock) { timeFormat.format(Date(now)) }
        val fullMsg = if (throwable != null) {
            "$message | ${throwable.javaClass.simpleName}: ${throwable.message}\n${Log.getStackTraceString(throwable)}"
        } else {
            message
        }
        val entry = PipelineLogEntry(
            timestampMillis = now,
            formattedTime = timeStr,
            tag = tag,
            level = level,
            message = fullMsg
        )

        synchronized(lock) {
            val updated = (_logs.value + entry).takeLast(MAX_IN_MEMORY)
            _logs.value = updated

            val file = logFile
            if (file != null) {
                runCatching {
                    if (file.exists() && file.length() > MAX_FILE_BYTES) {
                        val tail = file.readLines().takeLast(300).joinToString("\n")
                        file.writeText("$tail\n")
                    }
                    file.appendText("${entry.formattedTime} [${entry.level.name}] ${entry.tag}: ${entry.message}\n")
                }
            }
        }
    }

    fun exportAllText(): String {
        synchronized(lock) {
            val file = logFile
            if (file != null && file.exists()) {
                val diskText = runCatching { file.readText() }.getOrNull()
                if (!diskText.isNullOrBlank()) return diskText
            }
            return _logs.value.joinToString("\n") {
                "${it.formattedTime} [${it.level.name}] ${it.tag}: ${it.message}"
            }
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            _logs.value = emptyList()
            runCatching { logFile?.writeText("") }
        }
    }
}
