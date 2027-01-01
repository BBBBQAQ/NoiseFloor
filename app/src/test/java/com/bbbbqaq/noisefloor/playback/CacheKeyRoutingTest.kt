package com.bbbbqaq.noisefloor.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 缓存分流判定：直播流与本地已下载单集绕过磁盘缓存，其余点播音频照常走缓存 */
class CacheKeyRoutingTest {

    @Test
    fun `live and local prefixes bypass cache`() {
        assertTrue(shouldBypassCache("live:station-1"))
        assertTrue(shouldBypassCache("live:"))
        assertTrue(shouldBypassCache("local:ep_abc123"))
        assertTrue(shouldBypassCache("local:"))
    }

    @Test
    fun `regular cache keys and null stay on cache path`() {
        assertFalse(shouldBypassCache(null))
        assertFalse(shouldBypassCache(""))
        assertFalse(shouldBypassCache("ep_abc123"))
        assertFalse(shouldBypassCache("https://example.com/a.mp3"))
        assertFalse(shouldBypassCache("prefix-live:station-1"))
        assertFalse(shouldBypassCache("LOCAL:ep_abc123"))
        assertFalse(shouldBypassCache("online:ep_abc123"))
    }

    @Test
    fun `local key predicate only matches local prefix`() {
        assertTrue(isLocalCacheKey("local:ep_1"))
        assertFalse(isLocalCacheKey("live:ep_1"))
        assertFalse(isLocalCacheKey("ep_1"))
        assertFalse(isLocalCacheKey(null))
        assertFalse(isLocalCacheKey(""))
        assertFalse(isLocalCacheKey("sub:local:ep_1"))
    }
}
