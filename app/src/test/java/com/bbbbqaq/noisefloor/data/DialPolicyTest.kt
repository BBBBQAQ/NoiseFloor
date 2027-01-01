package com.bbbbqaq.noisefloor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 表盘自动入选规则（纯 Kotlin）：
 *  - 最近 7 天更新 = 发布时间窗口 + 订阅后首次收录
 *  - 正在听、当前锁定节目恒入选，其余订阅不上表盘
 *  - 落位保留原频点、收回掉出表盘的频点、冲突时重排
 */
class DialPolicyTest {

    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val day = 24 * hour

    private fun ep(
        id: String,
        durationSec: Int = 600,
        publishedAt: Long? = now - 2 * hour,
        firstSeenAt: Long = now - day
    ) = PodcastEpisode(
        id = id,
        episodeLabel = "第1期",
        title = id,
        durationSec = durationSec,
        initialPositionSec = 0,
        publishedLabel = "2 小时前",
        summary = "",
        showNotes = "",
        isUnplayed = true,
        audioUrl = "https://example.invalid/$id.mp3",
        publishedAt = publishedAt,
        firstSeenAt = firstSeenAt
    )

    private fun show(
        id: String,
        episodes: List<PodcastEpisode> = listOf(ep("$id-ep0")),
        addedAt: Long = now - 30 * day,
        categoryTag: String = "talk",
        feedUrl: String? = "https://example.invalid/$id.xml"
    ) = PodcastShow(
        id = id,
        showName = id,
        host = "主播",
        category = "对话",
        categoryTag = categoryTag,
        episodes = episodes,
        feedUrl = feedUrl,
        addedAt = addedAt
    )

    // —— 单集是否算最近一周新更 ——

    @Test
    fun publishedWithinWeekAndSeenAfterSubscribeCountsAsFresh() {
        val episode = ep("e1", publishedAt = now - 2 * hour, firstSeenAt = now - day)
        assertTrue(DialPolicy.isFreshEpisode(episode, showAddedAt = now - 30 * day, nowMillis = now))
    }

    @Test
    fun publishedOlderThanWeekIsNotFresh() {
        val episode = ep("e1", publishedAt = now - 8 * day, firstSeenAt = now - day)
        assertFalse(DialPolicy.isFreshEpisode(episode, showAddedAt = now - 30 * day, nowMillis = now))
    }

    @Test
    fun missingPublishedAtFallsBackToFirstSeenWindow() {
        val recent = ep("e1", publishedAt = null, firstSeenAt = now - 2 * day)
        val stale = ep("e2", publishedAt = null, firstSeenAt = now - 8 * day)
        assertTrue(DialPolicy.isFreshEpisode(recent, showAddedAt = now - 30 * day, nowMillis = now))
        assertFalse(DialPolicy.isFreshEpisode(stale, showAddedAt = now - 30 * day, nowMillis = now))
    }

    @Test
    fun episodeSeenBeforeSubscribeIsNotFresh() {
        val episode = ep("e1", publishedAt = now - hour, firstSeenAt = now - 10 * day)
        assertFalse(DialPolicy.isFreshEpisode(episode, showAddedAt = now - 5 * day, nowMillis = now))
    }

    @Test
    fun episodeRecordedAtSubscribeTimeCountsWithinSlop() {
        val addedAt = now
        val episode = ep("e1", publishedAt = now - hour, firstSeenAt = now - 500L)
        assertTrue(DialPolicy.isFreshEpisode(episode, showAddedAt = addedAt, nowMillis = now))
    }

    @Test
    fun legacyEpisodeWithoutFirstSeenNeverCounts() {
        val episode = ep("e1", publishedAt = now - hour, firstSeenAt = 0L)
        assertFalse(DialPolicy.isFreshEpisode(episode, showAddedAt = now - day, nowMillis = now))
    }

