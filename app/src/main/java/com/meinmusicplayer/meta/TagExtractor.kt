package com.meinmusicplayer.meta

/**
 * Text tags read directly from the file bytes:
 *  - FLAC / Ogg Vorbis / Opus: Vorbis comments
 *    (TITLE/ARTIST/ALBUM/ALBUMARTIST/TRACKNUMBER/DISCNUMBER/DATE/GENRE,
 *    plus English-artist fields such as ARTIST_EN when present)
 *  - ID3v2 (incl. v2.2 short frame ids, and ID3 chunks inside WAV/AIFF):
 *    TIT2/TPE1/TALB/TPE2/TRCK/TPOS/TYER/TDRC/TCON
 *  - MP4/M4A ilst: ©nam/©ART/aART/©alb/trkn/disk/©day/©gen (or gnre)
 *
 * Content is sniffed from the bytes; the extension is only a hint.
 * Returns null when the file carries none of these tags.
 */
object TagExtractor : TagExtractorApi {

    override fun extract(source: ByteSource, extension: String): TrackTags? {
        if (source.size < 4) return null
        return try {
            val head = source.readCapped(0, 12)
            val tags = when {
                head.startsWithAscii(0, "fLaC") -> fromFlac(source, 0)
                head.startsWithAscii(0, "OggS") -> fromOgg(source)
                head.startsWithAscii(0, "RIFF") || head.startsWithAscii(0, "RIFX") ||
                    head.startsWithAscii(0, "RF64") ->
                    findEmbeddedId3Chunk(source, isWav = true)?.let { fromId3(source, it) }
                head.startsWithAscii(0, "FORM") ->
                    findEmbeddedId3Chunk(source, isWav = false)?.let { fromId3(source, it) }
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
            tags?.takeUnless { it == TrackTags() }
        } catch (e: Exception) {
            null
        }
    }

    // ------------------------------------------------------- Vorbis comment

    private fun fromFlac(source: ByteSource, offset: Long): TrackTags? {
        val blocks = flacBlocks(source, offset) ?: return null
        for (block in blocks) {
            if (block.type == 4) {
                return tagsFromVorbisComment(parseVorbisComment(block.payload))
            }
        }
        return null
    }

    private fun fromOgg(source: ByteSource): TrackTags? {
        for (packet in oggPackets(source, maxPackets = 4)) {
            val commentStart = when {
                packet.size > 7 && packet.u8(0) == 0x03 && packet.startsWithAscii(1, "vorbis") -> 7
                packet.size > 8 && packet.startsWithAscii(0, "OpusTags") -> 8
                else -> continue
            }
            return tagsFromVorbisComment(parseVorbisComment(packet, commentStart))
        }
        return null
    }

    private fun tagsFromVorbisComment(comments: Map<String, List<String>>): TrackTags {
        fun first(vararg keys: String): String? {
            for (key in keys) {
                comments[key]?.firstOrNull { it.isNotBlank() }?.let { return it.trim() }
            }
            return null
        }
        fun joined(vararg keys: String): String? {
            for (key in keys) {
                val values = comments[key]?.filter { it.isNotBlank() }
                if (!values.isNullOrEmpty()) return values.joinToString(", ") { it.trim() }
            }
            return null
        }
        return TrackTags(
            title = first("TITLE"),
            artist = joined("ARTIST", "PERFORMER"),
            artistEn = first(
                "ARTIST_EN", "ARTISTEN", "ENGLISHARTIST", "ENGLISH ARTIST",
                "ARTIST_ENGLISH", "ARTIST (ENGLISH)",
            ),
            album = first("ALBUM"),
            albumArtist = joined("ALBUMARTIST", "ALBUM ARTIST", "ALBUM_ARTIST", "ALBUMARTISTS"),
            trackNumber = first("TRACKNUMBER", "TRACK")?.let { parseNumberPair(it) },
            discNumber = first("DISCNUMBER", "DISC")?.let { parseNumberPair(it) },
            year = first("DATE", "YEAR", "ORIGINALDATE", "ORIGINALYEAR")?.let { parseYear(it) },
            genre = joined("GENRE"),
            composer = joined("COMPOSER"),
            comment = first("COMMENT", "DESCRIPTION"),
            releaseDate = first("DATE", "ORIGINALDATE")?.let { parseFullDate(it) },
        )
    }

    // ------------------------------------------------------------------ ID3

    private fun fromId3(source: ByteSource, offset: Long): TrackTags? {
        val tag = parseId3(source, offset) ?: return null
        val text = HashMap<String, String>()
        var artistEn: String? = null
        var comment: String? = null
        for (frame in tag.frames) {
            when (frame.id) {
                "COMM", "COM" -> {
                    if (comment == null) comment = parseCommFrame(frame.data)
                }
                "TXXX", "TXX" -> {
                    parseTxxxFrame(frame.data)?.let { (description, value) ->
                        val d = description.lowercase()
                        if (artistEn == null &&
                            (d.contains("artist_en") || d.contains("english") && d.contains("artist"))
                        ) {
                            artistEn = value.trim().ifEmpty { null }
                        }
                    }
                }
                else -> {
                    if (frame.id.startsWith("T") && frame.id !in text) {
                        decodeTextFrame(frame.data)?.let { text[frame.id] = it }
                    }
                }
            }
        }
        fun pick(vararg ids: String): String? {
            for (id in ids) text[id]?.trim()?.ifEmpty { null }?.let { return it }
            return null
        }
        return TrackTags(
            title = pick("TIT2", "TT2"),
            artist = pick("TPE1", "TP1"),
            artistEn = artistEn,
            album = pick("TALB", "TAL"),
            albumArtist = pick("TPE2", "TP2"),
            trackNumber = pick("TRCK", "TRK")?.let { parseNumberPair(it) },
            discNumber = pick("TPOS", "TPA")?.let { parseNumberPair(it) },
            year = pick("TDRC", "TYER", "TDOR", "TYE")?.let { parseYear(it) },
            genre = pick("TCON", "TCO")?.let { parseId3Genre(it) },
            composer = pick("TCOM", "TCM"),
            comment = comment,
            releaseDate = pick("TDRC", "TDOR")?.let { parseFullDate(it) },
        )
    }

    /** Text frame: encoding(1) + text; multiple values are NUL-separated. */
    private fun decodeTextFrame(data: ByteArray): String? {
        if (data.size < 2) return null
        val encoding = data.u8(0)
        val raw = decodeId3Text(data, 1, data.size - 1, encoding)
        val values = raw.split('\u0000').map { it.trim() }.filter { it.isNotEmpty() }
        return values.joinToString(", ").ifEmpty { null }
    }

    private fun parseTxxxFrame(data: ByteArray): Pair<String, String>? {
        if (data.size < 2) return null
        val encoding = data.u8(0)
        val descriptionLen = id3TerminatedLength(data, 1, data.size, encoding)
        if (descriptionLen < 0) return null
        val description = decodeId3Text(data, 1, descriptionLen, encoding)
        val valueStart = 1 + descriptionLen
        if (valueStart >= data.size) return null
        val value = decodeId3Text(data, valueStart, data.size - valueStart, encoding)
            .split('\u0000').firstOrNull().orEmpty()
        return description to value
    }

    /**
     * TCON values may be "(17)", "(17)Rock" or plain text. The numeric
     * form refers to the ID3v1 genre list; unknown ids yield null rather
     * than a bare number.
     */
    private fun parseId3Genre(value: String): String? {
        val trimmed = value.trim()
        val match = Regex("""^\((\d+)\)\s*(.*)$""").matchEntire(trimmed)
            ?: return trimmed.ifEmpty { null }
        val rest = match.groupValues[2].trim()
        if (rest.isNotEmpty()) return rest
        val id = match.groupValues[1].toIntOrNull() ?: return null
        return ID3V1_GENRES.getOrNull(id)
    }

    // ------------------------------------------------------------------ MP4

    private fun fromMp4(source: ByteSource): TrackTags? {
        val moov = mp4Moov(source) ?: return null
        val items = mp4IlstItems(source, moov)
        fun textItem(type: String): String? {
            val payload = items[type]?.firstOrNull() ?: return null
            if (payload.size <= 8) return null
            // data atom: type flags(4) locale(4) value; type 1=UTF-8, 2=UTF-16.
            val dataType = payload.u32be(0).toInt() and 0xFFFFFF
            val valueBytes = payload.copyOfRange(8, payload.size)
            val text = when (dataType) {
                2 -> String(valueBytes, Charsets.UTF_16BE)
                else -> decodeLooseText(valueBytes)
            }
            return text.trim().trim('\u0000').ifEmpty { null }
        }
        fun pairItem(type: String): Int? {
            // trkn/disk data value: reserved(2) number(2) total(2) ...
            val payload = items[type]?.firstOrNull() ?: return null
            if (payload.size < 8 + 4) return null
            return payload.u16be(8 + 2).takeIf { it > 0 }
        }
        val genre = textItem("\u00A9gen") ?: items["gnre"]?.firstOrNull()?.let { payload ->
            // gnre value is a u16 ID3v1 genre index + 1.
            if (payload.size >= 10) {
                ID3V1_GENRES.getOrNull(payload.u16be(8) - 1)
            } else {
                null
            }
        }
        val artistEn = listOf(
            "----:ARTIST_EN", "----:artist_en", "----:ARTISTEN",
            "----:ENGLISHARTIST", "----:Artist (English)",
            "----:com.apple.iTunes:ARTIST_EN",
        ).firstNotNullOfOrNull { textItem(it) }
            // Sort-artist (soar) is often the Latin name; only trust it
            // when it looks like a real name, not a reading aid.
            ?: textItem("soar")?.takeIf {
                it.any { c -> c == ' ' } && it.all { c -> c.code < 128 }
            }
        return TrackTags(
            title = textItem("\u00A9nam"),
            artist = textItem("\u00A9ART") ?: textItem("aART"),
            artistEn = artistEn,
            album = textItem("\u00A9alb"),
            albumArtist = textItem("aART"),
            trackNumber = pairItem("trkn"),
            discNumber = pairItem("disk"),
            year = textItem("\u00A9day")?.let { parseYear(it) },
            genre = genre,
            composer = textItem("\u00A9wrt"),
            comment = textItem("\u00A9cmt"),
            releaseDate = textItem("\u00A9day")?.let { parseFullDate(it) },
        )
    }

    // --------------------------------------------------------------- common

    /** "3", "3/12", "03" -> 3 */
    private fun parseNumberPair(value: String): Int? =
        value.trim().substringBefore('/').trim().toIntOrNull()?.takeIf { it > 0 }

    /** COMM frame: encoding(1) language(3) description(NUL) text. */
    private fun parseCommFrame(data: ByteArray): String? {
        if (data.size < 5) return null
        val encoding = data.u8(0)
        val descLen = id3TerminatedLength(data, 4, data.size, encoding)
        if (descLen < 0) return null
        val start = 4 + descLen
        if (start >= data.size) return null
        return decodeId3Text(data, start, data.size - start, encoding)
            .split('\u0000').firstOrNull()?.trim()?.ifEmpty { null }
    }

    /** Full yyyy-MM-dd when the tag carries month/day, else null. */
    private fun parseFullDate(value: String): String? {
        val m = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""").find(value) ?: return null
        val y = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
        val d = m.groupValues[3].toInt()
        if (mo !in 1..12 || d !in 1..31) return null
        return "%04d-%02d-%02d".format(y, mo, d)
    }

    /** First plausible 4-digit year in a date string. */
    private fun parseYear(value: String): Int? =
        Regex("""(\d{4})""").find(value)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 1000..2999 }

    // ID3v1 genre list (the original 0..125 entries).
    private val ID3V1_GENRES = listOf(
        "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge",
        "Hip-Hop", "Jazz", "Metal", "New Age", "Oldies", "Other", "Pop", "R&B",
        "Rap", "Reggae", "Rock", "Techno", "Industrial", "Alternative", "Ska",
        "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient",
        "Trip-Hop", "Vocal", "Jazz+Funk", "Fusion", "Trance", "Classical",
        "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel",
        "Noise", "AlternRock", "Bass", "Soul", "Punk", "Space", "Meditative",
        "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic", "Darkwave",
        "Techno-Industrial", "Electronic", "Pop-Folk", "Eurodance", "Dream",
        "Southern Rock", "Comedy", "Cult", "Gangsta", "Top 40", "Christian Rap",
        "Pop/Funk", "Jungle", "Native American", "Cabaret", "New Wave",
        "Psychadelic", "Rave", "Showtunes", "Trailer", "Lo-Fi", "Tribal",
        "Acid Punk", "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll",
        "Hard Rock", "Folk", "Folk-Rock", "National Folk", "Swing", "Fast Fusion",
        "Bebob", "Latin", "Revival", "Celtic", "Bluegrass", "Avantgarde",
        "Gothic Rock", "Progressive Rock", "Psychedelic Rock", "Symphonic Rock",
        "Slow Rock", "Big Band", "Chorus", "Easy Listening", "Acoustic",
        "Humour", "Speech", "Chanson", "Opera", "Chamber Music", "Sonata",
        "Symphony", "Booty Bass", "Primus", "Porn Groove", "Satire",
        "Slow Jam", "Club", "Tango", "Samba", "Folklore", "Ballad",
        "Power Ballad", "Rhythmic Soul", "Freestyle", "Duet", "Punk Rock",
        "Drum Solo", "A Capella", "Euro-House", "Dance Hall",
    )
}
