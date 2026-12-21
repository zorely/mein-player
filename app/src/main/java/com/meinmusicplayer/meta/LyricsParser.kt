package com.meinmusicplayer.meta

import com.meinmusicplayer.model.LyricLine
import com.meinmusicplayer.model.LyricWord
import com.meinmusicplayer.model.Lyrics

/**
 * LRC and TTML lyric parsing, written from the public format conventions.
 * TTML uses a small hand-written XML scanner (no android.util.Xml, no
 * javax.xml) so it runs identically on Android and in JVM unit tests.
 */
object LyricsParser : LyricsParserApi {

    // ------------------------------------------------------------------ LRC

    private val LRC_TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val LRC_WORD_TAG = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val LRC_OFFSET = Regex("""(?i)\[offset:\s*([+-]?\d+)\s*]""")

    private fun lrcTagMs(min: String, sec: String, frac: String?): Long {
        val fractionMs = when {
            frac == null -> 0L
            frac.length == 1 -> frac.toLong() * 100
            frac.length == 2 -> frac.toLong() * 10
            else -> frac.toLong()
        }
        return min.toLong() * 60_000 + sec.toLong() * 1000 + fractionMs
    }

    override fun parseLrc(text: String): Lyrics? {
        if (text.isBlank()) return null
        // [offset:+500] means "show lyrics 500ms earlier", so the
        // effective start is tag time minus offset.
        val offsetMs = LRC_OFFSET.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        data class Raw(val startMs: Long, val text: String, val words: List<LyricWord>)
        val raw = ArrayList<Raw>()
        for (line in text.lineSequence()) {
            val tags = LRC_TIME_TAG.findAll(line).toList()
            if (tags.isEmpty()) continue // metadata or plain text line
            val content = line.substring(tags.last().range.last + 1)
            val words = parseEnhancedLrcWords(content, offsetMs)
            val cleanText = LRC_WORD_TAG.replace(content, "").trim()
            for (tag in tags) {
                val start = (lrcTagMs(tag.groupValues[1], tag.groupValues[2], tag.groupValues[3].ifEmpty { null }) - offsetMs)
                    .coerceAtLeast(0)
                raw += Raw(start, cleanText, if (tags.size == 1) words else emptyList())
            }
        }
        if (raw.isEmpty()) return null
        raw.sortBy { it.startMs }
        // Convention: a second line at the same timestamp is the
        // translation, a third is the transliteration.
        val merged = ArrayList<LyricLine>()
        var i = 0
        while (i < raw.size) {
            val first = raw[i]
            var translation: String? = null
            var transliteration: String? = null
            var j = i + 1
            while (j < raw.size && raw[j].startMs == first.startMs) {
                when {
                    translation == null -> translation = raw[j].text.ifEmpty { null }
                    transliteration == null -> transliteration = raw[j].text.ifEmpty { null }
                    else -> translation = listOfNotNull(translation, raw[j].text.ifEmpty { null })
                        .joinToString(" ")
                }
                j++
            }
            merged += LyricLine(
                startMs = first.startMs,
                text = first.text,
                translation = translation,
                transliteration = transliteration,
                words = first.words,
            )
            i = j
        }
        val withEnds = merged.mapIndexed { index, line ->
            val nextStart = merged.getOrNull(index + 1)?.startMs
            line.copy(endMs = nextStart ?: 0L)
        }
        return Lyrics(withEnds, "LRC")
    }

    /** Enhanced LRC inline word tags: <mm:ss.xx>word<mm:ss.xx>word... */
    private fun parseEnhancedLrcWords(content: String, offsetMs: Long): List<LyricWord> {
        val tags = LRC_WORD_TAG.findAll(content).toList()
        if (tags.isEmpty()) return emptyList()
        val words = ArrayList<LyricWord>()
        for ((index, tag) in tags.withIndex()) {
            val start = (lrcTagMs(tag.groupValues[1], tag.groupValues[2], tag.groupValues[3].ifEmpty { null }) - offsetMs)
                .coerceAtLeast(0)
            val textEnd = tags.getOrNull(index + 1)?.range?.first ?: content.length
            val wordText = content.substring(tag.range.last + 1, textEnd)
            if (wordText.isEmpty()) continue
            val end = tags.getOrNull(index + 1)?.let {
                (lrcTagMs(it.groupValues[1], it.groupValues[2], it.groupValues[3].ifEmpty { null }) - offsetMs)
                    .coerceAtLeast(start)
            } ?: 0L
            words += LyricWord(wordText, start, end)
        }
        return words
    }

