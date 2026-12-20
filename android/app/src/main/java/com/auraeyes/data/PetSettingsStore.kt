package com.auraeyes.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.auraeyes.model.EyeTheme
import com.auraeyes.model.PetSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.auraSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "auraeyes_settings"
)

/**
 * Persistent DataStore<Preferences> repository for all AuraEyes user settings.
 */
class PetSettingsStore(private val context: Context) {

    private object Keys {
        val EYE_THEME = stringPreferencesKey("eye_theme")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val CAMERA_TRACKING_ENABLED = booleanPreferencesKey("camera_tracking_enabled")
        val IDLE_SLEEP_TIMEOUT_SEC = intPreferencesKey("idle_sleep_timeout_sec")
        val TRACKING_SENSITIVITY = floatPreferencesKey("tracking_sensitivity")
        val FLINCH_SENSITIVITY = floatPreferencesKey("flinch_sensitivity")
        val SLEEP_CLOCK_ENABLED = booleanPreferencesKey("sleep_clock_enabled")
        val BATTERY_SAVER_AUTO_THROTTLE = booleanPreferencesKey("battery_saver_auto_throttle")
        val USE_GPU_DELEGATE = booleanPreferencesKey("use_gpu_delegate")
        val SHOW_DEBUG_OVERLAY = booleanPreferencesKey("show_debug_overlay")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val SHOW_GLOSSY_HIGHLIGHT = booleanPreferencesKey("show_glossy_highlight")
    }

    val settingsFlow: Flow<PetSettings> = context.auraSettingsDataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs ->
            val themeName = prefs[Keys.EYE_THEME] ?: EyeTheme.CYAN_GLOW.name
            val resolvedTheme = EyeTheme.entries.firstOrNull { it.name == themeName }
                ?: EyeTheme.CYAN_GLOW

            PetSettings(
                theme = resolvedTheme,
                soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
                hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
                cameraTrackingEnabled = prefs[Keys.CAMERA_TRACKING_ENABLED] ?: true,
                idleSleepTimeoutSec = prefs[Keys.IDLE_SLEEP_TIMEOUT_SEC] ?: 60,
                trackingSensitivity = (prefs[Keys.TRACKING_SENSITIVITY] ?: 0.6f).coerceIn(0.2f, 1.0f),
                flinchSensitivity = (prefs[Keys.FLINCH_SENSITIVITY] ?: 0.6f).coerceIn(0.2f, 1.0f),
                sleepClockEnabled = prefs[Keys.SLEEP_CLOCK_ENABLED] ?: true,
                batterySaverAutoThrottle = prefs[Keys.BATTERY_SAVER_AUTO_THROTTLE] ?: true,
                useGpuDelegate = prefs[Keys.USE_GPU_DELEGATE] ?: false,
                showDebugOverlay = prefs[Keys.SHOW_DEBUG_OVERLAY] ?: false,
                onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
                showGlossyHighlight = prefs[Keys.SHOW_GLOSSY_HIGHLIGHT] ?: true
            )
        }

    suspend fun save(settings: PetSettings) {
        context.auraSettingsDataStore.edit { prefs ->
            prefs[Keys.EYE_THEME] = settings.theme.name
            prefs[Keys.SOUND_ENABLED] = settings.soundEnabled
            prefs[Keys.HAPTICS_ENABLED] = settings.hapticsEnabled
            prefs[Keys.CAMERA_TRACKING_ENABLED] = settings.cameraTrackingEnabled
            prefs[Keys.IDLE_SLEEP_TIMEOUT_SEC] = settings.idleSleepTimeoutSec
            prefs[Keys.TRACKING_SENSITIVITY] = settings.trackingSensitivity.coerceIn(0.2f, 1.0f)
            prefs[Keys.FLINCH_SENSITIVITY] = settings.flinchSensitivity.coerceIn(0.2f, 1.0f)
            prefs[Keys.SLEEP_CLOCK_ENABLED] = settings.sleepClockEnabled
            prefs[Keys.BATTERY_SAVER_AUTO_THROTTLE] = settings.batterySaverAutoThrottle
            prefs[Keys.USE_GPU_DELEGATE] = settings.useGpuDelegate
            prefs[Keys.SHOW_DEBUG_OVERLAY] = settings.showDebugOverlay
            prefs[Keys.ONBOARDING_COMPLETED] = settings.onboardingCompleted
            prefs[Keys.SHOW_GLOSSY_HIGHLIGHT] = settings.showGlossyHighlight
        }
    }
}
