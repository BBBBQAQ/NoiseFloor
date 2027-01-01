package com.bbbbqaq.noisefloor.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room 实体：把界面状态拆成五类真实业务对象，避免「整个模型序列化成一坨 JSON」。
 *  - shows    : 订阅节目（含 RSS 源地址、预设频段/频点、待听标记与保序时间戳）
 *  - episodes : 单集（含真实音频直链 <enclosure>、章节 JSON）
 *  - bindings : 用户手动存入/改绑的频点（与节目预设解耦，解绑后仍保留订阅）
 *  - progress : 每集收听进度
 *  - bookmarks: 时间书签
 */
@Entity(tableName = "shows")
data class ShowEntity(
    @PrimaryKey val id: String,
    val showName: String,
    val host: String,
    val category: String,
    val categoryTag: String,
    val isQueued: Boolean,
    val queueAddedAt: Long,
    val hasNewUpdate: Boolean,
    val feedUrl: String?,
    val artworkUrl: String? = null,
    @ColumnInfo(defaultValue = "''")
    val summary: String = "",
    val sortOrder: Int,
    val addedAt: Long
)

@Entity(tableName = "episodes", indices = [Index("showId")])
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val showId: String,
    val episodeLabel: String,
    val title: String,
    val durationSec: Int,
    val initialPositionSec: Int,
    val publishedLabel: String,
    val summary: String,
    val showNotes: String,
    val chaptersJson: String,
    val isUnplayed: Boolean,
    val audioUrl: String?,
    val sortOrder: Int,
    /** 单集封面（RSS item 级 itunes:image）；NULL 时展示回退到节目封面 */
    val artworkUrl: String? = null,
    /** 单集发布时间（RSS pubDate，毫秒）；NULL 表示源未提供 */
    val publishedAt: Long? = null,
    /** 应用首次收录该单集的时间（毫秒），用于「订阅后新出现的单集」判定 */
    @ColumnInfo(defaultValue = "0")
    val firstSeenAt: Long = 0L
)

@Entity(tableName = "bindings")
data class BindingEntity(
    @PrimaryKey val showId: String,
    val frequency: Float,
    val updatedAt: Long
)

@Entity(tableName = "progress")
data class ProgressEntity(
    @PrimaryKey val episodeId: String,
    val positionSec: Int,
    val updatedAt: Long
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val showId: String,
    val episodeId: String,
    val stationFrequency: Float?,
    val showName: String,
    val episodeTitle: String,
    val positionSec: Int,
    val note: String,
    val createdAt: Long
)

/**
 * 单集离线下载记录（v9）：只在文件完整落盘后写入；属于本机缓存数据，不进入 JSON 备份。
 * fileName 是 files/downloads 目录下的相对文件名。
 */
@Entity(tableName = "downloads", indices = [Index("showId")])
data class DownloadEntity(
    @PrimaryKey val episodeId: String,
    val showId: String,
    val audioUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val downloadedAt: Long
)

@Entity(tableName = "radio_stations")
data class RadioStationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val streamUrl: String,
    val frequency: Float,
    val region: String,
    val tags: String,
    val codec: String,
    val homepage: String,
    val favicon: String?
)
