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
 * 小宇宙节目网页（xiaoyuzhoufm.com/podcast/<id>、/episode/<id>）数据源。
 *
 * 小宇宙已关闭第三方 RSS（feed.xyzfm.space 返回 403），但公开网页仍可访问，
 * 页面内嵌的 __NEXT_DATA__ 含节目信息与最新单集（音频直链在 media.xyzcdn.net，可直接播放）。
 * 用于支持粘贴小宇宙节目/单集网页链接订阅，作为 Apple 播客目录之外的补充入口
 * （网页只展示最新 15 集；从「发现」页或 Apple Podcasts 链接订阅可拿到全部单集）。
 */
object XiaoyuzhouWeb {

    private const val MAX_BYTES = 4 * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val PAGE_BASE = "https://www.xiaoyuzhoufm.com"
    private const val USER_AGENT = "NoiseFloor/1.0 (Android)"

    private val NEXT_DATA = Regex(
        "<script[^>]*id\\s*=\\s*[\"']__NEXT_DATA__[\"'][^>]*>(.*?)</script>",
        RegexOption.DOT_MATCHES_ALL
    )

    /** 是否是小宇宙网页链接（节目页或单集页） */
    fun isXiaoyuzhouLink(url: String): Boolean = parseLink(url) != null

    /** 解析链接：返回 (kind, id)，kind 为 "podcast" 或 "episode"；不是小宇宙网页返回 null */
    private fun parseLink(url: String): Pair<String, String>? {
        val parsed = runCatching { URL(FeedFetchSupport.normalizeFeedInput(url)) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase().orEmpty()
        if (host != "xiaoyuzhoufm.com" && host != "www.xiaoyuzhoufm.com") return null
        val segments = parsed.path.orEmpty().trim('/').split('/').filter { it.isNotEmpty() }
        if (segments.size < 2) return null
        val kind = when (segments[0].lowercase()) {
            "podcast" -> "podcast"
            "episode" -> "episode"
            else -> return null
        }
        val id = segments[1].trim()
        if (id.isEmpty() || !id.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return null
        return kind to id
    }

    /** 规范化后的节目页地址（订阅身份）：/episode 链接会先解析出所属节目再归一化 */
    suspend fun fetchFeed(rawUrl: String): Result<RssFeed> = withContext(Dispatchers.IO) {
        runCatching {
            val (kind, id) = parseLink(rawUrl) ?: throw IOException("不是有效的小宇宙节目链接")
            val podcastId = if (kind == "podcast") id else resolvePodcastIdFromEpisode(id)
            val pageUrl = "$PAGE_BASE/podcast/$podcastId"
            val html = getText(pageUrl)
            val feed = parseFeed(html, pageUrl)
            if (feed.items.none { it.audioUrl?.startsWith("http") == true }) {
                throw IOException("该节目没有可播放的公开单集")
            }
            feed
        }.recoverCatching { err -> throw mapNetworkError(err) }
    }

    private suspend fun resolvePodcastIdFromEpisode(episodeId: String): String {
        val html = getText("$PAGE_BASE/episode/$episodeId")
        val pid = extractEpisodePodcastId(html)
            ?: throw IOException("无法从该单集链接找到所属节目")
        return pid
    }

    /** 从单集页 HTML 的 __NEXT_DATA__ 里取 episode.pid（public 便于单元测试） */
    fun extractEpisodePodcastId(html: String): String? {
        val data = extractNextData(html) ?: return null
        return runCatching {
            data.optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("episode")
                ?.optString("pid")?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** 解析节目页 HTML 里的 __NEXT_DATA__，转成统一的 [RssFeed]（public 便于单元测试） */
    fun parseFeed(html: String, pageUrl: String): RssFeed {
        val data = extractNextData(html) ?: throw IOException("小宇宙页面数据缺失，可能页面结构已调整")
        val podcast = data.optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("podcast")
            ?: throw IOException("该页面不是小宇宙节目页")
        val title = podcast.optString("title").trim()
        if (title.isEmpty()) throw IOException("小宇宙节目信息不完整")
        val author = podcast.optString("author").trim().ifBlank { "小宇宙" }
        val description = podcast.optString("description").trim()
            .ifBlank { podcast.optString("brief").trim() }
        val artwork = podcast.optJSONObject("image")?.let { firstHttp(it.optString("picUrl"), it.optString("thumbnailUrl")) }
        val episodes = podcast.optJSONArray("episodes")
        val items = ArrayList<RssItem>()
        if (episodes != null) {
            for (i in 0 until episodes.length()) {
                val ep = episodes.optJSONObject(i) ?: continue
                if (ep.optBoolean("isPrivateMedia", false)) continue
                val payType = ep.optString("payType").uppercase()
                if (payType.isNotEmpty() && payType != "FREE") continue
                val status = ep.optString("status").uppercase()
                if (status.isNotEmpty() && status != "NORMAL") continue
                val eid = ep.optString("eid").trim()
                val epTitle = ep.optString("title").trim()
                val audio = ep.optJSONObject("enclosure")?.optString("url")?.let { firstHttp(it) }
                    ?: ep.optJSONObject("media")?.optJSONObject("source")?.optString("url")?.let { firstHttp(it) }
                if (audio == null && epTitle.isEmpty()) continue
                val durationSec = ep.optDouble("duration", Double.NaN).takeIf { !it.isNaN() && it > 0 }?.toInt()
                val artworkEp = ep.optJSONObject("image")?.let { firstHttp(it.optString("picUrl"), it.optString("thumbnailUrl")) }
                items.add(
                    RssItem(
                        guid = eid,
                        title = epTitle,
                        description = ep.optString("description").trim().ifBlank { ep.optString("shownotes").trim() },
                        pubDateMillis = parseIsoDate(ep.optString("pubDate")),
                        audioUrl = audio,
                        durationSec = durationSec,
                        link = if (eid.isEmpty()) "" else "$PAGE_BASE/episode/$eid",
                        artworkUrl = artworkEp
                    )
                )
            }
        }
        val sorted = items.sortedByDescending { it.pubDateMillis ?: 0L }
        return RssFeed(
            feedUrl = pageUrl,
            title = title,
            author = author,
            description = description,
            artworkUrl = artwork,
            items = sorted
        )
    }

    private fun extractNextData(html: String): JSONObject? {
        val match = NEXT_DATA.find(html) ?: return null
        return runCatching { JSONObject(match.groupValues[1]) }.getOrNull()
    }

    private fun firstHttp(vararg candidates: String): String? =
        candidates.firstOrNull { it.trim().startsWith("http://") || it.trim().startsWith("https://") }?.trim()

    private fun parseIsoDate(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
    }

    @Throws(IOException::class)
    private fun getText(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("小宇宙页面暂时无法访问（HTTP $code）")
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) throw IOException("小宇宙页面过大")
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
        is UnknownHostException -> IOException("无法连接小宇宙，请检查网络")
        is SocketTimeoutException -> IOException("小宇宙页面响应超时，请稍后重试")
        is javax.net.ssl.SSLException -> IOException("与小宇宙建立安全连接失败")
        else -> err
    }
}
