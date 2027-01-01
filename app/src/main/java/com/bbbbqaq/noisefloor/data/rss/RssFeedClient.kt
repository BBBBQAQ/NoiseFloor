package com.bbbbqaq.noisefloor.data.rss

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * 订阅源抓取：使用系统 HttpURLConnection，避免为 RSS 再引入网络库。
 * 限制 2 MB 体积、8s 连接 / 12s 读取超时，跟随重定向；错误信息直接给出可展示的中文原因。
 */
object RssFeedClient {

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000

    suspend fun fetch(feedUrl: String): Result<RssFeed> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL(feedUrl)
            if (url.protocol != "http" && url.protocol != "https") {
                throw IOException("仅支持 http / https 订阅地址")
            }
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "NoiseFloor/0.3 (Android)")
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IOException(
                        when (code) {
                            401, 403 -> "订阅源拒绝访问（HTTP $code）"
                            404 -> "订阅源不存在（HTTP 404）"
                            else -> "订阅源返回错误（HTTP $code）"
                        }
                    )
                }
                // 流式解析：不整份读入内存，10 MB+ 的真实订阅源也可直接订阅
                val charset = parseCharset(conn.contentType)
                val feed = conn.inputStream.use { input ->
                    InputStreamReader(input, charset).use { reader ->
                        RssFeedParser.parse(reader, feedUrl)
                    }
                }
                if (feed.items.none { it.audioUrl?.startsWith("http") == true }) {
                    throw IOException("订阅源里没有可播放的音频单集")
                }
                // Podcasting 2.0 章节文件（<podcast:chapters url="...">）：只补抓最新几期，失败静默忽略
                enrichJsonChapters(feed)
            } finally {
                conn.disconnect()
            }
        }.recoverCatching { err ->
            if (err is java.net.UnknownHostException) throw IOException("无法解析域名，请检查网络或地址拼写")
            if (err is java.net.SocketTimeoutException) throw IOException("连接订阅源超时，请稍后重试")
            if (err is java.net.ConnectException) throw IOException("无法连接到订阅服务器，请检查网络")
            if (err is IllegalArgumentException && err.message?.contains("Malformed") == true) throw IOException("地址格式不正确")
            if (err is java.io.FileNotFoundException) throw IOException("订阅源不存在（HTTP 404）")
            if (err is org.xmlpull.v1.XmlPullParserException) throw IOException("订阅源不是有效的 RSS / XML 格式")
            throw err
        }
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
        val u = URL(url)
        if (u.protocol != "http" && u.protocol != "https") return@runCatching emptyList()
        val conn = (u.openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 6_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "NoiseFloor/0.3 (Android)")
            setRequestProperty("Accept", "application/json+chapters, application/json, */*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) return@runCatching emptyList()
            val raw = conn.inputStream.use { input ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                input.reader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        val n = reader.read(buf)
                        if (n <= 0) break
                        sb.append(buf, 0, n)
                        if (sb.length > 512 * 1024) break
                    }
                }
                sb.toString()
            }
            val arr = JSONObject(raw).optJSONArray("chapters") ?: return@runCatching emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val start = obj.optDouble("startTime", Double.NaN)
                val title = obj.optString("title").trim()
                if (title.isEmpty() || start.isNaN() || start < 0) return@mapNotNull null
                EpisodeChapter(title = title.take(60), startSec = start.toInt())
            }.sortedBy { it.startSec }.distinctBy { it.startSec }.take(60)
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(emptyList())

    private fun parseCharset(contentType: String?): java.nio.charset.Charset {
        val name = contentType
            ?.let { Regex("charset=([^;]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.getOrNull(1) }
            ?.trim()?.trim('"')
            ?: return Charsets.UTF_8
        return runCatching { java.nio.charset.Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
    }
}
