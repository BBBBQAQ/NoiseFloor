package com.bbbbqaq.noisefloor.data.rss

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParserException
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

/**
 * 订阅源抓取：使用系统 HttpURLConnection，避免为 RSS 再引入网络库。
 *
 * 关键点：
 *  - 自己跟随 301/302/303/307/308 重定向（含 http ↔ https 跨协议、相对 Location）。
 *    系统 HttpURLConnection 默认不跟随跨协议跳转，大量 `http://` 老订阅源因此订阅失败。
 *  - 显式声明 gzip 并自行解压，兼容只认 gzip 或强制 gzip 的 CDN。
 *  - 编码按 BOM → HTTP 头 → XML 声明 的顺序识别，兼容 GBK/GB2312 订阅源。
 *  - 拿到的是网页（HTML）时尝试自动发现页面里的 RSS / Atom 地址再抓取。
 *  - 错误信息直接给出可展示的中文原因。
 */
object RssFeedClient {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 6
    private const val MAX_DISCOVERY_HOPS = 2
    private const val MAX_HTML_BYTES = 512 * 1024
    private const val MAX_CHAPTER_BYTES = 512 * 1024
    private const val USER_AGENT = "NoiseFloor/1.0 (Android)"

    private class Fetched(
        val conn: HttpURLConnection,
        val stream: InputStream,
        val prefix: ByteArray,
        val charset: java.nio.charset.Charset,
        val contentType: String?,
        val finalUrl: URL
    )

    suspend fun fetch(rawUrl: String): Result<RssFeed> = withContext(Dispatchers.IO) {
        val normalizedInput = FeedFetchSupport.normalizeFeedInput(rawUrl)
        // 订阅源存的是 Apple 播客目录地址（小宇宙等托管源被限制时的替代数据源）：直接走目录取单集
        ApplePodcastCatalog.collectionIdFromLookupUrl(normalizedInput)?.let { collectionId ->
            return@withContext ApplePodcastCatalog.fetchFeed(collectionId)
        }
        // 小宇宙节目 / 单集网页链接：小宇宙 RSS 已关闭，直接解析公开网页里的节目与单集数据
        if (XiaoyuzhouWeb.isXiaoyuzhouLink(normalizedInput)) {
            return@withContext XiaoyuzhouWeb.fetchFeed(normalizedInput)
        }
        runCatching {
            val inputUrl = normalizedInput
            val url = FeedFetchSupport.parseHttpUrl(inputUrl)
            val feed = fetchFeed(url, inputUrl, discoveryHops = 0)
            if (feed.items.none { it.audioUrl?.startsWith("http") == true }) {
                throw IOException("订阅源里没有可播放的音频单集")
            }
            // Podcasting 2.0 章节文件（<podcast:chapters url="...">）：只补抓最新几期，失败静默忽略
            enrichJsonChapters(feed)
        }.recoverCatching { err -> throw mapError(err) }
    }

    private suspend fun fetchFeed(url: URL, originalUrl: String, discoveryHops: Int): RssFeed {
        val res = open(url)
        try {
            val head = String(res.prefix, res.charset)
            if (FeedFetchSupport.looksLikeHtml(res.contentType, head)) {
                // 用户贴的是网页地址：尝试从页面里找到 RSS / Atom 链接
                if (discoveryHops >= MAX_DISCOVERY_HOPS) throw IOException("订阅源跳转次数过多")
                val html = readLimitedText(res.stream, res.charset, MAX_HTML_BYTES)
                val links = FeedFetchSupport.extractFeedLinks(html, res.finalUrl.toString())
                if (links.isEmpty()) throw IOException("该地址是网页而不是 RSS 订阅源")
                var lastError: IOException? = null
                for (link in links.take(3)) {
                    try {
                        return fetchFeed(FeedFetchSupport.parseHttpUrl(link), originalUrl, discoveryHops + 1)
                    } catch (e: IOException) {
                        lastError = e
                    }
                }
                throw lastError ?: IOException("该地址是网页而不是 RSS 订阅源")
            }
            val feed = try {
                InputStreamReader(res.stream, res.charset).use { reader ->
                    RssFeedParser.parse(reader, res.finalUrl.toString())
                }
            } catch (e: SocketTimeoutException) {
                throw IOException("连接订阅源超时，请稍后重试")
            } catch (e: XmlPullParserException) {
                throw IOException("订阅源不是有效的 RSS / XML 格式")
            } catch (e: IllegalArgumentException) {
                throw IOException(e.message?.takeIf { it.isNotBlank() } ?: "不是有效的 RSS 订阅源")
            } catch (e: IOException) {
                if (e.message?.any { it.code > 127 } == true) throw e
                throw IOException("读取订阅源中断，请稍后重试")
            }
            // 对外仍用用户输入（归一化后）的地址作为订阅身份，刷新时重新走跳转；相对路径按最终地址补全
            return feed.copy(feedUrl = originalUrl)
        } finally {
            runCatching { res.stream.close() }
            runCatching { res.conn.disconnect() }
        }
    }

