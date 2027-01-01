package com.bbbbqaq.noisefloor.data.backup

import com.bbbbqaq.noisefloor.data.normalizeFeedUrl
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import com.bbbbqaq.noisefloor.data.radio.RadioStationCatalog
import kotlin.math.abs

/**
 * 备份恢复的归并与清洗规则（纯逻辑，无数据库依赖）：
 *
 *  - 节目身份：有订阅源时按 [normalizeFeedUrl] 归一（协议、www、末尾斜杠、大小写差异视为同一档），
 *    无订阅源时退回节目 id。命中本机已有节目时保留本机 id，避免打断界面上已有的引用。
 *  - 单集身份：先按 id，再按音频直链；命中的备份单集通过 id 映射合并到本机单集，
 *    进度 / 书签按映射改写到本机单集 id 上。
 *  - 合并（[merge]）：本机已有内容始终保留；补入备份独有的节目与单集；进度取 updatedAt 较新者，
 *    已听状态取并集（任一端听完即已听），书签并集去重，电台并集且频点冲突时重新分配。
 *  - 替换（[replace]）：以备份为准做清洗（重复项折叠、孤立进度/书签丢弃）。
 */
object BackupMerge {

    private const val MIN_FREQ = 88.0f
    private const val MAX_FREQ = 108.0f
    private const val RADIO_LOCK_RADIUS = 0.15f

    /** 节目在归并中的身份标识 */
    fun showKey(show: BackupShow): String {
        val feed = normalizeFeedUrl(show.feedUrl)
        return if (feed.isNotEmpty()) "feed:$feed" else "id:${show.id}"
    }

    /** 单集在归并中的身份标识：优先音频地址，没有则退回单集 id */
    fun episodeKey(episode: BackupEpisode): String {
        val url = episode.audioUrl?.trim().orEmpty()
        return if (url.isNotEmpty()) "url:$url" else "id:${episode.id}"
    }

    /** 替换模式：以备份为准，清洗重复与孤立记录 */
    fun replace(incoming: BackupSnapshot): BackupSnapshot = sanitize(incoming)

