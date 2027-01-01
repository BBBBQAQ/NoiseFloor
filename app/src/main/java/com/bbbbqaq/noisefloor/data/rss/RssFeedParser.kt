package com.bbbbqaq.noisefloor.data.rss

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.Reader
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 轻量 RSS 订阅源解析器（Android 内置 XmlPullParser，不引入额外 XML 依赖）。
 *
 * 支持 RSS 2.0 与 Atom 的常见形态：
 *  - channel/title、description、itunes:author / managingEditor / author
 *  - item/title、description、itunes:summary、pubDate / published、guid、link
 *  - enclosure[url] 与 Atom link[rel=enclosure][href] 作为音频直链
 *  - itunes:duration（秒 / mm:ss / hh:mm:ss）
 * 命名空间前缀被忽略，仅比较本地标签名，因此 `<itunes:duration>` 与 `<duration>` 等效。
 */
object RssFeedParser {

    private data class ItemBuilder(
        var guid: String = "",
        var title: String = "",
        var description: String = "",
        var summary: String = "",
        var pubDateRaw: String = "",
        var audioUrl: String? = null,
        var durationRaw: String = "",
        var link: String = "",
        var artworkUrl: String? = null,
        val chapters: MutableList<EpisodeChapter> = mutableListOf(),
        var chaptersUrlRaw: String = ""
    ) {
        fun build(): RssItem {
            val directAudio = audioUrl?.trim()?.takeIf { it.isNotEmpty() }
            val linkAudio = link.trim().takeIf { looksLikeAudioUrl(it) }
            return RssItem(
                guid = guid,
                title = title,
                description = description,
                summary = summary,
                pubDateMillis = parsePubDate(pubDateRaw),
                audioUrl = directAudio ?: linkAudio,
                durationSec = parseDuration(durationRaw),
                link = link,
                artworkUrl = artworkUrl?.trim()?.takeIf { it.isNotEmpty() },
                chapters = chapters.sortedBy { it.startSec }.distinctBy { it.startSec },
                chaptersUrl = chaptersUrlRaw.trim().takeIf { it.isNotEmpty() }
            )
        }
    }

    /** 只解析最新的若干条单集：订阅时不需要为上千条历史单集耗尽内存与时间 */
    private const val MAX_ITEMS = 60

