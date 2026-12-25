package com.meinmusicplayer.meta

/**
 * Shared clean-room container walkers: ISO-BMFF (MP4/M4A) box tree,
 * ID3v2 tags, FLAC metadata blocks and Ogg pages. Written from the
 * public format specifications only. All walks are bounded so damaged
 * or hostile files cannot loop forever or force huge reads.
 */

// ---------------------------------------------------------------- MP4 boxes

internal data class Mp4Box(
    val type: String,
    /** Offset of the box header. */
    val start: Long,
    /** Offset of the payload (after size+type, and largesize/usertype). */
    val payloadStart: Long,
    /** Offset just past the end of the box. */
    val end: Long,
) {
    val payloadSize: Long get() = (end - payloadStart).coerceAtLeast(0)
}

private const val MAX_BOXES_PER_LEVEL = 4096

/**
 * Iterate boxes in [rangeStart, rangeEnd). Handles 32-bit size, size==1
 * 64-bit largesize, size==0 (extends to end of parent) and uuid usertype.
 * Stops at the first structurally impossible box.
 */
internal fun mp4Boxes(source: ByteSource, rangeStart: Long, rangeEnd: Long): List<Mp4Box> {
    val result = ArrayList<Mp4Box>()
    var pos = rangeStart
    val limit = minOf(rangeEnd, source.size)
    var guard = 0
    while (pos + 8 <= limit && guard++ < MAX_BOXES_PER_LEVEL) {
        val header = source.readCapped(pos, 32)
        if (header.size < 8) break
        val size32 = header.u32be(0)
        val type = header.fourCc(4)
        var headerSize = 8L
        var boxSize: Long = when (size32) {
            0L -> limit - pos
            1L -> {
                if (header.size < 16) break
                headerSize = 16
                header.u64be(8)
            }
            else -> size32
        }
        if (type == "uuid") headerSize += 16
        if (boxSize < headerSize) break
        // Clamp a box that claims to run past its parent / the file.
        if (pos + boxSize > limit) boxSize = limit - pos
        if (boxSize < headerSize) break
        result += Mp4Box(type, pos, pos + headerSize, pos + boxSize)
        pos += boxSize
    }
    return result
}

internal fun mp4Children(source: ByteSource, parent: Mp4Box, skipPayloadBytes: Long = 0): List<Mp4Box> =
    mp4Boxes(source, parent.payloadStart + skipPayloadBytes, parent.end)

internal fun List<Mp4Box>.first(type: String): Mp4Box? = firstOrNull { it.type == type }

/** Find moov at the top level; returns null when this is not an MP4-family file. */
internal fun mp4Moov(source: ByteSource): Mp4Box? {
    val top = mp4Boxes(source, 0, source.size)
    // A real MP4-family file starts with a recognisable top-level box.
    val firstType = top.firstOrNull()?.type ?: return null
    if (firstType !in setOf("ftyp", "styp", "moov", "mdat", "free", "skip", "wide", "pnot")) return null
    return top.first("moov")
}

/** Major brand from ftyp/styp, e.g. "M4A ", "isom", "mp42". */
internal fun mp4MajorBrand(source: ByteSource): String? {
    val top = mp4Boxes(source, 0, minOf(source.size, 4096))
    val ftyp = top.firstOrNull { it.type == "ftyp" || it.type == "styp" } ?: return null
    val bytes = source.readCapped(ftyp.payloadStart, 4)
    return if (bytes.size == 4) bytes.fourCc(0) else null
}

/** Movie duration in seconds from mvhd, or null. */
internal fun mp4DurationSeconds(source: ByteSource, moov: Mp4Box): Double? {
    val mvhd = mp4Children(source, moov).first("mvhd") ?: return null
    val b = source.readCapped(mvhd.payloadStart, minOf(mvhd.payloadSize, 64))
    if (b.size < 20) return null
    val version = b.u8(0)
    val timescale: Long
    val duration: Long
    if (version == 1) {
        if (b.size < 32) return null
        timescale = b.u32be(20)
        duration = b.u64be(24)
    } else {
        timescale = b.u32be(12)
        duration = b.u32be(16)
    }
    if (timescale <= 0 || duration <= 0) return null
    return duration.toDouble() / timescale.toDouble()
}

