package com.bbbbqaq.noisefloor.data.rss

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.time.Instant

/**
 * Apple Podcasts 目录单集数据源（订阅源不可读时的替代路径）。
 *
 * 背景：小宇宙自 2026-11 起对 feed.xyzfm.space 启用 IP 白名单，第三方客户端全部 403，
 * 「罗永浩的十字路口」等一批中文播客只提供小宇宙托管源，RSS 直连无法订阅。
 * 这些节目在 Apple 播客目录里仍完整收录：公开的 `lookup?id=<id>&entity=podcastEpisode`
 * 接口返回节目信息与全部单集的标题、简介、时长、发布时间和音频直链（小宇宙音频 CDN 本身仍可访问），
 * 据此构造 [RssFeed] 走同一套订阅、落位与播放流程。
 *
 * 持久化约定：这类订阅的 `feedUrl` 存为 [lookupUrl]（`https://itunes.apple.com/lookup?id=<id>`），
 * 去重与刷新（[RssFeedClient.fetch] 识别该地址）都靠它，不需要改数据库结构。
 */
object ApplePodcastCatalog {

    private const val BASE = "https://itunes.apple.com"
    private const val MAX_BYTES = 8 * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000

    /** 订阅源身份地址：Apple 目录 lookup（不带 entity 参数，区别于 resolveFeedUrl 用的查询） */
    fun lookupUrl(collectionId: String): String = "$BASE/lookup?id=${collectionId.trim()}"

    /** 识别 [lookupUrl] 生成的地址并取出 collectionId；不是这种地址返回 null */
    fun collectionIdFromLookupUrl(url: String?): String? {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val parsed = runCatching { URL(raw) }.getOrNull() ?: return null
        if (!parsed.host.equals("itunes.apple.com", ignoreCase = true)) return null
        if (!parsed.path.equals("/lookup", ignoreCase = true)) return null
        val query = parsed.query.orEmpty()
        if (query.isEmpty()) return null
        val params = query.split('&').map { pair ->
            pair.substringBefore('=').trim() to pair.substringAfter('=', "").trim()
        }
        // 带 entity 参数的是目录查询地址（resolveFeedUrl 等），不是持久化的订阅源地址
        if (params.any { it.first.equals("entity", ignoreCase = true) }) return null
        val id = params.firstOrNull { it.first.equals("id", ignoreCase = true) }?.second ?: return null
        return id.takeIf { it.isNotEmpty() && it.all { c -> c.isDigit() } }
    }

    /** 按 Apple 播客节目 ID 拉取节目与全部单集，转成统一的 [RssFeed] */
    suspend fun fetchFeed(collectionId: String): Result<RssFeed> = withContext(Dispatchers.IO) {
        runCatching {
            val id = collectionId.trim()
            if (id.isEmpty() || !id.all { it.isDigit() }) throw IOException("节目编号不正确")
            var lastError: Throwable? = null
            for (country in listOf("cn", "us")) {
                try {
                    val json = getJson("$BASE/lookup?id=$id&entity=podcastEpisode&limit=200&country=$country")
                    val feed = parseFeed(json, id)
                    if (feed.items.any { it.audioUrl?.startsWith("http") == true }) return@runCatching feed
                    lastError = IOException("该节目在 Apple 播客里没有可播放的单集")
                } catch (e: IOException) {
                    lastError = e
                }
            }
            throw lastError ?: IOException("无法读取 Apple 播客目录")
        }.recoverCatching { err -> throw mapNetworkError(err) }
    }

    /**
     * 按节目名在 Apple 播客目录里精确匹配后取回单集数据。
     * 用于旧订阅兜底：早期通过 feed.xyzfm.space 订阅的节目（feedUrl 仍是小宇宙地址）刷新失败时，
     * 用节目名找回同一节目；返回的 feed 沿用原 [feedUrl] 作为身份，已有单集与收听状态不会错位。
     */
    suspend fun fetchFeedByName(name: String, feedUrl: String): Result<RssFeed> {
        val query = name.trim()
        if (query.isEmpty()) return Result.failure(IOException("节目名称为空"))
        val candidates = ApplePodcastDirectory.search(query, limit = 15)
            .getOrElse { return Result.failure(it) }
        val match = pickBestMatch(candidates, query)
            ?: return Result.failure(IOException("在 Apple 播客里没有找到「$query」"))
        return fetchFeed(match.collectionId).map { it.copy(feedUrl = feedUrl) }
    }