    /**
     * 流式解析：直接从 Reader 读取，不把整份 XML 读进内存（真实播客订阅源常有 10 MB+）。
     * 读完前 [MAX_ITEMS] 条单集即提前结束，单次订阅通常在数百毫秒内完成。
     */
    @Throws(Exception::class)
    fun parse(reader: Reader, feedUrl: String): RssFeed {
        val buffered = if (reader is BufferedReader) reader else BufferedReader(reader)
        // 预处理：去掉 BOM/开头空白/非法控制字符，补全未声明的 HTML 实体与漏闭合的 CDATA
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(LenientXmlReader(buffered))

        var feedTitle = ""
        var feedAuthor = ""
        var feedDesc = ""
        var feedArtwork: String? = null
        var insideChannelImage = false
        var insideItemImage = false
        var insideAuthor = false
        var insideOwner = false
        val items = mutableListOf<RssItem>()
        var inItem = false
        var current: ItemBuilder? = null
        val text = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = local(parser.name)
                    if (name == "item" || name == "entry") {
                        inItem = true
                        insideItemImage = false
                        current = ItemBuilder()
                    } else if (inItem && name == "chapter") {
                        // Podlove Simple Chapters: <psc:chapter start="00:01:23.000" title="..."/>
                        val startRaw = parser.getAttributeValue(null, "start")
                            ?: parser.getAttributeValue(null, "startTime")
                            ?: parser.getAttributeValue(null, "time")
                        val chapterTitle = parser.getAttributeValue(null, "title").orEmpty().trim()
                        val sec = parseChapterStart(startRaw)
                        if (sec != null && chapterTitle.isNotEmpty()) {
                            current?.chapters?.add(EpisodeChapter(title = chapterTitle.take(60), startSec = sec))
                        }
                    } else if (inItem && name == "chapters") {
                        // Podcasting 2.0: <podcast:chapters url="..." type="application/json+chapters"/>
                        val url = parser.getAttributeValue(null, "url")
                        val type = parser.getAttributeValue(null, "type").orEmpty()
                        if (!url.isNullOrBlank() && current?.chaptersUrlRaw.isNullOrBlank() &&
                            (type.isBlank() || type.contains("json", ignoreCase = true))
                        ) {
                            current?.chaptersUrlRaw = url.trim()
                        }
                    } else if (inItem && name == "image") {
                        // 单集封面：<itunes:image href="..."/>，也兼容 <image><url>...</url></image>
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank() && current?.artworkUrl.isNullOrBlank()) {
                            current?.artworkUrl = href.trim()
                        }
                        insideItemImage = true
                    } else if (!inItem && name == "image") {
                        // iTunes 常见 <itunes:image href="..."/>，也兼容 <image><url>...</url></image>
                        val href = parser.getAttributeValue(null, "href")
                        if (!href.isNullOrBlank() && feedArtwork.isNullOrBlank()) {
                            feedArtwork = href.trim()
                        }
                        insideChannelImage = true
                    } else if (inItem && name == "content" && current?.audioUrl == null) {
                        // MRSS: <media:content url="..." type="audio/mpeg"/>（部分平台只给 media:content 不给 enclosure）
                        val url = parser.getAttributeValue(null, "url")
                        val type = parser.getAttributeValue(null, "type").orEmpty()
                        val medium = parser.getAttributeValue(null, "medium").orEmpty()
                        if (!url.isNullOrBlank() && (
                                type.startsWith("audio", ignoreCase = true) ||
                                    medium.equals("audio", ignoreCase = true) ||
                                    (type.isBlank() && looksLikeAudioUrl(url))
                                )
                        ) {
                            current?.audioUrl = url
                        }
                    } else if (!inItem && name == "author") {
                        insideAuthor = true
                    } else if (!inItem && name == "owner") {
                        insideOwner = true
                    } else if (name == "enclosure" || name == "link") {
                        val url = parser.getAttributeValue(null, "url")
                            ?: parser.getAttributeValue(null, "href")
                        val type = parser.getAttributeValue(null, "type").orEmpty()
                        val rel = parser.getAttributeValue(null, "rel").orEmpty()
                        if (!url.isNullOrBlank() && inItem) {
                            if (name == "enclosure" || rel == "enclosure" || type.startsWith("audio/")) {
                                if (current?.audioUrl == null) current?.audioUrl = url
                            } else if (current?.link.isNullOrBlank()) {
                                current?.link = url
                            }
                        }
                    }
                    text.setLength(0)
                }

                XmlPullParser.TEXT -> text.append(parser.text)

                XmlPullParser.END_TAG -> {
                    val name = local(parser.name)
                    val value = text.toString().trim()
                    if (inItem) {
                        when (name) {
                            "title" -> if (current?.title.isNullOrBlank()) current?.title = value
                            "description" -> if (current?.description.isNullOrBlank()) current?.description = value
                            "summary" -> if (current?.summary.isNullOrBlank()) current?.summary = value
                            "pubdate", "published", "updated" -> if (current?.pubDateRaw.isNullOrBlank()) current?.pubDateRaw = value
                            "duration" -> if (current?.durationRaw.isNullOrBlank()) current?.durationRaw = value
                            "guid", "id" -> if (current?.guid.isNullOrBlank()) current?.guid = value
                            "link" -> if (current?.link.isNullOrBlank()) current?.link = value
                            "url" -> if (insideItemImage && current?.artworkUrl.isNullOrBlank()) current?.artworkUrl = value
                            "image" -> insideItemImage = false
                        }
                        if (name == "item" || name == "entry") {
                            current?.build()?.let { items.add(it) }
                            current = null
                            inItem = false
                            if (items.size >= MAX_ITEMS) {
                                feedTitle = feedTitle.ifBlank { "" }
                                return finish(feedUrl, feedTitle, feedAuthor, feedDesc, feedArtwork, items)
                            }
                        }
                    } else {
                        when (name) {
                            "title" -> if (feedTitle.isBlank()) feedTitle = value
                            "description", "subtitle", "summary" -> if (feedDesc.isBlank()) feedDesc = value
                            "author", "managingeditor", "creator" -> if (feedAuthor.isBlank()) feedAuthor = value
                            "name" -> if ((insideAuthor || insideOwner) && feedAuthor.isBlank()) feedAuthor = value
                            "url" -> if (insideChannelImage && feedArtwork.isNullOrBlank()) feedArtwork = value
                            "image" -> insideChannelImage = false
                        }
                        if (name == "author") insideAuthor = false
                        if (name == "owner") insideOwner = false
                    }
                    text.setLength(0)
                }
            }
            event = parser.next()
        }

        return finish(feedUrl, feedTitle, feedAuthor, feedDesc, feedArtwork, items)
    }

    private fun finish(
        feedUrl: String,
        feedTitle: String,
        feedAuthor: String,
        feedDesc: String,
        feedArtwork: String?,
        items: List<RssItem>
    ): RssFeed {
        if (feedTitle.isBlank() && items.isEmpty()) {
            throw IllegalArgumentException("不是有效的 RSS 订阅源")
        }
        return RssFeed(
            feedUrl = feedUrl,
            title = stripHtml(feedTitle),
            author = stripHtml(feedAuthor),
            description = stripHtml(feedDesc),
            artworkUrl = resolveUrl(feedArtwork, feedUrl),
            items = items.map { item ->
                val cu = item.chaptersUrl
                item.copy(
                    audioUrl = resolveUrl(item.audioUrl, feedUrl) ?: item.audioUrl,
                    artworkUrl = resolveUrl(item.artworkUrl, feedUrl),
                    chaptersUrl = if (cu.isNullOrBlank()) cu else resolveUrl(cu, feedUrl)
                )
            }
        )
    }

    private fun local(raw: String?): String = raw.orEmpty().substringAfter(':').lowercase()

    /** 封面地址可能写成协议相对（//host/img）或站内相对路径，按订阅源地址补全为绝对 http(s) 地址 */
    private fun resolveUrl(raw: String?, baseUrl: String): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        val resolved = when {
            s.startsWith("http://") || s.startsWith("https://") -> s
            s.startsWith("//") -> {
                val scheme = runCatching { URI(baseUrl).scheme }.getOrNull() ?: "https"
                "$scheme:$s"
            }
            else -> runCatching { URI(baseUrl).resolve(s).toString() }.getOrNull() ?: return null
        }
        return resolved.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    private fun parsePubDate(raw: String): Long? {
        if (raw.isBlank()) return null
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                    isLenient = true
                }
                fmt.parse(raw)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    /** 章节起始时间：秒数 / mm:ss / hh:mm:ss，均可带小数 */
    private fun parseChapterStart(raw: String?): Int? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val nums = s.split(':').map { it.trim().replace(',', '.').toDoubleOrNull() ?: return null }
        val sec = when (nums.size) {
            1 -> nums[0]
            2 -> nums[0] * 60 + nums[1]
            3 -> nums[0] * 3600 + nums[1] * 60 + nums[2]
            else -> return null
        }
        if (sec < 0 || sec > 24 * 3600) return null
        return sec.toInt()
    }

    private fun parseDuration(raw: String): Int? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.all { it.isDigit() }) return s.toIntOrNull()?.takeIf { it > 0 }
        val parts = s.split(':').mapNotNull { it.trim().toIntOrNull() }
        val sec = when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> return null
        }
        return sec.takeIf { it > 0 }
    }
}

