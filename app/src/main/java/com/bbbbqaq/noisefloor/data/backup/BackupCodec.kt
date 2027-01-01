package com.bbbbqaq.noisefloor.data.backup

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import com.bbbbqaq.noisefloor.data.LeftKnobRole
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 备份文件（JSON）编解码。
 *
 * 文件头字段 `app` 用于识别归属，`schema` 用于演进：读入时忽略未知字段、缺失字段取默认值；
 * 版本高于当前应用直接拒绝并提示升级，避免把新结构写坏成半理解状态。
 */
object BackupCodec {

    const val SCHEMA_VERSION = 1
    const val APP_ID = "pocket-fm"
    const val APP_VERSION = "0.3.0"

    /** 单个备份文件大小上限：正常数据只有几十到几百 KB，超过视为选错文件 */
    const val MAX_FILE_BYTES = 8 * 1024 * 1024

    fun suggestedFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(nowMillis))
        return "pocketfm-backup-$stamp.json"
    }

    fun encode(document: BackupDocument): String = BackupJson.stringify(
        linkedMapOf(
            "app" to APP_ID,
            "schema" to document.schemaVersion,
            "appVersion" to document.appVersion.ifBlank { APP_VERSION },
            "createdAt" to document.createdAt,
            "settings" to document.settings?.let { settingsToMap(it) },
            "shows" to document.snapshot.shows.map { showToMap(it) },
            "bindings" to document.snapshot.bindings.map {
                linkedMapOf(
                    "showId" to it.showId,
                    "frequency" to it.frequency,
                    "updatedAt" to it.updatedAt
                )
            },
            "progress" to document.snapshot.progress.map {
                linkedMapOf(
                    "episodeId" to it.episodeId,
                    "positionSec" to it.positionSec,
                    "updatedAt" to it.updatedAt
                )
            },
            "bookmarks" to document.snapshot.bookmarks.map { bookmarkToMap(it) },
            "radioStations" to document.snapshot.radioStations.map { radioToMap(it) }
        )
    )

    @Suppress("UNCHECKED_CAST")
    fun decode(text: String): BackupDocument {
        val root = BackupJson.parse(text.removePrefix("\uFEFF")) as? Map<String, Any?>
            ?: throw BackupFormatException("备份文件不是有效的 JSON 对象")
        if (root["app"] != APP_ID) {
            throw BackupFormatException("这不是底噪FM 的备份文件")
        }
        val schema = (root["schema"] as? Number)?.toInt()
            ?: throw BackupFormatException("备份文件缺少格式版本号")
        if (schema < 1) throw BackupFormatException("备份文件的格式版本号无效")
        if (schema > SCHEMA_VERSION) {
            throw BackupFormatException("备份文件来自更新版本的应用（格式 v$schema），请先升级应用")
        }
        val dataKeys = listOf("shows", "bindings", "progress", "bookmarks", "radioStations")
        if (dataKeys.none { root.containsKey(it) }) {
            throw BackupFormatException("备份文件缺少数据内容")
        }

        // 数据表平铺在根对象下；缺失的数组按空处理，便于将来增删字段保持向后兼容
        val snapshot = BackupSnapshot(
            shows = root.objects("shows").map { parseShow(it) },
            bindings = root.objects("bindings").map { parseBinding(it) },
            progress = root.objects("progress").map { parseProgress(it) },
            bookmarks = root.objects("bookmarks").map { parseBookmark(it) },
            radioStations = root.objects("radioStations").map { parseRadio(it) }
        )
        val settings = (root["settings"] as? Map<String, Any?>)?.let { parseSettings(it) }
        return BackupDocument(
            schemaVersion = schema,
            appVersion = root.stringOr("appVersion", ""),
            createdAt = root.longOr("createdAt", 0L),
            snapshot = snapshot,
            settings = settings
        )
    }

    // —— 写出映射 ——

    private fun showToMap(show: BackupShow): Map<String, Any?> = linkedMapOf(
        "id" to show.id,
        "showName" to show.showName,
        "host" to show.host,
        "category" to show.category,
        "categoryTag" to show.categoryTag,
        "isQueued" to show.isQueued,
        "queueAddedAt" to show.queueAddedAt,
        "hasNewUpdate" to show.hasNewUpdate,
        "feedUrl" to show.feedUrl,
        "artworkUrl" to show.artworkUrl,
        "summary" to show.summary,
        "sortOrder" to show.sortOrder,
        "addedAt" to show.addedAt,
        "episodes" to show.episodes.map { episodeToMap(it) }
    )

    private fun episodeToMap(ep: BackupEpisode): Map<String, Any?> = linkedMapOf(
        "id" to ep.id,
        "episodeLabel" to ep.episodeLabel,
        "title" to ep.title,
        "durationSec" to ep.durationSec,
        "initialPositionSec" to ep.initialPositionSec,
        "publishedLabel" to ep.publishedLabel,
        "summary" to ep.summary,
        "showNotes" to ep.showNotes,
        "chapters" to ep.chapters.map {
            linkedMapOf("title" to it.title, "startSec" to it.startSec)
        },
        "isUnplayed" to ep.isUnplayed,
        "audioUrl" to ep.audioUrl,
        "artworkUrl" to ep.artworkUrl,
        "publishedAt" to ep.publishedAt,
        "firstSeenAt" to ep.firstSeenAt,
        "sortOrder" to ep.sortOrder
    )

    private fun bookmarkToMap(bm: BackupBookmark): Map<String, Any?> = linkedMapOf(
        "id" to bm.id,
        "showId" to bm.showId,
        "episodeId" to bm.episodeId,
        "stationFrequency" to bm.stationFrequency,
        "showName" to bm.showName,
        "episodeTitle" to bm.episodeTitle,
        "positionSec" to bm.positionSec,
        "note" to bm.note,
        "createdAt" to bm.createdAt
    )

    private fun radioToMap(st: RadioStation): Map<String, Any?> = linkedMapOf(
        "id" to st.id,
        "name" to st.name,
        "streamUrl" to st.streamUrl,
        "frequency" to st.frequency,
        "region" to st.region,
        "tags" to st.tags,
        "codec" to st.codec,
        "homepage" to st.homepage,
        "favicon" to st.favicon
    )

    private fun settingsToMap(s: BackupSettings): Map<String, Any?> = linkedMapOf(
        "hapticsEnabled" to s.hapticsEnabled,
        "clickSoundEnabled" to s.clickSoundEnabled,
        "fmStaticEnabled" to s.fmStaticEnabled,
        "skipSilenceEnabled" to s.skipSilenceEnabled,
        "voiceBoostEnabled" to s.voiceBoostEnabled,
        "autoDownloadEnabled" to s.autoDownloadEnabled,
        "rememberSpeedPerShow" to s.rememberSpeedPerShow,
        "emptyBandRoamingEnabled" to s.emptyBandRoamingEnabled,
        "darkThemeEnabled" to s.darkThemeEnabled,
        "leftKnobRole" to s.leftKnobRole.name,
        "speedByShow" to s.speedByShow.toSortedMap()
    )

    // —— 读入映射 ——

    private fun parseShow(obj: Map<String, Any?>): BackupShow {
        val id = obj.optString("id")?.trim().orEmpty()
        if (id.isEmpty()) throw BackupFormatException("备份文件里的节目缺少 id")
        return BackupShow(
            id = id,
            showName = obj.stringOr("showName", ""),
            host = obj.stringOr("host", ""),
            category = obj.stringOr("category", ""),
            categoryTag = obj.stringOr("categoryTag", ""),
            isQueued = obj.boolOr("isQueued", false),
            queueAddedAt = obj.longOr("queueAddedAt", 0L),
            hasNewUpdate = obj.boolOr("hasNewUpdate", false),
            feedUrl = obj.optString("feedUrl"),
            artworkUrl = obj.optString("artworkUrl"),
            summary = obj.stringOr("summary", ""),
            sortOrder = obj.intOr("sortOrder", 1_000),
            addedAt = obj.longOr("addedAt", 0L),
            episodes = obj.objects("episodes").map { parseEpisode(it) }
        )
    }

    private fun parseEpisode(obj: Map<String, Any?>): BackupEpisode {
        val id = obj.optString("id")?.trim().orEmpty()
        if (id.isEmpty()) throw BackupFormatException("备份文件里的单集缺少 id")
        return BackupEpisode(
            id = id,
            episodeLabel = obj.stringOr("episodeLabel", ""),
            title = obj.stringOr("title", ""),
            durationSec = obj.intOr("durationSec", 0),
            initialPositionSec = obj.intOr("initialPositionSec", 0),
            publishedLabel = obj.stringOr("publishedLabel", ""),
            summary = obj.stringOr("summary", ""),
            showNotes = obj.stringOr("showNotes", ""),
            chapters = obj.objects("chapters").map {
                EpisodeChapter(
                    title = it.stringOr("title", ""),
                    startSec = it.intOr("startSec", 0)
                )
            },
            isUnplayed = obj.boolOr("isUnplayed", true),
            audioUrl = obj.optString("audioUrl"),
            artworkUrl = obj.optString("artworkUrl"),
            publishedAt = obj.optLong("publishedAt"),
            firstSeenAt = obj.longOr("firstSeenAt", 0L),
            sortOrder = obj.intOr("sortOrder", 0)
        )
    }

    private fun parseBinding(obj: Map<String, Any?>): BackupBinding {
        val showId = obj.optString("showId")?.trim().orEmpty()
        if (showId.isEmpty()) throw BackupFormatException("备份文件里的频点绑定缺少节目 id")
        return BackupBinding(
            showId = showId,
            frequency = obj.optFloat("frequency") ?: 0f,
            updatedAt = obj.longOr("updatedAt", 0L)
        )
    }

    private fun parseProgress(obj: Map<String, Any?>): BackupProgress {
        val episodeId = obj.optString("episodeId")?.trim().orEmpty()
        if (episodeId.isEmpty()) throw BackupFormatException("备份文件里的收听进度缺少单集 id")
        return BackupProgress(
            episodeId = episodeId,
            positionSec = obj.intOr("positionSec", 0).coerceAtLeast(0),
            updatedAt = obj.longOr("updatedAt", 0L)
        )
    }

    private fun parseBookmark(obj: Map<String, Any?>): BackupBookmark {
        val id = obj.optString("id")?.trim().orEmpty()
        val episodeId = obj.optString("episodeId")?.trim().orEmpty()
        if (id.isEmpty() || episodeId.isEmpty()) {
            throw BackupFormatException("备份文件里的书签缺少标识")
        }
        return BackupBookmark(
            id = id,
            showId = obj.stringOr("showId", ""),
            episodeId = episodeId,
            stationFrequency = obj.optFloat("stationFrequency"),
            showName = obj.stringOr("showName", ""),
            episodeTitle = obj.stringOr("episodeTitle", ""),
            positionSec = obj.intOr("positionSec", 0).coerceAtLeast(0),
            note = obj.stringOr("note", ""),
            createdAt = obj.longOr("createdAt", 0L)
        )
    }

    private fun parseRadio(obj: Map<String, Any?>): RadioStation {
        val id = obj.optString("id")?.trim().orEmpty()
        val streamUrl = obj.optString("streamUrl")?.trim().orEmpty()
        if (id.isEmpty() || streamUrl.isEmpty()) {
            throw BackupFormatException("备份文件里的电台缺少标识或流地址")
        }
        return RadioStation(
            id = id,
            name = obj.stringOr("name", ""),
            streamUrl = streamUrl,
            frequency = obj.optFloat("frequency") ?: 0f,
            region = obj.stringOr("region", ""),
            tags = obj.stringOr("tags", ""),
            codec = obj.stringOr("codec", ""),
            homepage = obj.stringOr("homepage", ""),
            favicon = obj.optString("favicon")
        )
    }

    private fun parseSettings(obj: Map<String, Any?>): BackupSettings {
        val defaults = BackupSettings()
        val role = obj.optString("leftKnobRole")
            ?.let { raw -> LeftKnobRole.entries.firstOrNull { it.name == raw } }
            ?: defaults.leftKnobRole
        // 每秒格的倍速映射：键为节目 id，值只接受合法倍速下标
        val speeds = LinkedHashMap<String, Int>()
        (obj["speedByShow"] as? Map<*, *>)?.forEach { (k, v) ->
            val key = k as? String ?: return@forEach
            val idx = (v as? Number)?.toInt() ?: return@forEach
            speeds[key] = idx
        }
        return BackupSettings(
            hapticsEnabled = obj.boolOr("hapticsEnabled", defaults.hapticsEnabled),
            clickSoundEnabled = obj.boolOr("clickSoundEnabled", defaults.clickSoundEnabled),
            fmStaticEnabled = obj.boolOr("fmStaticEnabled", defaults.fmStaticEnabled),
            skipSilenceEnabled = obj.boolOr("skipSilenceEnabled", defaults.skipSilenceEnabled),
            voiceBoostEnabled = obj.boolOr("voiceBoostEnabled", defaults.voiceBoostEnabled),
            autoDownloadEnabled = obj.boolOr("autoDownloadEnabled", defaults.autoDownloadEnabled),
            rememberSpeedPerShow = obj.boolOr("rememberSpeedPerShow", defaults.rememberSpeedPerShow),
            emptyBandRoamingEnabled = obj.boolOr("emptyBandRoamingEnabled", defaults.emptyBandRoamingEnabled),
            darkThemeEnabled = obj.boolOr("darkThemeEnabled", defaults.darkThemeEnabled),
            leftKnobRole = role,
            speedByShow = speeds
        )
    }

    // —— 安全取值 ——

    private fun Map<String, Any?>.optString(key: String): String? = this[key] as? String

    private fun Map<String, Any?>.stringOr(key: String, default: String): String =
        this[key] as? String ?: default

    private fun Map<String, Any?>.optLong(key: String): Long? = (this[key] as? Number)?.toLong()

    private fun Map<String, Any?>.longOr(key: String, default: Long): Long =
        (this[key] as? Number)?.toLong() ?: default

    private fun Map<String, Any?>.intOr(key: String, default: Int): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<String, Any?>.boolOr(key: String, default: Boolean): Boolean =
        this[key] as? Boolean ?: default

    private fun Map<String, Any?>.optFloat(key: String): Float? =
        (this[key] as? Number)?.toFloat()?.takeIf { it.isFinite() }

    private fun Map<String, Any?>.objects(key: String): List<Map<String, Any?>> {
        val raw = this[key] ?: return emptyList()
        val list = raw as? List<*> ?: throw BackupFormatException("备份文件的数据格式有误（$key）")
        return list.map {
            it as? Map<String, Any?> ?: throw BackupFormatException("备份文件的数据格式有误（$key）")
        }
    }
}
