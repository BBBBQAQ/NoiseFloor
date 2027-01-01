package com.bbbbqaq.noisefloor.data.local

import androidx.room.withTransaction
import com.bbbbqaq.noisefloor.data.BookmarkItem
import com.bbbbqaq.noisefloor.data.EpisodeChapter
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import com.bbbbqaq.noisefloor.data.radio.normalizeStoredRegion
import com.bbbbqaq.noisefloor.data.radio.normalizeStoredTags
import com.bbbbqaq.noisefloor.data.publishedAtFromLabel
import com.bbbbqaq.noisefloor.data.download.DownloadRecord
import com.bbbbqaq.noisefloor.data.backup.BackupBinding
import com.bbbbqaq.noisefloor.data.backup.BackupBookmark
import com.bbbbqaq.noisefloor.data.backup.BackupEpisode
import com.bbbbqaq.noisefloor.data.backup.BackupProgress
import com.bbbbqaq.noisefloor.data.backup.BackupShow
import com.bbbbqaq.noisefloor.data.backup.BackupSnapshot
import org.json.JSONArray
import org.json.JSONObject

/**
 * 启动时一次性读取的快照：界面用它水合内存状态，之后所有变更都经由本仓库写回 Room。
 */
data class LibrarySnapshot(
    val shows: List<PodcastShow>,
    val bindings: Map<String, Float>,
    val progress: Map<String, Int>,
    val progressUpdatedAt: Map<String, Long>,
    val bookmarks: List<BookmarkItem>,
    val radioStations: List<RadioStation>
)

/**
 * 播客库持久化仓库。
 * 空库启动不预置任何模拟节目：所有内容均来自用户真实订阅的 RSS 源，
 * 之后一律以数据库为准，保证卸载重装之外的重启、杀进程都能恢复用户现场。
 */
class LibraryRepository(private val db: AppDatabase) {

    private val dao = db.libraryDao()

    suspend fun loadOrSeed(): LibrarySnapshot {
        return db.withTransaction {
            val showEntities = dao.allShows()
            val episodesByShow = dao.allEpisodes().groupBy { it.showId }
            val now = System.currentTimeMillis()
            val shows = showEntities.mapNotNull { entity ->
                val eps = episodesByShow[entity.id].orEmpty().map { stored ->
                    val ep = stored.toModel()
                    // v8 之前的单集没有发布时间戳：用相对文案反推一次，供「最近 7 天更新」判定
                    if (ep.publishedAt == null) ep.copy(publishedAt = publishedAtFromLabel(ep.publishedLabel, now))
                    else ep
                }
                if (eps.isEmpty()) null else entity.toModel(eps)
            }
            val bindings = dao.allBindings().associate { it.showId to it.frequency }
            val allProgress = dao.allProgress()
            val progress = allProgress.associate { it.episodeId to it.positionSec }
            val progressUpdatedAt = allProgress.associate { it.episodeId to it.updatedAt }
            val bookmarks = dao.allBookmarks().map { it.toModel() }
            val radioStations = dao.allRadioStations().map { entity ->
                // 旧版本落库的英文标签 / 拼音地区按当前词表回填一次，并写回数据库；
                // 已归一的条目不会触发写入，启动开销只是一次只读扫描。
                val fixedTags = normalizeStoredTags(entity.tags)
                val fixedRegion = normalizeStoredRegion(entity.region)
                if (fixedTags != entity.tags || fixedRegion != entity.region) {
                    val fixed = entity.copy(tags = fixedTags, region = fixedRegion)
                    dao.upsertRadioStation(fixed)
                    fixed.toModel()
                } else {
                    entity.toModel()
                }
            }
            LibrarySnapshot(shows, bindings, progress, progressUpdatedAt, bookmarks, radioStations)
        }
    }

    suspend fun saveShow(show: PodcastShow) {
        val existing = dao.showById(show.id)
        val entity = show.toShowEntity(
            sortOrder = existing?.sortOrder ?: 1_000,
            addedAt = existing?.addedAt ?: System.currentTimeMillis()
        )
        db.withTransaction {
            dao.upsertShow(entity)
            dao.upsertEpisodes(show.toEpisodeEntities())
        }
    }

    /** 新增 RSS 订阅：放到订阅列表顶部，并连同单集一起落库 */
    suspend fun addShow(show: PodcastShow) {
        val minOrder = dao.minSortOrder() ?: 0
        val entity = show.toShowEntity(sortOrder = minOrder - 1, addedAt = System.currentTimeMillis())
        db.withTransaction {
            dao.upsertShow(entity)
            dao.upsertEpisodes(show.toEpisodeEntities())
        }
    }