/**
 * iTunes-style metadata items (moov/udta/meta/ilst). Returns map from item
 * type (raw four-cc, e.g. "\u00A9lyr", "covr") to the payloads of its
 * `data` atoms (each payload still carries the 8-byte type/locale header).
 * Also checks a bare udta/ilst and moov/meta layouts seen in the wild.
 */
internal fun mp4IlstItems(source: ByteSource, moov: Mp4Box): Map<String, List<ByteArray>> {
    val moovChildren = mp4Children(source, moov)
    val ilstCandidates = ArrayList<Mp4Box>()
    fun collectMeta(meta: Mp4Box) {
        // meta is a FullBox: 4 bytes version/flags before child boxes.
        mp4Children(source, meta, skipPayloadBytes = 4).first("ilst")?.let { ilstCandidates += it }
    }
    moovChildren.first("meta")?.let { collectMeta(it) }
    moovChildren.first("udta")?.let { udta ->
        val udtaChildren = mp4Children(source, udta)
        udtaChildren.first("meta")?.let { collectMeta(it) }
        udtaChildren.first("ilst")?.let { ilstCandidates += it }
    }
    val result = LinkedHashMap<String, MutableList<ByteArray>>()
    for (ilst in ilstCandidates) {
        for (item in mp4Children(source, ilst)) {
            val children = mp4Children(source, item)
            // Freeform item "----": mean + name + data. Keyed as
            // "----:<name>" so custom fields (e.g. ARTIST_EN) survive.
            var key = item.type
            if (item.type == "----") {
                val nameBox = children.first("name")
                if (nameBox != null) {
                    val raw = source.readCapped(nameBox.payloadStart, nameBox.payloadSize)
                    // name payload: version/flags(4) + UTF-8 name.
                    if (raw.size > 4) {
                        val name = String(raw, 4, raw.size - 4, Charsets.UTF_8)
                            .trim().trim('\u0000')
                        if (name.isNotEmpty()) key = "----:$name"
                    }
                }
            }
            for (child in children) {
                if (child.type == "data" && child.payloadSize > 8) {
                    val payload = source.readCapped(child.payloadStart, child.payloadSize)
                    if (payload.size > 8) result.getOrPut(key) { ArrayList() } += payload
                }
            }
        }
        if (result.isNotEmpty()) break
    }
    return result
}

// ------------------------------------------------------------------- ID3v2

internal data class Id3Frame(val id: String, val data: ByteArray)

internal data class Id3Tag(val frames: List<Id3Frame>, val totalSize: Long, val majorVersion: Int)

/**
 * Parse an ID3v2.2/2.3/2.4 tag at [offset]. Returns null when there is no
 * ID3 header there. Frame bodies are capped; a truncated final frame is
 * dropped rather than guessed at.
 */