    /** 目录搜索结果里挑出与节目名最匹配的一条：先精确相等，再包含关系（public 便于单元测试） */
    fun pickBestMatch(candidates: List<DiscoverPodcast>, name: String): DiscoverPodcast? {
        val target = normalizeTitle(name)
        if (target.isEmpty()) return null
        return candidates.firstOrNull { normalizeTitle(it.name) == target }
            ?: candidates.firstOrNull {
                val n = normalizeTitle(it.name)
                n.isNotEmpty() && (n.contains(target) || target.contains(n))
            }
    }

    private fun normalizeTitle(raw: String): String =
        raw.lowercase().replace(Regex("[\\s\\p{Punct}·・，。！？：；“”‘’（）()【】\\[\\]《》]+"), "")

    /** 解析 lookup JSON（public 便于单元测试）：节目条目 + podcastEpisode 列表 → RssFeed */
    fun parseFeed(json: String, collectionId: String): RssFeed {
        val results = JSONObject(json).optJSONArray("results") ?: throw IOException("Apple 播客目录数据格式异常")
        var showTitle = ""
        var author = ""
        var artwork: String? = null
        var showFeedUrl = ""
        val items = ArrayList<RssItem>()
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val wrapper = obj.optString("wrapperType")
            val kind = obj.optString("kind")
            if (wrapper == "podcastEpisode" || kind == "podcast-episode") {
                val title = obj.optString("trackName").trim()
                val audio = firstHttp(obj.optString("episodeUrl"), obj.optString("previewUrl"))
                if (title.isEmpty() && audio == null) continue
                val description = obj.optString("description").ifBlank { obj.optString("shortDescription") }.trim()
                val durationMs = obj.optLong("trackTimeMillis", 0L)
                items.add(
                    RssItem(
                        guid = obj.optString("trackId").ifBlank { obj.optString("episodeGuid") },
                        title = title,
                        description = description,
                        pubDateMillis = parseIsoDate(obj.optString("releaseDate")),
                        audioUrl = audio,
                        durationSec = if (durationMs > 0) (durationMs / 1000L).toInt() else null,
                        link = obj.optString("trackViewUrl").takeIf { it.startsWith("http") }.orEmpty(),
                        artworkUrl = firstHttp(obj.optString("artworkUrl600"), obj.optString("artworkUrl100")),
                        chaptersUrl = null
                    )
                )
                if (showTitle.isEmpty()) showTitle = obj.optString("collectionName").trim()
                if (showFeedUrl.isEmpty()) showFeedUrl = obj.optString("feedUrl").trim()
                if (artwork == null) artwork = firstHttp(obj.optString("artworkUrl600"), obj.optString("artworkUrl100"))
            } else if (wrapper == "track" || kind == "podcast") {
                showTitle = obj.optString("collectionName").ifBlank { obj.optString("trackName") }.trim().ifBlank { showTitle }
                author = obj.optString("artistName").trim().ifBlank { author }
                artwork = firstHttp(obj.optString("artworkUrl600"), obj.optString("artworkUrl100")) ?: artwork
                showFeedUrl = obj.optString("feedUrl").trim().ifBlank { showFeedUrl }
            }
        }
        val sorted = items.sortedByDescending { it.pubDateMillis ?: 0L }
        val summary = sorted.firstOrNull()?.description.orEmpty()
        return RssFeed(
            feedUrl = lookupUrl(collectionId),
            title = showTitle.ifBlank { "Apple 播客" },
            author = author.ifBlank { "Apple Podcasts" },
            description = summary,
            artworkUrl = artwork,
            items = sorted
        )
    }

    private fun firstHttp(vararg candidates: String): String? =
        candidates.firstOrNull { it.trim().startsWith("http://") || it.trim().startsWith("https://") }?.trim()

    private fun parseIsoDate(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
    }

    @Throws(IOException::class)
    private fun getJson(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "NoiseFloor/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("Apple 播客目录暂时不可用（HTTP $code）")
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) throw IOException("目录响应过大")
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            return String(bytes, Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    private fun mapNetworkError(err: Throwable): Throwable = when (err) {
        is UnknownHostException -> IOException("无法连接 Apple 播客，请检查网络")
        is SocketTimeoutException -> IOException("Apple 播客响应超时，请稍后重试")
        is javax.net.ssl.SSLException -> IOException("与 Apple 播客建立安全连接失败")
        else -> err
    }
}