    @Test
    fun freshestUpdateAtPicksLatestFreshEpisode() {
        val s = show(
            "s1",
            episodes = listOf(
                ep("old", publishedAt = now - 10 * day, firstSeenAt = now - 10 * day),
                ep("mid", publishedAt = now - 3 * day, firstSeenAt = now - 3 * day),
                ep("new", publishedAt = now - 2 * hour, firstSeenAt = now - 2 * hour)
            )
        )
        assertEquals(now - 2 * hour, DialPolicy.freshestUpdateAt(s, now))
    }

    @Test
    fun freshestUpdateAtNullWhenNothingFresh() {
        val s = show("s1", episodes = listOf(ep("old", publishedAt = now - 10 * day, firstSeenAt = now - 10 * day)))
        assertNull(DialPolicy.freshestUpdateAt(s, now))
    }

    // —— 正在听 / 入选与排序 ——

    @Test
    fun inProgressAtOnlyCountsHalfHeardEpisodes() {
        val s = show("s1", episodes = listOf(ep("a"), ep("b"), ep("c")))
        val progress = mapOf("a" to 0, "b" to 300, "c" to 600)
        val updated = mapOf("a" to 999L, "b" to 111L, "c" to 888L)
        assertEquals(111L, DialPolicy.inProgressAt(s, progress, updated))
    }

    @Test
    fun inProgressAtNullWhenNoneHalfHeard() {
        val s = show("s1", episodes = listOf(ep("a")))
        assertNull(DialPolicy.inProgressAt(s, mapOf("a" to 0), emptyMap()))
    }

    @Test
    fun selectOrderActiveThenInProgressThenFresh() {
        val stale = now - 20 * day
        val active = show("active", episodes = listOf(ep("a0", publishedAt = stale, firstSeenAt = stale)))
        val half = show("half", episodes = listOf(ep("b0", publishedAt = stale, firstSeenAt = stale)))
        val freshOld = show("fresh-old", episodes = listOf(ep("c0", publishedAt = now - 3 * day, firstSeenAt = now - 3 * day)))
        val freshNew = show("fresh-new", episodes = listOf(ep("d0", publishedAt = now - hour, firstSeenAt = now - hour)))
        val idle = show("idle", episodes = listOf(ep("e0", publishedAt = stale, firstSeenAt = stale)))

        val ids = DialPolicy.selectShowIds(
            shows = listOf(idle, freshOld, half, active, freshNew),
            progress = mapOf("b0" to 200),
            progressUpdatedAt = mapOf("b0" to 1000L),
            activeShowId = "active",
            nowMillis = now
        )
        assertEquals(listOf("active", "half", "fresh-new", "fresh-old"), ids)
    }

    @Test
    fun selectUnknownActiveIdIsIgnored() {
        val s = show("s1")
        val ids = DialPolicy.selectShowIds(listOf(s), emptyMap(), emptyMap(), activeShowId = "ghost", nowMillis = now)
        assertEquals(listOf("s1"), ids)
    }

    @Test
    fun selectCapsAtMaxShowsWithActiveFirst() {
        val shows = (0 until 20).map { i ->
            show("s$i", episodes = listOf(ep("s$i-ep", publishedAt = now - i * hour, firstSeenAt = now - i * hour)))
        }
        val ids = DialPolicy.selectShowIds(
            shows = shows,
            progress = emptyMap(),
            progressUpdatedAt = emptyMap(),
            activeShowId = "s19",
            nowMillis = now,
            maxShows = 5
        )
        assertEquals(5, ids.size)
        assertEquals("s19", ids.first())
    }

    // —— 落位 ——

    @Test
    fun placeKeepsExistingSlotsAndAllocatesNewOnesWithGap() {
        val a = show("a")
        val b = show("b")
        val c = show("c")
        val existing = mapOf("a" to 97.6f, "b" to 99.4f)
        val placed = DialPolicy.placeSlots(listOf(a, b, c), listOf("a", "b", "c"), existing)
        assertEquals(setOf("a", "b", "c"), placed.keys)
        assertEquals(97.6f, placed.getValue("a"), 0.0001f)
        assertEquals(99.4f, placed.getValue("b"), 0.0001f)
        val fc = placed.getValue("c")
        assertTrue(fc >= PresetCatalog.MIN_FREQ && fc <= PresetCatalog.MAX_FREQ)
        assertTrue(abs(fc - 97.6f) >= FrequencyAllocator.MIN_GAP_MHZ - 0.001f)
        assertTrue(abs(fc - 99.4f) >= FrequencyAllocator.MIN_GAP_MHZ - 0.001f)
    }

