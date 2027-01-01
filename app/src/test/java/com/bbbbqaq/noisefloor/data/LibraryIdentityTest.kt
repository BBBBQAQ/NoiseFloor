package com.bbbbqaq.noisefloor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 播客库去重身份与发布时间解析（纯 Kotlin） */
class LibraryIdentityTest {

    private fun episode(id: String, audioUrl: String? = null, publishedLabel: String = "2 小时前") = PodcastEpisode(
        id = id,
        episodeLabel = "第1期",
        title = id,
        durationSec = 600,
        initialPositionSec = 0,
        publishedLabel = publishedLabel,
        summary = "",
        showNotes = "",
        isUnplayed = true,
        audioUrl = audioUrl
    )

    private fun show(id: String, feedUrl: String?, vararg eps: PodcastEpisode) = PodcastShow(
        id = id,
        showName = id,
        host = "主播",
        category = "对话",
        categoryTag = "talk",
        episodes = eps.toList(),
        feedUrl = feedUrl
    )

    // —— 订阅源地址归一 ——

    @Test
    fun feedUrlVariantsNormalizeToSameIdentity() {
        val canonical = normalizeFeedUrl("https://example.com/feed.xml")
        assertEquals(canonical, normalizeFeedUrl("http://example.com/feed.xml"))
        assertEquals(canonical, normalizeFeedUrl("HTTPS://Example.COM/feed.xml/"))
        assertEquals(canonical, normalizeFeedUrl("https://www.example.com/feed.xml"))
        assertEquals(canonical, normalizeFeedUrl("  https://example.com/feed.xml  "))
    }

    @Test
    fun differentFeedsStayDistinct() {
        assertNotEquals(normalizeFeedUrl("https://a.example.com/feed.xml"), normalizeFeedUrl("https://b.example.com/feed.xml"))
        assertEquals("", normalizeFeedUrl(null))
        assertEquals("", normalizeFeedUrl("   "))
    }

    // —— 单集身份与去重 ——

    @Test
    fun audioIdentityPrefersAudioUrlAndFallsBackToId() {
        assertEquals("url:https://cdn.example.com/a.mp3", audioIdentity(episode("e1", "https://cdn.example.com/a.mp3")))
        assertEquals("url:https://cdn.example.com/a.mp3", audioIdentity(episode("e2", " https://cdn.example.com/a.mp3 ")))
        assertEquals("id:e3", audioIdentity(episode("e3", null)))
        assertEquals("id:e4", audioIdentity(episode("e4", " ")))
    }

    @Test
    fun dedupeEpisodesCollapsesRepeatedIdsAndKeepsFirst() {
        val first = episode("e1", "https://cdn.example.com/a.mp3")
        val dup = episode("e1", "https://cdn.example.com/a.mp3")
        val other = episode("e2", "https://cdn.example.com/b.mp3")
        assertEquals(listOf("e1", "e2"), dedupeEpisodes(listOf(first, dup, other)).map { it.id })
    }

    @Test
    fun dedupeEpisodesKeepsDistinctIdsEvenWithSameAudio() {
        // 两个不同 guid 的单集共用同一音频地址时仍视为两集（只靠 id 折叠真正的重复条目）
        val out = dedupeEpisodes(listOf(episode("e1", "https://cdn.example.com/a.mp3"), episode("e2", "https://cdn.example.com/a.mp3")))
        assertEquals(listOf("e1", "e2"), out.map { it.id })
    }

    @Test
    fun dedupeShowsCollapsesFeedVariantsAndKeepsFirst() {
        val first = show("show1", "https://example.com/feed.xml", episode("e1", "https://cdn.example.com/a.mp3"))
        val dup = show("show2", "http://www.example.com/feed.xml/", episode("e2", "https://cdn.example.com/a.mp3"))
        val other = show("show3", "https://other.example.com/feed.xml", episode("e3", "https://cdn.example.com/b.mp3"))
        val out = dedupeShows(listOf(first, dup, other))
        assertEquals(listOf("show1", "show3"), out.map { it.id })
    }

    @Test
    fun showsWithoutFeedUrlAreKeptById() {
        val a = show("a", null, episode("e1"))
        val b = show("b", null, episode("e2"))
        assertEquals(listOf("a", "b"), dedupeShows(listOf(a, b)).map { it.id })
    }

    // —— 发布时间反推（旧数据回填） ——

    @Test
    fun publishedAtFromRelativeLabels() {
        val now = 1_800_000_000_000L
        val hour = 3_600_000L
        assertEquals(now - 2 * hour, publishedAtFromLabel("2 小时前", now))
        assertEquals(now - 3 * 24 * hour, publishedAtFromLabel("3 天前", now))
        assertEquals(now - 1_440L * 60_000L, publishedAtFromLabel("昨天", now))
        assertEquals(now, publishedAtFromLabel("RSS 新更", now))
        assertNull(publishedAtFromLabel("查无此文", now))
        assertNull(publishedAtFromLabel("", now))
    }

    @Test
    fun publishedAgeMinutesOrdersNewerFirst() {
        val now = 1_800_000_000_000L
        val fresh = publishedAgeMinutes("30 分钟前", now)
        val older = publishedAgeMinutes("2 天前", now)
        val unknown = publishedAgeMinutes("无法识别", now)
        assert(fresh < older)
        assert(older < unknown)
    }
}
