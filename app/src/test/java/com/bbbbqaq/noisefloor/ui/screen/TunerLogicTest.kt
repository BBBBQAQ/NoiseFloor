package com.bbbbqaq.noisefloor.ui.screen

import com.bbbbqaq.noisefloor.data.BandSlot
import com.bbbbqaq.noisefloor.data.BookmarkItem
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.PresetCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 调频/播客首页的纯逻辑层（TunerLogic.kt）：增益、底噪、在听进度、顺位续播、松手吸附等 */
class TunerLogicTest {

    private fun ep(
        id: String,
        durationSec: Int = 600,
        unplayed: Boolean = true,
        initialPositionSec: Int = 0
    ) = PodcastEpisode(
        id = id,
        episodeLabel = "第1期",
        title = id,
        durationSec = durationSec,
        initialPositionSec = initialPositionSec,
        publishedLabel = "刚刚",
        summary = "",
        showNotes = "",
        isUnplayed = unplayed
    )

    private fun show(id: String, episodes: List<PodcastEpisode>) = PodcastShow(
        id = id,
        showName = id,
        host = "主播",
        category = "对话",
        categoryTag = "talk",
        episodes = episodes
    )

    // —— 邻台距离与增益 ——

    @Test
    fun `nearestSlotDistance returns sentinel when no slots`() {
        assertEquals(2.0f, nearestSlotDistance(emptyList(), 98.0f), 0.0001f)
    }

    @Test
    fun `nearestSlotDistance picks closest slot on both sides`() {
        val slots = listOf(
            BandSlot(97.6f, show("a", listOf(ep("a1"))), ep("a1")),
            BandSlot(99.4f, show("b", listOf(ep("b1"))), ep("b1"))
        )
        assertEquals(0.4f, nearestSlotDistance(slots, 98.0f), 0.0001f)
        assertEquals(0.2f, nearestSlotDistance(slots, 99.6f), 0.0001f)
        assertEquals(1.6f, nearestSlotDistance(slots, 101.0f), 0.0001f)
    }

    @Test
    fun `stationGainFor is unity inside lock zone and during roaming`() {
        assertEquals(1f, stationGainFor(roaming = true, nearestDistance = 5f), 0.0001f)
        assertEquals(1f, stationGainFor(roaming = false, nearestDistance = 0f), 0.0001f)
        assertEquals(1f, stationGainFor(false, PresetCatalog.LOCK_RADIUS), 0.0001f)
    }

    @Test
    fun `stationGainFor follows smoothstep through bleed zone and drops to zero outside`() {
        // 渗入区中点：t = 0.5 → smoothstep = 0.5 → 1 - 0.65 * 0.5 = 0.675
        assertEquals(0.675f, stationGainFor(false, 0.5f), 0.0005f)
        // 渗入区上界：t = 1 → 0.35
        assertEquals(0.35f, stationGainFor(false, PresetCatalog.BLEED_RADIUS), 0.0005f)
        // 刚越过渗入区：0
        assertEquals(0f, stationGainFor(false, PresetCatalog.BLEED_RADIUS + 0.01f), 0.0001f)
        // 渗入区内增益随距离单调递减
        assertTrue(stationGainFor(false, 0.3f) > stationGainFor(false, 0.6f))
    }

    // —— 底噪 ——

    @Test
    fun `staticNoiseLevelFor handles roaming buffering and lock zone`() {
        assertEquals(0.05f, staticNoiseLevelFor(roaming = true, buffering = false, hasSignal = false, nearestDistance = 5f), 0.0001f)
        // 缓冲期且有信号：即使空白频段也只垫 0.06
        assertEquals(0.06f, staticNoiseLevelFor(false, buffering = true, hasSignal = true, nearestDistance = 5f), 0.0001f)
        // 缓冲期但没有信号（如播客空台）：按距离规则走，空白区仍是 0.14
        assertEquals(0.14f, staticNoiseLevelFor(false, buffering = true, hasSignal = false, nearestDistance = 5f), 0.0001f)
        // 锁频区：READY 后严格 0
        assertEquals(0f, staticNoiseLevelFor(false, buffering = false, hasSignal = true, nearestDistance = 0.1f), 0.0001f)
        // 缓冲期优先于锁频判定：起播/换台加载中允许垫 0.06，出声即回落 0
        assertEquals(0.06f, staticNoiseLevelFor(false, buffering = true, hasSignal = true, nearestDistance = 0.1f), 0.0001f)
    }

