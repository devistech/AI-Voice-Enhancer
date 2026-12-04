package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.R
import java.io.File
import java.io.FileOutputStream

/**
 * Seeds the bundled raw noisy voice sample clip onto the testing device (MediaStore Downloads
 * on Android 10+ and app Music directory on older devices) and exposes a ready-to-test URI
 * so the user can test enhancement immediately either via 1-tap or the system file picker.
 */
object SampleAudioSeeder {

    const val SAMPLE_DISPLAY_NAME = "AI_Enhancers_Raw_Sample.wav"

    fun ensureSampleOnDevice(context: Context): Uri? {
        // 1. Always keep a local FileProvider-backed copy for 1-tap testing
        val sampleDir = File(context.filesDir, "samples").apply { mkdirs() }
        val localSampleFile = File(sampleDir, SAMPLE_DISPLAY_NAME)
        if (!localSampleFile.exists() || localSampleFile.length() == 0L) {
            runCatching {
                context.resources.openRawResource(R.raw.raw_noisy_speech_sample).use { input ->
                    FileOutputStream(localSampleFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }

        // 2. Also export once to device's Downloads / Audio collection so system file picker shows it
        exportToDeviceDownloadsIfNeeded(context, localSampleFile)

        return runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                localSampleFile
            )
        }.getOrNull()
    }

    private fun exportToDeviceDownloadsIfNeeded(context: Context, sourceFile: File) {
        if (!sourceFile.exists()) return
        val prefs = context.getSharedPreferences("sample_seed_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("sample_exported_to_device", false)) return

        val exported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, SAMPLE_DISPLAY_NAME)
                    put(MediaStore.Downloads.MIME_TYPE, "audio/wav")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                resolver.openOutputStream(itemUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                true
            }.getOrDefault(false)
        } else {
            runCatching {
                val musicDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                if (musicDir != null) {
                    musicDir.mkdirs()
                    val dest = File(musicDir, SAMPLE_DISPLAY_NAME)
                    sourceFile.copyTo(dest, overwrite = true)
                    true
                } else false
            }.getOrDefault(false)
        }

        if (exported) {
            prefs.edit().putBoolean("sample_exported_to_device", true).apply()
        }
    }
}
