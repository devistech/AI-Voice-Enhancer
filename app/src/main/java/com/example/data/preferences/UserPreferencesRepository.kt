package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_settings")

enum class OutputFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val description: String
) {
    WAV("WAV", "wav", "audio/wav", "Uncompressed lossless studio PCM"),
    MP3("MP3", "m4a", "audio/mp4", "High-efficiency compressed audio"),
    FLAC("FLAC", "flac", "audio/flac", "Lossless compressed audio")
}

enum class OutputQuality(
    val label: String,
    val description: String,
    val denoiseStrength: Float,
    val clarityBoost: Float
) {
    STANDARD("Standard", "Balanced noise removal & fast processing", 0.65f, 0.55f),
    HIGH("High", "Studio voice clarity & deep denoise", 0.85f, 0.80f),
    MAXIMUM("Maximum", "Maximum restoration & harmonic mastering", 1.0f, 1.0f)
}

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class UserPreferences(
    val outputFormat: OutputFormat = OutputFormat.WAV,
    val outputQuality: OutputQuality = OutputQuality.HIGH,
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val dynamicColorEnabled: Boolean = false,
    val autoSaveTreeUri: String? = null,
    val autoSaveFolderLabel: String? = null,
    val launchCount: Int = 1,
    val hasCompletedFirstEnhancement: Boolean = false
) {
    /** Never show ads on first launch so user experiences the app cleanly first. */
    val canShowAds: Boolean
        get() = launchCount > 1 || hasCompletedFirstEnhancement
}

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val OUTPUT_FORMAT = stringPreferencesKey("output_format")
        val OUTPUT_QUALITY = stringPreferencesKey("output_quality")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val AUTO_SAVE_URI = stringPreferencesKey("auto_save_uri")
        val AUTO_SAVE_LABEL = stringPreferencesKey("auto_save_label")
        val LAUNCH_COUNT = intPreferencesKey("launch_count")
        val FIRST_ENHANCEMENT_DONE = booleanPreferencesKey("first_enhancement_done")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            outputFormat = prefs[Keys.OUTPUT_FORMAT]
                ?.let { runCatching { OutputFormat.valueOf(it) }.getOrNull() }
                ?: OutputFormat.WAV,
            outputQuality = prefs[Keys.OUTPUT_QUALITY]
                ?.let { runCatching { OutputQuality.valueOf(it) }.getOrNull() }
                ?: OutputQuality.HIGH,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.LIGHT,
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: false,
            autoSaveTreeUri = prefs[Keys.AUTO_SAVE_URI],
            autoSaveFolderLabel = prefs[Keys.AUTO_SAVE_LABEL],
            launchCount = prefs[Keys.LAUNCH_COUNT] ?: 1,
            hasCompletedFirstEnhancement = prefs[Keys.FIRST_ENHANCEMENT_DONE] ?: false
        )
    }

    suspend fun recordAppLaunch() {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.LAUNCH_COUNT] ?: 0
            prefs[Keys.LAUNCH_COUNT] = current + 1
        }
    }

    suspend fun markFirstEnhancementCompleted() {
        context.dataStore.edit { prefs ->
            prefs[Keys.FIRST_ENHANCEMENT_DONE] = true
        }
    }

    suspend fun setOutputFormat(format: OutputFormat) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OUTPUT_FORMAT] = format.name
        }
    }

    suspend fun setOutputQuality(quality: OutputQuality) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OUTPUT_QUALITY] = quality.name
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setAutoSaveLocation(uri: String?, label: String?) {
        context.dataStore.edit { prefs ->
            if (uri == null) {
                prefs.remove(Keys.AUTO_SAVE_URI)
                prefs.remove(Keys.AUTO_SAVE_LABEL)
            } else {
                prefs[Keys.AUTO_SAVE_URI] = uri
                if (label != null) prefs[Keys.AUTO_SAVE_LABEL] = label
            }
        }
    }
}
