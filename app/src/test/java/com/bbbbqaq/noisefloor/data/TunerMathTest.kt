package com.bbbbqaq.noisefloor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 展示格式与频点分配（纯 Kotlin）：formatTime / formatFreq / formatChannel / formatSpeed / PresetCatalog */
class TunerMathTest {

    private fun episode(id: String, durationSec: Int = 600, unplayed: Boolean = true) = PodcastEpisode(
        id = id,
        episodeLabel = "第1期",
        title = "标题",
        durationSec = durationSec,
        initialPositionSec = 0,
        publishedLabel = "刚刚",
        summary = "",
        showNotes = "",
        isUnplayed = unplayed
    )

    private fun show(
        id: String,
        hasNewUpdate: Boolean = false,
        unplayed: Boolean = true,
        durations: List<Int> = listOf(600)
    ) = PodcastShow(
        id = id,
        showName = id,
        host = "主播",
        category = "对话",
        categoryTag = "talk",
        isQueued = false,
        hasNewUpdate = hasNewUpdate,
        episodes = durations.mapIndexed { i, d -> episode("$id-ep$i", d, unplayed) }
    )

    // —— 展示格式 ——

    @Test
    fun `formatTime clamps negatives and pads minutes and seconds`() {
        assertEquals("00:00", formatTime(0))
        assertEquals("00:00", formatTime(-5))
        assertEquals("01:05", formatTime(65))
        assertEquals("59:59", formatTime(3599))
        assertEquals("60:00", formatTime(3600))
    }

    @Test
    fun `formatFreq clamps to band and prints one decimal`() {
        assertEquals("97.6", formatFreq(97.6f))
        assertEquals("88.0", formatFreq(88.0f))
        assertEquals("88.0", formatFreq(50f))
        assertEquals("108.0", formatFreq(120f))
    }

    @Test
    fun `formatChannel maps band start to channel 01_0 and end to 11_0`() {
        assertEquals("01.0", formatChannel(88.0f))
        assertEquals("06.0", formatChannel(98.0f))
        assertEquals("11.0", formatChannel(108.0f))
        assertEquals("01.0", formatChannel(10.0f))
        assertEquals("11.0", formatChannel(200.0f))
    }

    @Test
    fun `formatSpeed uses named presets and falls back to two decimals`() {
        assertEquals("0.8×", formatSpeed(0.8f))
        assertEquals("1.0×", formatSpeed(1.0f))
        assertEquals("1.25×", formatSpeed(1.25f))
        assertEquals("1.5×", formatSpeed(1.5f))
        assertEquals("2.0×", formatSpeed(2.0f))
        assertEquals("1.30×", formatSpeed(1.3f))
    }

    // —— 节目派生属性 ——

    @Test
    fun `avgDurationMin rounds average of episode durations`() {
        assertEquals(0, show("s", durations = emptyList()).avgDurationMin)
        assertEquals(10, show("s", durations = listOf(600)).avgDurationMin)
        // (600 + 300) / 2 = 450s = 7.5 分钟 → 四舍五入 8
        assertEquals(8, show("s", durations = listOf(600, 300)).avgDurationMin)
    }

    @Test
    fun `hasUnplayed is true on new flag or any unplayed episode`() {
        assertTrue(show("s", hasNewUpdate = true, unplayed = false).hasUnplayed)
        assertTrue(show("s", hasNewUpdate = false, unplayed = true).hasUnplayed)
        assertEquals(false, show("s", hasNewUpdate = false, unplayed = false).hasUnplayed)
    }

    // —— 频段槽位 ——

    @Test
    fun `FM band keeps only bound shows sorted by frequency`() {
        val shows = listOf(show("s1"), show("s2"), show("s3"))
        val slots = PresetCatalog.buildSlotsForBand(
            TunerBand.FM, shows, mapOf("s2" to 99.4f, "s1" to 92.0f)
        )
        assertEquals(listOf("s1", "s2"), slots.map { it.show.id })
        assertEquals(listOf(92.0f, 99.4f), slots.map { it.frequency })
    }

    @Test
    fun `AM band picks new or unplayed shows with new ones first`() {
        val shows = listOf(
            show("old", hasNewUpdate = false, unplayed = true),
            show("fresh", hasNewUpdate = true, unplayed = true),
            show("read", hasNewUpdate = false, unplayed = false)
        )
        val slots = PresetCatalog.buildSlotsForBand(TunerBand.AM, shows, emptyMap())
        assertEquals(listOf("fresh", "old"), slots.map { it.show.id })
        assertTrue(slots.all { it.frequency in PresetCatalog.MIN_FREQ..PresetCatalog.MAX_FREQ })
        slots.forEach { slot ->
            // 频点应落在 0.2 MHz 步进的网格上（浮点比较用比值四舍五入判定）
            val steps = slot.frequency / PresetCatalog.STEP_FREQ
            assertTrue("${slot.frequency} 不在 ${PresetCatalog.STEP_FREQ} 步进上", kotlin.math.abs(steps - Math.round(steps)) < 0.001f)
        }
    }

    @Test
    fun `AM band with single show places it at 98_0`() {
        val slots = PresetCatalog.buildSlotsForBand(TunerBand.AM, listOf(show("only", hasNewUpdate = true)), emptyMap())
        assertEquals(1, slots.size)
        assertEquals(98.0f, slots[0].frequency, 0.0001f)
    }

    @Test
    fun `SW band is empty when every show is bound`() {
        val shows = listOf(show("s1"), show("s2"))
        val slots = PresetCatalog.buildSlotsForBand(TunerBand.SW, shows, mapOf("s1" to 90f, "s2" to 95f))
        assertTrue(slots.isEmpty())
    }

    @Test
    fun `SW band samples 6 to 8 unbound shows deterministically per seed`() {
        val shows = (1..12).map { show("s$it") }
        val a = PresetCatalog.buildSlotsForBand(TunerBand.SW, shows, emptyMap(), roamSeed = 3)
        val b = PresetCatalog.buildSlotsForBand(TunerBand.SW, shows, emptyMap(), roamSeed = 3)
        assertEquals(a.map { it.show.id }, b.map { it.show.id })
        assertTrue("抽取数量应在 6..8 之间，实际 ${a.size}", a.size in 6..8)
        assertTrue(a.all { it.frequency in PresetCatalog.MIN_FREQ..PresetCatalog.MAX_FREQ })
        assertTrue(a.zipWithNext().all { (x, y) -> x.frequency <= y.frequency })
    }

    @Test
    fun `findLockedSlot locks within radius boundary and rejects outside`() {
        val slots = PresetCatalog.buildSlotsForBand(
            TunerBand.FM, listOf(show("a"), show("b")), mapOf("a" to 97.6f, "b" to 99.4f)
        )
        assertEquals("a", PresetCatalog.findLockedSlot(slots, 97.7f)?.show?.id)
        assertNull(PresetCatalog.findLockedSlot(slots, 98.5f))
        assertNull(PresetCatalog.findLockedSlot(emptyList<BandSlot>(), 98.5f))
        assertNotNull(PresetCatalog.findLockedSlot(slots, 99.4f))
    }
}
