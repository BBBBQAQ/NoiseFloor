package com.bbbbqaq.noisefloor.data

import android.content.Context
import com.bbbbqaq.noisefloor.data.download.EpisodeDownloadManager
import com.bbbbqaq.noisefloor.data.local.AppDatabase
import com.bbbbqaq.noisefloor.data.local.LibraryRepository

/**
 * 极简依赖入口：数据库、仓库与设置存储各自单例，避免 MainActivity / Service / Composable 重复构造。
 */
object AppGraph {

    @Volatile
    private var repository: LibraryRepository? = null

    @Volatile
    private var settingsStore: SettingsStore? = null

    @Volatile
    private var sessionStore: PlaybackSessionStore? = null

    @Volatile
    private var downloadManager: EpisodeDownloadManager? = null

    fun libraryRepository(context: Context): LibraryRepository {
        return repository ?: synchronized(this) {
            repository ?: LibraryRepository(AppDatabase.get(context)).also { repository = it }
        }
    }

    fun settingsStore(context: Context): SettingsStore {
        return settingsStore ?: synchronized(this) {
            settingsStore ?: SettingsStore(context.applicationContext).also { settingsStore = it }
        }
    }

    fun sessionStore(context: Context): PlaybackSessionStore {
        return sessionStore ?: synchronized(this) {
            sessionStore ?: PlaybackSessionStore(context.applicationContext).also { sessionStore = it }
        }
    }

    fun downloadManager(context: Context): EpisodeDownloadManager {
        return downloadManager ?: synchronized(this) {
            downloadManager ?: EpisodeDownloadManager(
                context.applicationContext,
                libraryRepository(context)
            ).also { downloadManager = it }
        }
    }
}
