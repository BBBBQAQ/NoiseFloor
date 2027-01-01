package com.bbbbqaq.noisefloor.data

import kotlin.math.abs

/**
 * 播客表盘的「自动上表盘」规则（取代手动存入常听频段）：
 *  - 最近 7 天有更新：结合两者 —— 单集发布时间在 7 天内，且该集是订阅之后才收录的新单集
 *  - 正在听：存在听到一半（0 < 进度 < 时长）的单集
 *  - 当前锁定的节目：正在表盘上播放的节目不因窗口滚动而突然掉线
 * 其余订阅只留在播客库，点开即可播放（未上表盘时以漫游方式起播）。
 *
 * 已上表盘的节目沿用原频点不挪位；新入选的按语境分区自动落位，上限 [MAX_DIAL_SHOWS] 档。
 */
object DialPolicy {
    const val RECENT_WINDOW_MILLIS: Long = 7L * 24 * 60 * 60 * 1000
    const val MAX_DIAL_SHOWS: Int = 16
    /** 订阅与首集入库之间的时间抖动容忍（毫秒） */
    private const val SEEN_SLOP_MILLIS: Long = 60_000L
    private const val GAP_EPS: Float = 0.001f

    /**
     * 单集是否算「最近一周的新更」：
     *  1. 时间门槛：源提供了发布时间时，必须在 7 天内（无发布时间时只靠第 2 条判定）；
     *  2. 新出现门槛：应用首次收录该集的时间在 7 天内，且不早于节目订阅时间。
     */
    fun isFreshEpisode(episode: PodcastEpisode, showAddedAt: Long, nowMillis: Long): Boolean {
        val publishedOk = episode.publishedAt?.let { nowMillis - it <= RECENT_WINDOW_MILLIS } ?: true
        val seenAt = episode.firstSeenAt
        val seenOk = seenAt > 0L &&
            seenAt + SEEN_SLOP_MILLIS >= showAddedAt &&
            nowMillis - seenAt <= RECENT_WINDOW_MILLIS
        return publishedOk && seenOk
    }

    /** 节目最近一次「窗口内新更」的时间戳（取最新一集），没有则 null */
    fun freshestUpdateAt(show: PodcastShow, nowMillis: Long): Long? =
        show.episodes
            .filter { isFreshEpisode(it, show.addedAt, nowMillis) }
            .maxOfOrNull { it.publishedAt ?: it.firstSeenAt }

    /** 正在听得分：听到一半的单集里最近一次进度更新的时间；没有则为 null */
    fun inProgressAt(
        show: PodcastShow,
        progress: Map<String, Int>,
        progressUpdatedAt: Map<String, Long>
    ): Long? {
        var best: Long? = null
        for (ep in show.episodes) {
            val pos = progress[ep.id] ?: 0
            if (pos <= 0 || pos >= ep.durationSec) continue
            val at = progressUpdatedAt[ep.id] ?: 0L
            if (best == null || at > best) best = at
        }
        return best
    }

    /** 选出上表盘的节目 id（有序，前 [maxShows] 个）：当前锁定 > 正在听 > 本周更新；重复订阅同一订阅源只算一档 */
    fun selectShowIds(
        shows: List<PodcastShow>,
        progress: Map<String, Int>,
        progressUpdatedAt: Map<String, Long>,
        activeShowId: String?,
        nowMillis: Long,
        maxShows: Int = MAX_DIAL_SHOWS
    ): List<String> {
        // 重复订阅同一订阅源（地址写法不同）只保留一份，避免同一档节目占两个台位
        val uniqueShows = dedupeShows(shows)
        val chosen = LinkedHashSet<String>()
        if (activeShowId != null && uniqueShows.any { it.id == activeShowId }) chosen += activeShowId
        uniqueShows.mapNotNull { sh -> inProgressAt(sh, progress, progressUpdatedAt)?.let { sh.id to it } }
            .sortedByDescending { it.second }
            .forEach { chosen += it.first }
        uniqueShows.mapNotNull { sh -> freshestUpdateAt(sh, nowMillis)?.let { sh.id to it } }
            .sortedByDescending { it.second }
            .forEach { chosen += it.first }
        return chosen.take(maxShows)
    }

    /**
     * 落位：已上表盘且频点有效的保留原位；新入选的按语境分区找空位；
     * 不在入选集合里的频点一律收回（返回值只包含入选节目）。
     */
    fun placeSlots(
        shows: List<PodcastShow>,
        selectedIds: List<String>,
        existingBindings: Map<String, Float>
    ): Map<String, Float> {
        val uniqueShows = dedupeShows(shows)
        val selectedShows = selectedIds.mapNotNull { id -> uniqueShows.firstOrNull { it.id == id } }
        val placed = LinkedHashMap<String, Float>()
        // 先按频点升序保留已有落位，频点冲突时后一个重新分配，保证间距不小于 MIN_GAP_MHZ
        selectedShows
            .mapNotNull { sh ->
                existingBindings[sh.id]
                    ?.takeIf { it >= PresetCatalog.MIN_FREQ && it <= PresetCatalog.MAX_FREQ }
                    ?.let { sh to it }
            }
            .sortedBy { it.second }
            .forEach { (sh, freq) ->
                if (placed.values.none { abs(it - freq) < FrequencyAllocator.MIN_GAP_MHZ - GAP_EPS }) {
                    placed[sh.id] = freq
                }
            }
        for (sh in selectedShows) {
            if (placed.containsKey(sh.id)) continue
            placed[sh.id] = FrequencyAllocator.allocate(sh, selectedShows, placed)
        }
        return selectedIds.mapNotNull { id -> placed[id]?.let { id to it } }.toMap()
    }

    /** 一次算完：入选节目 + 落位（输入输出都是不可变映射，便于比较差异落库） */
    fun plan(
        shows: List<PodcastShow>,
        progress: Map<String, Int>,
        progressUpdatedAt: Map<String, Long>,
        activeShowId: String?,
        nowMillis: Long,
        existingBindings: Map<String, Float>,
        maxShows: Int = MAX_DIAL_SHOWS
    ): Map<String, Float> = placeSlots(
        shows = shows,
        selectedIds = selectShowIds(shows, progress, progressUpdatedAt, activeShowId, nowMillis, maxShows),
        existingBindings = existingBindings
    )
}
