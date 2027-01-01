package com.bbbbqaq.noisefloor.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 下载纯函数：扩展名推断、落盘文件名、体积与进度文案、可下载判定 */
class DownloadModelsTest {

    @Test
    fun `only http and https urls are downloadable`() {
        assertTrue(isDownloadableUrl("https://example.com/a.mp3"))
        assertTrue(isDownloadableUrl("  http://example.com/a.mp3 "))
        assertTrue(isDownloadableUrl("HTTPS://EXAMPLE.COM/A.MP3"))
        assertFalse(isDownloadableUrl("pocketfm-demo://episode/ep_1?dur=60"))
        assertFalse(isDownloadableUrl("file:///sdcard/a.mp3"))
        assertFalse(isDownloadableUrl(""))
        assertFalse(isDownloadableUrl("   "))
        assertFalse(isDownloadableUrl(null))
    }

    @Test
    fun `extension is inferred from url path ignoring query and fragment`() {
        assertEquals("mp3", audioFileExtension("https://cdn.example.com/a/b.mp3"))
        assertEquals("m4a", audioFileExtension("https://cdn.example.com/b.M4A?token=abc"))
        assertEquals("ogg", audioFileExtension("https://cdn.example.com/c.ogg#t=10"))
        assertEquals("m4b", audioFileExtension("https://cdn.example.com/d.m4b?x=1"))
        assertEquals("opus", audioFileExtension("https://cdn.example.com/e.opus"))
    }

    @Test
    fun `unknown or missing extension falls back to mp3`() {
        assertEquals("mp3", audioFileExtension("https://cdn.example.com/stream"))
        assertEquals("mp3", audioFileExtension("https://cdn.example.com/a.mp3/play"))
        assertEquals("mp3", audioFileExtension("https://cdn.example.com/a.bin"))
        assertEquals("mp3", audioFileExtension("https://cdn.example.com/.mp3"))
        assertEquals("mp3", audioFileExtension("not a url"))
    }

    @Test
    fun `download file name sanitizes episode id and keeps extension`() {
        assertEquals("ep_abc123.mp3", downloadFileName("ep_abc123", "https://x/a.mp3"))
        assertEquals("ep_abc123.m4a", downloadFileName("ep_abc123", "https://x/a.m4a"))
        assertEquals("ep_1_2_3.mp3", downloadFileName("ep/1 2?3", "https://x/a.mp3"))
        assertEquals("episode.mp3", downloadFileName("///", "https://x/a.mp3"))
        assertEquals("episode.mp3", downloadFileName("", "https://x/a.mp3"))
    }

    @Test
    fun `download file name trims long ids to 64 chars`() {
        val name = downloadFileName("a".repeat(120), "https://x/a.mp3")
        assertEquals(64 + ".mp3".length, name.length)
        assertTrue(name.endsWith(".mp3"))
    }

    @Test
    fun `format bytes switches units at 1024 boundaries`() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1023 B", formatBytes(1023))
        assertEquals("1 KB", formatBytes(1024))
        assertEquals("2 KB", formatBytes(2048))
        assertEquals("1023 KB", formatBytes(1023L * 1024L))
        assertEquals("1.0 MB", formatBytes(1024L * 1024L))
        assertEquals("5.5 MB", formatBytes((5.5 * 1024 * 1024).toLong()))
        assertEquals("2.00 GB", formatBytes(2L * 1024 * 1024 * 1024))
        assertEquals("0 B", formatBytes(-10))
    }

    @Test
    fun `download percent handles unknown and partial totals`() {
        assertNull(downloadPercent(10, 0))
        assertNull(downloadPercent(10, -1))
        assertEquals(0, downloadPercent(0, 1000))
        assertEquals(45, downloadPercent(452, 1000))
        assertEquals(100, downloadPercent(1200, 1000))
        assertEquals(50, downloadPercent(1, 2))
    }
}