    // ----------------------------------------------------------------- TTML

    override fun parseTtml(text: String): Lyrics? {
        if (text.isBlank()) return null
        val root = XmlScanner.parse(text) ?: return null
        val translationsByKey = HashMap<String, String>()
        val transliterationsByKey = HashMap<String, String>()
        collectMetadataTranslations(root, translationsByKey, transliterationsByKey)

        val paragraphs = ArrayList<TtmlParagraph>()
        collectParagraphs(root, parentBeginMs = 0L, out = paragraphs)
        if (paragraphs.isEmpty()) return null

        // Paragraphs explicitly marked as translation/transliteration are
        // merged into the main line sharing their start time.
        val main = paragraphs.filter { it.role == null }
        val byStart = paragraphs.filter { it.role != null }.groupBy { it.startMs }
        val lines = ArrayList<LyricLine>()
        for (p in main.sortedBy { it.startMs }) {
            var translation = p.translation
                ?: p.key?.let { translationsByKey[it] }
                ?: byStart[p.startMs]?.firstOrNull { it.role == "translation" }?.text
            var transliteration = p.transliteration
                ?: p.key?.let { transliterationsByKey[it] }
                ?: byStart[p.startMs]?.firstOrNull { it.role == "transliteration" }?.text
            if (translation?.isBlank() == true) translation = null
            if (transliteration?.isBlank() == true) transliteration = null
            if (p.text.isBlank() && p.words.isEmpty()) continue
            lines += LyricLine(
                startMs = p.startMs,
                endMs = p.endMs,
                text = p.text,
                translation = translation,
                transliteration = transliteration,
                words = p.words,
            )
        }
        if (lines.isEmpty()) return null
        val withEnds = lines.mapIndexed { index, line ->
            if (line.endMs > line.startMs) {
                line
            } else {
                line.copy(endMs = lines.getOrNull(index + 1)?.startMs ?: 0L)
            }
        }
        return Lyrics(withEnds, "TTML")
    }

    private data class TtmlParagraph(
        val startMs: Long,
        val endMs: Long,
        val text: String,
        val words: List<LyricWord>,
        val translation: String?,
        val transliteration: String?,
        val role: String?,
        val key: String?,
    )

    private fun roleOf(element: XmlElement): String? {
        val role = element.attr("role")?.lowercase() ?: return null
        return when {
            role.contains("transliteration") || role.contains("roman") -> "transliteration"
            role.contains("translation") -> "translation"
            role.contains("x-bg") || role == "bg" -> "bg"
            else -> role
        }
    }

    private fun collectParagraphs(element: XmlElement, parentBeginMs: Long, out: MutableList<TtmlParagraph>) {
        val local = element.localName
        // Do not treat metadata translation <text> blocks as lyric lines;
        // they are handled by collectMetadataTranslations.
        if (local == "head" || local == "metadata") return
        val ownBegin = element.attr("begin")?.let { parseTtmlTime(it) } ?: 0L
        val beginMs = parentBeginMs + ownBegin
        if (local == "p") {
            out += paragraphFrom(element, beginMs)
            return
        }
        for (child in element.children) {
            if (child is XmlElement) collectParagraphs(child, beginMs, out)
        }
    }