    @Test
    fun `staticNoiseLevelFor ramps through bleed zone to full static`() {
        assertEquals(0.14f, staticNoiseLevelFor(false, false, true, PresetCatalog.BLEED_RADIUS), 0.0005f)
        assertEquals(0.14f, staticNoiseLevelFor(false, false, true, 3f), 0.0001f)
        assertEquals(0.07f, staticNoiseLevelFor(false, false, true, 0.5f), 0.0005f)
    }

    // —— 在听进度 ——

    @Test
    fun `bandListenProgressFor picks most recently updated partial episode per show`() {
        val s = show(
            "a",
            listOf(
                ep("a1", durationSec = 600),
                ep("a2", durationSec = 400),
                ep("a3", durationSec = 500)
            )
        )
        val progress = bandListenProgressFor(
            shows = listOf(s),
            positions = mapOf("a1" to 300, "a2" to 100, "a3" to 0),
            updatedAt = mapOf("a1" to 10L, "a2" to 20L, "a3" to 99L)
        )
        // a2 最近收听且在听一半：100/400 = 0.25；a3 进度为 0 不算「在听」
        assertEquals(mapOf("a" to 0.25f), progress)
    }

    @Test
    fun `bandListenProgressFor ignores finished unstarted and zero-duration episodes`() {
        val s = show(
            "a",
            listOf(
                ep("done", durationSec = 600),
                ep("zero", durationSec = 0),
                ep("fresh", durationSec = 300)
            )
        )
        val progress = bandListenProgressFor(
            shows = listOf(s),
            positions = mapOf("done" to 600, "zero" to 10, "fresh" to 0),
            updatedAt = mapOf("done" to 99L, "zero" to 99L, "fresh" to 99L)
        )
        assertTrue(progress.isEmpty())
    }

    @Test
    fun `bandListenProgressFor falls back to episode initial position`() {
        val s = show("a", listOf(ep("a1", durationSec = 200, initialPositionSec = 50)))
        val progress = bandListenProgressFor(listOf(s), emptyMap(), emptyMap())
        assertEquals(mapOf("a" to 0.25f), progress)
    }

    @Test
    fun `bandListenProgressFor ignores positions beyond episode duration`() {
        // 时长被刷新缩短后旧进度可能越界：此时不算「在听一半」，不画进度环
        val s = show("a", listOf(ep("a1", durationSec = 200)))
        val progress = bandListenProgressFor(listOf(s), mapOf("a1" to 500), mapOf("a1" to 1L))
        assertTrue(progress.isEmpty())
    }

    @Test
    fun `podcastDisplaySlotsFor copies only slots with positive progress`() {
        val slots = listOf(
            BandSlot(97.6f, show("a", listOf(ep("a1"))), ep("a1")),
            BandSlot(99.4f, show("b", listOf(ep("b1"))), ep("b1"))
        )
        val out = podcastDisplaySlotsFor(slots, mapOf("a" to 0.4f))
        assertEquals(0.4f, out[0].listenProgress, 0.0001f)
        assertEquals(0f, out[1].listenProgress, 0.0001f)
        // 频点与节目顺序保持不变
        assertEquals(listOf(97.6f, 99.4f), out.map { it.frequency })
        assertEquals(listOf("a", "b"), out.map { it.show.id })
    }

    // —— 当前单集 ——

    @Test
    fun `resolveActiveEpisode prefers override then first episode`() {
        val s = show("a", listOf(ep("a1"), ep("a2"), ep("a3")))
        assertEquals("a1", resolveActiveEpisode(s, null)?.id)
        assertEquals("a2", resolveActiveEpisode(s, "a2")?.id)
        // 覆盖 id 已不在节目里（如刷新订阅后单集被移除）：回退到首集
        assertEquals("a1", resolveActiveEpisode(s, "gone")?.id)
    }