    /** 合并模式：本机内容 + 备份里多出来的内容 */
    fun merge(current: BackupSnapshot, incoming: BackupSnapshot): BackupSnapshot {
        val base = sanitize(current)
        val remote = sanitize(incoming)

        val targetShows = base.shows.toMutableList()
        val indexByKey = HashMap<String, Int>()
        val indexById = HashMap<String, Int>()
        targetShows.forEachIndexed { i, sh ->
            indexByKey[showKey(sh)] = i
            indexById[sh.id] = i
        }

        // 备份中的 id → 本机最终 id
        val showIdMap = HashMap<String, String>()
        val episodeIdMap = HashMap<String, String>()
        val appended = mutableListOf<BackupShow>()

        for (ins in remote.shows) {
            val idx = indexById[ins.id] ?: indexByKey[showKey(ins)]
            if (idx == null) {
                appended += ins
                showIdMap[ins.id] = ins.id
                ins.episodes.forEach { episodeIdMap[it.id] = it.id }
            } else {
                val local = targetShows[idx]
                val merged = mergeShow(local, ins, episodeIdMap)
                targetShows[idx] = merged
                showIdMap[ins.id] = local.id
            }
        }

        val allShows = (targetShows + appended).sortedBy { it.sortOrder }
        val showNames = allShows.associate { it.id to it.showName }
        val episodeTitles = HashMap<String, String>()
        val episodeOwner = HashMap<String, String>()
        allShows.forEach { sh ->
            sh.episodes.forEach { ep ->
                episodeOwner[ep.id] = sh.id
                episodeTitles[ep.id] = ep.title
            }
        }

        // 频点：同一节目两端都有记录时取更新时间较新的
        val bindingByShow = LinkedHashMap<String, BackupBinding>()
        base.bindings.forEach { bindingByShow[it.showId] = it }
        remote.bindings.forEach { b ->
            val localShowId = showIdMap[b.showId] ?: return@forEach
            if (localShowId !in showNames || b.frequency !in MIN_FREQ..MAX_FREQ) return@forEach
            val prev = bindingByShow[localShowId]
            if (prev == null || b.updatedAt > prev.updatedAt) {
                bindingByShow[localShowId] = b.copy(showId = localShowId)
            }
        }

        // 进度：映射到本机单集，updatedAt 较新者胜出
        val progressByEpisode = LinkedHashMap<String, BackupProgress>()
        base.progress.forEach { progressByEpisode[it.episodeId] = it }
        remote.progress.forEach { p ->
            val localEpisodeId = episodeIdMap[p.episodeId] ?: return@forEach
            if (localEpisodeId !in episodeOwner) return@forEach
            val safe = p.copy(episodeId = localEpisodeId, positionSec = p.positionSec.coerceAtLeast(0))
            val prev = progressByEpisode[localEpisodeId]
            if (prev == null || safe.updatedAt > prev.updatedAt) {
                progressByEpisode[localEpisodeId] = safe
            }
        }

        // 书签：按 id 与（单集 + 位置）双重去重，孤立书签不入库
        val mergedBookmarks = base.bookmarks.toMutableList()
        val seenBookmarkIds = mergedBookmarks.map { it.id }.toMutableSet()
        val seenBookmarkPositions = mergedBookmarks.map { it.episodeId to it.positionSec }.toMutableSet()
        remote.bookmarks.forEach { bm ->
            val localEpisodeId = episodeIdMap[bm.episodeId] ?: return@forEach
            if (localEpisodeId !in episodeOwner) return@forEach
            if (bm.id in seenBookmarkIds) return@forEach
            val localPosition = bm.positionSec.coerceAtLeast(0)
            if (localEpisodeId to localPosition in seenBookmarkPositions) return@forEach
            seenBookmarkIds += bm.id
            seenBookmarkPositions += localEpisodeId to localPosition
            val ownerShowId = episodeOwner.getValue(localEpisodeId)
            mergedBookmarks += bm.copy(
                showId = ownerShowId,
                episodeId = localEpisodeId,
                showName = bm.showName.ifBlank { showNames[ownerShowId].orEmpty() },
                episodeTitle = bm.episodeTitle.ifBlank { episodeTitles[localEpisodeId].orEmpty() },
                positionSec = localPosition
            )
        }

        // 电台：按 id 与流地址并集去重；频点非法或与既有台位冲突时重新分配
        val radios = base.radioStations.toMutableList()
        val radioIds = radios.map { it.id }.toMutableSet()
        val radioStreams = radios.map { it.streamUrl.trim().lowercase() }.toMutableSet()
        remote.radioStations.forEach { st ->
            val streamKey = st.streamUrl.trim().lowercase()
            if (st.id in radioIds || streamKey in radioStreams) return@forEach
            val conflict = st.frequency !in MIN_FREQ..MAX_FREQ ||
                radios.any { abs(it.frequency - st.frequency) <= RADIO_LOCK_RADIUS }
            val freq = if (conflict) RadioStationCatalog.allocateFrequency(radios) else st.frequency
            radios += st.copy(frequency = freq)
            radioIds += st.id
            radioStreams += streamKey
        }

        return sanitize(
            BackupSnapshot(
                shows = allShows,
                bindings = bindingByShow.values.toList(),
                progress = progressByEpisode.values.toList(),
                bookmarks = mergedBookmarks,
                radioStations = radios
            )
        )
    }

