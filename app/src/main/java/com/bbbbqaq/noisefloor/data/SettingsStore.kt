package com.bbbbqaq.noisefloor.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "noise_floor_settings")

/**
 * 任务 3：PlayerSettings 的 DataStore 持久化。
 * 每次 onUpdateSettings 都立即写入，重启后主题、触感、底噪、空频漫游、旋钮角色、睡眠定时等全部恢复。
 */
class SettingsStore(private val context: Context) {

    private object Keys {
        val haptics = booleanPreferencesKey("haptics_enabled")
        val clickSound = booleanPreferencesKey("click_sound_enabled")
        val fmStatic = booleanPreferencesKey("fm_static_enabled")
        val skipSilence = booleanPreferencesKey("skip_silence_enabled")
        val voiceBoost = booleanPreferencesKey("voice_boost_enabled")
        val autoDownload = booleanPreferencesKey("auto_download_enabled")
        val rememberSpeed = booleanPreferencesKey("remember_speed_per_show")
        val emptyBandRoaming = booleanPreferencesKey("empty_band_roaming_enabled")
        val darkTheme = booleanPreferencesKey("dark_theme_enabled")
        val leftKnobRole = stringPreferencesKey("left_knob_role")
        val sleepTimer = intPreferencesKey("sleep_timer_minutes")
        val sleepEndsAt = longPreferencesKey("sleep_timer_ends_at")
        const val SPEED_PREFIX = "show_speed_"
    }

    val settings: Flow<PlayerSettings> = context.settingsDataStore.data.map { prefs ->
        val defaults = PlayerSettings()
        val chosenSleep = prefs[Keys.sleepTimer]?.takeIf { it > 0 }
        val speeds = prefs.asMap().entries.mapNotNull { (key, value) ->
            if (!key.name.startsWith(Keys.SPEED_PREFIX)) return@mapNotNull null
            val idx = value as? Int ?: return@mapNotNull null
            key.name.removePrefix(Keys.SPEED_PREFIX) to idx
        }.toMap()
        PlayerSettings(
            hapticsEnabled = prefs[Keys.haptics] ?: defaults.hapticsEnabled,
            clickSoundEnabled = prefs[Keys.clickSound] ?: defaults.clickSoundEnabled,
            fmStaticEnabled = prefs[Keys.fmStatic] ?: defaults.fmStaticEnabled,
            skipSilenceEnabled = prefs[Keys.skipSilence] ?: defaults.skipSilenceEnabled,
            voiceBoostEnabled = prefs[Keys.voiceBoost] ?: defaults.voiceBoostEnabled,
            autoDownloadEnabled = prefs[Keys.autoDownload] ?: defaults.autoDownloadEnabled,
            rememberSpeedPerShow = prefs[Keys.rememberSpeed] ?: defaults.rememberSpeedPerShow,
            emptyBandRoamingEnabled = prefs[Keys.emptyBandRoaming] ?: defaults.emptyBandRoamingEnabled,
            darkThemeEnabled = prefs[Keys.darkTheme] ?: defaults.darkThemeEnabled,
            leftKnobRole = prefs[Keys.leftKnobRole]
                ?.let { raw -> LeftKnobRole.entries.firstOrNull { it.name == raw } }
                ?: defaults.leftKnobRole,
            sleepTimerMinutes = chosenSleep,
            sleepTimerEndsAt = if (chosenSleep != null) prefs[Keys.sleepEndsAt] else null,
            speedByShow = speeds
        )
    }

    suspend fun save(settings: PlayerSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.haptics] = settings.hapticsEnabled
            prefs[Keys.clickSound] = settings.clickSoundEnabled
            prefs[Keys.fmStatic] = settings.fmStaticEnabled
            prefs[Keys.skipSilence] = settings.skipSilenceEnabled
            prefs[Keys.voiceBoost] = settings.voiceBoostEnabled
            prefs[Keys.autoDownload] = settings.autoDownloadEnabled
            prefs[Keys.rememberSpeed] = settings.rememberSpeedPerShow
            prefs[Keys.emptyBandRoaming] = settings.emptyBandRoamingEnabled
            prefs[Keys.darkTheme] = settings.darkThemeEnabled
            prefs[Keys.leftKnobRole] = settings.leftKnobRole.name
            prefs[Keys.sleepTimer] = settings.sleepTimerMinutes ?: 0
            val endsAt = settings.sleepTimerEndsAt
            if (settings.sleepTimerMinutes != null && endsAt != null) {
                prefs[Keys.sleepEndsAt] = endsAt
            } else {
                prefs.remove(Keys.sleepEndsAt)
            }
            // 各节目倍速：写入当前值，并清理已取消订阅节目的残留键
            val stale = prefs.asMap().keys.filter { key ->
                key.name.startsWith(Keys.SPEED_PREFIX) &&
                    key.name.removePrefix(Keys.SPEED_PREFIX) !in settings.speedByShow
            }
            stale.forEach { prefs.remove(it) }
            settings.speedByShow.forEach { (showId, idx) ->
                prefs[intPreferencesKey(Keys.SPEED_PREFIX + showId)] = idx
            }
        }
    }
}
