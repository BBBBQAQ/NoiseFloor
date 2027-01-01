package com.bbbbqaq.noisefloor.data.backup

/**
 * 极简 JSON 读写器：项目运行时不依赖 kotlinx.serialization，而 Android 自带的 org.json
 * 在 JVM 单测里只是桩实现，因此备份格式自带一份纯 Kotlin 实现，保证编解码可以在无模拟器的单测里验证。
 *
 *  - 写出：Map / List / String / Number / Boolean / null，非 ASCII 字符保留原样（文件按 UTF-8 编码）
 *  - 读入：解析为 LinkedHashMap / ArrayList / String / Long 或 Double / Boolean / null
 *  - 语法错误统一抛 [BackupFormatException]
 */
internal object BackupJson {

    private const val MAX_DEPTH = 64

    fun stringify(value: Any?): String = buildString { write(this, value, 0) }

    private fun write(out: StringBuilder, value: Any?, depth: Int) {
        if (depth > MAX_DEPTH) throw BackupFormatException("备份文件嵌套层级过深")
        when (value) {
            null -> out.append("null")
            is String -> writeString(out, value)
            is Boolean -> out.append(if (value) "true" else "false")
            is Float -> if (value.isFinite()) out.append(value.toString()) else out.append("null")
            is Double -> if (value.isFinite()) out.append(value.toString()) else out.append("null")
            is Number -> out.append(value.toString())
            is Map<*, *> -> {
                out.append('{')
                var first = true
                for ((k, v) in value) {
                    if (!first) out.append(',')
                    first = false
                    writeString(out, k.toString())
                    out.append(':')
                    write(out, v, depth + 1)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                var first = true
                for (item in value) {
                    if (!first) out.append(',')
                    first = false
                    write(out, item, depth + 1)
                }
                out.append(']')
            }
            else -> writeString(out, value.toString())
        }
    }

    private fun writeString(out: StringBuilder, text: String) {
        out.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        out.append("\\u")
                        out.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        out.append(ch)
                    }
                }
            }
        }
        out.append('"')
    }

    fun parse(text: String): Any? {
        val parser = Parser(text)
        parser.skipWhitespace()
        if (parser.limit) throw BackupFormatException("备份文件内容为空")
        val value = parser.parseValue(0)
        parser.skipWhitespace()
        if (!parser.limit) throw BackupFormatException("备份文件末尾存在多余内容")
        return value
    }

    private class Parser(private val text: String) {
        private var pos = 0
        val limit: Boolean get() = pos >= text.length

        fun skipWhitespace() {
            while (pos < text.length) {
                when (text[pos]) {
                    ' ', '\t', '\n', '\r' -> pos++
                    else -> return
                }
            }
        }

        fun parseValue(depth: Int): Any? {
            if (depth > MAX_DEPTH) fail("备份文件嵌套层级过深")
            if (limit) fail("备份文件不完整")
            return when (val ch = text[pos]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> if (ch == '-' || ch in '0'..'9') parseNumber() else fail("备份文件不是有效的 JSON")
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (!limit && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (limit || text[pos] != '"') fail("备份文件的 JSON 对象键名缺失")
                val key = parseString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                map[key] = parseValue(depth)
                skipWhitespace()
                if (limit) fail("备份文件的 JSON 对象未闭合")
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> fail("备份文件的 JSON 对象格式有误")
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (!limit && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                skipWhitespace()
                list.add(parseValue(depth))
                skipWhitespace()
                if (limit) fail("备份文件的 JSON 数组未闭合")
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> fail("备份文件的 JSON 数组格式有误")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (limit) fail("备份文件的字符串未闭合")
                val ch = text[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        if (limit) fail("备份文件的转义序列不完整")
                        when (val esc = text[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) fail("备份文件的 Unicode 转义不完整")
                                val hex = text.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: fail("备份文件的 Unicode 转义无效")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> fail("备份文件含不支持的转义字符：\\$esc")
                        }
                    }
                    ch.code < 0x20 -> fail("备份文件的字符串含未转义的控制字符")
                    else -> sb.append(ch)
                }
            }
        }

        private fun parseNumber(): Any? {
            val start = pos
            if (!limit && text[pos] == '-') pos++
            while (!limit && text[pos] in '0'..'9') pos++
            var isFloat = false
            if (!limit && text[pos] == '.') {
                isFloat = true
                pos++
                while (!limit && text[pos] in '0'..'9') pos++
            }
            if (!limit && (text[pos] == 'e' || text[pos] == 'E')) {
                isFloat = true
                pos++
                if (!limit && (text[pos] == '+' || text[pos] == '-')) pos++
                while (!limit && text[pos] in '0'..'9') pos++
            }
            val raw = text.substring(start, pos)
            if (raw.isEmpty() || raw == "-") fail("备份文件的数字格式有误")
            return if (isFloat) raw.toDoubleOrNull() ?: fail("备份文件的数字格式有误")
            else raw.toLongOrNull() ?: raw.toDoubleOrNull() ?: fail("备份文件的数字格式有误")
        }

        private fun parseLiteral(word: String, value: Any?): Any? {
            if (!text.startsWith(word, pos)) fail("备份文件不是有效的 JSON")
            pos += word.length
            return value
        }

        private fun expect(ch: Char) {
            if (limit || text[pos] != ch) fail("备份文件不是有效的 JSON")
            pos++
        }

        private fun fail(message: String): Nothing = throw BackupFormatException(message)
    }
}
