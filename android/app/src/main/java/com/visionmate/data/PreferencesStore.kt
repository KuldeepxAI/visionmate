package com.visionmate.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.visionmate.model.AppLanguage
import com.visionmate.model.CaptureMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.visionMateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "visionmate_prefs",
)

data class StoredPreferences(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val safetyNoticeAcknowledged: Boolean = false,
    val autoSpeakResults: Boolean = true,
    val sonarFeedbackEnabled: Boolean = true,
    val volumeShutterEnabled: Boolean = true,
    val tapShutterEnabled: Boolean = false,
    val autoFollowUp: Boolean = true,
    val autoListenOnLaunch: Boolean = true,
    val lastCaptureMode: CaptureMode = CaptureMode.READ_TEXT,
)

class PreferencesStore(
    private val context: Context,
) {
    val preferencesFlow: Flow<StoredPreferences> = context.visionMateDataStore.data.map { prefs ->
        StoredPreferences(
            language = AppLanguage.fromCode(prefs[KEY_LANGUAGE]),
            safetyNoticeAcknowledged = prefs[KEY_SAFETY_ACK] ?: false,
            autoSpeakResults = prefs[KEY_AUTO_SPEAK] ?: true,
            sonarFeedbackEnabled = prefs[KEY_SONAR_ENABLED] ?: true,
            tapShutterEnabled = prefs[KEY_TAP_SHUTTER] ?: false,
            volumeShutterEnabled = prefs[KEY_VOLUME_SHUTTER] ?: true,
            autoFollowUp = prefs[KEY_FOLLOW_UP] ?: prefs[KEY_AUTO_LISTEN] ?: true,
            autoListenOnLaunch = prefs[KEY_AUTO_LISTEN] ?: true,
            lastCaptureMode = runCatching {
                CaptureMode.valueOf(prefs[KEY_LAST_MODE] ?: CaptureMode.READ_TEXT.name)
            }.getOrDefault(CaptureMode.READ_TEXT),
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.visionMateDataStore.edit { it[KEY_LANGUAGE] = language.code }
    }

    suspend fun setSafetyNoticeAcknowledged(acknowledged: Boolean) {
        context.visionMateDataStore.edit { it[KEY_SAFETY_ACK] = acknowledged }
    }

    suspend fun setAutoSpeakResults(enabled: Boolean) {
        context.visionMateDataStore.edit { it[KEY_AUTO_SPEAK] = enabled }
    }

    suspend fun setSonarFeedbackEnabled(enabled: Boolean) {
        context.visionMateDataStore.edit { it[KEY_SONAR_ENABLED] = enabled }
    }

    suspend fun setTapShutterEnabled(enabled: Boolean) {
        context.visionMateDataStore.edit { it[KEY_TAP_SHUTTER] = enabled }
    }

    suspend fun setVolumeShutterEnabled(enabled: Boolean) {
        context.visionMateDataStore.edit { it[KEY_VOLUME_SHUTTER] = enabled }
    }

    suspend fun setAutoFollowUp(enabled: Boolean) {
        context.visionMateDataStore.edit { it[KEY_FOLLOW_UP] = enabled }
    }

    suspend fun setAutoListenOnLaunch(enabled: Boolean) {
        context.visionMateDataStore.edit { it[KEY_AUTO_LISTEN] = enabled }
    }

    suspend fun setLastCaptureMode(mode: CaptureMode) {
        context.visionMateDataStore.edit { it[KEY_LAST_MODE] = mode.name }
    }

    companion object {
        private val KEY_LANGUAGE = stringPreferencesKey("language_code")
        private val KEY_SAFETY_ACK = booleanPreferencesKey("safety_acknowledged")
        private val KEY_AUTO_SPEAK = booleanPreferencesKey("auto_speak_results")
        private val KEY_SONAR_ENABLED = booleanPreferencesKey("sonar_feedback_enabled")
        private val KEY_TAP_SHUTTER = booleanPreferencesKey("tap_shutter_enabled")
        private val KEY_VOLUME_SHUTTER = booleanPreferencesKey("volume_shutter_enabled")
        private val KEY_FOLLOW_UP = booleanPreferencesKey("auto_follow_up")
        private val KEY_AUTO_LISTEN = booleanPreferencesKey("auto_listen_on_launch")
        private val KEY_LAST_MODE = stringPreferencesKey("last_capture_mode")
    }
}