    suspend fun saveBinding(showId: String, frequency: Float) {
        dao.upsertBinding(BindingEntity(showId = showId, frequency = frequency, updatedAt = System.currentTimeMillis()))
    }

    suspend fun removeBinding(showId: String) {
        dao.deleteBinding(showId)
    }

    suspend fun saveProgress(episodeId: String, positionSec: Int) {
        dao.upsertProgress(
            ProgressEntity(episodeId = episodeId, positionSec = positionSec.coerceAtLeast(0), updatedAt = System.currentTimeMillis())
        )
    }

    suspend fun saveBookmark(bookmark: BookmarkItem) {
        dao.upsertBookmark(bookmark.toEntity(createdAt = System.currentTimeMillis()))
    }

    suspend fun deleteBookmark(bookmarkId: String) {
        dao.deleteBookmark(bookmarkId)
    }

    /** 退订：删除节目及其单集、频点绑定、播放进度与书签（同一事务，避免半删状态） */
    suspend fun removeShow(showId: String) {
        db.withTransaction {
            dao.deleteProgressForShow(showId)
            dao.deleteBookmarksForShow(showId)
            dao.deleteBinding(showId)
            dao.deleteEpisodesForShow(showId)
            dao.deleteShow(showId)
        }
    }

    /** 刷新订阅源后整体替换单集列表，保留节目排序、频点绑定与待听状态 */
    suspend fun replaceShow(show: PodcastShow) {
        val existing = dao.showById(show.id)
        val entity = show.toShowEntity(
            sortOrder = existing?.sortOrder ?: 1_000,
            addedAt = existing?.addedAt ?: System.currentTimeMillis()
        )
        db.withTransaction {
            dao.upsertShow(entity)
            dao.deleteEpisodesForShow(show.id)
            dao.upsertEpisodes(show.toEpisodeEntities())
        }
    }

    /** 调频FM订阅：收藏一档真实广播电台 */
    suspend fun addRadioStation(station: RadioStation) {
        dao.upsertRadioStation(station.toEntity())
    }

    /** 调频FM退订：移除电台收藏，不影响播客订阅 */
    suspend fun removeRadioStation(stationId: String) {
        dao.deleteRadioStation(stationId)
    }

    // —— 单集离线下载记录（文件由 EpisodeDownloadManager 管理，这里只管元数据） ——

    suspend fun allDownloads(): List<DownloadRecord> =
        dao.allDownloads().map { it.toRecord() }

    suspend fun downloadsForShow(showId: String): List<DownloadRecord> =
        dao.downloadsForShow(showId).map { it.toRecord() }

    suspend fun saveDownload(record: DownloadRecord) {
        dao.upsertDownload(
            DownloadEntity(
                episodeId = record.episodeId,
                showId = record.showId,
                audioUrl = record.audioUrl,
                fileName = record.fileName,
                sizeBytes = record.sizeBytes,
                downloadedAt = record.downloadedAt
            )
        )
    }

    suspend fun deleteDownload(episodeId: String) {
        dao.deleteDownload(episodeId)
    }

    suspend fun deleteDownloadsForShow(showId: String) {
        dao.deleteDownloadsForShow(showId)
    }

    // —— 数据备份：读取整库快照 / 用快照整体回写 ——

    /**
     * 读取整库当前状态，供备份导出。
     * 与 [loadOrSeed] 不同：这里不折叠重复订阅、不反推发布时间，原样保留每一行，
     * 以免导出时悄悄丢失用户数据；重复与孤立记录留到导入归并（BackupMerge）时统一清洗。
     */
    suspend fun exportBackupSnapshot(): BackupSnapshot = db.withTransaction {
        val episodesByShow = dao.allEpisodes().groupBy { it.showId }
        BackupSnapshot(
            shows = dao.allShows().map { sh ->
                BackupShow(
                    id = sh.id,
                    showName = sh.showName,
                    host = sh.host,
                    category = sh.category,
                    categoryTag = sh.categoryTag,
                    isQueued = sh.isQueued,
                    queueAddedAt = sh.queueAddedAt,
                    hasNewUpdate = sh.hasNewUpdate,
                    feedUrl = sh.feedUrl,
                    artworkUrl = sh.artworkUrl,
                    summary = sh.summary,
                    sortOrder = sh.sortOrder,
                    addedAt = sh.addedAt,
                    episodes = episodesByShow[sh.id].orEmpty().map { ep ->
                        BackupEpisode(
                            id = ep.id,
                            episodeLabel = ep.episodeLabel,
                            title = ep.title,
                            durationSec = ep.durationSec,
                            initialPositionSec = ep.initialPositionSec,
                            publishedLabel = ep.publishedLabel,
                            summary = ep.summary,
                            showNotes = ep.showNotes,
                            chapters = decodeChapters(ep.chaptersJson),
                            isUnplayed = ep.isUnplayed,
                            audioUrl = ep.audioUrl,
                            artworkUrl = ep.artworkUrl,
                            publishedAt = ep.publishedAt,
                            firstSeenAt = ep.firstSeenAt,
                            sortOrder = ep.sortOrder
                        )
                    }
                )
            },
            bindings = dao.allBindings().map { BackupBinding(it.showId, it.frequency, it.updatedAt) },
            progress = dao.allProgress().map { BackupProgress(it.episodeId, it.positionSec, it.updatedAt) },
            bookmarks = dao.allBookmarks().map {
                BackupBookmark(
                    id = it.id,
                    showId = it.showId,
                    episodeId = it.episodeId,
                    stationFrequency = it.stationFrequency,
                    showName = it.showName,
                    episodeTitle = it.episodeTitle,
                    positionSec = it.positionSec,
                    note = it.note,
                    createdAt = it.createdAt
                )
            },
            radioStations = dao.allRadioStations().map { it.toModel() }
        )
    }