    private fun paragraphFrom(p: XmlElement, beginMs: Long): TtmlParagraph {
        val endMs = p.attr("end")?.let { parseTtmlTime(it) }?.let { it }?.let { end ->
            // end is relative to the same parent clock as begin; the caller
            // passed begin already accumulated, so reconstruct: end values
            // in TTML are offsets from the parent, and beginMs includes the
            // parent offset. We stored parent offset implicitly: if the
            // element has its own begin, parent = beginMs - ownBegin.
            val ownBegin = p.attr("begin")?.let { parseTtmlTime(it) } ?: 0L
            (beginMs - ownBegin) + end
        } ?: p.attr("dur")?.let { parseTtmlTime(it) }?.let { beginMs + it } ?: 0L

        val textBuilder = StringBuilder()
        val words = ArrayList<LyricWord>()
        var translation: String? = null
        var transliteration: String? = null

        fun appendSpan(span: XmlElement, spanBeginMs: Long) {
            val role = roleOf(span)
            val spanText = span.deepText()
            when (role) {
                "translation" -> {
                    translation = listOfNotNull(translation, spanText.trim().ifEmpty { null })
                        .joinToString(" ").ifEmpty { null }
                    return
                }
                "transliteration" -> {
                    transliteration = listOfNotNull(transliteration, spanText.trim().ifEmpty { null })
                        .joinToString(" ").ifEmpty { null }
                    return
                }
            }
            // Span times in real-world TTML (e.g. Apple) are absolute clock
            // times, the same clock as the paragraph begin; strictly
            // SMIL-relative files use small offsets. A value at or after
            // the line start is absolute, a smaller one is relative.
            fun resolve(timeMs: Long): Long =
                if (timeMs >= beginMs) timeMs else beginMs + timeMs
            val ownBegin = span.attr("begin")?.let { parseTtmlTime(it) }
            val wordBegin = if (ownBegin != null) resolve(ownBegin) else spanBeginMs
            val ownEnd = span.attr("end")?.let { parseTtmlTime(it) }
            val wordEnd = when {
                ownEnd != null -> resolve(ownEnd)
                span.attr("dur") != null -> wordBegin + (parseTtmlTime(span.attr("dur")!!) ?: 0L)
                else -> 0L
            }
            val childSpans = span.children.filterIsInstance<XmlElement>()
                .filter { it.localName == "span" }
            if (childSpans.isNotEmpty() && span.children.none { it is XmlText && it.text.isNotBlank() }) {
                // Container span (e.g. background-vocal wrapper): recurse so
                // inner timed spans become the words.
                for (child in span.children) {
                    when (child) {
                        is XmlText -> textBuilder.append(child.text)
                        is XmlElement -> appendSpan(child, wordBegin)
                    }
                }
                return
            }
            textBuilder.append(spanText)
            if (ownBegin != null && spanText.isNotBlank()) {
                words += LyricWord(spanText.trim(), wordBegin, wordEnd)
            }
        }

        for (child in p.children) {
            when (child) {
                is XmlText -> textBuilder.append(child.text)
                is XmlElement -> when (child.localName) {
                    "span" -> appendSpan(child, beginMs)
                    "br" -> textBuilder.append(' ')
                    else -> textBuilder.append(child.deepText())
                }
            }
        }
        // Fill missing word end times from the next word / line end.
        val filledWords = words.mapIndexed { index, word ->
            if (word.endMs > word.startMs) {
                word
            } else {
                word.copy(endMs = words.getOrNull(index + 1)?.startMs ?: endMs)
            }
        }
        val key = p.attr("id") ?: p.attr("key")
        return TtmlParagraph(
            startMs = beginMs,
            endMs = endMs,
            text = textBuilder.toString().replace(Regex("\\s+"), " ").trim(),
            words = filledWords,
            translation = translation,
            transliteration = transliteration,
            role = roleOf(p)?.takeIf { it == "translation" || it == "transliteration" },
            key = key,
        )
    }

    /**
     * Apple-style TTML metadata:
     * <translations><translation xml:lang=".."><text for="L1">..</text>
     * and the matching <transliterations> block.
     */
    private fun collectMetadataTranslations(
        element: XmlElement,
        translations: MutableMap<String, String>,
        transliterations: MutableMap<String, String>,
    ) {
        val local = element.localName
        if (local == "translation" || local == "transliteration") {
            val target = if (local == "translation") translations else transliterations
            for (child in element.children.filterIsInstance<XmlElement>()) {
                if (child.localName == "text") {
                    val forKey = child.attr("for") ?: continue
                    val value = child.deepText().trim()
                    if (value.isNotEmpty()) target[forKey] = value
                }
            }
        }
        for (child in element.children.filterIsInstance<XmlElement>()) {
            collectMetadataTranslations(child, translations, transliterations)
        }
    }

