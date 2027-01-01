package com.bbbbqaq.noisefloor.data.rss

import com.bbbbqaq.noisefloor.data.DirectoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/** Apple Podcasts 目录里的一条推荐节目（尚未订阅） */
data class DiscoverPodcast(
    val collectionId: String,
    val name: String,
    val artist: String,
    val genre: String,
    val summary: String = "",
    /** 封面图地址（榜单取 im:image 最大图，搜索取 artworkUrl600） */
    val artworkUrl: String = "",
    /** 搜索接口直接返回的 RSS 地址；榜单接口没有该字段，订阅时通过 lookup 补全 */
    val feedUrl: String? = null,
    val episodeCount: Int? = null
)

/**
 * 苹果播客目录（Apple Podcasts / iTunes）客户端：
 *  - [top]     中文区热门榜 https://itunes.apple.com/cn/rss/toppodcasts/limit=25/json
 *  - [search]  目录搜索   https://itunes.apple.com/search?media=podcast&entity=podcast&country=cn
 *  - [resolveFeedUrl] 用 collectionId 通过 lookup 取回 RSS 地址
 *  - [details] 用 collectionId 通过 lookup 补全简介 / 封面 / 集数（搜索接口不含简介）
 * 只读取公开目录元数据，不依赖 Apple 私有接口；订阅仍走用户自己的 RSS 解析与落位流程。
 */
object ApplePodcastDirectory {

    private const val BASE = "https://itunes.apple.com"
    private const val COUNTRY = "cn"
    private const val MAX_BYTES = 2 * 1024 * 1024

    private fun topKey(limit: Int) = "apple:top:$limit"
    private fun searchKey(term: String, limit: Int) = "apple:search:${term.trim().lowercase()}:$limit"
    private fun detailsKey(collectionId: String) = "apple:details:$collectionId"

    /** 同步探缓存：发现页首帧即取，命中时不再闪「正在读取」 */
    @Suppress("UNCHECKED_CAST")
    fun peekTop(limit: Int = 25): List<DiscoverPodcast>? =
        DirectoryCache.peek(topKey(limit)) as? List<DiscoverPodcast>

    @Suppress("UNCHECKED_CAST")
    fun peekSearch(term: String, limit: Int = 25): List<DiscoverPodcast>? =
        DirectoryCache.peek(searchKey(term, limit)) as? List<DiscoverPodcast>

    suspend fun top(limit: Int = 25): Result<List<DiscoverPodcast>> {
        peekTop(limit)?.let { return Result.success(it) }
        return withContext(Dispatchers.IO) {
            runCatching {
                parseTop(getJson("$BASE/$COUNTRY/rss/toppodcasts/limit=$limit/json"))
            }.mapNetworkError().onSuccess { list ->
                if (list.isNotEmpty()) DirectoryCache.put(topKey(limit), list)
            }
        }
    }

