package com.bbbbqaq.noisefloor.data.rss

import java.io.Reader

/**
 * 宽容的 XML 字符流预处理：在交给 XmlPullParser 之前修掉真实订阅源里常见的几类小毛病，
 * 避免整条订阅因为一处瑕疵直接解析失败：
 *  - 开头多余空白 / BOM / 零宽字符（XML 声明必须位于文档最前）
 *  - XML 1.0 非法控制字符
 *  - 未在 DOCTYPE 里声明的 HTML 命名实体（`&nbsp;`、`&mdash;` 等）与漏转义的裸 `&`
 *  - CDATA 区块里漏写结束标记 `]]>` 就遇到 `</item>` / `</entry>` 的情况（自动补齐并闭合被截断的标签）
 *
 * 正常合法的 RSS / Atom 内容原样通过；流式处理，不把整份订阅读入内存。
 */
internal class LenientXmlReader(source: Reader) : Reader() {

    private val src = source
    private val chunk = CharArray(8192)
    private val queue = ArrayDeque<String>()
    private var current: String = ""
    private var currentPos = 0
    private var eof = false
    private var closed = false
    private val sanitizer = Sanitizer()

    override fun read(cbuf: CharArray, off: Int, len: Int): Int {
        if (closed) return -1
        if (len == 0) return 0
        while (currentPos >= current.length) {
            if (queue.isNotEmpty()) {
                current = queue.removeFirst()
                currentPos = 0
                continue
            }
            if (eof) return -1
            val n = src.read(chunk)
            if (n < 0) {
                eof = true
                val tail = sanitizer.finish()
                if (tail.isNotEmpty()) queue.addLast(tail)
                continue
            }
            if (n == 0) continue
            val out = sanitizer.feed(chunk, n)
            if (out.isNotEmpty()) {
                current = out
                currentPos = 0
            }
        }
        val count = minOf(len, current.length - currentPos)
        current.toCharArray(cbuf, off, currentPos, currentPos + count)
        currentPos += count
        return count
    }

    override fun close() {
        if (closed) return
        closed = true
        src.close()
    }

    private class Sanitizer {
        private val out = StringBuilder(8192)
        private var started = false
        private var inCdata = false
        private var entity: StringBuilder? = null
        private var tagBuf: StringBuilder? = null
        private var cdataProbe: StringBuilder? = null
        private val cdataTail = StringBuilder(4)
        private val openTags = ArrayList<String>(16)

        fun feed(buf: CharArray, len: Int): String {
            out.setLength(0)
            var i = 0
            while (i < len) {
                val c = buf[i]
                if (!started) {
                    if (c == '\uFEFF' || c == '\u200B' || c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                        i++
                        continue
                    }
                    started = true
                }
                val ent = entity
                if (ent != null) {
                    if (c == ';') {
                        resolveEntity(ent.toString())
                        entity = null
                        i++
                        continue
                    }
                    if (ent.length >= 10 || !(c.isLetterOrDigit() || c == '#')) {
                        // 不是合法实体：按裸 & 转义后重新处理当前字符
                        out.append("&amp;").append(ent)
                        entity = null
                        continue
                    }
                    ent.append(c)
                    i++
                    continue
                }
                val tag = tagBuf
                if (tag != null) {
                    tag.append(c)
                    i++
                    handleTagBuffer(tag)
                    continue
                }
                if (inCdata) {
                    val probe = cdataProbe
                    if (probe != null) {
                        probe.append(c)
                        i++
                        if (c == '>') {
                            val text = probe.toString()
                            cdataProbe = null
                            if (isClosingFeedTag(text)) {
                                out.append("]]>")
                                closeTagsAbove(localName(text))
                                out.append(text)
                                updateStack(text)
                                inCdata = false
                                cdataTail.setLength(0)
                            } else {
                                out.append(text)
                                trackCdataTail(text)
                            }
                        } else if (probe.length > 16) {
                            out.append(probe)
                            cdataProbe = null
                        }
                        continue
                    }
                    if (c == '<') {
                        cdataProbe = StringBuilder().append(c)
                        i++
                        continue
                    }
                    out.append(if (isIllegalXmlChar(c)) ' ' else c)
                    i++
                    if (c == '>' && cdataTail.length >= 2 && cdataTail[cdataTail.length - 1] == ']' && cdataTail[cdataTail.length - 2] == ']') {
                        // 正常的 CDATA 结束标记 ]]>
                        inCdata = false
                        cdataTail.setLength(0)
                    } else {
                        cdataTail.append(c)
                        if (cdataTail.length > 2) cdataTail.deleteCharAt(0)
                    }
                    continue
                }
                when {
                    c == '<' -> {
                        tagBuf = StringBuilder().append(c)
                        i++
                    }
                    c == '&' -> {
                        entity = StringBuilder()
                        i++
                    }
                    isIllegalXmlChar(c) -> {
                        out.append(' ')
                        i++
                    }
                    else -> {
                        out.append(c)
                        i++
                    }
                }
            }
            return out.toString()
        }