    /**
     * TTML clock / offset times: "hh:mm:ss.mmm", "mm:ss.mmm", "ss.mmm",
     * "12.5s", "500ms", "2m", "1h". Frame form "hh:mm:ss:ff" is treated
     * as 30fps (only used when nothing better is available).
     */
    internal fun parseTtmlTime(value: String): Long? {
        val v = value.trim()
        if (v.isEmpty()) return null
        Regex("""^([\d.]+)ms$""").matchEntire(v)?.let {
            return it.groupValues[1].toDoubleOrNull()?.toLong()
        }
        Regex("""^([\d.]+)s$""").matchEntire(v)?.let {
            return (it.groupValues[1].toDoubleOrNull() ?: return null).times(1000).toLong()
        }
        Regex("""^([\d.]+)m$""").matchEntire(v)?.let {
            return (it.groupValues[1].toDoubleOrNull() ?: return null).times(60_000).toLong()
        }
        Regex("""^([\d.]+)h$""").matchEntire(v)?.let {
            return (it.groupValues[1].toDoubleOrNull() ?: return null).times(3_600_000).toLong()
        }
        val parts = v.split(":")
        return try {
            when (parts.size) {
                1 -> (parts[0].toDouble() * 1000).toLong()
                2 -> parts[0].toLong() * 60_000 + (parts[1].toDouble() * 1000).toLong()
                3 -> parts[0].toLong() * 3_600_000 + parts[1].toLong() * 60_000 +
                    (parts[2].toDouble() * 1000).toLong()
                4 -> parts[0].toLong() * 3_600_000 + parts[1].toLong() * 60_000 +
                    parts[2].toLong() * 1000 + (parts[3].toDouble() * 1000 / 30).toLong()
                else -> null
            }
        } catch (e: NumberFormatException) {
            null
        }
    }
}

// ---------------------------------------------------------- tiny XML scanner

internal sealed interface XmlNode

internal data class XmlText(val text: String) : XmlNode

internal class XmlElement(
    val name: String,
    val attributes: Map<String, String>,
    val children: MutableList<XmlNode> = ArrayList(),
) : XmlNode {
    val localName: String get() = name.substringAfterLast(':').lowercase()

    /** Attribute lookup by local name, ignoring namespace prefix. */
    fun attr(local: String): String? =
        attributes[local] ?: attributes.entries
            .firstOrNull { it.key.substringAfterLast(':') == local }?.value

    fun deepText(): String {
        val sb = StringBuilder()
        for (child in children) {
            when (child) {
                is XmlText -> sb.append(child.text)
                is XmlElement -> if (child.localName == "br") sb.append(' ') else sb.append(child.deepText())
            }
        }
        return sb.toString()
    }
}

/**
 * Minimal well-formed-XML scanner: elements, attributes, text, CDATA,
 * comments, processing instructions and entity references. Not a general
 * XML parser — just enough for TTML lyric files, with bounded input.
 */