    /**
     * 用一份已归并清洗过的快照整体替换数据库内容：同一事务内先清空五张业务表再重写，
     * 任一步失败整体回滚，不会留下「一半新一半旧」的现场。调用方需保证快照已通过 BackupMerge 清洗。
     */
    suspend fun applyBackupSnapshot(snapshot: BackupSnapshot) {
        db.withTransaction {
            dao.clearProgress()
            dao.clearBookmarks()
            dao.clearBindings()
            dao.clearEpisodes()
            dao.clearShows()
            dao.clearRadioStations()

            if (snapshot.shows.isNotEmpty()) {
                dao.upsertShows(
                    snapshot.shows.map { sh ->
                        ShowEntity(
                            id = sh.id,
                            showName = sh.showName,
                            host = sh.host,
                            category = sh.category,
                            categoryTag = sh.categoryTag,
                            isQueued = sh.isQueued,
                            queueAddedAt = sh.queueAddedAt,
                            hasNewUpdate = sh.hasNewUpdate,
                            feedUrl = sh.feedUrl,
                            artworkUrl = sh.artworkUrl,
                            summary = sh.summary,
                            sortOrder = sh.sortOrder,
                            addedAt = sh.addedAt
                        )
                    }
                )
                dao.upsertEpisodes(
                    snapshot.shows.flatMap { sh ->
                        sh.episodes.mapIndexed { idx, ep ->
                            EpisodeEntity(
                                id = ep.id,
                                showId = sh.id,
                                episodeLabel = ep.episodeLabel,
                                title = ep.title,
                                durationSec = ep.durationSec,
                                initialPositionSec = ep.initialPositionSec,
                                publishedLabel = ep.publishedLabel,
                                summary = ep.summary,
                                showNotes = ep.showNotes,
                                chaptersJson = encodeChapters(ep.chapters),
                                isUnplayed = ep.isUnplayed,
                                audioUrl = ep.audioUrl,
                                sortOrder = idx,
                                artworkUrl = ep.artworkUrl,
                                publishedAt = ep.publishedAt,
                                firstSeenAt = ep.firstSeenAt
                            )
                        }
                    }
                )
            }
            if (snapshot.bindings.isNotEmpty()) {
                dao.upsertBindings(
                    snapshot.bindings.map { BindingEntity(showId = it.showId, frequency = it.frequency, updatedAt = it.updatedAt) }
                )
            }
            if (snapshot.progress.isNotEmpty()) {
                dao.upsertProgressList(
                    snapshot.progress.map {
                        ProgressEntity(episodeId = it.episodeId, positionSec = it.positionSec.coerceAtLeast(0), updatedAt = it.updatedAt)
                    }
                )
            }
            if (snapshot.bookmarks.isNotEmpty()) {
                dao.upsertBookmarks(
                    snapshot.bookmarks.map {
                        BookmarkEntity(
                            id = it.id,
                            showId = it.showId,
                            episodeId = it.episodeId,
                            stationFrequency = it.stationFrequency,
                            showName = it.showName,
                            episodeTitle = it.episodeTitle,
                            positionSec = it.positionSec,
                            note = it.note,
                            createdAt = it.createdAt
                        )
                    }
                )
            }
            if (snapshot.radioStations.isNotEmpty()) {
                dao.upsertRadioStations(snapshot.radioStations.map { it.toEntity() })
            }
        }
    }
}

