@file:OptIn(UnstableApi::class)

package com.bbbbqaq.noisefloor.playback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * 网络音频的进程级磁盘缓存（LRU 256MB，位于 app cacheDir/audio-cache）。
 *
 * - 播客单集（RSS <enclosure> 直链）：经缓存播放，听过的内容断网也能复播，重听/回退不再重复下载
 * - 电台直播流：无界流，不写入缓存。MediaItem.customCacheKey 以 [LIVE_CACHE_KEY_PREFIX] 标记，
 *   由 [CacheAwareMediaSourceFactory] 改走无缓存的 MediaSource，避免直播流把播客缓存挤掉
 *
 * SimpleCache 是进程级单例（同一目录重复创建会抛 IllegalStateException），随进程存活，
 * 目录位于 cacheDir 由系统在空间不足时回收。
 */
object AudioCache {

    /** 电台直播流的 customCacheKey 前缀（标记「不走缓存」的 MediaSource） */
    const val LIVE_CACHE_KEY_PREFIX = "live:"
    /** 已下载到本地的单集前缀：直接读本地文件，不经过缓存层 */
    const val LOCAL_CACHE_KEY_PREFIX = "local:"
    private const val MAX_BYTES = 256L * 1024 * 1024
    private const val DIR_NAME = "audio-cache"

    @Volatile
    private var cache: SimpleCache? = null

    @Volatile
    private var databaseProvider: StandaloneDatabaseProvider? = null

    fun get(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: run {
            val app = context.applicationContext
            val db = databaseProvider ?: StandaloneDatabaseProvider(app).also { databaseProvider = it }
            SimpleCache(File(app.cacheDir, DIR_NAME), LeastRecentlyUsedCacheEvictor(MAX_BYTES), db)
                .also { cache = it }
        }
    }

    /** 播客等点播音频的 http 数据源工厂：先查缓存，未命中回源下载并写入；缓存损坏时忽略缓存继续播放 */
    fun cachedHttpFactory(context: Context): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(get(context))
            .setUpstreamDataSourceFactory(RoutingDataSourceFactory.defaultHttpFactory())
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
}
