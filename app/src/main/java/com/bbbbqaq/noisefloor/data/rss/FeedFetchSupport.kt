package com.bbbbqaq.noisefloor.data.rss

import java.net.MalformedURLException
import java.net.URI
import java.net.URL
import java.nio.charset.Charset

/**
 * 订阅抓取里的纯逻辑辅助（不依赖 Android API，可在 JVM 单元测试直接验证）：
 *  - [normalizeFeedInput]：容忍 `feed://`、`itpc://` 等播客客户端常见写法与首尾空白/换行
 *  - [resolveLocation]：按 RFC 3986 解析重定向 Location（相对路径、协议相对、跨 http/https）
 *  - [detectCharset]：BOM → HTTP 头 → XML 声明，解决 GBK/GB2312 等非 UTF-8 订阅源乱码
 *  - [extractFeedLinks]：网页地址自动发现 `<link rel="alternate" type="application/rss+xml">`
 *  - [applePodcastIdFromLink]：识别 Apple Podcasts 网页链接里的节目 ID
 */
object FeedFetchSupport {

    private val WHITESPACE = Regex("[\\s\\uFEFF\\u200B]+")

    /** 播客客户端常见的订阅地址写法统一成 http(s)；只清理空白，不改动路径内容 */
    fun normalizeFeedInput(raw: String): String {
        val trimmed = raw.trim().trim('\uFEFF', '\u200B')
        if (trimmed.isEmpty()) return ""
        val compact = trimmed.replace(WHITESPACE, "")
        val lower = compact.lowercase()
        return when {
            lower.startsWith("feed:https://") -> compact.substring(5)
            lower.startsWith("feed:http://") -> compact.substring(5)
            lower.startsWith("feed://") -> "http://" + compact.substring(7)
            lower.startsWith("itpc://") -> "http://" + compact.substring(7)
            lower.startsWith("podcast://") -> "http://" + compact.substring(10)
            lower.startsWith("pcast://") -> "http://" + compact.substring(8)
            else -> compact
        }
    }

    /** 解析 http(s) 地址；格式错误给出可展示的中文原因 */
    fun parseHttpUrl(raw: String): URL {
        val text = normalizeFeedInput(raw)
        val url = try {
            URL(text)
        } catch (e: MalformedURLException) {
            throw java.io.IOException("地址格式不正确，请检查订阅地址")
        }
        val protocol = url.protocol.lowercase()
        if (protocol != "http" && protocol != "https") {
            throw java.io.IOException("仅支持 http / https 订阅地址")
        }
        if (url.host.isNullOrBlank()) {
            throw java.io.IOException("地址格式不正确，请检查订阅地址")
        }
        return url
    }

    /** 把重定向 Location 解析为绝对 http(s) 地址；非 http(s) 或无法解析返回 null */
    fun resolveLocation(baseUrl: String, location: String): String? {
        val loc = location.trim().trim('"')
        if (loc.isEmpty()) return null
        val resolved = try {
            val base = URI(baseUrl)
            val target = base.resolve(loc)
            if (target.scheme == null) {
                URI("${base.scheme}://${base.rawAuthority}").resolve(loc)
            } else {
                target
            }
        } catch (e: Exception) {
            return null
        }
        val scheme = resolved.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        return resolved.toString()
    }