// —— 模型 ↔ 实体映射 ——

private fun PodcastShow.toShowEntity(sortOrder: Int, addedAt: Long): ShowEntity = ShowEntity(
    id = id,
    showName = showName,
    host = host,
    category = category,
    categoryTag = categoryTag,
    isQueued = isQueued,
    queueAddedAt = queueAddedAt,
    hasNewUpdate = hasNewUpdate,
    feedUrl = feedUrl,
    artworkUrl = artworkUrl,
    summary = summary,
    sortOrder = sortOrder,
    addedAt = addedAt
)

private fun PodcastShow.toEpisodeEntities(): List<EpisodeEntity> = episodes.mapIndexed { idx, ep ->
    EpisodeEntity(
        id = ep.id,
        showId = id,
        episodeLabel = ep.episodeLabel,
        title = ep.title,
        durationSec = ep.durationSec,
        initialPositionSec = ep.initialPositionSec,
        publishedLabel = ep.publishedLabel,
        summary = ep.summary,
        showNotes = ep.showNotes,
        chaptersJson = encodeChapters(ep.chapters),
        isUnplayed = ep.isUnplayed,
        audioUrl = ep.audioUrl,
        sortOrder = idx,
        artworkUrl = ep.artworkUrl,
        publishedAt = ep.publishedAt,
        firstSeenAt = ep.firstSeenAt
    )
}

private fun ShowEntity.toModel(episodes: List<PodcastEpisode>): PodcastShow = PodcastShow(
    id = id,
    showName = showName,
    host = host,
    category = category,
    categoryTag = categoryTag,
    isQueued = isQueued,
    hasNewUpdate = hasNewUpdate,
    episodes = episodes,
    feedUrl = feedUrl,
    artworkUrl = artworkUrl,
    summary = summary,
    queueAddedAt = queueAddedAt,
    addedAt = addedAt
)

private fun EpisodeEntity.toModel(): PodcastEpisode = PodcastEpisode(
    id = id,
    episodeLabel = episodeLabel,
    title = title,
    durationSec = durationSec,
    initialPositionSec = initialPositionSec,
    publishedLabel = publishedLabel,
    summary = summary,
    showNotes = showNotes,
    chapters = decodeChapters(chaptersJson),
    isUnplayed = isUnplayed,
    audioUrl = audioUrl,
    artworkUrl = artworkUrl,
    publishedAt = publishedAt,
    firstSeenAt = firstSeenAt
)

private fun BookmarkItem.toEntity(createdAt: Long): BookmarkEntity = BookmarkEntity(
    id = id,
    showId = showId,
    episodeId = episodeId,
    stationFrequency = stationFrequency,
    showName = showName,
    episodeTitle = episodeTitle,
    positionSec = positionSec,
    note = note,
    createdAt = createdAt
)

private fun BookmarkEntity.toModel(): BookmarkItem = BookmarkItem(
    id = id,
    showId = showId,
    episodeId = episodeId,
    stationFrequency = stationFrequency,
    showName = showName,
    episodeTitle = episodeTitle,
    positionSec = positionSec,
    note = note
)

private fun encodeChapters(chapters: List<EpisodeChapter>): String {
    val arr = JSONArray()
    chapters.forEach { chapter ->
        arr.put(JSONObject().put("title", chapter.title).put("startSec", chapter.startSec))
    }
    return arr.toString()
}

private fun decodeChapters(raw: String): List<EpisodeChapter> = runCatching {
    if (raw.isBlank()) return@runCatching emptyList()
    val arr = JSONArray(raw)
    (0 until arr.length()).map { i ->
        val obj = arr.getJSONObject(i)
        EpisodeChapter(title = obj.optString("title"), startSec = obj.optInt("startSec", 0))
    }
}.getOrDefault(emptyList())

private fun DownloadEntity.toRecord(): DownloadRecord = DownloadRecord(
    episodeId = episodeId,
    showId = showId,
    audioUrl = audioUrl,
    fileName = fileName,
    sizeBytes = sizeBytes,
    downloadedAt = downloadedAt
)

private fun RadioStation.toEntity(): RadioStationEntity = RadioStationEntity(
    id = id,
    name = name,
    streamUrl = streamUrl,
    frequency = frequency,
    region = region,
    tags = tags,
    codec = codec,
    homepage = homepage,
    favicon = favicon
)

private fun RadioStationEntity.toModel(): RadioStation = RadioStation(
    id = id,
    name = name,
    streamUrl = streamUrl,
    frequency = frequency,
    region = region,
    tags = tags,
    codec = codec,
    homepage = homepage,
    favicon = favicon
)