        fun finish(): String {
            out.setLength(0)
            entity?.let { out.append("&amp;").append(it); entity = null }
            tagBuf?.let { out.append(it); tagBuf = null }
            cdataProbe?.let { out.append(it); cdataProbe = null }
            if (inCdata) {
                out.append("]]>")
                inCdata = false
            }
            // 下载被截断时补齐未闭合标签，让解析器尽量保留已经读到的单集
            while (openTags.isNotEmpty()) {
                out.append("</").append(openTags.removeAt(openTags.size - 1)).append('>')
            }
            return out.toString()
        }

        /** tagBuf 从 '<' 开始累积，直到判断出它是 CDATA / 注释 / 指令 / 普通标签或普通文本 */
        private fun handleTagBuffer(tag: StringBuilder) {
            val s = tag.toString()
            if (s == "<![CDATA[") {
                out.append(s)
                tagBuf = null
                inCdata = true
                cdataTail.setLength(0)
                return
            }
            if ("<![CDATA[".startsWith(s)) return
            if (s.startsWith("<!--")) {
                if (s.endsWith("-->") || s.length > 4000) {
                    out.append(s)
                    tagBuf = null
                }
                return
            }
            if (s.startsWith("<?")) {
                if (s.endsWith("?>") || s.length > 1000) {
                    out.append(s)
                    tagBuf = null
                }
                return
            }
            if (s.startsWith("<!")) {
                if (s.endsWith(">") || s.length > 4000) {
                    out.append(s)
                    tagBuf = null
                }
                return
            }
            if (s.length == 2 && !(s[1].isLetter() || s[1] == '/')) {
                // "< " 之类不是标签开头：原样当文本输出
                out.append(s)
                tagBuf = null
                return
            }
            if (s.endsWith(">")) {
                out.append(s)
                tagBuf = null
                updateStack(s)
                return
            }
            if (s.length > 400 || s.indexOf('<', 1) > 0) {
                // 过长或出现嵌套 '<'：按文本输出，避免吞掉正文
                out.append(s)
                tagBuf = null
            }
        }

        private fun updateStack(tag: String) {
            val inner = tag.trim().removePrefix("<").removeSuffix(">").trim()
            if (inner.isEmpty() || inner.startsWith("!") || inner.startsWith("?")) return
            if (inner.startsWith("/")) {
                val name = localName(inner)
                val idx = openTags.indexOfLast { it == name }
                if (idx >= 0) {
                    while (openTags.size > idx) openTags.removeAt(openTags.size - 1)
                }
                return
            }
            if (inner.endsWith("/")) return
            val name = localName(inner.substringBefore(' ').substringBefore('\t').substringBefore('\n').substringBefore('\r'))
            if (name.isNotEmpty()) openTags.add(name)
        }

        private fun closeTagsAbove(target: String) {
            val idx = openTags.indexOfLast { it == target }
            if (idx < 0) return
            while (openTags.size - 1 > idx) {
                out.append("</").append(openTags.removeAt(openTags.size - 1)).append('>')
            }
        }

        private fun localName(raw: String): String =
            raw.trim().removePrefix("<").removePrefix("/").removeSuffix(">").trim().substringAfter(':').lowercase()

        private fun trackCdataTail(text: String) {
            for (c in text) {
                cdataTail.append(c)
                if (cdataTail.length > 2) cdataTail.deleteCharAt(0)
            }
        }

