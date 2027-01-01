package com.bbbbqaq.noisefloor.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** DirectoryCache：10 分钟 TTL、24 条 LRU 上限（在线目录缓存，第 67 轮引入） */
class DirectoryCacheTest {

    @Before
    fun setUp() = DirectoryCache.clear()

    @After
    fun tearDown() = DirectoryCache.clear()

    @Test
    fun `put then peek returns same value`() {
        DirectoryCache.put("apple:top:25", listOf("a", "b"))
        assertEquals(listOf("a", "b"), DirectoryCache.peek("apple:top:25"))
    }

    @Test
    fun `peek misses on unknown key`() {
        assertNull(DirectoryCache.peek("never-written"))
    }

    @Test
    fun `entry expires after ten minutes and is removed`() {
        val now = 1_000_000L
        DirectoryCache.put("k", "v")
        val savedAt = System.currentTimeMillis()
        // TTL 10 分钟：9 分 59 秒内仍有效，超过后失效
        assertEquals("v", DirectoryCache.peek("k", savedAt + 10 * 60 * 1000L))
        assertNull(DirectoryCache.peek("k", savedAt + 10 * 60 * 1000L + 1))
        // 过期项已被移除，即使回到过去时间也拿不到
        assertNull(DirectoryCache.peek("k", now))
    }

    @Test
    fun `evicts least recently used entry beyond 24 entries`() {
        for (i in 1..24) DirectoryCache.put("k$i", i)
        // 触碰 k1，使其成为最近使用；此时最久未用的是 k2
        assertEquals(1, DirectoryCache.peek("k1"))
        DirectoryCache.put("k25", 25)
        assertNull("最久未使用的 k2 应被淘汰", DirectoryCache.peek("k2"))
        assertEquals("刚被触碰的 k1 应保留", 1, DirectoryCache.peek("k1"))
        assertEquals(25, DirectoryCache.peek("k25"))
    }

    @Test
    fun `clear empties all entries`() {
        DirectoryCache.put("a", 1)
        DirectoryCache.clear()
        assertNull(DirectoryCache.peek("a"))
        // 清空后可继续写入
        DirectoryCache.put("a", 2)
        assertEquals(2, DirectoryCache.peek("a"))
        assertTrue(DirectoryCache.peek("a") is Int)
    }
}