    /**
     * 判断订阅源文本编码：BOM 优先，其次 HTTP 头 charset，再其次 XML 声明 encoding，默认 UTF-8。
     * 真实中文播客里有相当一部分只在 XML 声明里写 `encoding="GBK"`，HTTP 头不带 charset。
     */
    fun detectCharset(contentType: String?, prefix: ByteArray): Charset {
        if (prefix.size >= 3 && prefix[0] == 0xEF.toByte() && prefix[1] == 0xBB.toByte() && prefix[2] == 0xBF.toByte()) {
            return Charsets.UTF_8
        }
        if (prefix.size >= 2) {
            val b0 = prefix[0].toInt() and 0xFF
            val b1 = prefix[1].toInt() and 0xFF
            if (b0 == 0xFE && b1 == 0xFF) return Charsets.UTF_16BE
            if (b0 == 0xFF && b1 == 0xFE) return Charsets.UTF_16LE
        }
        val headerCharset = contentType
            ?.let { Regex("charset\\s*=\\s*[\"']?([^;\"'\\s]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.getOrNull(1) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val ascii = String(prefix, Charsets.ISO_8859_1)
        val xmlCharset = Regex(
            "^\\s*<\\?xml[^>]*encoding\\s*=\\s*[\"']([A-Za-z0-9._\\-]+)[\"']",
            RegexOption.IGNORE_CASE
        ).find(ascii)?.groupValues?.getOrNull(1)
        val candidate = headerCharset ?: xmlCharset ?: return Charsets.UTF_8
        return charsetOrNull(candidate)
            ?: xmlCharset?.let(::charsetOrNull)
            ?: Charsets.UTF_8
    }

    private fun charsetOrNull(name: String): Charset? {
        val normalized = name.trim().lowercase()
        // GB2312 站点实际常混用 GBK 字符，按 GBK 解码更稳妥
        val alias = when (normalized) {
            "gb2312", "gb_2312", "gb_2312-80", "gbk", "x-gbk", "cp936", "ms936" -> "GBK"
            "utf8" -> "UTF-8"
            else -> name.trim()
        }
        return runCatching { Charset.forName(alias) }.getOrNull()
    }

    /** 根据响应开头判断是不是 HTML 页面（而不是订阅源 XML） */
    fun looksLikeHtml(contentType: String?, headText: String): Boolean {
        val trimmed = headText.trimStart('\uFEFF', ' ', '\n', '\r', '\t').lowercase()
        if (trimmed.startsWith("<!doctype html") || trimmed.startsWith("<html")) return true
        if (trimmed.startsWith("<?xml") || trimmed.startsWith("<rss") || trimmed.startsWith("<feed") ||
            trimmed.startsWith("<rdf")
        ) return false
        return contentType.orEmpty().contains("html", ignoreCase = true)
    }

    /**
     * 从网页 HTML 里提取 RSS / Atom 自动发现地址：
     * 优先 `<link rel="alternate" type="application/rss+xml|atom+xml|xml" href="...">`，
     * 没有时退回页面里形如 `.../feed.xml`、`.../rss` 的链接。
     */
    fun extractFeedLinks(html: String, baseUrl: String): List<String> {
        if (html.isBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        val linkTag = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
        val attr = Regex("([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))")
        for (m in linkTag.findAll(html)) {
            val attrs = HashMap<String, String>()
            for (a in attr.findAll(m.value)) {
                val key = a.groupValues[1].lowercase()
                val value = a.groupValues[2].ifEmpty { a.groupValues[3] }.ifEmpty { a.groupValues[4] }
                attrs[key] = value
            }
            val rel = attrs["rel"].orEmpty().lowercase()
            val type = attrs["type"].orEmpty().lowercase()
            val href = attrs["href"].orEmpty().trim()
            if (href.isEmpty() || !rel.contains("alternate")) continue
            val isFeedType = type.contains("rss") || type.contains("atom") || type.contains("xml")
            if (!isFeedType) continue
            resolveLocation(baseUrl, href)?.let { out.add(it) }
        }
        if (out.isNotEmpty()) return out.toList()
        // 没有标准 link 标签：退而扫描 <a href> 里明显指向订阅源的地址
        val anchor = Regex("<a\\b[^>]*href\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)')", RegexOption.IGNORE_CASE)
        for (m in anchor.findAll(html)) {
            val href = m.groupValues[1].ifEmpty { m.groupValues[2] }.trim()
            if (href.isEmpty()) continue
            val lower = href.lowercase()
            val looksFeed = lower.endsWith(".xml") || lower.endsWith(".rss") || lower.endsWith("/feed") ||
                lower.endsWith("/rss") || lower.endsWith("/atom.xml") || lower.contains("rss.xml") ||
                lower.contains("/feed/")
            if (!looksFeed) continue
            resolveLocation(baseUrl, href)?.let { out.add(it) }
            if (out.size >= 5) break
        }
        return out.toList()
    }

    /** 是否是小宇宙托管的订阅源（feed.xyzfm.space）；该域名已对第三方客户端启用 IP 白名单 */
    fun isXiaoyuzhouFeed(url: String): Boolean {
        val host = runCatching { URL(normalizeFeedInput(url)).host }.getOrNull()?.lowercase().orEmpty()
        return host == "feed.xyzfm.space" || host.endsWith(".xyzfm.space")
    }

    /** 识别 Apple Podcasts 节目网页链接（podcasts.apple.com/.../id123456）里的数字 ID */
    fun applePodcastIdFromLink(url: String): String? {
        val m = Regex(
            "^https?://(?:podcasts|itunes)\\.apple\\.com/(?:[a-z]{2}/)?.*?/id(\\d{4,})(?:[/?#].*)?$",
            RegexOption.IGNORE_CASE
        ).find(url.trim()) ?: return null
        return m.groupValues[1]
    }
}