internal object XmlScanner {
    fun parse(input: String): XmlElement? {
        if (input.length > 16 * 1024 * 1024) return null
        val root = XmlElement("#root", emptyMap())
        val stack = ArrayList<XmlElement>()
        stack += root
        var i = 0
        val n = input.length
        while (i < n) {
            val lt = input.indexOf('<', i)
            if (lt < 0) {
                appendText(stack.last(), input.substring(i))
                break
            }
            if (lt > i) appendText(stack.last(), input.substring(i, lt))
            when {
                input.startsWith("<!--", lt) -> {
                    val end = input.indexOf("-->", lt + 4)
                    if (end < 0) return null
                    i = end + 3
                }
                input.startsWith("<![CDATA[", lt) -> {
                    val end = input.indexOf("]]>", lt + 9)
                    if (end < 0) return null
                    stack.last().children += XmlText(input.substring(lt + 9, end))
                    i = end + 3
                }
                input.startsWith("<?", lt) -> {
                    val end = input.indexOf("?>", lt + 2)
                    if (end < 0) return null
                    i = end + 2
                }
                input.startsWith("<!", lt) -> {
                    // DOCTYPE and friends: skip to '>' (internal subset with
                    // brackets is not expected in TTML lyric files).
                    val end = input.indexOf('>', lt + 2)
                    if (end < 0) return null
                    i = end + 1
                }
                input.startsWith("</", lt) -> {
                    val end = input.indexOf('>', lt + 2)
                    if (end < 0) return null
                    val name = input.substring(lt + 2, end).trim()
                    // Pop to the matching open element; tolerate mismatches
                    // by ignoring a close tag with no open partner.
                    val matchIndex = stack.indexOfLast { it.name == name }
                    if (matchIndex > 0) {
                        while (stack.size > matchIndex) stack.removeAt(stack.lastIndex)
                    }
                    i = end + 1
                }
                else -> {
                    val end = findTagEnd(input, lt)
                    if (end < 0) return null
                    var inside = input.substring(lt + 1, end)
                    val selfClosing = inside.trimEnd().endsWith("/")
                    if (selfClosing) inside = inside.trimEnd().dropLast(1)
                    val element = parseStartTag(inside) ?: return null
                    stack.last().children += element
                    if (!selfClosing) {
                        stack += element
                        if (stack.size > 256) return null
                    }
                    i = end + 1
                }
            }
        }
        return root.children.filterIsInstance<XmlElement>().firstOrNull()
    }

    private fun appendText(parent: XmlElement, raw: String) {
        if (raw.isEmpty()) return
        parent.children += XmlText(decodeEntities(raw))
    }

    private fun findTagEnd(input: String, lt: Int): Int {
        var quote: Char? = null
        var i = lt + 1
        while (i < input.length) {
            val c = input[i]
            when {
                quote != null -> if (c == quote) quote = null
                c == '"' || c == '\'' -> quote = c
                c == '>' -> return i
            }
            i++
        }
        return -1
    }

    private fun parseStartTag(inside: String): XmlElement? {
        val trimmed = inside.trim()
        if (trimmed.isEmpty()) return null
        val nameEnd = trimmed.indexOfFirst { it.isWhitespace() }
        val name = if (nameEnd < 0) trimmed else trimmed.substring(0, nameEnd)
        val attributes = LinkedHashMap<String, String>()
        if (nameEnd >= 0) {
            val attrRegex = Regex("""([^\s=/>]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
            for (match in attrRegex.findAll(trimmed.substring(nameEnd))) {
                val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
                attributes[match.groupValues[1]] = decodeEntities(value)
            }
        }
        return XmlElement(name, attributes)
    }

    private fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val amp = text.indexOf('&', i)
            if (amp < 0) {
                sb.append(text, i, text.length)
                break
            }
            sb.append(text, i, amp)
            val semi = text.indexOf(';', amp)
            if (semi < 0 || semi - amp > 12) {
                sb.append('&')
                i = amp + 1
                continue
            }
            val entity = text.substring(amp + 1, semi)
            val decoded: String? = when {
                entity == "amp" -> "&"
                entity == "lt" -> "<"
                entity == "gt" -> ">"
                entity == "quot" -> "\""
                entity == "apos" -> "'"
                entity.startsWith("#x") || entity.startsWith("#X") ->
                    entity.drop(2).toIntOrNull(16)?.let { codePointToString(it) }
                entity.startsWith("#") ->
                    entity.drop(1).toIntOrNull()?.let { codePointToString(it) }
                else -> null
            }
            if (decoded == null) {
                sb.append(text, amp, semi + 1)
            } else {
                sb.append(decoded)
            }
            i = semi + 1
        }
        return sb.toString()
    }

    private fun codePointToString(codePoint: Int): String? =
        if (codePoint in 0..0x10FFFF) String(Character.toChars(codePoint)) else null
}