internal fun parseId3(source: ByteSource, offset: Long = 0): Id3Tag? {
    val header = source.readCapped(offset, 10)
    if (header.size < 10 || !header.startsWithAscii(0, "ID3")) return null
    val major = header.u8(3)
    if (major !in 2..4) return null
    val flags = header.u8(5)
    // Tag size is synchsafe (7 bits per byte) in every version.
    val tagBodySize = ((header.u8(6) and 0x7F) shl 21) or ((header.u8(7) and 0x7F) shl 14) or
        ((header.u8(8) and 0x7F) shl 7) or (header.u8(9) and 0x7F)
    val footerSize = if (major == 4 && (flags and 0x10) != 0) 10 else 0
    val totalSize = 10L + tagBodySize + footerSize
    var body = source.readCapped(offset + 10, tagBodySize.toLong())
    // Global unsynchronisation (v2.2/v2.3): 0xFF 0x00 in the stored tag
    // represents a single 0xFF. Frame sizes in such tags refer to the
    // de-unsynchronised stream in v2.3 practice, so transform first.
    if ((flags and 0x80) != 0 && major < 4) {
        body = deUnsynchronise(body)
    }
    var pos = 0
    // Extended header (v2.3: 4-byte size + 6; v2.4: synchsafe size incl. itself).
    if ((flags and 0x40) != 0) {
        pos = when (major) {
            3 -> if (body.size >= 4) 4 + body.u32be(0).toInt() else body.size
            4 -> if (body.size >= 4) synchsafe(body, 0) else body.size
            else -> 0
        }
        if (pos < 0 || pos > body.size) pos = body.size
    }
    val frames = ArrayList<Id3Frame>()
    var guard = 0
    while (guard++ < 1024) {
        if (major == 2) {
            if (pos + 6 > body.size) break
            val id = body.ascii(pos, 3)
            if (!id.all { it.isLetterOrDigit() }) break
            val size = body.u24be(pos + 3)
            if (size < 0 || pos + 6 + size > body.size) break
            frames += Id3Frame(id, body.copyOfRange(pos + 6, pos + 6 + size))
            pos += 6 + size
        } else {
            if (pos + 10 > body.size) break
            val id = body.ascii(pos, 4)
            if (!id.all { it.isLetterOrDigit() }) break
            val size = if (major == 4) synchsafe(body, pos + 4) else body.u32be(pos + 4).toInt()
            if (size < 0 || pos + 10 + size > body.size) break
            var data = body.copyOfRange(pos + 10, pos + 10 + size)
            // v2.4 per-frame unsynchronisation flag (second flag byte, bit 1).
            if (major == 4 && (body.u8(pos + 9) and 0x02) != 0) data = deUnsynchronise(data)
            frames += Id3Frame(id, data)
            pos += 10 + size
        }
    }
    return Id3Tag(frames, totalSize, major)
}

private fun synchsafe(bytes: ByteArray, off: Int): Int =
    ((bytes.u8(off) and 0x7F) shl 21) or ((bytes.u8(off + 1) and 0x7F) shl 14) or
        ((bytes.u8(off + 2) and 0x7F) shl 7) or (bytes.u8(off + 3) and 0x7F)

private fun deUnsynchronise(bytes: ByteArray): ByteArray {
    val out = ArrayList<Byte>(bytes.size)
    var i = 0
    while (i < bytes.size) {
        out += bytes[i]
        if (bytes[i].toInt() and 0xFF == 0xFF && i + 1 < bytes.size && bytes[i + 1].toInt() == 0) i++
        i++
    }
    return ByteArray(out.size) { out[it] }
}

/** Size in bytes of an ID3v2 tag at [offset], or 0 when absent. */
internal fun id3TagSize(source: ByteSource, offset: Long = 0): Long =
    parseId3(source, offset)?.totalSize ?: 0L

// -------------------------------------------------------------------- FLAC

internal data class FlacBlock(val type: Int, val payload: ByteArray, val payloadOffset: Long)

/**
 * FLAC metadata blocks after the "fLaC" marker at [offset]. Returns null
 * when the marker is absent. Block payloads are capped; the audio frames
 * after the last metadata block are never read.
 */
internal fun flacBlocks(source: ByteSource, offset: Long = 0): List<FlacBlock>? {
    val marker = source.readCapped(offset, 4)
    if (marker.size < 4 || !marker.startsWithAscii(0, "fLaC")) return null
    val blocks = ArrayList<FlacBlock>()
    var pos = offset + 4
    var guard = 0
    while (guard++ < 128) {
        val header = source.readCapped(pos, 4)
        if (header.size < 4) break
        val last = (header.u8(0) and 0x80) != 0
        val type = header.u8(0) and 0x7F
        val length = header.u24be(1)
        // STREAMINFO is mandatory first and exactly 34 bytes.
        if (blocks.isEmpty() && (type != 0 || length != 34)) return null
        val payload = source.readCapped(pos + 4, length.toLong())
        if (payload.size < length) break
        blocks += FlacBlock(type, payload, pos + 4)
        pos += 4L + length
        if (last) break
    }
    return blocks.ifEmpty { null }
}

