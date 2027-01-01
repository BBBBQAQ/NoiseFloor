package com.bbbbqaq.noisefloor.data.backup

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import com.bbbbqaq.noisefloor.data.LeftKnobRole
import com.bbbbqaq.noisefloor.data.PlayerSettings
import com.bbbbqaq.noisefloor.data.radio.RadioStation

/**
 * 数据备份的数据模型（纯 Kotlin，不依赖 Android / Room）：
 * 一份备份就是「订阅节目 + 单集 + 频点 + 进度 + 书签 + 电台 + 设置」的完整快照，
 * 序列化后是单个 JSON 文件，便于用户放到网盘、发给自己或换机恢复。
 */

/** 导入方式：合并（保留本机，补入备份多出来的内容）或替换（清空本机，完全恢复为备份） */
enum class ImportMode { MERGE, REPLACE }

data class BackupDocument(
    val schemaVersion: Int = BackupCodec.SCHEMA_VERSION,
    val appVersion: String = "",
    val createdAt: Long = 0L,
    val snapshot: BackupSnapshot = BackupSnapshot(),
    /** null 表示这份备份不含设置（旧版本或手工删减） */
    val settings: BackupSettings? = null
)

data class BackupSnapshot(
    val shows: List<BackupShow> = emptyList(),
    val bindings: List<BackupBinding> = emptyList(),
    val progress: List<BackupProgress> = emptyList(),
    val bookmarks: List<BackupBookmark> = emptyList(),
    val radioStations: List<RadioStation> = emptyList()
)

data class BackupShow(
    val id: String,
    val showName: String,
    val host: String,
    val category: String,
    val categoryTag: String,
    val isQueued: Boolean = false,
    val queueAddedAt: Long = 0L,
    val hasNewUpdate: Boolean = false,
    val feedUrl: String? = null,
    val artworkUrl: String? = null,
    val summary: String = "",
    val sortOrder: Int = 1_000,
    val addedAt: Long = 0L,
    val episodes: List<BackupEpisode> = emptyList()
)

data class BackupEpisode(
    val id: String,
    val episodeLabel: String,
    val title: String,
    val durationSec: Int,
    val initialPositionSec: Int = 0,
    val publishedLabel: String = "",
    val summary: String = "",
    val showNotes: String = "",
    val chapters: List<EpisodeChapter> = emptyList(),
    val isUnplayed: Boolean = true,
    val audioUrl: String? = null,
    val artworkUrl: String? = null,
    val publishedAt: Long? = null,
    val firstSeenAt: Long = 0L,
    val sortOrder: Int = 0
)

data class BackupBinding(
    val showId: String,
    val frequency: Float,
    val updatedAt: Long = 0L
)

data class BackupProgress(
    val episodeId: String,
    val positionSec: Int,
    val updatedAt: Long = 0L
)

data class BackupBookmark(
    val id: String,
    val showId: String,
    val episodeId: String,
    val stationFrequency: Float? = null,
    val showName: String = "",
    val episodeTitle: String = "",
    val positionSec: Int = 0,
    val note: String = "",
    val createdAt: Long = 0L
)

/**
 * 设置快照：主题、触感、播放开关、左侧旋钮角色与各节目倍速。
 * 睡眠定时（倒计时）属于会话态，不写入备份也不被恢复。
 */
data class BackupSettings(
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
    val speedByShow: Map<String, Int> = emptyMap()
) {
    fun toPlayerSettings(): PlayerSettings = PlayerSettings(
        hapticsEnabled = hapticsEnabled,
        clickSoundEnabled = clickSoundEnabled,
        fmStaticEnabled = fmStaticEnabled,
        skipSilenceEnabled = skipSilenceEnabled,
        voiceBoostEnabled = voiceBoostEnabled,
        autoDownloadEnabled = autoDownloadEnabled,
        rememberSpeedPerShow = rememberSpeedPerShow,
        emptyBandRoamingEnabled = emptyBandRoamingEnabled,
        darkThemeEnabled = darkThemeEnabled,
        leftKnobRole = leftKnobRole,
        sleepTimerMinutes = null,
        sleepTimerEndsAt = null,
        speedByShow = speedByShow
    )

    companion object {
        fun from(settings: PlayerSettings): BackupSettings = BackupSettings(
            hapticsEnabled = settings.hapticsEnabled,
            clickSoundEnabled = settings.clickSoundEnabled,
            fmStaticEnabled = settings.fmStaticEnabled,
            skipSilenceEnabled = settings.skipSilenceEnabled,
            voiceBoostEnabled = settings.voiceBoostEnabled,
            autoDownloadEnabled = settings.autoDownloadEnabled,
            rememberSpeedPerShow = settings.rememberSpeedPerShow,
            emptyBandRoamingEnabled = settings.emptyBandRoamingEnabled,
            darkThemeEnabled = settings.darkThemeEnabled,
            leftKnobRole = settings.leftKnobRole,
            speedByShow = settings.speedByShow
        )
    }
}

/** 备份文件无法解析或版本不兼容时抛出，message 直接面向用户展示 */
class BackupFormatException(message: String) : Exception(message)

/** 导入结果摘要：用于操作完成后的反馈文案与确认弹窗 */
data class ImportSummary(
    val mode: ImportMode,
    /** 相比导入前新增的节目数 */
    val addedShows: Int,
    /** 合并模式：本机保留的既有节目数 */
    val keptShows: Int,
    /** 相比导入前新增的单集数 */
    val addedEpisodes: Int,
    /** 进度有变化的条数（新增或位置/时间戳不同） */
    val progressChanged: Int,
    /** 新增的书签数 */
    val addedBookmarks: Int,
    /** 新增的电台数 */
    val addedRadioStations: Int,
    /** 导入完成后的总数 */
    val totalShows: Int,
    val totalEpisodes: Int,
    val totalProgress: Int,
    val totalBookmarks: Int,
    val totalRadioStations: Int,
    /** 是否应用了备份里的设置（仅替换模式且备份含设置时为 true） */
    val settingsApplied: Boolean
)
