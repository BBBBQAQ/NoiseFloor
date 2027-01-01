package com.bbbbqaq.noisefloor.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 播放错误文案映射与直播缓存键判定（纯逻辑，不依赖播放器与 Android 运行时） */
class PlaybackErrorsTest {

    @Test
    fun `network error codes map to network copy`() {
        listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED
        ).forEach { code ->
            assertEquals("网络不太好，这一集没加载出来", playbackErrorCopy(code))
        }
    }

    @Test
    fun `source error codes map to source unavailable copy`() {
        listOf(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION
        ).forEach { code ->
            assertEquals("音源暂时不可用，这一集没加载出来", playbackErrorCopy(code))
        }
    }

    @Test
    fun `parsing error codes map to unsupported format copy`() {
        listOf(
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
        ).forEach { code ->
            assertEquals("这一集的音频格式不支持", playbackErrorCopy(code))
        }
    }

    @Test
    fun `unknown error code falls back to generic copy`() {
        assertEquals("这一集没加载出来", playbackErrorCopy(PlaybackException.ERROR_CODE_UNSPECIFIED))
        assertEquals("这一集没加载出来", playbackErrorCopy(987654321))
    }

    @Test
    fun `live cache key marks only keys prefixed with live colon`() {
        assertTrue(isLiveCacheKey("live:station-1"))
        assertTrue(isLiveCacheKey("live:"))
        assertFalse(isLiveCacheKey(null))
        assertFalse(isLiveCacheKey(""))
        assertFalse(isLiveCacheKey("https://example.com/ep.mp3"))
        assertFalse(isLiveCacheKey("ep_abc123"))
        assertFalse(isLiveCacheKey("prefix-live:station-1"))
        assertFalse(isLiveCacheKey("LIVE:station-1"))
    }
}
