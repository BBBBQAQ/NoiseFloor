package com.bbbbqaq.noisefloor.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "noise_floor_session")

/** 上次播放现场：重新进入应用时回到同一节目、同一单集与同一频点（进度本身存在 Room 的 progress 表） */
data class LastPlaybackSession(
    val showId: String,
    val episodeId: String,
    val frequency: Float,
    val updatedAt: Long
)

/**
 * 播放现场存储（独立于设置文件，避免每次切台都重写全部设置）。
 * 写入时机：切台 / 换集、暂停、退到后台（ON_STOP）；启动水合时读回并恢复现场。
 */
class PlaybackSessionStore(private val context: Context) {

    private object Keys {
        val showId = stringPreferencesKey("last_show_id")
        val episodeId = stringPreferencesKey("last_episode_id")
        val frequency = floatPreferencesKey("last_frequency")
        val updatedAt = longPreferencesKey("last_updated_at")
    }

    suspend fun save(session: LastPlaybackSession) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.showId] = session.showId
            prefs[Keys.episodeId] = session.episodeId
            prefs[Keys.frequency] = session.frequency
            prefs[Keys.updatedAt] = session.updatedAt
        }
    }

    suspend fun load(): LastPlaybackSession? {
        val prefs = context.sessionDataStore.data.first()
        val showId = prefs[Keys.showId]?.takeIf { it.isNotBlank() } ?: return null
        val episodeId = prefs[Keys.episodeId]?.takeIf { it.isNotBlank() } ?: return null
        return LastPlaybackSession(
            showId = showId,
            episodeId = episodeId,
            frequency = prefs[Keys.frequency] ?: 98.0f,
            updatedAt = prefs[Keys.updatedAt] ?: 0L
        )
    }
}
