package com.meinmusicplayer.meta

import com.meinmusicplayer.model.LyricLine
import com.meinmusicplayer.model.Lyrics

/**
 * Embedded lyrics from the file itself:
 *  - MP4/M4A: iTunes `©lyr` item in moov/udta/meta/ilst
 *  - ID3v2: SYLT (synchronised) preferred, then USLT; also TXXX lyrics
 *  - FLAC / Ogg Vorbis / Opus: LYRICS / UNSYNCEDLYRICS vorbis comments
 *  - WAV / AIFF: an embedded `id3 ` / `ID3 ` chunk, when present
 *
 * Content is sniffed from the bytes; the extension is only a hint.
 * LRC-formatted embedded text is handed to [LyricsParser] and re-labelled
 * as embedded. Unsynchronised text gets one line per text line with
 * startMs = index * 1000 and source 「內置歌詞（無同步）」.
 */
object EmbeddedLyrics : EmbeddedLyricsApi {

    override fun extract(source: ByteSource, extension: String): Lyrics? {
        if (source.size < 4) return null
        return try {
            val head = source.readCapped(0, 12)
            when {
                head.startsWithAscii(0, "fLaC") -> fromFlac(source, 0)
                head.startsWithAscii(0, "OggS") -> fromOgg(source)
                head.startsWithAscii(0, "RIFF") || head.startsWithAscii(0, "RIFX") ||
                    head.startsWithAscii(0, "RF64") -> fromWavAiffId3Chunk(source, isWav = true)
                head.startsWithAscii(0, "FORM") -> fromWavAiffId3Chunk(source, isWav = false)
                head.startsWithAscii(0, "ID3") -> {
                    val after = id3TagSize(source)
                    val afterHead = if (after in 1 until source.size) source.readCapped(after, 4) else ByteArray(0)
                    if (afterHead.startsWithAscii(0, "fLaC")) {
                        fromFlac(source, after) ?: fromId3(source, 0)
                    } else {
                        fromId3(source, 0)
                    }
                }
                head.size >= 8 && head.fourCc(4) in setOf("ftyp", "styp", "moov", "mdat", "free", "skip", "wide") ->
                    fromMp4(source)
                else -> when (extension.lowercase()) {
                    "m4a", "mp4", "m4b" -> fromMp4(source)
                    "flac" -> fromFlac(source, 0)
                    "ogg", "oga", "opus" -> fromOgg(source)
                    "mp3" -> fromId3(source, 0)
                    else -> null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------ MP4

    private fun fromMp4(source: ByteSource): Lyrics? {
        val moov = mp4Moov(source) ?: return null
        val items = mp4IlstItems(source, moov)
        val payloads = items["\u00A9lyr"] ?: items.entries
            .firstOrNull { it.key.endsWith("lyr") }?.value ?: return null
        for (payload in payloads) {
            // data atom payload: type flags(4) locale(4) then the text.
            if (payload.size <= 8) continue
            val text = decodeLooseText(payload.copyOfRange(8, payload.size))
            lyricsFromText(text)?.let { return it }
        }
        return null
    }

    // ----------------------------------------------------------------- FLAC

    private fun fromFlac(source: ByteSource, offset: Long): Lyrics? {
        val blocks = flacBlocks(source, offset) ?: return null
        for (block in blocks) {
            if (block.type != 4) continue // vorbis comment
            lyricsFromVorbisComment(parseVorbisComment(block.payload))?.let { return it }
        }
        return null
    }

    private fun fromOgg(source: ByteSource): Lyrics? {
        val packets = oggPackets(source, maxPackets = 4)
        for (packet in packets) {
            val commentStart = when {
                packet.size > 7 && packet.u8(0) == 0x03 && packet.startsWithAscii(1, "vorbis") -> 7
                packet.size > 8 && packet.startsWithAscii(0, "OpusTags") -> 8
                else -> continue
            }
            lyricsFromVorbisComment(parseVorbisComment(packet, commentStart))?.let { return it }
        }
        return null
    }

    private fun lyricsFromVorbisComment(comments: Map<String, List<String>>): Lyrics? {
        for (key in listOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS")) {
            val value = comments[key]?.firstOrNull { it.isNotBlank() } ?: continue
            lyricsFromText(value)?.let { return it }
        }
        return null
    }

    // ------------------------------------------------------------------ ID3

    private fun fromId3(source: ByteSource, offset: Long): Lyrics? {
        val tag = parseId3(source, offset) ?: return null
        // Synchronised lyrics first (SYLT / v2.2 SLT).
        for (frame in tag.frames) {
            if (frame.id == "SYLT" || frame.id == "SLT") {
                parseSylt(frame.data)?.let { return it }
            }
        }
        for (frame in tag.frames) {
            if (frame.id == "USLT" || frame.id == "ULT") {
                parseUslt(frame.data)?.let { text -> lyricsFromText(text)?.let { return it } }
            }
        }
        // Some taggers stash lyrics in a user-defined text frame.
        for (frame in tag.frames) {
            if (frame.id == "TXXX" || frame.id == "TXX") {
                parseTxxx(frame.data)?.let { (description, value) ->
                    if (description.contains("lyric", ignoreCase = true)) {
                        lyricsFromText(value)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    /** USLT: encoding(1) language(3) descriptor(NUL-terminated) text. */
    private fun parseUslt(data: ByteArray): String? {
        if (data.size < 5) return null
        val encoding = data.u8(0)
        val descriptorLen = id3TerminatedLength(data, 4, data.size, encoding)
        if (descriptorLen < 0) return null
        val start = 4 + descriptorLen
        if (start >= data.size) return null
        return decodeId3Text(data, start, data.size - start, encoding)
    }

    /**
     * SYLT: encoding(1) language(3) timestampFormat(1) contentType(1)
     * descriptor(NUL-terminated), then repeated text(NUL-terminated) +
     * timestamp(4). Timestamp format 2 = milliseconds; format 1 = MPEG
     * frames, which we cannot convert without the frame rate, so those
     * lines fall back to unsynchronised order.
     */
    private fun parseSylt(data: ByteArray): Lyrics? {
        if (data.size < 7) return null
        val encoding = data.u8(0)
        val timestampFormat = data.u8(4)
        val contentType = data.u8(5)
        if (contentType != 1 && contentType != 0) return null // 1 = lyrics
        val descriptorLen = id3TerminatedLength(data, 6, data.size, encoding)
        if (descriptorLen < 0) return null
        var pos = 6 + descriptorLen
        val entries = ArrayList<Pair<Long, String>>()
        var guard = 0
        while (pos < data.size && guard++ < 100_000) {
            val textLen = id3TerminatedLength(data, pos, data.size, encoding)
            if (textLen < 0) break
            val text = decodeId3Text(data, pos, textLen, encoding).trim()
            pos += textLen
            if (pos + 4 > data.size) break
            val timestamp = data.u32be(pos)
            pos += 4
            if (text.isNotEmpty()) entries += timestamp to text
        }
        if (entries.isEmpty()) return null
        return if (timestampFormat == 2) {
            val sorted = entries.sortedBy { it.first }
            val lines = sorted.mapIndexed { index, (start, text) ->
                LyricLine(
                    startMs = start,
                    endMs = sorted.getOrNull(index + 1)?.first ?: 0L,
                    text = text,
                )
            }
            Lyrics(lines, "內置歌詞")
        } else {
            unsynchronised(entries.map { it.second })
        }
    }

    /** TXXX: encoding(1) description(NUL-terminated) value. */
    private fun parseTxxx(data: ByteArray): Pair<String, String>? {
        if (data.size < 2) return null
        val encoding = data.u8(0)
        val descriptionLen = id3TerminatedLength(data, 1, data.size, encoding)
        if (descriptionLen < 0) return null
        val description = decodeId3Text(data, 1, descriptionLen, encoding)
        val valueStart = 1 + descriptionLen
        if (valueStart >= data.size) return null
        val value = decodeId3Text(data, valueStart, data.size - valueStart, encoding)
        return description to value
    }

    // ------------------------------------------------------------- WAV/AIFF

    /** WAV files may carry an `id3 ` chunk; AIFF an `ID3 ` chunk. */
    private fun fromWavAiffId3Chunk(source: ByteSource, isWav: Boolean): Lyrics? {
        val chunkOffset = findEmbeddedId3Chunk(source, isWav) ?: return null
        return fromId3(source, chunkOffset)
    }

    // --------------------------------------------------------------- common

    /**
     * Turn raw embedded text into Lyrics: LRC-formatted text keeps its
     * timing (re-labelled as embedded), anything else is unsynchronised.
     */
    internal fun lyricsFromText(text: String): Lyrics? {
        val cleaned = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (cleaned.isEmpty()) return null
        LyricsParser.parseLrc(cleaned)?.let { parsed ->
            return parsed.copy(source = "內置歌詞")
        }
        val lines = cleaned.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return null
        return unsynchronised(lines)
    }

    private fun unsynchronised(textLines: List<String>): Lyrics =
        Lyrics(
            lines = textLines.mapIndexed { index, text ->
                LyricLine(startMs = index * 1000L, text = text)
            },
            source = "內置歌詞（無同步）",
        )
}

/**
 * Locate an ID3 chunk embedded in a WAV (`id3 `, little-endian sizes) or
 * AIFF (`ID3 `, big-endian sizes) file. Returns the offset of the ID3
 * header inside the chunk payload, or null.
 */
internal fun findEmbeddedId3Chunk(source: ByteSource, isWav: Boolean): Long? {
    val head = source.readCapped(0, 12)
    if (head.size < 12) return null
    val bigEndianSizes = !isWav || head.startsWithAscii(0, "RIFX")
    var pos = 12L
    var guard = 0
    while (pos + 8 <= source.size && guard++ < 1024) {
        val chunkHead = source.readCapped(pos, 8)
        if (chunkHead.size < 8) break
        val id = chunkHead.fourCc(0)
        val size = if (bigEndianSizes) chunkHead.u32be(4) else chunkHead.u32le(4)
        if (id.equals("id3 ", ignoreCase = true) || id == "ID3 ") {
            val payloadHead = source.readCapped(pos + 8, 3)
            if (payloadHead.startsWithAscii(0, "ID3")) return pos + 8
        }
        if (size < 0) break
        pos += 8 + size + (size and 1)
    }
    return null
}