    /**
     * 清洗快照，保证任意来源（本机库或备份文件）进入数据库前满足同一组约束：
     *  - 节目按身份去重；单集按 id 去重并按列表顺序重排 sortOrder
     *  - 只保留指向现存单集的进度与书签、指向现存节目的频点（频点需在 88.0–108.0 内）
     *  - 同一节目多条频点 / 同一单集多条进度只保留 updatedAt 最新的一条
     *  - 电台按 id 与流地址去重，频点缺失或冲突的重新分配
     */
    fun sanitize(snapshot: BackupSnapshot): BackupSnapshot {
        val shows = snapshot.shows
            .filter { it.id.isNotBlank() }
            .distinctBy { showKey(it) }
            .map { sh ->
                val episodes = sh.episodes
                    .filter { it.id.isNotBlank() }
                    .distinctBy { it.id }
                    .mapIndexed { i, ep ->
                        ep.copy(
                            durationSec = ep.durationSec.coerceAtLeast(0),
                            initialPositionSec = ep.initialPositionSec.coerceAtLeast(0),
                            sortOrder = i
                        )
                    }
                sh.copy(episodes = episodes)
            }
            .sortedBy { it.sortOrder }

        val showIds = shows.map { it.id }.toSet()
        val episodeOwner = HashMap<String, String>()
        shows.forEach { sh -> sh.episodes.forEach { ep -> episodeOwner[ep.id] = sh.id } }

        val bindingByShow = LinkedHashMap<String, BackupBinding>()
        snapshot.bindings.forEach { b ->
            if (b.showId !in showIds || b.frequency < MIN_FREQ || b.frequency > MAX_FREQ) return@forEach
            val prev = bindingByShow[b.showId]
            if (prev == null || b.updatedAt > prev.updatedAt) bindingByShow[b.showId] = b
        }

        val progressByEpisode = LinkedHashMap<String, BackupProgress>()
        snapshot.progress.forEach { p ->
            if (p.episodeId !in episodeOwner) return@forEach
            val safe = p.copy(positionSec = p.positionSec.coerceAtLeast(0))
            val prev = progressByEpisode[safe.episodeId]
            if (prev == null || safe.updatedAt > prev.updatedAt) progressByEpisode[safe.episodeId] = safe
        }

        val bookmarkIds = HashSet<String>()
        val bookmarkPositions = HashSet<Pair<String, Int>>()
        val bookmarks = ArrayList<BackupBookmark>()
        snapshot.bookmarks.forEach { bm ->
            if (bm.id.isBlank() || bm.episodeId !in episodeOwner) return@forEach
            val safe = bm.copy(positionSec = bm.positionSec.coerceAtLeast(0))
            if (!bookmarkIds.add(safe.id)) return@forEach
            if (!bookmarkPositions.add(safe.episodeId to safe.positionSec)) return@forEach
            val owner = episodeOwner.getValue(safe.episodeId)
            bookmarks += if (safe.showId == owner) safe else safe.copy(showId = owner)
        }

        val radios = ArrayList<RadioStation>()
        val radioIds = HashSet<String>()
        val radioStreams = HashSet<String>()
        snapshot.radioStations.forEach { st ->
            if (st.id.isBlank() || st.streamUrl.isBlank()) return@forEach
            val streamKey = st.streamUrl.trim().lowercase()
            if (st.id in radioIds || streamKey in radioStreams) return@forEach
            radioIds += st.id
            radioStreams += streamKey
            val conflict = st.frequency !in MIN_FREQ..MAX_FREQ ||
                radios.any { abs(it.frequency - st.frequency) <= RADIO_LOCK_RADIUS }
            val freq = if (conflict) RadioStationCatalog.allocateFrequency(radios) else st.frequency
            radios += st.copy(frequency = freq)
        }

        return BackupSnapshot(
            shows = shows,
            bindings = bindingByShow.values.toList(),
            progress = progressByEpisode.values.toList(),
            bookmarks = bookmarks,
            radioStations = radios
        )
    }