    suspend fun search(term: String, limit: Int = 25): Result<List<DiscoverPodcast>> {
        peekSearch(term, limit)?.let { return Result.success(it) }
        return withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(term.trim(), "UTF-8")
                parseSearch(
                    getJson("$BASE/search?media=podcast&entity=podcast&country=$COUNTRY&lang=zh_cn&limit=$limit&term=$encoded")
                )
            }.mapNetworkError().onSuccess { list ->
                if (list.isNotEmpty()) DirectoryCache.put(searchKey(term, limit), list)
            }
        }
    }

    suspend fun resolveFeedUrl(collectionId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val json = getJson("$BASE/lookup?id=$collectionId&entity=podcast&country=$COUNTRY")
            val feedUrl = JSONObject(json).optJSONArray("results")
                ?.optJSONObject(0)
                ?.optString("feedUrl")
                .orEmpty()
            if (!feedUrl.startsWith("http://") && !feedUrl.startsWith("https://")) {
                throw IOException("该节目未公开 RSS 地址，暂无法订阅")
            }
            feedUrl
        }.mapNetworkError()
    }

    /**
     * 按 collectionId 拉取目录详情：搜索接口没有简介字段，进入简介预览时用本方法补全；
     * 顺带拿到 artworkUrl600 与 feedUrl，订阅时可省去一次 lookup。
     */
    suspend fun details(collectionId: String): Result<DiscoverPodcast?> {
        (DirectoryCache.peek(detailsKey(collectionId)) as? DiscoverPodcast)?.let { return Result.success(it) }
        return withContext(Dispatchers.IO) {
        runCatching {
            val json = getJson("$BASE/lookup?id=$collectionId&entity=podcast&country=$COUNTRY")
            JSONObject(json).optJSONArray("results")?.optJSONObject(0)?.let { obj ->
                val name = obj.optString("collectionName").trim()
                if (name.isEmpty()) return@let null
                DiscoverPodcast(
                    collectionId = collectionId,
                    name = name,
                    artist = obj.optString("artistName").trim().ifBlank { "Apple Podcasts" },
                    genre = obj.optString("primaryGenreName").trim().ifBlank { "播客" },
                    summary = cleanText(obj.optString("description")),
                    artworkUrl = pickArtwork(obj.optString("artworkUrl600"), obj.optString("artworkUrl100")),
                    feedUrl = obj.optString("feedUrl").takeIf { it.startsWith("http://") || it.startsWith("https://") },
                    episodeCount = obj.optInt("trackCount", 0).takeIf { it > 0 }
                )
            }
        }.mapNetworkError().onSuccess { detail ->
            if (detail != null) DirectoryCache.put(detailsKey(collectionId), detail)
        }
        }
    }

    private fun parseTop(json: String): List<DiscoverPodcast> {
        val feed = JSONObject(json).optJSONObject("feed") ?: throw IOException("榜单数据格式异常")
        val entry = feed.opt("entry") ?: return emptyList()
        val arr: JSONArray = when (entry) {
            is JSONArray -> entry
            is JSONObject -> JSONArray().put(entry)
            else -> return emptyList()
        }
        val out = ArrayList<DiscoverPodcast>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optJSONObject("im:name")?.optString("label").orEmpty().trim()
            val id = obj.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id").orEmpty().trim()
            if (name.isEmpty() || id.isEmpty()) continue
            val artist = obj.optJSONObject("im:artist")?.optString("label").orEmpty().trim()
            val genre = obj.optJSONObject("category")
                ?.optJSONObject("attributes")
                ?.optString("label")
                .orEmpty()
                .trim()
                .ifBlank { "播客" }
            val summary = cleanText(obj.optJSONObject("summary")?.optString("label").orEmpty())
            // im:image 数组按尺寸递增排列（55/60/100/170 …），取最后一个可用地址
            val images = obj.optJSONArray("im:image")
            val artworkUrl = if (images != null) {
                (images.length() - 1 downTo 0)
                    .asSequence()
                    .mapNotNull { idx -> images.optJSONObject(idx)?.optString("label") }
                    .firstOrNull { it.startsWith("http") }
                    .orEmpty()
            } else ""
            out.add(
                DiscoverPodcast(
                    collectionId = id,
                    name = name,
                    artist = artist.ifBlank { "Apple Podcasts" },
                    genre = genre,
                    summary = summary,
                    artworkUrl = artworkUrl
                )
            )
        }
        return out
    }

    private fun parseSearch(json: String): List<DiscoverPodcast> {
        val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
        val out = LinkedHashMap<String, DiscoverPodcast>()
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val id = obj.optString("collectionId").ifBlank { obj.optString("trackId") }.trim()
            val name = obj.optString("collectionName").ifBlank { obj.optString("trackName") }.trim()
            if (id.isEmpty() || name.isEmpty()) continue
            val feedUrl = obj.optString("feedUrl").takeIf { it.startsWith("http://") || it.startsWith("https://") }
            out.putIfAbsent(
                id,
                DiscoverPodcast(
                    collectionId = id,
                    name = name,
                    artist = obj.optString("artistName").trim().ifBlank { "Apple Podcasts" },
                    genre = obj.optString("primaryGenreName").trim().ifBlank { "播客" },
                    // 搜索接口不含节目简介，用分类与集数补充信息密度；点开简介预览时由 details() 补全
                    summary = "",
                    artworkUrl = pickArtwork(obj.optString("artworkUrl600"), obj.optString("artworkUrl100")),
                    feedUrl = feedUrl,
                    episodeCount = obj.optInt("trackCount", 0).takeIf { it > 0 }
                )
            )
        }
        return out.values.toList()
    }

    private fun pickArtwork(primary: String, fallback: String): String {
        val candidate = primary.ifBlank { fallback }
        return if (candidate.startsWith("http://") || candidate.startsWith("https://")) candidate else ""
    }

    /** 目录简介常混有 HTML 标签、数字实体与多余换行：统一转成干净的纯文本 */
    private fun cleanText(raw: String): String {
        if (raw.isBlank()) return ""
        var text = raw
            .replace(Regex("(?i)<br\\s*/?>"), " ")
            .replace(Regex("<[^>]+>"), " ")
        text = Regex("&#(\\d+);").replace(text) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else " "
        }
        text = text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&hellip;", "…")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
        return text.replace(Regex("\\s+"), " ").trim()
    }

    @Throws(IOException::class)
    private fun getJson(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "NoiseFloor/0.3 (Android)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("Apple Podcasts 目录暂时不可用（HTTP $code）")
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

    private fun <T> Result<T>.mapNetworkError(): Result<T> = recoverCatching { err ->
        when (err) {
            is UnknownHostException -> throw IOException("无法连接 Apple Podcasts，请检查网络")
            is SocketTimeoutException -> throw IOException("Apple Podcasts 响应超时，请稍后重试")
            is javax.net.ssl.SSLException -> throw IOException("与 Apple Podcasts 建立安全连接失败")
            else -> throw err
        }
    }
}
