package com.meinmusicplayer.data

/**
 * Minimal pure-Kotlin JSON writer/parser for Mein Player's on-device cache.
 * Values are Map<String, Any?>, List<Any?>, String, Long, Double, Boolean
 * or null. No third-party dependency, no network, files never leave device.
 */
internal object JsonLite {

    fun stringify(value: Any?): String {
        val sb = StringBuilder()
        writeValue(sb, value)
        return sb.toString()
    }

    private fun writeValue(sb: StringBuilder, value: Any?) {
        when (value) {
            null -> sb.append("null")
            is String -> writeString(sb, value)
            is Boolean -> sb.append(if (value) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(value.toString())
            is Float, is Double -> {
                val d = (value as Number).toDouble()
                if (d.isNaN() || d.isInfinite()) sb.append("null") else sb.append(d.toString())
            }
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k.toString())
                    sb.append(':')
                    writeValue(sb, v)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in value) {
                    if (!first) sb.append(',')
                    first = false
                    writeValue(sb, item)
                }
                sb.append(']')
            }
            is Array<*> -> writeValue(sb, value.asList())
            else -> writeString(sb, value.toString())
        }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> {
                    if (c.code < 0x20) {
                        sb.append("\\u")
                        sb.append(c.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        sb.append('"')
    }

    /** Parse [text]; returns null on any malformed input. */
    fun parse(text: String): Any? {
        val parser = Parser(text)
        return try {
            parser.skipWhitespace()
            val value = parser.parseValue()
            parser.skipWhitespace()
            if (!parser.atEnd()) null else value
        } catch (t: Throwable) {
            null
        }
    }

    private class Parser(private val text: String) {
        private var pos = 0

        fun atEnd(): Boolean = pos >= text.length

        fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }

        fun parseValue(): Any? {
            if (pos >= text.length) throw IllegalArgumentException("unexpected end")
            return when (text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumber()
            }
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!text.regionMatches(pos, literal, 0, literal.length)) {
                throw IllegalArgumentException("bad literal at $pos")
            }
            pos += literal.length
            return value
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                map[key] = parseValue()
                skipWhitespace()
                if (pos >= text.length) throw IllegalArgumentException("unterminated object")
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("expected , or } at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                skipWhitespace()
                list.add(parseValue())
                skipWhitespace()
                if (pos >= text.length) throw IllegalArgumentException("unterminated array")
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("expected , or ] at $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < text.length) {
                val c = text[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= text.length) throw IllegalArgumentException("bad escape")
                        when (val e = text[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (pos + 4 > text.length) throw IllegalArgumentException("bad \\u")
                                val hex = text.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> throw IllegalArgumentException("bad escape $e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("unterminated string")
        }

        private fun parseNumber(): Any {
            val start = pos
            if (pos < text.length && text[pos] == '-') pos++
            var isDouble = false
            while (pos < text.length) {
                val c = text[pos]
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    if (c == '.' || c == 'e' || c == 'E') isDouble = true
                    pos++
                } else {
                    break
                }
            }
            if (start == pos) throw IllegalArgumentException("bad value at $pos")
            val raw = text.substring(start, pos)
            return if (isDouble) raw.toDouble() else (raw.toLongOrNull() ?: raw.toDouble())
        }

        private fun expect(c: Char) {
            if (pos >= text.length || text[pos] != c) {
                throw IllegalArgumentException("expected $c at $pos")
            }
            pos++
        }
    }
}

// ---- Typed accessors over parsed JSON ----

internal fun Any?.asJsonObject(): Map<String, Any?>? {
    @Suppress("UNCHECKED_CAST")
    return this as? Map<String, Any?>
}

internal fun Any?.asJsonList(): List<Any?>? {
    @Suppress("UNCHECKED_CAST")
    return this as? List<Any?>
}

internal fun Map<String, Any?>.jsonString(key: String): String? = this[key] as? String

internal fun Map<String, Any?>.jsonLong(key: String): Long? = when (val v = this[key]) {
    is Long -> v
    is Int -> v.toLong()
    is Double -> v.toLong()
    else -> null
}

internal fun Map<String, Any?>.jsonInt(key: String): Int? = jsonLong(key)?.toInt()

internal fun Map<String, Any?>.jsonBoolean(key: String): Boolean? = this[key] as? Boolean
