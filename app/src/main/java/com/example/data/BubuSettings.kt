package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.bubuDataStore: DataStore<Preferences> by preferencesDataStore(name = "bubu_settings")

data class BubuSettings(
    val ownerName: String = "Divu",
    val wakePhrases: String = "hey bubu, bubu, ok bubu",
    val activationSoundEnabled: Boolean = false, // Default OFF: no annoying beeps
    val backgroundListeningEnabled: Boolean = true,
    val endOfSpeechSilenceMs: Long = 1400L,
    val sessionIdleTimeoutSec: Int = 45,
    val bargeInEnabled: Boolean = true,
    val bargeInSensitivity: Float = 0.65f,
    val speechLocale: String = "en-IN",
    val cloudVisionEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.05f
)

class BubuSettingsRepository(private val context: Context) {

    private object Keys {
        val OWNER_NAME = stringPreferencesKey("owner_name")
        val WAKE_PHRASES = stringPreferencesKey("wake_phrases")
        val ACTIVATION_SOUND = booleanPreferencesKey("activation_sound_enabled")
        val BACKGROUND_LISTENING = booleanPreferencesKey("background_listening_enabled")
        val END_OF_SPEECH_MS = longPreferencesKey("end_of_speech_silence_ms")
        val IDLE_TIMEOUT_SEC = intPreferencesKey("session_idle_timeout_sec")
        val BARGE_IN_ENABLED = booleanPreferencesKey("barge_in_enabled")
        val BARGE_IN_SENSITIVITY = floatPreferencesKey("barge_in_sensitivity")
        val SPEECH_LOCALE = stringPreferencesKey("speech_locale")
        val CLOUD_VISION_ENABLED = booleanPreferencesKey("cloud_vision_enabled")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
    }

    val settingsFlow: Flow<BubuSettings> = context.bubuDataStore.data.map { prefs ->
        BubuSettings(
            ownerName = prefs[Keys.OWNER_NAME] ?: "Divu",
            wakePhrases = prefs[Keys.WAKE_PHRASES] ?: "hey bubu, bubu, ok bubu",
            activationSoundEnabled = prefs[Keys.ACTIVATION_SOUND] ?: false,
            backgroundListeningEnabled = prefs[Keys.BACKGROUND_LISTENING] ?: true,
            endOfSpeechSilenceMs = prefs[Keys.END_OF_SPEECH_MS] ?: 1400L,
            sessionIdleTimeoutSec = prefs[Keys.IDLE_TIMEOUT_SEC] ?: 45,
            bargeInEnabled = prefs[Keys.BARGE_IN_ENABLED] ?: true,
            bargeInSensitivity = prefs[Keys.BARGE_IN_SENSITIVITY] ?: 0.65f,
            speechLocale = prefs[Keys.SPEECH_LOCALE] ?: "en-IN",
            cloudVisionEnabled = prefs[Keys.CLOUD_VISION_ENABLED] ?: true,
            ttsSpeechRate = prefs[Keys.TTS_SPEECH_RATE] ?: 1.05f
        )
    }

    suspend fun updateOwnerName(name: String) {
        context.bubuDataStore.edit { it[Keys.OWNER_NAME] = name.ifBlank { "Divu" } }
    }

    suspend fun updateWakePhrases(phrases: String) {
        context.bubuDataStore.edit { it[Keys.WAKE_PHRASES] = phrases.ifBlank { "hey bubu, bubu" } }
    }

    suspend fun setActivationSoundEnabled(enabled: Boolean) {
        context.bubuDataStore.edit { it[Keys.ACTIVATION_SOUND] = enabled }
    }

    suspend fun setBackgroundListeningEnabled(enabled: Boolean) {
        context.bubuDataStore.edit { it[Keys.BACKGROUND_LISTENING] = enabled }
    }

    suspend fun setEndOfSpeechSilenceMs(ms: Long) {
        context.bubuDataStore.edit { it[Keys.END_OF_SPEECH_MS] = ms.coerceIn(700L, 3500L) }
    }

    suspend fun setSessionIdleTimeoutSec(sec: Int) {
        context.bubuDataStore.edit { it[Keys.IDLE_TIMEOUT_SEC] = sec.coerceIn(15, 180) }
    }

    suspend fun setBargeInEnabled(enabled: Boolean) {
        context.bubuDataStore.edit { it[Keys.BARGE_IN_ENABLED] = enabled }
    }

    suspend fun setBargeInSensitivity(sensitivity: Float) {
        context.bubuDataStore.edit { it[Keys.BARGE_IN_SENSITIVITY] = sensitivity.coerceIn(0.2f, 0.95f) }
    }

    suspend fun setSpeechLocale(locale: String) {
        context.bubuDataStore.edit { it[Keys.SPEECH_LOCALE] = locale }
    }

    suspend fun setCloudVisionEnabled(enabled: Boolean) {
        context.bubuDataStore.edit { it[Keys.CLOUD_VISION_ENABLED] = enabled }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        context.bubuDataStore.edit { it[Keys.TTS_SPEECH_RATE] = rate.coerceIn(0.75f, 1.5f) }
    }
}
