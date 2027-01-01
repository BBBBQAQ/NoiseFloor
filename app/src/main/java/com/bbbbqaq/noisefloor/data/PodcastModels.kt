package com.bbbbqaq.noisefloor.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** 首页双模式：播客订阅收听 / 调频FM无线广播 */
enum class AppMode(val shortLabel: String, val englishLabel: String) {
    PODCAST("播客", "Podcast"),
    RADIO("调频", "FM")
}

/** 表盘通用槽位：播客频点与无线广播电台共用同一套刻度绘制 */
interface DialSlot {
    val frequency: Float
    val isUnplayed: Boolean get() = true
    /** 0..1：该台位存在「正在听」的半听内容时给出收听进度；0 表示没有在听（刻度不画进度环） */
    val listenProgress: Float get() = 0f
}

enum class TunerBand(
    val shortCode: String,
    val badgeLabel: String,
    val description: String
) {
    FM(
        shortCode = "FM",
        badgeLabel = "FM 本周",
        description = "本周有更新 / 正在听的自动上表盘"
    ),
    AM(
        shortCode = "AM",
        badgeLabel = "AM 更新",
        description = "有新更或未听的，临时排上刻度"
    ),
    SW(
        shortCode = "SW",
        badgeLabel = "SW 漫游",
        description = "没存频点的长尾，每次抽一批"
    )
}

enum class LeftKnobRole(val label: String, val displayTitle: String) {
    VOLUME("VOLUME", "音量"),
    SLEEP_TIMER("TIMER", "睡眠定时"),
    SCRUB("FINE", "精细进度")
}

data class EpisodeChapter(
    val title: String,
    val startSec: Int
)

data class PodcastEpisode(
    val id: String,
    val episodeLabel: String,
    val title: String,
    val durationSec: Int,
    val initialPositionSec: Int = 0,
    val publishedLabel: String,
    val summary: String,
    val showNotes: String,
    val chapters: List<EpisodeChapter> = emptyList(),
    val isUnplayed: Boolean = true,
    /** 真实音频直链（RSS <enclosure>）；null 时使用本地合成演示音源 */
    val audioUrl: String? = null,
    /** 单集封面（RSS item 级 itunes:image）；null 时展示回退到所属节目的 artworkUrl */
    val artworkUrl: String? = null,
    /** 单集发布时间（RSS pubDate，毫秒）；null 表示源未提供 */
    val publishedAt: Long? = null,
    /** 应用首次收录该单集的时间（毫秒）；0 表示旧数据未记录 */
    val firstSeenAt: Long = 0L
)

data class PodcastShow(
    val id: String,
    val showName: String,
    val host: String,
    val category: String,
    /** 语境标签（morning / design / tech / story / night …），供 FrequencyAllocator 自动落位 */
    val categoryTag: String,
    val isQueued: Boolean = false,
    val hasNewUpdate: Boolean = false,
    val episodes: List<PodcastEpisode>,
    /** RSS 订阅源地址；null 表示内置节目 */
    val feedUrl: String? = null,
    /** 节目封面地址（RSS itunes:image 或 Apple 目录封面）；null 时用单字色块兜底 */
    val artworkUrl: String? = null,
    /** 节目简介（RSS channel description / 目录简介） */
    val summary: String = "",
    /** 加入待听队列的时间戳（毫秒），用于持久化后保持队列顺序 */
    val queueAddedAt: Long = 0L,
    /** 订阅该节目的时间戳（毫秒），与单集 firstSeenAt 配合判定「订阅后新出现的单集」 */
    val addedAt: Long = 0L
) {
    val activeEpisode: PodcastEpisode
        get() = episodes.first()

    /** 平均单集时长（分钟），从真实单集时长推导，避免双份状态不同步 */
    val avgDurationMin: Int
        get() = if (episodes.isEmpty()) 0
        else (episodes.sumOf { it.durationSec } / 60.0 / episodes.size).roundToInt()

    /** 是否存在未听内容：新更标记或任意未听单集 */
    val hasUnplayed: Boolean
        get() = hasNewUpdate || episodes.any { it.isUnplayed }
}

