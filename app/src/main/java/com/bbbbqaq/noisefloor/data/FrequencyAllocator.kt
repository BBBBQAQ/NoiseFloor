package com.bbbbqaq.noisefloor.data

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 频率语境分区自动落位（88.0 – 108.0 MHz）。
 *
 * 规则来源：新增订阅或未指定频点时，按分类标签 / 平均时长落入对应语境区间的空闲格位，
 * 步进 0.2 MHz，最小间距 >= 1.2 MHz；区间满位时向相邻区间寻找最近空位。
 * 纯函数，无副作用，便于单元测试与后续 Room 迁移复用。
 */
object FrequencyAllocator {

    private data class Zone(
        val min: Float,
        val max: Float,
        val center: Float,
        val tags: Set<String>
    )

    private val ZONES: List<Zone> = listOf(
        // 轻快 / 晨间 / 短资讯
        Zone(88.0f, 92.5f, 90.2f, setOf("morning", "news", "brief", "flash")),
        // 对话 / 科技 / 商业 / 设计（默认兜底区间）
        Zone(92.5f, 98.0f, 95.2f, setOf("design", "tech", "business", "talk", "interview")),
        // 故事 / 文化 / 深度长谈
        Zone(98.0f, 103.5f, 100.8f, setOf("story", "culture", "history", "book", "film", "longtalk", "documentary")),
        // 夜话 / 音乐 / 环境声 / 助眠
        Zone(103.5f, 108.0f, 105.8f, setOf("night", "music", "ambient", "sleep", "meditation"))
    )

    const val MIN_GAP_MHZ = 1.2f
    private const val STEP = PresetCatalog.STEP_FREQ
    private const val EPS = 0.001f

    /**
     * 为 [show] 分配一个空闲频点。
     *
     * @param existingShows 目录内全部节目（函数内部会排除 show 自身）
     * @param customBindings 唯一频点来源：showId → 已绑定的常听频点
     */
    fun allocate(
        show: PodcastShow,
        existingShows: List<PodcastShow>,
        customBindings: Map<String, Float> = emptyMap()
    ): Float {
        val occupied = existingShows
            .filter { it.id != show.id }
            .mapNotNull { sh -> customBindings[sh.id] }

        val primary = zoneIndexFor(show)
        val order = listOf(primary) + ZONES.indices
            .filter { it != primary }
            .sortedBy { abs(ZONES[it].center - ZONES[primary].center) }

        for (idx in order) {
            findSlot(ZONES[idx], occupied)?.let { return it }
        }
        // 极端兜底：整段 88–108 扫描
        return findSlot(Zone(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ, 98.0f, emptySet()), occupied)
            ?: 98.0f
    }

    /** 节目所属语境区间索引（0..3） */
    fun zoneIndexFor(show: PodcastShow): Int {
        val tag = show.categoryTag.lowercase()
        val byTag = ZONES.indexOfFirst { tag in it.tags }
        if (byTag >= 0) return byTag
        // 无标签命中：短节目优先落入晨间轻快区，其余按主力思考型节目兜底
        if (show.avgDurationMin in 1 until 25) return 0
        return 1
    }

    /** 给定频点所属的语境区间索引（用于调试与展示） */
    fun zoneIndexOfFrequency(freq: Float): Int {
        val idx = ZONES.indexOfFirst { freq >= it.min - EPS && freq <= it.max + EPS }
        return if (idx >= 0) idx else 1
    }

    private fun findSlot(zone: Zone, occupied: List<Float>): Float? {
        val startTick = (zone.min / STEP).roundToInt()
        val endTick = (zone.max / STEP).roundToInt()
        var best: Float? = null
        var bestDist = Float.MAX_VALUE
        for (tick in startTick..endTick) {
            val cand = tick * STEP
            if (occupied.any { abs(it - cand) < MIN_GAP_MHZ - EPS }) continue
            val dist = abs(cand - zone.center)
            if (dist < bestDist - EPS) {
                bestDist = dist
                best = cand
            }
        }
        return best
    }
}