    /** 打开订阅地址并手动跟随重定向，返回解压后、带编码识别的字符流 */
    private fun open(start: URL): Fetched {
        var current = start
        val visited = HashSet<String>()
        var redirects = 0
        while (true) {
            if (!visited.add(current.toString())) throw IOException("订阅源重定向循环")
            val conn = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty(
                    "Accept",
                    "application/rss+xml, application/atom+xml, application/xml, text/xml, application/json, */*"
                )
                setRequestProperty("Accept-Encoding", "gzip")
            }
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                conn.disconnect()
                throw e
            }
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IOException(httpError(code))
                if (++redirects > MAX_REDIRECTS) throw IOException("订阅源重定向次数过多")
                val next = FeedFetchSupport.resolveLocation(current.toString(), location)
                    ?: throw IOException(httpError(code))
                current = FeedFetchSupport.parseHttpUrl(next)
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IOException(httpError(code))
            }
            val encoding = conn.contentEncoding.orEmpty().lowercase()
            var raw: InputStream = conn.inputStream
            if (encoding.contains("gzip")) {
                raw = GZIPInputStream(raw)
            } else if (encoding.contains("deflate")) {
                raw = InflaterInputStream(raw)
            }
            val buffered = BufferedInputStream(raw, 16 * 1024)
            val head = ByteArray(2048)
            var filled = 0
            while (filled < head.size) {
                val n = buffered.read(head, filled, head.size - filled)
                if (n < 0) break
                filled += n
            }
            val prefix = head.copyOf(filled)
            val charset = FeedFetchSupport.detectCharset(conn.contentType, prefix)
            val stream = java.io.SequenceInputStream(ByteArrayInputStream(prefix), buffered)
            return Fetched(conn, stream, prefix, charset, conn.contentType, current)
        }
    }

    private fun httpError(code: Int): String = when (code) {
        401, 403 -> "订阅源拒绝访问（HTTP $code）"
        404, 410 -> "订阅源不存在（HTTP $code）"
        in 500..599 -> "订阅源服务器出错（HTTP $code）"
        else -> "订阅源返回错误（HTTP $code）"
    }

    private fun mapError(err: Throwable): Throwable = when (err) {
        is UnknownHostException -> IOException("无法解析域名，请检查网络或地址拼写")
        is SocketTimeoutException -> IOException("连接订阅源超时，请稍后重试")
        is java.net.ConnectException -> IOException("无法连接到订阅服务器，请检查网络")
        is javax.net.ssl.SSLException -> IOException("与订阅源建立安全连接失败")
        is MalformedURLException -> IOException("地址格式不正确，请检查订阅地址")
        is java.io.FileNotFoundException -> IOException("订阅源不存在（HTTP 404）")
        is XmlPullParserException -> IOException("订阅源不是有效的 RSS / XML 格式")
        else -> err
    }

    private fun readLimitedText(input: InputStream, charset: java.nio.charset.Charset, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val want = minOf(buf.size, maxBytes - total)
            val n = input.read(buf, 0, want)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return String(out.toByteArray(), charset)
    }

    /** 抓取 <podcast:chapters> 指向的 JSON 章节文件并合并到对应单集；最多补 8 期，并发抓取，失败忽略 */
    private suspend fun enrichJsonChapters(feed: RssFeed): RssFeed = coroutineScope {
        val targets = feed.items.withIndex()
            .filter { (_, item) -> item.chapters.isEmpty() && !item.chaptersUrl.isNullOrBlank() }
            .take(8)
        if (targets.isEmpty()) return@coroutineScope feed
        val fetched = targets.map { (idx, item) ->
            async(Dispatchers.IO) { idx to fetchJsonChapters(item.chaptersUrl.orEmpty()) }
        }.awaitAll().filter { it.second.isNotEmpty() }.toMap()
        if (fetched.isEmpty()) return@coroutineScope feed
        feed.copy(items = feed.items.mapIndexed { idx, item ->
            val chapters = fetched[idx]
            if (chapters.isNullOrEmpty()) item else item.copy(chapters = chapters)
        })
    }

    private fun fetchJsonChapters(url: String): List<EpisodeChapter> = runCatching {
        val res = open(FeedFetchSupport.parseHttpUrl(url))
        try {
            val raw = readLimitedText(res.stream, res.charset, MAX_CHAPTER_BYTES)
            val arr = JSONObject(raw).optJSONArray("chapters") ?: return@runCatching emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val start = obj.optDouble("startTime", Double.NaN)
                val title = obj.optString("title").trim()
                if (title.isEmpty() || start.isNaN() || start < 0) return@mapNotNull null
                EpisodeChapter(title = title.take(60), startSec = start.toInt())
            }.sortedBy { it.startSec }.distinctBy { it.startSec }.take(60)
        } finally {
            runCatching { res.stream.close() }
            runCatching { res.conn.disconnect() }
        }
    }.getOrDefault(emptyList())
}
