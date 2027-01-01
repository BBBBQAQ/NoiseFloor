package com.bbbbqaq.noisefloor.ui.screen

import com.bbbbqaq.noisefloor.data.BandSlot
import com.bbbbqaq.noisefloor.data.BookmarkItem
import com.bbbbqaq.noisefloor.data.DialSlot
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.PresetCatalog
import kotlin.math.abs

// 从 TunerScreen.kt 抽出的纯逻辑层：只做数值/集合推导，不触碰 Compose 状态，便于 JVM 单测穷举边界。
// 所有函数与 TunerScreen 内的调频语义一一对应（正片增益、底噪、刻度进度、顺位续播、松手吸附等）。

/** smoothstep 缓动：渗入区与底噪都按它做 S 形过渡 */
internal fun smoothstep(t: Float): Float = t * t * (3f - 2f * t)

/** 邻台距离 d = |f - f_station|（MHz）；没有任何台位时给 2.0f 作为「空白区」哨兵值 */
internal fun nearestSlotDistance(slots: List<DialSlot>, frequency: Float): Float =
    slots.minOfOrNull { abs(it.frequency - frequency) } ?: 2.0f

/**
 * 正片增益：锁频区 1.0；渗入区 smoothstep 0.35→1.0；空白区 0（仅底噪/偶遇切片）；
 * 漫游态（[roaming] = true）恒为 1.0，不受频点距离影响。
 */
internal fun stationGainFor(roaming: Boolean, nearestDistance: Float): Float = when {
    roaming -> 1f
    nearestDistance <= PresetCatalog.LOCK_RADIUS -> 1f
    nearestDistance <= PresetCatalog.BLEED_RADIUS -> {
        val t = (nearestDistance - PresetCatalog.LOCK_RADIUS) /
            (PresetCatalog.BLEED_RADIUS - PresetCatalog.LOCK_RADIUS)
        1f - 0.65f * smoothstep(t)
    }
    else -> 0f
}

/**
 * 调频底噪目标音量（0..1，不含总音量系数）：
 * 漫游 0.05；缓冲期且有信号 0.06；锁频区严格 0；渗入区 smoothstep 0→0.14；空白区 0.14。
 */
internal fun staticNoiseLevelFor(
    roaming: Boolean,
    buffering: Boolean,
    hasSignal: Boolean,
    nearestDistance: Float
): Float = when {
    roaming -> 0.05f
    buffering && hasSignal -> 0.06f
    nearestDistance <= PresetCatalog.LOCK_RADIUS -> 0f
    nearestDistance <= PresetCatalog.BLEED_RADIUS -> {
        val t = (nearestDistance - PresetCatalog.LOCK_RADIUS) /
            (PresetCatalog.BLEED_RADIUS - PresetCatalog.LOCK_RADIUS)
        0.14f * smoothstep(t)
    }
    else -> 0.14f
}

/**
 * 各节目「正在听且听到一半」的单集进度（showId → 0..1）：
 * 在每个节目里取进度位于 (0, duration) 且最近收听的单集，供刻度圆点外画进度弧。
 */
internal fun bandListenProgressFor(
    shows: List<PodcastShow>,
    positions: Map<String, Int>,
    updatedAt: Map<String, Long>
): Map<String, Float> = shows.mapNotNull { sh ->
    val partial = sh.episodes.filter { ep ->
        val pos = positions[ep.id] ?: ep.initialPositionSec
        ep.durationSec > 0 && pos > 0 && pos < ep.durationSec
    }
    val best = partial.maxByOrNull { updatedAt[it.id] ?: 0L } ?: return@mapNotNull null
    val pos = positions[best.id] ?: best.initialPositionSec
    sh.id to (pos.toFloat() / best.durationSec.toFloat()).coerceIn(0f, 1f)
}.toMap()

/** 把在听进度并入台位：进度为 0 的台位保持原样（刻度只画圆点） */
internal fun podcastDisplaySlotsFor(
    slots: List<BandSlot>,
    progress: Map<String, Float>
): List<BandSlot> = slots.map { slot ->
    val p = progress[slot.show.id] ?: 0f
    if (p > 0f) slot.copy(listenProgress = p) else slot
}

/** 节目当前单集：优先用户点选覆盖（[overrideId]），其次节目首集（最新/未听） */
internal fun resolveActiveEpisode(show: PodcastShow?, overrideId: String?): PodcastEpisode? {
    if (show == null) return null
    if (show.episodes.isEmpty()) return null
    return show.episodes.firstOrNull { it.id == overrideId } ?: show.episodes.first()
}

/** 同节目里 [currentId] 之后的第一集（不要求未听）；找不到当前集或已是最后一集时返回 null */
internal fun nextEpisodeAfter(episodes: List<PodcastEpisode>, currentId: String?): PodcastEpisode? {
    val idx = episodes.indexOfFirst { it.id == currentId }
    if (idx < 0) return null
    return episodes.drop(idx + 1).firstOrNull()
}

/** 同节目里 [currentId] 之后的第一集未听单集（自然播完的顺位续播） */
internal fun nextUnplayedEpisodeAfter(
    episodes: List<PodcastEpisode>,
    currentId: String?
): PodcastEpisode? {
    val idx = episodes.indexOfFirst { it.id == currentId }
    if (idx < 0) return null
    return episodes.drop(idx + 1).firstOrNull { it.isUnplayed }
}

/** 同节目是否还有后续单集：决定错误条是否出现「下一集」胶囊 */
internal fun hasFollowingEpisode(episodes: List<PodcastEpisode>, currentId: String?): Boolean =
    nextEpisodeAfter(episodes, currentId) != null

/** 松手吸附目标：SNAP_RADIUS 内最近的台位频点，否则 null（保持原频点不吸附） */
internal fun snapTargetFrequency(slots: List<DialSlot>, frequency: Float): Float? =
    slots.filter { abs(it.frequency - frequency) <= PresetCatalog.SNAP_RADIUS }
        .minByOrNull { abs(it.frequency - frequency) }
        ?.frequency

/** 书签在进度条上的比例（0..1）：时长为 0 时按 1 兜底避免除零 */
internal fun bookmarkRatiosFor(bookmarks: List<BookmarkItem>, durationSec: Int): List<Float> {
    val denom = durationSec.coerceAtLeast(1).toFloat()
    return bookmarks.map { (it.positionSec / denom).coerceIn(0f, 1f) }
}

/** 当前播放位置附近（±3s）是否已有书签：决定书签键是添加还是移除 */
internal fun hasBookmarkNearby(bookmarks: List<BookmarkItem>, positionSec: Int): Boolean =
    bookmarks.any { abs(it.positionSec - positionSec) <= 3 }