        private fun resolveEntity(name: String) {
            if (name.isEmpty()) {
                out.append("&amp;")
                return
            }
            if (name.startsWith("#")) {
                val code = when {
                    name.startsWith("#x") || name.startsWith("#X") -> name.substring(2).toIntOrNull(16)
                    else -> name.substring(1).toIntOrNull()
                }
                if (code != null && isLegalCodePoint(code)) {
                    out.append('&').append(name).append(';')
                } else {
                    out.append(' ')
                }
                return
            }
            val lower = name.lowercase()
            if (lower in XML_ENTITIES) {
                out.append('&').append(name).append(';')
                return
            }
            val mapped = HTML_ENTITIES[lower]
            if (mapped != null) {
                out.append("&#").append(mapped).append(';')
            } else {
                out.append("&amp;").append(name).append(';')
            }
        }

        private fun isClosingFeedTag(text: String): Boolean {
            val t = text.trim().lowercase()
            return t == "</item>" || t == "</entry>" || t == "</channel>" || t == "</rss>" || t == "</feed>"
        }

        private fun isIllegalXmlChar(c: Char): Boolean {
            val code = c.code
            if (code < 0x20) return c != '\t' && c != '\n' && c != '\r'
            return code == 0xFFFE || code == 0xFFFF
        }

        private fun isLegalCodePoint(code: Int): Boolean {
            if (code == 0x9 || code == 0xA || code == 0xD) return true
            if (code < 0x20) return false
            if (code in 0xD800..0xDFFF) return false
            return code <= 0x10FFFF
        }
    }

    private companion object {
        val XML_ENTITIES = setOf("amp", "lt", "gt", "quot", "apos")

        /** 常见 HTML 命名实体 → Unicode 码点（订阅源正文里经常直接写这些而不包 CDATA） */
        val HTML_ENTITIES: Map<String, Int> = mapOf(
            "nbsp" to 0x00A0, "ensp" to 0x2002, "emsp" to 0x2003, "thinsp" to 0x2009,
            "zwnj" to 0x200C, "zwj" to 0x200D, "lrm" to 0x200E, "rlm" to 0x200F,
            "ndash" to 0x2013, "mdash" to 0x2014, "lsquo" to 0x2018, "rsquo" to 0x2019,
            "sbquo" to 0x201A, "ldquo" to 0x201C, "rdquo" to 0x201D, "bdquo" to 0x201E,
            "dagger" to 0x2020, "Dagger" to 0x2021, "bull" to 0x2022, "hellip" to 0x2026,
            "permil" to 0x2030, "lsaquo" to 0x2039, "rsaquo" to 0x203A, "euro" to 0x20AC,
            "trade" to 0x2122, "larr" to 0x2190, "uarr" to 0x2191, "rarr" to 0x2192,
            "darr" to 0x2193, "harr" to 0x2194, "minus" to 0x2212, "lowast" to 0x2217,
            "radic" to 0x221A, "infin" to 0x221E, "asymp" to 0x2248, "ne" to 0x2260,
            "le" to 0x2264, "ge" to 0x2265, "copy" to 0x00A9, "reg" to 0x00AE,
            "deg" to 0x00B0, "plusmn" to 0x00B1, "middot" to 0x00B7, "times" to 0x00D7,
            "divide" to 0x00F7, "sect" to 0x00A7, "para" to 0x00B6, "laquo" to 0x00AB,
            "raquo" to 0x00BB, "pound" to 0x00A3, "yen" to 0x00A5, "cent" to 0x00A2,
            "curren" to 0x00A4, "sup1" to 0x00B9, "sup2" to 0x00B2, "sup3" to 0x00B3,
            "frac14" to 0x00BC, "frac12" to 0x00BD, "frac34" to 0x00BE, "iexcl" to 0x00A1,
            "iquest" to 0x00BF, "brvbar" to 0x00A6, "uml" to 0x00A8, "macr" to 0x00AF,
            "acute" to 0x00B4, "cedil" to 0x00B8, "ordf" to 0x00AA, "ordm" to 0x00BA,
            "not" to 0x00AC, "shy" to 0x00AD, "micro" to 0x00B5, "alpha" to 0x03B1,
            "beta" to 0x03B2, "gamma" to 0x03B3, "delta" to 0x03B4, "pi" to 0x03C0,
            "sigma" to 0x03C3, "omega" to 0x03C9, "lambda" to 0x03BB, "mu" to 0x03BC,
            "spades" to 0x2660, "clubs" to 0x2663, "hearts" to 0x2665, "diams" to 0x2666,
            "star" to 0x2606, "phone" to 0x260E, "check" to 0x2713, "cross" to 0x2717
        )
    }
}