data class BookmarkItem(
    val id: String = UUID.randomUUID().toString(),
    val showId: String,
    val episodeId: String,
    val stationFrequency: Float?,
    val showName: String,
    val episodeTitle: String,
    val positionSec: Int,
    val note: String = ""
)

data class PlayerSettings(
    val hapticsEnabled: Boolean = true,
    val clickSoundEnabled: Boolean = true,
    val fmStaticEnabled: Boolean = false,
    val skipSilenceEnabled: Boolean = false,
    val voiceBoostEnabled: Boolean = false,
    val autoDownloadEnabled: Boolean = false,
    val rememberSpeedPerShow: Boolean = true,
    val emptyBandRoamingEnabled: Boolean = true,
    val darkThemeEnabled: Boolean = false,
    val leftKnobRole: LeftKnobRole = LeftKnobRole.VOLUME,
    val sleepTimerMinutes: Int? = null,
    /** 睡眠定时的到点时间戳（毫秒）；为 null 表示未开启。到点后由首页实际暂停播放并清空 */
    val sleepTimerEndsAt: Long? = null,
    /** 各节目记住的倍速下标（showId -> PresetCatalog.speeds 下标），受「按节目记倍速」开关控制 */
    val speedByShow: Map<String, Int> = emptyMap()
)

data class BandSlot(
    override val frequency: Float,
    val show: PodcastShow,
    val episode: PodcastEpisode,
    override val listenProgress: Float = 0f
) : DialSlot {
    override val isUnplayed: Boolean get() = show.hasNewUpdate || episode.isUnplayed
}

object PresetCatalog {
    const val MIN_FREQ = 88.0f
    const val MAX_FREQ = 108.0f
    const val FREQ_SPAN = MAX_FREQ - MIN_FREQ
    const val STEP_FREQ = 0.2f
    /** 锁频区：d <= 0.15 MHz 时正片纯净、底噪严格为 0 */
    const val LOCK_RADIUS = 0.15f
    /** 渗入区上界：0.15 < d <= 0.85 MHz */
    const val BLEED_RADIUS = 0.85f
    /** 松手磁吸半径（仅用于释放时的吸附，不改变锁频判定） */
    const val SNAP_RADIUS = 0.52f

    val speeds = listOf(0.8f, 1.0f, 1.25f, 1.5f, 2.0f)
    val sleepOptions = listOf(null, 15, 30, 45, 60)

    fun buildSlotsForBand(
        band: TunerBand,
        shows: List<PodcastShow>,
        customBindings: Map<String, Float>,
        roamSeed: Int = 1
    ): List<BandSlot> {
        return when (band) {
            // FM 本周：由 DialPolicy 自动选出的节目（本周有更新 / 正在听 / 当前锁定）按固定频点铺在刻度上
            TunerBand.FM -> shows.mapNotNull { show ->
                customBindings[show.id]?.let { freq -> BandSlot(freq, show, show.activeEpisode) }
            }.sortedBy { it.frequency }

            // AM 更新：最近 7 天新更 + 待听队列，按动态刻度铺开
            TunerBand.AM -> distributeAcrossScale(
                shows.filter { it.hasNewUpdate || it.activeEpisode.isUnplayed }
                    .sortedByDescending { it.hasNewUpdate }
                    .take(10)
            )

            // SW 漫游：从未存入频点的长尾订阅中随机抽取 6–8 档铺入刻度
            TunerBand.SW -> {
                val longTail = shows.filter { show -> customBindings[show.id] == null }
                if (longTail.isEmpty()) emptyList()
                else {
                    val pool = longTail.shuffled(Random(roamSeed * 7919 + 13))
                    val count = if (pool.size <= 6) pool.size
                    else 6 + Random(roamSeed * 104729 + 7).nextInt(3)
                    distributeAcrossScale(pool.take(count.coerceAtMost(8)))
                }
            }
        }
    }

