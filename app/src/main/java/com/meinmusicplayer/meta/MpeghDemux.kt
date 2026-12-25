package com.meinmusicplayer.meta

/**
 * Minimal ISO-BMFF demuxer for MPEG-H (360RA) audio tracks, written from
 * the public container spec. Pure Kotlin/JVM over [ByteSource] so it is
 * unit-testable on the desktop. Returns the sample table of the first
 * mha1/mhm1 track; decoding itself is done by the bundled Fraunhofer
 * MPEG-H decoder (Media3 decoder_mpegh), same path as playback.
 */
data class MpeghTrack(
    /** "mha1" (raw frames, config out-of-band) or "mhm1" (MHAS packets). */
    val sampleEntryType: String,
    /** mhaC box content (without box header), when present. */
    val mhaConfig: ByteArray?,
    val sampleRateHz: Int,
    /** (offset, size) per sample, in decode order. */
    val samples: List<Pair<Long, Int>>,
)

object MpeghDemux {

    fun parse(source: ByteSource): MpeghTrack? {
        val moov = findBox(source, 0, source.size, "moov") ?: return null
        for (trak in childBoxes(source, moov.first, moov.second, "trak")) {
            parseTrak(source, trak.first, trak.second)?.let { return it }
        }
        return null
    }

    private fun parseTrak(source: ByteSource, start: Long, end: Long): MpeghTrack? {
        val mdia = findBox(source, start, end, "mdia") ?: return null
        val minf = findBox(source, mdia.first, mdia.second, "minf") ?: return null
        val stbl = findBox(source, minf.first, minf.second, "stbl") ?: return null

        val stsd = findBox(source, stbl.first, stbl.second, "stsd") ?: return null
        val stsdBytes = source.readCapped(stsd.first, stsd.second - stsd.first)
        // stsd: version/flags(4) entry_count(4), then sample entries.
        if (stsdBytes.size < 16) return null
        val entrySize = stsdBytes.u32be(8)
        val entryType = stsdBytes.fourCc(12)
        if (entryType != "mha1" && entryType != "mhm1") return null
        // AudioSampleEntry v0: entry header(8) reserved(6) dataRefIdx(2)
        // reserved(8) channelCount(2) sampleSize(2) predefined(2)
        // reserved(2) sampleRate 16.16(4) = 36 bytes, then child boxes.
        val sampleRate = if (stsdBytes.size >= 44) {
            (stsdBytes.u32be(40) shr 16).toInt()
        } else 0
        var mhaConfig: ByteArray? = null
        var childOff = 8 + 36
        val entryEnd = minOf(stsdBytes.size.toLong(), 8 + entrySize).toInt()
        while (childOff + 8 <= entryEnd) {
            val childSize = stsdBytes.u32be(childOff)
            if (childSize < 8 || childOff + childSize > entryEnd) break
            if (stsdBytes.fourCc(childOff + 4) == "mhaC") {
                mhaConfig = stsdBytes.copyOfRange(
                    childOff + 8, (childOff + childSize).toInt(),
                )
            }
            childOff += childSize.toInt()
        }

        val stszBox = findBox(source, stbl.first, stbl.second, "stsz") ?: return null
        val stsz = source.readCapped(stszBox.first, stszBox.second - stszBox.first)
        if (stsz.size < 12) return null
        val fixedSize = stsz.u32be(4).toInt()
        val sampleCount = stsz.u32be(8).toInt()
        if (sampleCount <= 0 || sampleCount > 10_000_000) return null
        val sizes = IntArray(sampleCount) { i ->
            if (fixedSize > 0) fixedSize else stsz.u32be(12 + i * 4).toInt()
        }

        val chunkOffsets = ArrayList<Long>()
        val stco = findBox(source, stbl.first, stbl.second, "stco")
        val co64 = findBox(source, stbl.first, stbl.second, "co64")
        when {
            stco != null -> {
                val b = source.readCapped(stco.first, stco.second - stco.first)
                if (b.size < 8) return null
                val count = b.u32be(4).toInt()
                for (i in 0 until count) chunkOffsets.add(b.u32be(8 + i * 4))
            }
            co64 != null -> {
                val b = source.readCapped(co64.first, co64.second - co64.first)
                if (b.size < 8) return null
                val count = b.u32be(4).toInt()
                for (i in 0 until count) chunkOffsets.add(b.u64be(8 + i * 8))
            }
            else -> return null
        }

        val stscBox = findBox(source, stbl.first, stbl.second, "stsc") ?: return null
        val stsc = source.readCapped(stscBox.first, stscBox.second - stscBox.first)
        if (stsc.size < 8) return null
        val stscCount = stsc.u32be(4).toInt()
        // (firstChunk 1-based, samplesPerChunk)
        val runs = (0 until stscCount).map { i ->
            stsc.u32be(8 + i * 12).toInt() to stsc.u32be(12 + i * 12).toInt()
        }
        if (runs.isEmpty()) return null

        val samples = ArrayList<Pair<Long, Int>>(sampleCount)
        var sampleIndex = 0
        for (chunk in chunkOffsets.indices) {
            val chunkNumber = chunk + 1
            val perChunk = runs.lastOrNull { it.first <= chunkNumber }?.second ?: return null
            var offset = chunkOffsets[chunk]
            repeat(perChunk) {
                if (sampleIndex >= sampleCount) return@repeat
                val size = sizes[sampleIndex]
                samples.add(offset to size)
                offset += size
                sampleIndex++
            }
            if (sampleIndex >= sampleCount) break
        }
        if (samples.isEmpty()) return null
        return MpeghTrack(entryType, mhaConfig, sampleRate, samples)
    }

    /** Content range (start,end) of first child box [type] in [start,end). */
    private fun findBox(
        source: ByteSource, start: Long, end: Long, type: String,
    ): Pair<Long, Long>? = childBoxes(source, start, end, type).firstOrNull()

    private fun childBoxes(
        source: ByteSource, start: Long, end: Long, type: String,
    ): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        var pos = start
        while (pos + 8 <= end && pos + 8 <= source.size) {
            val header = source.readCapped(pos, 16)
            if (header.size < 8) break
            var boxSize = header.u32be(0)
            val boxType = header.fourCc(4)
            var headerSize = 8L
            if (boxSize == 1L) { // 64-bit largesize
                if (header.size < 16) break
                boxSize = header.u64be(8)
                headerSize = 16
            } else if (boxSize == 0L) { // extends to end of parent/file
                boxSize = end - pos
            }
            if (boxSize < headerSize) break
            if (boxType == type) out.add(pos + headerSize to minOf(pos + boxSize, end))
            pos += boxSize
        }
        return out
    }
}