/** Parse a Vorbis-comment payload (FLAC block 4 / Ogg Vorbis / OpusTags body). */
internal fun parseVorbisComment(bytes: ByteArray, start: Int = 0): Map<String, List<String>> {
    var pos = start
    if (pos + 4 > bytes.size) return emptyMap()
    val vendorLen = bytes.u32le(pos).toInt()
    pos += 4
    if (vendorLen < 0 || pos + vendorLen + 4 > bytes.size) return emptyMap()
    pos += vendorLen
    val count = bytes.u32le(pos).toInt()
    pos += 4
    if (count < 0 || count > 100_000) return emptyMap()
    val result = LinkedHashMap<String, MutableList<String>>()
    repeat(count) {
        if (pos + 4 > bytes.size) return result
        val len = bytes.u32le(pos).toInt()
        pos += 4
        if (len < 0 || pos + len > bytes.size) return result
        val entry = String(bytes, pos, len, Charsets.UTF_8)
        pos += len
        val eq = entry.indexOf('=')
        if (eq > 0) {
            val key = entry.substring(0, eq).uppercase()
            result.getOrPut(key) { ArrayList() } += entry.substring(eq + 1)
        }
    }
    return result
}

/** Image bytes from a FLAC PICTURE block payload, or null. */
internal fun flacPictureData(payload: ByteArray): ByteArray? {
    var pos = 0
    fun need(n: Int) = pos + n <= payload.size
    if (!need(8)) return null
    pos += 4 // picture type
    val mimeLen = payload.u32be(pos).toInt(); pos += 4
    if (mimeLen < 0 || !need(mimeLen + 4)) return null
    pos += mimeLen
    val descLen = payload.u32be(pos).toInt(); pos += 4
    if (descLen < 0 || !need(descLen + 20)) return null
    pos += descLen + 16 // width, height, depth, colours
    val dataLen = payload.u32be(pos).toInt(); pos += 4
    if (dataLen <= 0 || !need(dataLen)) return null
    return payload.copyOfRange(pos, pos + dataLen)
}

// --------------------------------------------------------------------- Ogg

/**
 * Assemble the first [maxPackets] logical packets of an Ogg stream.
 * Only the head of the file is read (bounded), which is enough for the
 * identification and comment headers of Vorbis/Opus/FLAC-in-Ogg.
 */
internal fun oggPackets(source: ByteSource, maxPackets: Int, maxBytes: Long = 4L * 1024 * 1024): List<ByteArray> {
    val packets = ArrayList<ByteArray>()
    var current = ArrayList<Byte>()
    var pos = 0L
    var guard = 0
    while (packets.size < maxPackets && pos < minOf(source.size, maxBytes) && guard++ < 4096) {
        val header = source.readCapped(pos, 27)
        if (header.size < 27 || !header.startsWithAscii(0, "OggS")) break
        val segmentCount = header.u8(26)
        val segmentTable = source.readCapped(pos + 27, segmentCount.toLong())
        if (segmentTable.size < segmentCount) break
        var dataPos = pos + 27 + segmentCount
        for (i in 0 until segmentCount) {
            val segLen = segmentTable.u8(i)
            if (segLen > 0) {
                val seg = source.readCapped(dataPos, segLen.toLong())
                if (seg.size < segLen) return packets
                for (b in seg) current += b
                dataPos += segLen
            }
            if (segLen < 255) {
                packets += ByteArray(current.size) { current[it] }
                current = ArrayList()
                if (packets.size >= maxPackets) break
            }
        }
        pos = dataPos
    }
    return packets
}
