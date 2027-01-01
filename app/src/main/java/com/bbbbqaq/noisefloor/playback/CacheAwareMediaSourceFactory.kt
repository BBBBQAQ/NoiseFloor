@file:OptIn(UnstableApi::class)

package com.bbbbqaq.noisefloor.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * 按 MediaItem 决定走带缓存还是不带缓存的 MediaSource：
 *  - customCacheKey 以 [AudioCache.LIVE_CACHE_KEY_PREFIX] 开头（电台直播流）→ uncachedSources
 *  - customCacheKey 以 [AudioCache.LOCAL_CACHE_KEY_PREFIX] 开头（已下载到本地的单集）→ uncachedSources
 *  - 其余（在线播客单集等点播音频）→ cachedSources
 *
 * 缓存策略在 MediaSource 层区分，而不是在 DataSource.open 里看 URI，
 * 这样点播直链、直播流与本地文件即使同为 http/file 也能各自走对路径。
 */
@UnstableApi
class CacheAwareMediaSourceFactory(
    private val cachedSources: MediaSource.Factory,
    private val uncachedSources: MediaSource.Factory
) : MediaSource.Factory {

    override fun setDrmSessionManagerProvider(
        drmSessionManagerProvider: DrmSessionManagerProvider
    ): MediaSource.Factory {
        cachedSources.setDrmSessionManagerProvider(drmSessionManagerProvider)
        uncachedSources.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(
        loadErrorHandlingPolicy: LoadErrorHandlingPolicy
    ): MediaSource.Factory {
        cachedSources.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        uncachedSources.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = cachedSources.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        return if (shouldBypassCache(mediaItem.localConfiguration?.customCacheKey)) {
            uncachedSources.createMediaSource(mediaItem)
        } else {
            cachedSources.createMediaSource(mediaItem)
        }
    }
}

/** 是否绕过磁盘缓存：电台直播流（无界）与本地已下载单集（无需缓存） */
internal fun shouldBypassCache(cacheKey: String?): Boolean =
    isLiveCacheKey(cacheKey) || isLocalCacheKey(cacheKey)

/** customCacheKey 是否标记为已下载到本地的单集 */
internal fun isLocalCacheKey(cacheKey: String?): Boolean =
    cacheKey != null && cacheKey.startsWith(AudioCache.LOCAL_CACHE_KEY_PREFIX)

/**
 * customCacheKey 是否标记为电台直播流（不走磁盘缓存）。
 * 独立成纯函数便于单测；null / 普通点播键均走缓存路径。
 */
internal fun isLiveCacheKey(cacheKey: String?): Boolean =
    cacheKey != null && cacheKey.startsWith(AudioCache.LIVE_CACHE_KEY_PREFIX)