    private fun mergeShow(
        local: BackupShow,
        remote: BackupShow,
        episodeIdMap: MutableMap<String, String>
    ): BackupShow {
        val localEpisodes = local.episodes.toMutableList()
        val indexById = HashMap<String, Int>()
        val indexByKey = HashMap<String, Int>()
        localEpisodes.forEachIndexed { i, ep ->
            indexById[ep.id] = i
            indexByKey[episodeKey(ep)] = i
        }
        val added = ArrayList<BackupEpisode>()
        for (re in remote.episodes) {
            val idx = indexById[re.id] ?: indexByKey[episodeKey(re)]
            if (idx != null) {
                val merged = mergeEpisode(localEpisodes[idx], re)
                localEpisodes[idx] = merged
                episodeIdMap[re.id] = merged.id
            } else {
                added += re
                episodeIdMap[re.id] = re.id
            }
        }
        // 合并后的单集按发布时间倒序（无发布时间的排在最后），同一时间保持原有先后
        val episodes = (localEpisodes + added).sortedByDescending { it.publishedAt ?: Long.MIN_VALUE }
        return local.copy(
            showName = local.showName.ifBlank { remote.showName },
            host = local.host.ifBlank { remote.host },
            category = local.category.ifBlank { remote.category },
            categoryTag = local.categoryTag.ifBlank { remote.categoryTag },
            queueAddedAt = local.queueAddedAt.takeIf { it > 0 } ?: remote.queueAddedAt,
            hasNewUpdate = local.hasNewUpdate || remote.hasNewUpdate,
            feedUrl = local.feedUrl ?: remote.feedUrl,
            artworkUrl = local.artworkUrl ?: remote.artworkUrl,
            summary = local.summary.ifBlank { remote.summary },
            addedAt = local.addedAt.takeIf { it > 0 } ?: remote.addedAt,
            episodes = episodes
        )
    }

    private fun mergeEpisode(local: BackupEpisode, remote: BackupEpisode): BackupEpisode = local.copy(
        episodeLabel = local.episodeLabel.ifBlank { remote.episodeLabel },
        title = local.title.ifBlank { remote.title },
        // 本机已知时长优先（可能是播放器回写的真实时长）；本机缺失时才采用备份里的
        durationSec = if (local.durationSec > 0) local.durationSec else remote.durationSec,
        publishedLabel = local.publishedLabel.ifBlank { remote.publishedLabel },
        summary = local.summary.ifBlank { remote.summary },
        showNotes = local.showNotes.ifBlank { remote.showNotes },
        chapters = local.chapters.ifEmpty { remote.chapters },
        // 已听状态取并集：任一端听完就视为已听
        isUnplayed = local.isUnplayed && remote.isUnplayed,
        audioUrl = local.audioUrl ?: remote.audioUrl,
        artworkUrl = local.artworkUrl ?: remote.artworkUrl,
        publishedAt = local.publishedAt ?: remote.publishedAt,
        firstSeenAt = local.firstSeenAt.takeIf { it > 0 } ?: remote.firstSeenAt
    )

    /** 统计导入前后的差异，生成面向用户的结果摘要 */
    fun summarize(
        before: BackupSnapshot,
        after: BackupSnapshot,
        mode: ImportMode,
        settingsApplied: Boolean
    ): ImportSummary {
        val beforeShowIds = before.shows.map { it.id }.toSet()
        val beforeEpisodes = before.shows.flatMap { it.episodes }.map { it.id }.toSet()
        val beforeProgress = before.progress.associateBy { it.episodeId }
        val beforeBookmarkIds = before.bookmarks.map { it.id }.toSet()
        val beforeRadioIds = before.radioStations.map { it.id }.toSet()

        val afterEpisodes = after.shows.sumOf { it.episodes.size }
        val addedShows = after.shows.count { it.id !in beforeShowIds }
        return ImportSummary(
            mode = mode,
            addedShows = addedShows,
            keptShows = if (mode == ImportMode.MERGE) after.shows.size - addedShows else 0,
            addedEpisodes = after.shows.flatMap { it.episodes }.count { it.id !in beforeEpisodes },
            progressChanged = after.progress.count { p ->
                val old = beforeProgress[p.episodeId]
                old == null || old.positionSec != p.positionSec || old.updatedAt != p.updatedAt
            },
            addedBookmarks = after.bookmarks.count { it.id !in beforeBookmarkIds },
            addedRadioStations = after.radioStations.count { it.id !in beforeRadioIds },
            totalShows = after.shows.size,
            totalEpisodes = afterEpisodes,
            totalProgress = after.progress.size,
            totalBookmarks = after.bookmarks.size,
            totalRadioStations = after.radioStations.size,
            settingsApplied = settingsApplied
        )
    }
}