    @Test
    fun placeResolvesConflictingExistingFrequencies() {
        val a = show("a")
        val b = show("b")
        val placed = DialPolicy.placeSlots(listOf(a, b), listOf("a", "b"), mapOf("a" to 98.0f, "b" to 98.0f))
        assertEquals(2, placed.size)
        val fa = placed.getValue("a")
        val fb = placed.getValue("b")
        assertTrue(abs(fa - fb) >= FrequencyAllocator.MIN_GAP_MHZ - 0.001f)
        assertEquals(98.0f, fa, 0.0001f)
    }

    @Test
    fun placeDropsOutOfRangeAndUnselectedBindings() {
        val a = show("a")
        val b = show("b")
        val placed = DialPolicy.placeSlots(
            shows = listOf(a, b),
            selectedIds = listOf("a"),
            existingBindings = mapOf("a" to 200f, "b" to 99.4f)
        )
        assertEquals(setOf("a"), placed.keys)
        val fa = placed.getValue("a")
        assertTrue(fa >= PresetCatalog.MIN_FREQ && fa <= PresetCatalog.MAX_FREQ)
        assertFalse(placed.containsKey("b"))
    }

    @Test
    fun placeHonoursContextZoneForNewShow() {
        val fresh = show(
            "design",
            categoryTag = "design",
            episodes = listOf(ep("d0", publishedAt = now - hour, firstSeenAt = now - hour))
        )
        val placed = DialPolicy.placeSlots(listOf(fresh), listOf("design"), emptyMap())
        // design 属 92.5–98.0 语境区间
        val f = placed.getValue("design")
        assertTrue(f in 92.5f..98.0f)
    }

    @Test
    fun planOnlyKeepsEligibleShows() {
        val fresh = show("fresh", episodes = listOf(ep("f0", publishedAt = now - hour, firstSeenAt = now - hour)))
        val stale = show("stale", episodes = listOf(ep("s0", publishedAt = now - 20 * day, firstSeenAt = now - 20 * day)))
        val plan = DialPolicy.plan(
            shows = listOf(fresh, stale),
            progress = emptyMap(),
            progressUpdatedAt = emptyMap(),
            activeShowId = null,
            nowMillis = now,
            existingBindings = mapOf("fresh" to 97.6f, "stale" to 99.4f)
        )
        assertEquals(setOf("fresh"), plan.keys)
        assertEquals(97.6f, plan.getValue("fresh"), 0.0001f)
    }

    @Test
    fun duplicateSubscriptionOfSameFeedOccupiesOnlyOneSlot() {
        val first = show("a-first", episodes = listOf(ep("a0", publishedAt = now - hour, firstSeenAt = now - hour)))
        val dup = show("a-dup", episodes = listOf(ep("a1", publishedAt = now - hour, firstSeenAt = now - hour)))
            .copy(feedUrl = "http://www.example.invalid/a-first.xml/")
        val plan = DialPolicy.plan(
            shows = listOf(first, dup),
            progress = emptyMap(),
            progressUpdatedAt = emptyMap(),
            activeShowId = null,
            nowMillis = now,
            existingBindings = mapOf("a-first" to 97.6f, "a-dup" to 95.2f)
        )
        assertEquals(setOf("a-first"), plan.keys)
        assertEquals(97.6f, plan.getValue("a-first"), 0.0001f)
    }

    @Test
    fun planIsStableWhenCalledRepeatedly() {
        val shows = (0 until 5).map { i ->
            show("s$i", episodes = listOf(ep("s$i-ep", publishedAt = now - i * hour, firstSeenAt = now - i * hour)))
        }
        val first = DialPolicy.plan(shows, emptyMap(), emptyMap(), null, now, emptyMap())
        val second = DialPolicy.plan(shows, emptyMap(), emptyMap(), null, now, first)
        assertEquals(first, second)
    }
}
