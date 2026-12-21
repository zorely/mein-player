package com.meinmusicplayer.meta

/**
 * Embedded cover art, returned as the raw encoded image bytes:
 *  - MP4/M4A: `covr` item in moov/udta/meta/ilst (largest data atom)
 *  - ID3v2: APIC (v2.2: PIC), largest picture
 *  - FLAC: PICTURE metadata block, or METADATA_BLOCK_PICTURE comment
 *  - Ogg Vorbis/Opus: METADATA_BLOCK_PICTURE comment
 *  - WAV / AIFF: APIC inside an embedded ID3 chunk
 *
 * Content is sniffed from the bytes; the extension is only a hint.
 */
object EmbeddedArtwork : EmbeddedArtworkApi {

    override fun extract(source: ByteSource, extension: String): ByteArray? {
        if (source.size < 4) return null
        return try {
            val head = source.readCapped(0, 12)
            when {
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
        } catch (e: Exception) {
            null
        }
    }

    private fun fromMp4(source: ByteSource): ByteArray? {
        val moov = mp4Moov(source) ?: return null
        val payloads = mp4IlstItems(source, moov)["covr"] ?: return null
        return payloads
            .filter { it.size > 8 }
            .map { it.copyOfRange(8, it.size) }
            .filter { looksLikeImage(it) }
            .maxByOrNull { it.size }
    }

    private fun fromFlac(source: ByteSource, offset: Long): ByteArray? {
        val blocks = flacBlocks(source, offset) ?: return null
        val pictures = ArrayList<ByteArray>()
        for (block in blocks) {
            when (block.type) {
                6 -> flacPictureData(block.payload)?.let { pictures += it }
                4 -> pictureFromVorbisComment(parseVorbisComment(block.payload))
                    ?.let { pictures += it }
            }
        }
        return pictures.filter { looksLikeImage(it) }.maxByOrNull { it.size }
    }

    private fun fromOgg(source: ByteSource): ByteArray? {
        val packets = oggPackets(source, maxPackets = 4)
        for (packet in packets) {
            val commentStart = when {
                packet.size > 7 && packet.u8(0) == 0x03 && packet.startsWithAscii(1, "vorbis") -> 7
                packet.size > 8 && packet.startsWithAscii(0, "OpusTags") -> 8
                else -> continue
            }
            pictureFromVorbisComment(parseVorbisComment(packet, commentStart))
                ?.takeIf { looksLikeImage(it) }
                ?.let { return it }
        }
        return null
    }

    /** METADATA_BLOCK_PICTURE is a base64-encoded FLAC PICTURE block. */
    private fun pictureFromVorbisComment(comments: Map<String, List<String>>): ByteArray? {
        val encoded = comments["METADATA_BLOCK_PICTURE"]?.firstOrNull() ?: return null
        val decoded = try {
            java.util.Base64.getMimeDecoder().decode(encoded)
        } catch (e: IllegalArgumentException) {
            return null
        }
        return flacPictureData(decoded)
    }

    private fun fromId3(source: ByteSource, offset: Long): ByteArray? {
        val tag = parseId3(source, offset) ?: return null
        val pictures = ArrayList<ByteArray>()
        for (frame in tag.frames) {
            when (frame.id) {
                "APIC" -> parseApic(frame.data)?.let { pictures += it }
                "PIC" -> parsePicV22(frame.data)?.let { pictures += it }
            }
        }
        return pictures.filter { looksLikeImage(it) }.maxByOrNull { it.size }
    }

    /** APIC: encoding(1) mime(NUL-terminated) pictureType(1) description(NUL-terminated) data. */
    private fun parseApic(data: ByteArray): ByteArray? {
        if (data.size < 4) return null
        val encoding = data.u8(0)
        val mimeLen = id3TerminatedLength(data, 1, data.size, 0)
        if (mimeLen < 0) return null
        var pos = 1 + mimeLen
        if (pos >= data.size) return null
        pos += 1 // picture type
        val descriptionLen = id3TerminatedLength(data, pos, data.size, encoding)
        if (descriptionLen < 0) return null
        pos += descriptionLen
        if (pos >= data.size) return null
        return data.copyOfRange(pos, data.size)
    }

    /** ID3v2.2 PIC: encoding(1) format(3) pictureType(1) description(NUL-terminated) data. */
    private fun parsePicV22(data: ByteArray): ByteArray? {
        if (data.size < 6) return null
        val encoding = data.u8(0)
        var pos = 1 + 3 + 1
        val descriptionLen = id3TerminatedLength(data, pos, data.size, encoding)
        if (descriptionLen < 0) return null
        pos += descriptionLen
        if (pos >= data.size) return null
        return data.copyOfRange(pos, data.size)
    }

    private fun looksLikeImage(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return when {
            // JPEG
            bytes.u8(0) == 0xFF && bytes.u8(1) == 0xD8 -> true
            // PNG
            bytes.u8(0) == 0x89 && bytes.startsWithAscii(1, "PNG") -> true
            // GIF
            bytes.startsWithAscii(0, "GIF8") -> true
            // BMP
            bytes.startsWithAscii(0, "BM") -> true
            // WebP
            bytes.size >= 12 && bytes.startsWithAscii(0, "RIFF") && bytes.startsWithAscii(8, "WEBP") -> true
            else -> false
        }
    }
}