private val AUDIO_EXT = Regex("\\.(mp3|m4a|aac|ogg|oga|opus|wav|flac|m4b)(\\?.*)?$", RegexOption.IGNORE_CASE)

/** 地址（可带相对路径或查询串）是否指向音频文件 */
private fun looksLikeAudioUrl(url: String): Boolean {
    val u = url.trim()
    if (u.isEmpty()) return false
    return AUDIO_EXT.containsMatchIn(u.substringBefore('#'))
}

private val HTML_ENTITY = Regex("&(#\\d+|#x[0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]{1,9});")
private val NAMED_TEXT_ENTITIES: Map<String, String> = mapOf(
    "nbsp" to " ", "ensp" to " ", "emsp" to " ", "thinsp" to " ", "amp" to "&", "lt" to "<",
    "gt" to ">", "quot" to "\"", "apos" to "'", "mdash" to "—", "ndash" to "–", "hellip" to "…",
    "ldquo" to "“", "rdquo" to "”", "lsquo" to "‘", "rsquo" to "’", "middot" to "·", "bull" to "•",
    "copy" to "©", "reg" to "®", "trade" to "™", "times" to "×", "divide" to "÷", "deg" to "°",
    "laquo" to "«", "raquo" to "»", "euro" to "€", "pound" to "£", "yen" to "¥", "sect" to "§",
    "para" to "¶", "zwj" to "", "zwnj" to "", "lrm" to "", "rlm" to ""
)

/** 解码 HTML 数字实体与常见命名实体（未知实体保持原样） */
private fun decodeHtmlEntities(input: String): String = HTML_ENTITY.replace(input) { m ->
    val raw = m.groupValues[1]
    if (raw.startsWith("#")) {
        val code = if (raw.startsWith("#x") || raw.startsWith("#X")) raw.substring(2).toIntOrNull(16) else raw.substring(1).toIntOrNull()
        if (code != null && code in 1..0x10FFFF && code !in 0xD800..0xDFFF) {
            runCatching { String(Character.toChars(code)) }.getOrDefault(" ")
        } else {
            " "
        }
    } else {
        NAMED_TEXT_ENTITIES[raw.lowercase()] ?: m.value
    }
}

/** 粗略去除 HTML 标签与实体，用于把 RSS 描述转成纯文本摘要 */
fun stripHtml(input: String): String {
    if (input.isBlank()) return ""
    var s = input.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
    s = s.replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>|</h[1-6]>"), "\n")
    s = s.replace(Regex("<[^>]+>"), " ")
    s = decodeHtmlEntities(s)
    s = s.replace(Regex("[ \\t\\u00A0]+"), " ")
    s = s.replace(Regex("\\n\\s*\\n+"), "\n")
    return s.trim()
}