    private fun distributeAcrossScale(shows: List<PodcastShow>): List<BandSlot> {
        if (shows.isEmpty()) return emptyList()
        if (shows.size == 1) return listOf(BandSlot(98.0f, shows.first(), shows.first().activeEpisode))
        val minP = 90.0f
        val maxP = 106.0f
        val step = (maxP - minP) / (shows.size - 1)
        return shows.mapIndexed { idx, show ->
            val snapped = ((minP + idx * step) / STEP_FREQ).roundToInt() * STEP_FREQ
            BandSlot(snapped.coerceIn(MIN_FREQ, MAX_FREQ), show, show.activeEpisode)
        }
    }

    fun <T : DialSlot> findLockedSlot(
        slots: List<T>,
        frequency: Float,
        radius: Float = LOCK_RADIUS
    ): T? {
        return slots
            .minByOrNull { abs(it.frequency - frequency) }
            ?.takeIf { abs(it.frequency - frequency) <= radius }
    }
}

fun formatTime(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun formatFreq(freq: Float): String {
    return String.format(Locale.US, "%.1f", freq.coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ))
}

/**
 * 播客模式的频道读数：把表盘频点折算成频道号（88.0→01.0，108.0→11.0）。
 * 频道是纯展示层概念，内部坐标、落位与存储仍用频点。
 */
fun formatChannel(freq: Float): String {
    val ch = (freq.coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ) - PresetCatalog.MIN_FREQ) / 2f + 1f
    return String.format(Locale.US, "%04.1f", ch)
}

fun formatSpeed(speed: Float): String {
    return when {
        abs(speed - 1.0f) < 0.01f -> "1.0×"
        abs(speed - 2.0f) < 0.01f -> "2.0×"
        abs(speed - 1.5f) < 0.01f -> "1.5×"
        abs(speed - 1.25f) < 0.01f -> "1.25×"
        abs(speed - 0.8f) < 0.01f -> "0.8×"
        else -> String.format(Locale.US, "%.2f×", speed)
    }
}

private val relativeAgeRegex = Regex("""(\d+)\s*(分钟|小时|天|周)前""")

/**
 * 把 [PodcastEpisode.publishedLabel] 的相对时间换算成距今年龄（分钟），越小越新。
 * 无法识别的一律排在最后；RSS 无日期时的「RSS 新更」视为刚刚更新。
 */
fun publishedAgeMinutes(label: String, nowMillis: Long): Long {
    val text = label.trim()
    if (text.isEmpty()) return Long.MAX_VALUE / 4
    relativeAgeRegex.find(text)?.let { match ->
        val n = match.groupValues[1].toLongOrNull() ?: return Long.MAX_VALUE / 4
        val unitMinutes = when (match.groupValues[2]) {
            "分钟" -> 1L
            "小时" -> 60L
            "天" -> 1_440L
            "周" -> 10_080L
            else -> return Long.MAX_VALUE / 4
        }
        return n * unitMinutes
    }
    return when (text) {
        "刚刚", "RSS 新更" -> 0L
        "昨天" -> 1_440L
        "前天" -> 2_880L
        "上周" -> 10_080L
        else -> {
            val parsed = runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(text)?.time
            }.getOrNull()
            if (parsed != null) ((nowMillis - parsed) / 60_000L).coerceAtLeast(0L)
            else Long.MAX_VALUE / 4
        }
    }
}

/** 旧数据没有发布时间戳时，用相对文案反推发布时间；无法识别返回 null */
fun publishedAtFromLabel(label: String, nowMillis: Long): Long? {
    val age = publishedAgeMinutes(label, nowMillis)
    return if (age >= Long.MAX_VALUE / 8) null else (nowMillis - age * 60_000L).coerceAtLeast(0L)
}