    @Test
    fun `resolveActiveEpisode returns null for missing show or empty episode list`() {
        assertNull(resolveActiveEpisode(null, "a1"))
        assertNull(resolveActiveEpisode(show("a", emptyList()), "a1"))
    }

    // —— 顺位续播 / 下一集 ——

    @Test
    fun `nextEpisodeAfter walks forward regardless of played state`() {
        val eps = listOf(ep("a1"), ep("a2", unplayed = false), ep("a3"))
        assertEquals("a2", nextEpisodeAfter(eps, "a1")?.id)
        assertEquals("a3", nextEpisodeAfter(eps, "a2")?.id)
        assertNull(nextEpisodeAfter(eps, "a3"))
        assertNull(nextEpisodeAfter(eps, "unknown"))
        assertNull(nextEpisodeAfter(eps, null))
    }

    @Test
    fun `nextUnplayedEpisodeAfter skips played episodes`() {
        val eps = listOf(
            ep("a1"),
            ep("a2", unplayed = false),
            ep("a3", unplayed = false),
            ep("a4")
        )
        assertEquals("a4", nextUnplayedEpisodeAfter(eps, "a1")?.id)
        assertNull(nextUnplayedEpisodeAfter(eps, "a4"))
        assertNull(nextUnplayedEpisodeAfter(eps, "unknown"))
    }

    @Test
    fun `hasFollowingEpisode drives the next-episode button in the error bar`() {
        val eps = listOf(ep("a1"), ep("a2"))
        assertTrue(hasFollowingEpisode(eps, "a1"))
        assertFalse(hasFollowingEpisode(eps, "a2"))
        assertFalse(hasFollowingEpisode(eps, "unknown"))
        assertFalse(hasFollowingEpisode(emptyList(), "a1"))
    }

    // —— 松手吸附 ——

    @Test
    fun `snapTargetFrequency returns nearest slot within snap radius`() {
        val slots = listOf(
            BandSlot(97.6f, show("a", listOf(ep("a1"))), ep("a1")),
            BandSlot(98.2f, show("b", listOf(ep("b1"))), ep("b1"))
        )
        // 97.8 距 97.6 为 0.2、距 98.2 为 0.4 → 吸到 97.6
        assertEquals(97.6f, snapTargetFrequency(slots, 97.8f))
        // 98.0 距 98.2 为 0.2、距 97.6 为 0.4 → 吸到 98.2
        assertEquals(98.2f, snapTargetFrequency(slots, 98.0f))
        // 超出 SNAP_RADIUS：不吸附
        assertNull(snapTargetFrequency(slots, 99.0f))
        assertNull(snapTargetFrequency(emptyList(), 98.0f))
    }

    // —— 书签 ——

    @Test
    fun `bookmarkRatiosFor scales positions and clamps`() {
        val marks = listOf(
            bookmark(0), bookmark(150), bookmark(600), bookmark(900)
        )
        assertEquals(listOf(0f, 0.25f, 1f, 1f), bookmarkRatiosFor(marks, 600))
    }

    @Test
    fun `bookmarkRatiosFor guards zero duration`() {
        assertEquals(listOf(1f), bookmarkRatiosFor(listOf(bookmark(5)), 0))
        assertTrue(bookmarkRatiosFor(emptyList(), 600).isEmpty())
    }

    @Test
    fun `hasBookmarkNearby uses inclusive three second window`() {
        val marks = listOf(bookmark(100))
        assertTrue(hasBookmarkNearby(marks, 97))
        assertTrue(hasBookmarkNearby(marks, 100))
        assertTrue(hasBookmarkNearby(marks, 103))
        assertFalse(hasBookmarkNearby(marks, 96))
        assertFalse(hasBookmarkNearby(marks, 104))
        assertFalse(hasBookmarkNearby(emptyList(), 100))
    }

    private fun bookmark(positionSec: Int) = BookmarkItem(
        id = "b-$positionSec",
        showId = "a",
        episodeId = "a1",
        stationFrequency = 97.6f,
        showName = "a",
        episodeTitle = "a1",
        positionSec = positionSec
    )
}
