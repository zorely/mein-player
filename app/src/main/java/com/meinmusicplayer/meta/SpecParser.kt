package com.meinmusicplayer.meta

import com.meinmusicplayer.model.AudioSpec
import kotlin.math.roundToInt

/**
 * Reads the real technical specification from the file bytes themselves.
 *
 * Content always wins over the file extension / mime type (those are only
 * hints for where to look first). Anything that cannot be established from
 * the actual headers is left null, and an unrecognisable file returns null
 * rather than a guessed label.
 *
 * Dolby Atmos rule (conservative): [AudioSpec.isAtmos] is only true with
 * explicit E-AC-3 JOC evidence — the `flag_ec3_extension_type_a` bit set
 * plus a `complexity_index_type_a` in 1..16, either in the MP4 `dec3` box
 * (ETSI TS 102 366 Annex F, extended by TS 103 420) or in the `addbsi`
 * field of a raw E-AC-3 syncframe. Plain E-AC-3, 7.1 channel counts or
 * file names never imply Atmos.
 */
object SpecParser : SpecParserApi {

    override fun parse(source: ByteSource, extension: String, mimeType: String?): AudioSpec? {
        if (source.size < 4) return null
        val head = source.readCapped(0, 16)
        if (head.size < 4) return null
        return try {
            when {
                head.startsWithAscii(0, "fLaC") -> parseFlac(source, 0, "FLAC")
                head.startsWithAscii(0, "RIFF") || head.startsWithAscii(0, "RIFX") ||
                    head.startsWithAscii(0, "RF64") -> parseWav(source)
                head.startsWithAscii(0, "FORM") -> parseAiff(source)
                head.startsWithAscii(0, "OggS") -> parseOgg(source)
                head.startsWithAscii(0, "ID3") -> parseAfterId3(source)
                head.u8(0) == 0x0B && head.u8(1) == 0x77 -> parseAc3Stream(source, 0)
                head.startsWithAscii(0, "MAC ") -> parseApe(source)
                head.startsWithAscii(0, "wvpk") -> parseWavPack(source)
                isAsfHead(head) -> parseAsf(source)
                head.startsWithAscii(0, "DSD ") -> parseDsf(source)
                head.startsWithAscii(0, "FRM8") -> parseDff(source)
                isDtsHead(head) -> parseDts(source, 0)
                isMp4Head(head) -> parseMp4(source)
                isAdtsHead(head) -> parseAdts(source, 0)
                isMp3FrameHead(head) -> parseMp3(source, 0)
                else -> parseByHint(source, extension.lowercase(), mimeType)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseByHint(source: ByteSource, ext: String, mimeType: String?): AudioSpec? {
        val mime = mimeType?.lowercase().orEmpty()
        return when {
            ext in setOf("m4a", "mp4", "m4b", "mov", "3gp") || mime.contains("mp4") -> parseMp4(source)
            ext == "flac" || mime.contains("flac") -> parseFlac(source, 0, "FLAC")
            ext in setOf("wav", "wave") || mime.contains("wav") -> parseWav(source)
            ext in setOf("aif", "aiff", "aifc") || mime.contains("aiff") -> parseAiff(source)
            ext in setOf("ogg", "oga", "opus") || mime.contains("ogg") || mime.contains("opus") -> parseOgg(source)
            ext in setOf("ac3", "eac3", "ec3") -> parseAc3Stream(source, 0)
            ext == "mp3" || mime.contains("mpeg") -> parseMp3(source, id3TagSize(source))
            ext == "aac" || mime.contains("aac") -> parseAdts(source, 0)
            ext == "ape" -> parseApe(source)
            ext == "wv" -> parseWavPack(source)
            ext in setOf("wma", "asf") -> parseAsf(source)
            ext == "dts" -> parseDts(source, 0)
            ext == "dsf" -> parseDsf(source)
            ext in setOf("dff", "dsdiff") -> parseDff(source)
            else -> null
        }
    }

    private fun parseAfterId3(source: ByteSource): AudioSpec? {
        val offset = id3TagSize(source)
        if (offset <= 0 || offset >= source.size) return null
        val head = source.readCapped(offset, 16)
        return when {
            head.startsWithAscii(0, "fLaC") -> parseFlac(source, offset, "FLAC")
            head.u8(0) == 0x0B && head.u8(1) == 0x77 -> parseAc3Stream(source, offset)
            isAdtsHead(head) -> parseAdts(source, offset)
            else -> parseMp3(source, offset)
        }
    }

    // ------------------------------------------------------------------ MP4

    private fun isMp4Head(head: ByteArray): Boolean {
        if (head.size < 8) return false
        val type = head.fourCc(4)
        return type in setOf("ftyp", "styp", "moov", "mdat", "free", "skip", "wide", "pnot")
    }

    private fun parseMp4(source: ByteSource): AudioSpec? {
        val moov = mp4Moov(source) ?: return null
        val brand = mp4MajorBrand(source)?.trim().orEmpty()
        val container = when {
            brand.startsWith("M4A") || brand.startsWith("M4B") -> "M4A"
            brand.isNotEmpty() -> "MP4"
            else -> "MP4"
        }
        val durationSec = mp4DurationSeconds(source, moov)
        // iTunes purchase / Apple Digital Master: local tags only, no
        // network. Purchase = apID/purd/cnID atoms present (buyer and
        // date are never read out or shown). ADM only with explicit
        // [M] marker or "Apple Digital Master" text in tags — never
        // inferred from purchase alone.
        val items = runCatching { mp4IlstItems(source, moov) }.getOrDefault(emptyMap())
        val isPurchase = items.keys.any { it in setOf("apID", "purd", "cnID", "atID") }
        val tagText = items.values.flatten().joinToString(" ") { payload ->
            if (payload.size > 8) String(payload, 8, payload.size - 8, Charsets.UTF_8) else ""
        }
        val isAdm = tagText.contains("[M]") ||
            tagText.contains("Apple Digital Master", ignoreCase = true) ||
            tagText.contains("Mastered for iTunes", ignoreCase = true)
        for (trak in mp4Children(source, moov).filter { it.type == "trak" }) {
            val spec = parseMp4Track(source, trak, container, durationSec)
            if (spec != null) return spec.copy(
                isItunesPurchase = isPurchase,
                isAppleDigitalMaster = isAdm,
            )
        }
        return null
    }

    private fun parseMp4Track(
        source: ByteSource,
        trak: Mp4Box,
        container: String,
        durationSec: Double?,
    ): AudioSpec? {
        val mdia = mp4Children(source, trak).first("mdia") ?: return null
        val mdiaChildren = mp4Children(source, mdia)
        // Only audio tracks: hdlr handler_type must be 'soun' when present.
        mdiaChildren.first("hdlr")?.let { hdlr ->
            val b = source.readCapped(hdlr.payloadStart, 12)
            if (b.size >= 12 && b.fourCc(8) != "soun") return null
        }
        val stbl = mdiaChildren.first("minf")?.let { minf ->
            mp4Children(source, minf).first("stbl")
        } ?: return null
        val stsd = mp4Children(source, stbl).first("stsd") ?: return null
        // stsd payload: version/flags(4) + entry_count(4), then sample entries.
        val entries = mp4Boxes(source, stsd.payloadStart + 8, stsd.end)
        for (entry in entries) {
            val spec = parseMp4SampleEntry(source, entry, container, durationSec)
            if (spec != null) return spec
        }
        return null
    }

    private fun parseMp4SampleEntry(
        source: ByteSource,
        entry: Mp4Box,
        container: String,
        durationSec: Double?,
    ): AudioSpec? {
        val payload = source.readCapped(entry.payloadStart, minOf(entry.payloadSize, 4096))
        if (payload.size < 28) return null
        // AudioSampleEntry: reserved(6) data_reference_index(2) version(2)
        // revision(2) vendor(4) channelcount(2) samplesize(2) compression(2)
        // packet_size(2) samplerate(16.16 fixed point, 4)
        val version = payload.u16be(8)
        var entryChannels = payload.u16be(16).takeIf { it in 1..64 }
        val entrySampleSize = payload.u16be(18).takeIf { it in 1..64 }
        var entrySampleRate = (payload.u32be(24) shr 16).toInt().takeIf { it > 0 }
        var childOffset = 28L
        when (version) {
            1 -> childOffset += 16 // samplesPerPacket, bytesPerPacket, bytesPerFrame, bytesPerSample
            2 -> {
                // QuickTime v2: sizeOfStructOnly(4) audioSampleRate f64(8)
                // numAudioChannels(4) constBitsPerChannel(4) formatSpecificFlags(4)
                // constBytesPerAudioPacket(4) constLPCMFramesPerAudioPacket(4)
                if (payload.size >= 28 + 36) {
                    val rate = java.lang.Double.longBitsToDouble(payload.u64be(28 + 4))
                    if (rate > 0) entrySampleRate = rate.roundToInt()
                    payload.u32be(28 + 16).toInt().takeIf { it in 1..64 }?.let { entryChannels = it }
                }
                childOffset += 36
            }
        }
        val children = mp4Boxes(source, entry.payloadStart + childOffset, entry.end)
        fun childBytes(type: String, cap: Long = 65536): ByteArray? =
            children.first(type)?.let { source.readCapped(it.payloadStart, minOf(it.payloadSize, cap)) }

        fun estimatedBitrateKbps(): Int? {
            val d = durationSec ?: return null
            if (d <= 0) return null
            return (source.size * 8.0 / d / 1000.0).roundToInt().takeIf { it in 1..100_000 }
        }

        return when (entry.type) {
            "alac" -> {
                // 'alac' child box is a FullBox wrapping ALACSpecificConfig:
                // frameLength(4) compatibleVersion(1) bitDepth(1) pb(1) mb(1)
                // kb(1) numChannels(1) maxRun(2) maxFrameBytes(4)
                // avgBitRate(4) sampleRate(4)
                val cfg = childBytes("alac")
                var bitDepth = entrySampleSize
                var channels = entryChannels
                var sampleRate = entrySampleRate
                var avgBitRate: Int? = null
                if (cfg != null) {
                    val base = when {
                        cfg.size >= 28 -> 4 // version/flags present
                        cfg.size >= 24 -> 0
                        else -> -1
                    }
                    if (base >= 0) {
                        cfg.u8(base + 5).takeIf { it in 1..32 }?.let { bitDepth = it }
                        cfg.u8(base + 9).takeIf { it in 1..64 }?.let { channels = it }
                        cfg.u32be(base + 16).toInt().takeIf { it > 0 }?.let { avgBitRate = it / 1000 }
                        cfg.u32be(base + 20).toInt().takeIf { it > 0 }?.let { sampleRate = it }
                    }
                }
                AudioSpec(
                    codec = "ALAC", container = container,
                    sampleRateHz = sampleRate, bitDepth = bitDepth, channels = channels,
                    bitrateKbps = estimatedBitrateKbps() ?: avgBitRate?.takeIf { it > 0 }, // ALAC avgBitRate is often the theoretical PCM rate (2304), prefer real file average
                    isLossless = true, isAppleLossless = true,
                )
            }
            "mp4a" -> {
                val esds = childBytes("esds")?.let { parseEsds(it) }
                when (esds?.objectType) {
                    0xA5 -> AudioSpec( // AC-3 carried in mp4a (non-standard but seen)
                        codec = "AC-3", container = container,
                        sampleRateHz = esds.sampleRate ?: entrySampleRate,
                        channels = esds.channels ?: entryChannels,
                        bitrateKbps = esds.avgBitrateKbps ?: estimatedBitrateKbps(),
                    )
                    0xA6 -> {
                        // E-AC-3 in mp4a: JOC evidence from a dec3 child
                        // when present (some encoders put it here).
                        val dec3 = childBytes("dec3")?.let { parseDec3(it) }
                        AudioSpec(
                            codec = "E-AC-3", container = container,
                            sampleRateHz = dec3?.sampleRate ?: esds.sampleRate ?: entrySampleRate,
                            channels = dec3?.channels ?: esds.channels ?: entryChannels,
                            bitrateKbps = dec3?.dataRateKbps?.takeIf { it > 0 }
                                ?: esds.avgBitrateKbps ?: estimatedBitrateKbps(),
                            isAtmos = dec3?.isAtmos == true,
                        )
                    }
                    0x69, 0x6B -> AudioSpec(
                        codec = "MP3", container = container,
                        sampleRateHz = esds.sampleRate ?: entrySampleRate,
                        channels = esds.channels ?: entryChannels,
                        bitrateKbps = esds.avgBitrateKbps ?: estimatedBitrateKbps(),
                    )
                    else -> AudioSpec( // AAC family (0x40, 0x66-0x68, or unknown)
                        codec = "AAC", container = container,
                        sampleRateHz = esds?.sampleRate ?: entrySampleRate,
                        channels = esds?.channels ?: entryChannels,
                        bitrateKbps = esds?.avgBitrateKbps ?: estimatedBitrateKbps(),
                        isLossless = false,
                    )
                }
            }
            "ac-3" -> {
                val dac3 = childBytes("dac3")
                var sampleRate = entrySampleRate
                var channels = entryChannels
                var bitrate: Int? = null
                if (dac3 != null && dac3.size >= 3) {
                    // fscod(2) bsid(5) bsmod(3) acmod(3) lfeon(1) bit_rate_code(5) reserved(5)
                    val bits = BitReader(dac3)
                    val fscod = bits.read(2)
                    bits.skip(5 + 3)
                    val acmod = bits.read(3)
                    val lfeOn = bits.read(1) == 1
                    val bitRateCode = bits.read(5)
                    fscodSampleRate(fscod)?.let { sampleRate = it }
                    acmodChannels(acmod, lfeOn).takeIf { it > 0 }?.let { channels = it }
                    AC3_BITRATES_KBPS.getOrNull(bitRateCode)?.let { bitrate = it }
                }
                AudioSpec(
                    codec = "AC-3", container = container,
                    sampleRateHz = sampleRate, channels = channels,
                    bitrateKbps = bitrate ?: estimatedBitrateKbps(),
                )
            }
            "ec-3" -> {
                val dec3 = childBytes("dec3")?.let { parseDec3(it) }
                AudioSpec(
                    codec = "E-AC-3", container = container,
                    sampleRateHz = dec3?.sampleRate ?: entrySampleRate,
                    channels = dec3?.channels ?: entryChannels,
                    bitrateKbps = dec3?.dataRateKbps?.takeIf { it > 0 } ?: estimatedBitrateKbps(),
                    isAtmos = dec3?.isAtmos == true,
                )
            }
            "fLaC" -> {
                // FLAC in MP4: dfLa child holds the FLAC metadata blocks.
                val dfLa = childBytes("dfLa", 1024 * 1024)
                val streamInfo = dfLa?.let { findFlacStreamInfoInDfLa(it) }
                if (streamInfo != null) {
                    streamInfo.copy(container = container)
                } else {
                    AudioSpec(
                        codec = "FLAC", container = container,
                        sampleRateHz = entrySampleRate, bitDepth = entrySampleSize,
                        channels = entryChannels, isLossless = true,
                    )
                }
            }
            "Opus" -> {
                // dOps: version(1) outputChannelCount(1) preSkip(2)
                // inputSampleRate(4) outputGain(2) channelMappingFamily(1)...
                val dOps = childBytes("dOps")
                var channels = entryChannels
                var sampleRate = 48000
                if (dOps != null && dOps.size >= 8) {
                    dOps.u8(1).takeIf { it in 1..64 }?.let { channels = it }
                    dOps.u32be(4).toInt().takeIf { it > 0 }?.let { sampleRate = it }
                }
                AudioSpec(
                    codec = "Opus", container = container,
                    sampleRateHz = sampleRate, channels = channels,
                    bitrateKbps = estimatedBitrateKbps(),
                )
            }
            "mha1", "mhm1" -> {
                // MPEG-H 3D Audio (360 Reality Audio): mha1 = single stream,
                // mhm1 = multi-stream. mhaC: configurationVersion(1)
                // profileLevelIndication(1) referenceChannelLayout(1)
                // configLength(2) config[]. Object count is not exposed
                // there, so it stays unknown rather than guessed.
                val mhaC = childBytes("mhaC")
                AudioSpec(
                    codec = "MPEG-H", container = container,
                    sampleRateHz = entrySampleRate,
                    channels = entryChannels,
                    bitrateKbps = estimatedBitrateKbps(),
                    is360RA = true,
                    mpegHProfileLevel = mhaC?.takeIf { it.size >= 2 }?.u8(1),
                    mpegHChannelLayout = mhaC?.takeIf { it.size >= 3 }?.u8(2),
                )
            }
            ".mp3", "mp4s" -> AudioSpec(
                codec = "MP3", container = container,
                sampleRateHz = entrySampleRate, channels = entryChannels,
                bitrateKbps = estimatedBitrateKbps(),
            )
            "in24", "in32", "sowt", "twos", "lpcm", "raw ", "NONE" -> AudioSpec(
                codec = "PCM", container = container,
                sampleRateHz = entrySampleRate, bitDepth = entrySampleSize,
                channels = entryChannels, isLossless = true,
            )
            "fl32", "fl64" -> AudioSpec(
                codec = "PCM", container = container,
                sampleRateHz = entrySampleRate,
                bitDepth = if (entry.type == "fl32") 32 else 64,
                channels = entryChannels, isLossless = true,
            )
            else -> null // unknown sample entry: do not guess a codec
        }
    }

    private data class EsdsInfo(
        val objectType: Int?,
        val sampleRate: Int?,
        val channels: Int?,
        val avgBitrateKbps: Int?,
    )

    /** Parse an esds (Elementary Stream Descriptor) payload. */
    private fun parseEsds(bytes: ByteArray): EsdsInfo? {
        if (bytes.size < 4) return null
        var pos = 4 // version/flags
        fun readDescriptorLength(): Int {
            var length = 0
            var count = 0
            while (pos < bytes.size && count++ < 4) {
                val b = bytes.u8(pos++)
                length = (length shl 7) or (b and 0x7F)
                if ((b and 0x80) == 0) break
            }
            return length
        }
        var objectType: Int? = null
        var avgBitrate: Int? = null
        var sampleRate: Int? = null
        var channels: Int? = null
        var guard = 0
        while (pos < bytes.size && guard++ < 16) {
            val tag = bytes.u8(pos++)
            val length = readDescriptorLength()
            val end = minOf(bytes.size, pos + length)
            when (tag) {
                0x03 -> { // ES_Descriptor: ES_ID(2) flags(1) + optional fields
                    if (pos + 3 <= end) {
                        val flags = bytes.u8(pos + 2)
                        var p = pos + 3
                        if ((flags and 0x80) != 0) p += 2 // streamDependence
                        if ((flags and 0x40) != 0) { // URL
                            if (p < end) p += 1 + bytes.u8(p)
                        }
                        if ((flags and 0x20) != 0) p += 2 // OCR
                        pos = p
                        continue // nested descriptors follow
                    }
                }
                0x04 -> { // DecoderConfigDescriptor
                    if (pos + 13 <= end) {
                        objectType = bytes.u8(pos)
                        val avg = bytes.u32be(pos + 9)
                        if (avg > 0) avgBitrate = (avg / 1000).toInt()
                        pos += 13
                        continue // DecoderSpecificInfo (0x05) follows
                    }
                }
                0x05 -> { // AudioSpecificConfig
                    if (pos + 2 <= end) {
                        val bits = BitReader(bytes.copyOfRange(pos, end))
                        val audioObjectType = bits.read(5)
                        if (audioObjectType == 31) bits.read(6) // escape
                        val sfIndex = bits.read(4)
                        sampleRate = if (sfIndex == 0xF) {
                            if (bits.remaining >= 24) bits.read(24) else null
                        } else {
                            AAC_SAMPLE_RATES.getOrNull(sfIndex)
                        }
                        if (bits.remaining >= 4) {
                            val channelConfig = bits.read(4)
                            channels = when (channelConfig) {
                                in 1..6 -> channelConfig
                                7 -> 8 // 7.1
                                else -> null // 0 = defined by PCE
                            }
                        }
                    }
                }
            }
            pos = end
        }
        if (objectType == null && sampleRate == null) return null
        return EsdsInfo(objectType, sampleRate, channels, avgBitrate)
    }

    private data class Dec3Info(
        val dataRateKbps: Int,
        val sampleRate: Int?,
        val channels: Int?,
        val isAtmos: Boolean,
    )

    /**
     * EC3SpecificBox (`dec3`), ETSI TS 102 366 Annex F + TS 103 420 JOC
     * extension:
     *   data_rate(13) num_ind_sub(3)
     *   per independent substream: fscod(2) bsid(5) reserved(1) asvc(1)
     *     bsmod(3) acmod(3) lfeon(1) reserved(3) num_dep_sub(4)
     *     [chan_loc(9) if num_dep_sub>0 else reserved(1)]
     *   reserved(7) flag_ec3_extension_type_a(1)
     *   [complexity_index_type_a(8) if flag==1]
     * Atmos only when the flag is set AND the complexity index is 1..16.
     */
    private fun parseDec3(bytes: ByteArray): Dec3Info? {
        if (bytes.size < 5) return null
        val bits = BitReader(bytes)
        val dataRate = bits.read(13)
        val numIndSub = bits.read(3)
        var sampleRate: Int? = null
        var channels: Int? = null
        for (i in 0..numIndSub) {
            if (bits.remaining < 24) return null
            val fscod = bits.read(2)
            bits.skip(5 + 1 + 1 + 3) // bsid, reserved, asvc, bsmod
            val acmod = bits.read(3)
            val lfeOn = bits.read(1) == 1
            bits.skip(3)
            val numDepSub = bits.read(4)
            var extraChannels = 0
            if (numDepSub > 0) {
                if (bits.remaining < 9) return null
                val chanLoc = bits.read(9)
                // chan_loc bits (MSB first): Lc/Rc, Lrs/Rrs, Cs, Ts,
                // Lsd/Rsd, Lw/Rw, Lvh/Rvh, Cvh, LFE2
                val counts = intArrayOf(2, 2, 1, 1, 2, 2, 2, 1, 1)
                for (bit in 0..8) {
                    if ((chanLoc shr (8 - bit)) and 1 == 1) extraChannels += counts[bit]
                }
            } else {
                bits.skip(1)
            }
            if (i == 0) {
                sampleRate = fscodSampleRate(fscod)
                channels = acmodChannels(acmod, lfeOn) + extraChannels
            }
        }
        var isAtmos = false
        if (bits.remaining >= 8) {
            bits.skip(7) // flag_ec3_extension_type_reserved
            val flag = bits.read(1)
            if (flag == 1 && bits.remaining >= 8) {
                val complexity = bits.read(8)
                isAtmos = complexity in 1..16
            }
        }
        return Dec3Info(dataRate, sampleRate, channels?.takeIf { it > 0 }, isAtmos)
    }

    private fun findFlacStreamInfoInDfLa(dfLa: ByteArray): AudioSpec? {
        // dfLa payload: version/flags(4) then FLAC metadata blocks
        // (each: last-block flag+type(1) length(3) payload).
        var pos = 4
        var guard = 0
        while (pos + 4 <= dfLa.size && guard++ < 128) {
            val type = dfLa.u8(pos) and 0x7F
            val last = (dfLa.u8(pos) and 0x80) != 0
            val length = dfLa.u24be(pos + 1)
            if (pos + 4 + length > dfLa.size) return null
            if (type == 0 && length == 34) {
                return flacStreamInfoSpec(dfLa.copyOfRange(pos + 4, pos + 4 + 34), "MP4")
            }
            pos += 4 + length
            if (last) break
        }
        return null
    }

    // ----------------------------------------------------------------- FLAC

    private fun parseFlac(source: ByteSource, offset: Long, container: String): AudioSpec? {
        val blocks = flacBlocks(source, offset) ?: return null
        val streamInfo = blocks.firstOrNull { it.type == 0 } ?: return null
        return flacStreamInfoSpec(streamInfo.payload, container, source.size)
    }

    /** STREAMINFO (34 bytes): sampleRate(20) channels-1(3) bps-1(5) total(36). */
    private fun flacStreamInfoSpec(
        info: ByteArray, container: String, fileSize: Long = 0,
    ): AudioSpec? {
        if (info.size < 18) return null
        val bits = BitReader(info, startBit = 10 * 8) // skip block/frame size fields
        val sampleRate = bits.read(20)
        val channels = bits.read(3) + 1
        val bitDepth = bits.read(5) + 1
        if (sampleRate <= 0) return null
        // Real average bitrate: file bits / duration from total samples.
        var totalSamples = 0L
        repeat(36) { totalSamples = (totalSamples shl 1) or bits.read(1).toLong() }
        val bitrateKbps = if (fileSize > 0 && totalSamples > 0) {
            (fileSize * 8.0 / (totalSamples.toDouble() / sampleRate) / 1000.0)
                .roundToInt().takeIf { it in 1..100_000 }
        } else null
        return AudioSpec(
            codec = "FLAC", container = container,
            sampleRateHz = sampleRate, bitDepth = bitDepth, channels = channels,
            bitrateKbps = bitrateKbps,
            isLossless = true,
        )
    }

    // ------------------------------------------------------------------ WAV

    private fun parseWav(source: ByteSource): AudioSpec? {
        val head = source.readCapped(0, 12)
        if (head.size < 12) return null
        val bigEndian = head.startsWithAscii(0, "RIFX")
        if (!head.startsWithAscii(8, "WAVE")) return null
        fun u16(b: ByteArray, o: Int) = if (bigEndian) b.u16be(o) else b.u16le(o)
        fun u32(b: ByteArray, o: Int) = if (bigEndian) b.u32be(o) else b.u32le(o)
        var pos = 12L
        var guard = 0
        var fmt: ByteArray? = null
        var dataBytes: Long? = null
        while (pos + 8 <= source.size && guard++ < 1024) {
            val chunkHead = source.readCapped(pos, 8)
            if (chunkHead.size < 8) break
            val id = chunkHead.fourCc(0)
            val size = u32(chunkHead, 4)
            if (size < 0) break
            when (id) {
                "fmt " -> fmt = source.readCapped(pos + 8, minOf(size, 256))
                "data" -> dataBytes = minOf(size, source.size - (pos + 8))
            }
            if (fmt != null && dataBytes != null) break
            // Chunks are word-aligned.
            pos += 8 + size + (size and 1)
        }
        val f = fmt ?: return null
        if (f.size < 16) return null
        var audioFormat = u16(f, 0)
        val channels = u16(f, 2).takeIf { it in 1..64 }
        val sampleRate = u32(f, 4).toInt().takeIf { it > 0 }
        val byteRate = u32(f, 8)
        var bitsPerSample = u16(f, 14).takeIf { it in 1..64 }
        if (audioFormat == 0xFFFE && f.size >= 40) {
            // WAVE_FORMAT_EXTENSIBLE: cbSize(2) validBits(2) channelMask(4)
            // subFormat GUID(16) whose first u16 is the real format tag.
            u16(f, 18).takeIf { it in 1..64 }?.let { bitsPerSample = it }
            audioFormat = u16(f, 24)
        }
        val (codec, lossless) = when (audioFormat) {
            1 -> "PCM" to true
            3 -> "PCM" to true // IEEE float
            6, 7 -> "PCM" to false // A-law / mu-law are lossy companding
            0x55 -> "MP3" to false
            0x2000 -> "AC-3" to false
            0x2001 -> "DTS" to false
            0xFFFE -> "PCM" to true
            else -> return null
        }
        val bitrateKbps = when {
            lossless -> null
            byteRate > 0 -> (byteRate * 8 / 1000).toInt()
            dataBytes != null && sampleRate != null && channels != null && bitsPerSample != null -> null
            else -> null
        }
        return AudioSpec(
            codec = codec, container = "WAV",
            sampleRateHz = sampleRate, bitDepth = if (lossless) bitsPerSample else null,
            channels = channels, bitrateKbps = bitrateKbps, isLossless = lossless,
        )
    }

    // ----------------------------------------------------------------- AIFF

    private fun parseAiff(source: ByteSource): AudioSpec? {
        val head = source.readCapped(0, 12)
        if (head.size < 12 || !head.startsWithAscii(0, "FORM")) return null
        val formType = head.fourCc(8)
        if (formType != "AIFF" && formType != "AIFC") return null
        var pos = 12L
        var guard = 0
        while (pos + 8 <= source.size && guard++ < 1024) {
            val chunkHead = source.readCapped(pos, 8)
            if (chunkHead.size < 8) break
            val id = chunkHead.fourCc(0)
            val size = chunkHead.u32be(4)
            if (id == "COMM") {
                val comm = source.readCapped(pos + 8, minOf(size, 256))
                if (comm.size < 18) return null
                val channels = comm.u16be(0).takeIf { it in 1..64 }
                val bitDepth = comm.u16be(6).takeIf { it in 1..64 }
                val sampleRate = extended80ToDouble(comm, 8)?.roundToInt()?.takeIf { it > 0 }
                var codec = "PCM"
                var lossless = true
                var appleLossless = false
                if (formType == "AIFC" && comm.size >= 22) {
                    when (comm.fourCc(18)) {
                        "NONE", "sowt", "twos", "in24", "in32", "raw ", "fl32", "fl64" -> Unit
                        "alac" -> {
                            codec = "ALAC"; appleLossless = true
                        }
                        "ima4", "MAC3", "MAC6", "ulaw", "alaw", "agsm" -> lossless = false
                        else -> return null // unknown compression: do not guess
                    }
                }
                return AudioSpec(
                    codec = codec, container = formType,
                    sampleRateHz = sampleRate, bitDepth = bitDepth, channels = channels,
                    isLossless = lossless, isAppleLossless = appleLossless,
                )
            }
            pos += 8 + size + (size and 1)
        }
        return null
    }

    /** IEEE 754 80-bit extended float (AIFF sample rate) to Double. */
    private fun extended80ToDouble(bytes: ByteArray, off: Int): Double? {
        if (off + 10 > bytes.size) return null
        val sign = if ((bytes.u8(off) and 0x80) != 0) -1.0 else 1.0
        val exponent = ((bytes.u8(off) and 0x7F) shl 8) or bytes.u8(off + 1)
        var mantissa = 0.0
        for (i in 0 until 8) {
            mantissa = mantissa * 256.0 + bytes.u8(off + 2 + i)
        }
        if (exponent == 0 && mantissa == 0.0) return 0.0
        // Value = mantissa / 2^63 * 2^(exponent - 16383)
        val value = sign * (mantissa / 9223372036854775808.0) *
            Math.pow(2.0, (exponent - 16383).toDouble())
        return if (value.isFinite() && value > 0) value else null
    }

    // ------------------------------------------------------------------ Ogg

    private fun parseOgg(source: ByteSource): AudioSpec? {
        val packets = oggPackets(source, maxPackets = 2)
        val first = packets.firstOrNull() ?: return null
        return when {
            first.size >= 16 && first.u8(0) == 0x01 && first.startsWithAscii(1, "vorbis") -> {
                // \x01vorbis version(4) channels(1) sampleRate(4 LE)
                // bitrateMaximum(4) bitrateNominal(4) bitrateMinimum(4)
                val channels = first.u8(11).takeIf { it in 1..64 }
                val sampleRate = first.u32le(12).toInt().takeIf { it > 0 }
                val nominal = if (first.size >= 24) first.u32le(20) else 0
                AudioSpec(
                    codec = "Vorbis", container = "Ogg",
                    sampleRateHz = sampleRate, channels = channels,
                    bitrateKbps = (nominal / 1000).toInt().takeIf { it > 0 },
                )
            }
            first.size >= 19 && first.startsWithAscii(0, "OpusHead") -> {
                // OpusHead version(1) channels(1) preSkip(2) inputSampleRate(4 LE)
                val channels = first.u8(9).takeIf { it in 1..64 }
                val inputRate = first.u32le(12).toInt().takeIf { it > 0 }
                AudioSpec(
                    codec = "Opus", container = "Ogg",
                    sampleRateHz = inputRate ?: 48000, channels = channels,
                )
            }
            first.size >= 9 && first.u8(0) == 0x7F && first.startsWithAscii(1, "FLAC") -> {
                // \x7FFLAC major(1) minor(1) numHeaders(2) then STREAMINFO(34)
                if (first.size >= 9 + 34) {
                    flacStreamInfoSpec(first.copyOfRange(9, 9 + 34), "Ogg")
                } else {
                    AudioSpec(codec = "FLAC", container = "Ogg", isLossless = true)
                }
            }
            first.size >= 4 && first.startsWithAscii(0, "fLaC") -> {
                // Native FLAC carried in Ogg pages (rare).
                parseFlac(ByteArrayByteSource(first), 0, "Ogg")
            }
            else -> null
        }
    }

    // ------------------------------------------------------------------ MP3

    private fun isMp3FrameHead(head: ByteArray): Boolean =
        head.size >= 4 && parseMp3FrameHeader(head, 0) != null

    private data class Mp3Frame(
        val version: Int, // 1, 2 or 25 for MPEG-2.5
        val bitrateKbps: Int,
        val sampleRate: Int,
        val channels: Int,
        val frameLength: Int,
        val samplesPerFrame: Int,
        val padding: Int,
        val channelMode: Int,
    )

    private fun parseMp3FrameHeader(bytes: ByteArray, off: Int): Mp3Frame? {
        if (off + 4 > bytes.size) return null
        val h = bytes.u32be(off)
        if ((h shr 21) and 0x7FFL != 0x7FFL) return null // sync
        val versionBits = ((h shr 19) and 0x3).toInt()
        val layerBits = ((h shr 17) and 0x3).toInt()
        if (versionBits == 1 || layerBits != 1) return null // reserved / not Layer III
        val bitrateIndex = ((h shr 12) and 0xF).toInt()
        val sampleRateIndex = ((h shr 10) and 0x3).toInt()
        val padding = ((h shr 9) and 0x1).toInt()
        val channelMode = ((h shr 6) and 0x3).toInt()
        if (bitrateIndex == 0 || bitrateIndex == 15 || sampleRateIndex == 3) return null
        val version = when (versionBits) {
            3 -> 1
            2 -> 2
            else -> 25
        }
        val bitrateKbps = (if (version == 1) MP3_BITRATES_V1 else MP3_BITRATES_V2)[bitrateIndex]
        val baseRate = intArrayOf(44100, 48000, 32000)[sampleRateIndex]
        val sampleRate = when (version) {
            1 -> baseRate
            2 -> baseRate / 2
            else -> baseRate / 4
        }
        val coefficient = if (version == 1) 144 else 72
        val frameLength = coefficient * bitrateKbps * 1000 / sampleRate + padding
        if (frameLength < 24) return null
        return Mp3Frame(
            version = version,
            bitrateKbps = bitrateKbps,
            sampleRate = sampleRate,
            channels = if (channelMode == 3) 1 else 2,
            frameLength = frameLength,
            samplesPerFrame = if (version == 1) 1152 else 576,
            padding = padding,
            channelMode = channelMode,
        )
    }

    private fun parseMp3(source: ByteSource, startOffset: Long): AudioSpec? {
        // Scan a bounded window for the first frame whose successor also
        // syncs at the computed frame length (avoids false syncs in tags).
        val window = source.readCapped(startOffset, 256 * 1024)
        var i = 0
        while (i + 4 <= window.size) {
            if (window.u8(i) == 0xFF && (window.u8(i + 1) and 0xE0) == 0xE0) {
                val frame = parseMp3FrameHeader(window, i)
                if (frame != null) {
                    val nextOff = i + frame.frameLength
                    val nextOk = nextOff + 4 > window.size ||
                        parseMp3FrameHeader(window, nextOff) != null
                    if (nextOk) {
                        val avgBitrate = xingAverageBitrate(window, i, frame)
                        return AudioSpec(
                            codec = "MP3", container = "MP3",
                            sampleRateHz = frame.sampleRate, channels = frame.channels,
                            bitrateKbps = avgBitrate ?: frame.bitrateKbps,
                        )
                    }
                }
            }
            i++
        }
        return null
    }

    /** Average bitrate from a Xing/Info header in the first frame, if present. */
    private fun xingAverageBitrate(window: ByteArray, frameOff: Int, frame: Mp3Frame): Int? {
        val sideInfo = when {
            frame.version == 1 && frame.channelMode == 3 -> 17
            frame.version == 1 -> 32
            frame.channelMode == 3 -> 9
            else -> 17
        }
        val xingOff = frameOff + 4 + sideInfo
        if (xingOff + 8 > window.size) return null
        val tag = window.ascii(xingOff, 4)
        if (tag != "Xing" && tag != "Info") return null
        val flags = window.u32be(xingOff + 4)
        var pos = xingOff + 8
        var frames: Long? = null
        var bytes: Long? = null
        if ((flags and 0x1L) != 0L) {
            if (pos + 4 > window.size) return null
            frames = window.u32be(pos); pos += 4
        }
        if ((flags and 0x2L) != 0L) {
            if (pos + 4 > window.size) return null
            bytes = window.u32be(pos)
        }
        val f = frames ?: return null
        val b = bytes ?: return null
        if (f <= 0 || b <= 0) return null
        val durationSec = f.toDouble() * frame.samplesPerFrame / frame.sampleRate
        if (durationSec <= 0) return null
        return (b * 8.0 / durationSec / 1000.0).roundToInt().takeIf { it in 8..1000 }
    }

    // ----------------------------------------------------------------- ADTS

    private fun isAdtsHead(head: ByteArray): Boolean {
        if (head.size < 7) return false
        if (head.u8(0) != 0xFF || (head.u8(1) and 0xF6) != 0xF0) return false
        // layer bits must be 00 for ADTS (distinguishes it from MP3 sync)
        return ((head.u8(1) shr 1) and 0x3) == 0
    }

    private fun parseAdts(source: ByteSource, startOffset: Long): AudioSpec? {
        val window = source.readCapped(startOffset, 64 * 1024)
        var pos = 0
        var sampleRate: Int? = null
        var channels: Int? = null
        var totalBytes = 0L
        var frameCount = 0
        while (pos + 7 <= window.size && frameCount < 64) {
            if (!isAdtsHead(window.copyOfRange(pos, minOf(window.size, pos + 7)))) {
                if (frameCount == 0) {
                    pos++
                    continue
                }
                break
            }
            val sfIndex = (window.u8(pos + 2) shr 2) and 0xF
            val channelConfig = ((window.u8(pos + 2) and 0x1) shl 2) or (window.u8(pos + 3) shr 6)
            val frameLength = ((window.u8(pos + 3) and 0x3) shl 11) or
                (window.u8(pos + 4) shl 3) or (window.u8(pos + 5) shr 5)
            if (frameLength < 7 || sfIndex >= AAC_SAMPLE_RATES.size) break
            if (sampleRate == null) {
                sampleRate = AAC_SAMPLE_RATES[sfIndex]
                channels = when (channelConfig) {
                    in 1..6 -> channelConfig
                    7 -> 8
                    else -> null
                }
            }
            totalBytes += frameLength
            frameCount++
            pos += frameLength
        }
        val sr = sampleRate ?: return null
        // Each ADTS frame carries 1024 samples per channel.
        val bitrate = if (frameCount > 0) {
            (totalBytes.toDouble() / frameCount * 8.0 * sr / 1024.0 / 1000.0)
                .roundToInt().takeIf { it in 8..2000 }
        } else {
            null
        }
        return AudioSpec(
            codec = "AAC", container = "ADTS",
            sampleRateHz = sr, channels = channels, bitrateKbps = bitrate,
        )
    }

    // ------------------------------------------------------- AC-3 / E-AC-3

    /**
     * Raw AC-3 / E-AC-3 syncframe stream (ETSI TS 102 366 Annex E).
     * The two are told apart by the bsid position: in AC-3 the byte after
     * fscod/frmsizecod holds bsid(5) with values <= 10; in E-AC-3 that
     * byte is the low half of frmsiz, and the real bsid (11..16) sits
     * two bytes later.
     */
    private fun parseAc3Stream(source: ByteSource, startOffset: Long): AudioSpec? {
        val window = source.readCapped(startOffset, 512 * 1024)
        var pos = 0
        var result: AudioSpec? = null
        var framesChecked = 0
        // Walk consecutive syncframes; JOC evidence may sit in a dependent
        // substream frame after the independent one, so check a bounded run.
        while (pos + 8 <= window.size && framesChecked < 64) {
            if (window.u8(pos) != 0x0B || window.u8(pos + 1) != 0x77) break
            val ac3Bsid = window.u8(pos + 5) shr 3
            if (ac3Bsid <= 10) {
                // ---- AC-3
                val fscod = window.u8(pos + 4) shr 6
                val frmsizecod = window.u8(pos + 4) and 0x3F
                if (frmsizecod >= 38) break
                val bitrate = AC3_BITRATES_KBPS[frmsizecod / 2]
                val bits = BitReader(window, startBit = (pos + 5) * 8)
                bits.skip(5 + 3) // bsid, bsmod
                val acmod = bits.read(3)
                if ((acmod and 0x1) != 0 && acmod != 1) bits.skip(2) // cmixlev
                if ((acmod and 0x4) != 0) bits.skip(2) // surmixlev
                if (acmod == 2) bits.skip(2) // dsurmod
                val lfeOn = bits.read(1) == 1
                if (result == null) {
                    result = AudioSpec(
                        codec = "AC-3", container = "AC-3",
                        sampleRateHz = fscodSampleRate(fscod),
                        channels = acmodChannels(acmod, lfeOn).takeIf { it > 0 },
                        bitrateKbps = bitrate,
                    )
                }
                val frameBytes = ac3FrameBytes(fscod, frmsizecod) ?: break
                pos += frameBytes
            } else {
                // ---- E-AC-3
                val frame = parseEac3Frame(window, pos) ?: break
                if (result == null) {
                    result = AudioSpec(
                        codec = "E-AC-3", container = "E-AC-3",
                        sampleRateHz = frame.sampleRate,
                        channels = frame.channels,
                        bitrateKbps = frame.bitrateKbps,
                        isAtmos = frame.hasJoc,
                    )
                } else if (frame.hasJoc && !result.isAtmos) {
                    result = result.copy(isAtmos = true)
                }
                // Prefer the independent substream's channel count.
                if (frame.strmtyp == 0 && frame.substreamId == 0 && frame.channels != null) {
                    result = result.copy(
                        channels = frame.channels,
                        sampleRateHz = frame.sampleRate ?: result.sampleRateHz,
                    )
                }
                if (frame.frameBytes <= 0) break
                pos += frame.frameBytes
            }
            framesChecked++
            if (result?.isAtmos == true) break
        }
        return result
    }

    private fun ac3FrameBytes(fscod: Int, frmsizecod: Int): Int? {
        // Frame size in 16-bit words per bitrate, for 48 / 44.1 / 32 kHz.
        val words = AC3_FRAME_WORDS.getOrNull(frmsizecod / 2) ?: return null
        val base = when (fscod) {
            0 -> words[0]
            1 -> words[1]
            2 -> words[2]
            else -> return null
        }
        // Odd frmsizecod at 44.1 kHz adds one word (padding alternation).
        val adjusted = if (fscod == 1 && frmsizecod % 2 == 1) base + 1 else base
        return adjusted * 2
    }

    private data class Eac3Frame(
        val strmtyp: Int,
        val substreamId: Int,
        val frameBytes: Int,
        val sampleRate: Int?,
        val channels: Int?,
        val bitrateKbps: Int?,
        val hasJoc: Boolean,
    )

    /**
     * Parse one E-AC-3 syncframe BSI far enough to reach `addbsi`.
     * JOC evidence: addbsi present with at least 2 bytes, the reserved
     * 7 bits zero, flag_ec3_extension_type_a set and
     * complexity_index_type_a in 1..16 (TS 103 420). Any syntax we do not
     * model exactly (e.g. complex mix metadata) makes us stop and report
     * no JOC rather than risk a false Atmos label.
     */
    private fun parseEac3Frame(window: ByteArray, pos: Int): Eac3Frame? {
        // Unlike AC-3, an E-AC-3 syncframe has no crc1 after the
        // syncword: strmtyp/substreamid/frmsiz follow immediately.
        val bits = BitReader(window, startBit = (pos + 2) * 8)
        val strmtyp = bits.read(2)
        val substreamId = bits.read(3)
        val frmsiz = bits.read(11)
        val frameBytes = (frmsiz + 1) * 2
        val fscod = bits.read(2)
        val numblkscod = bits.read(2)
        val acmod = bits.read(3)
        val lfeOn = bits.read(1) == 1
        val bsid = bits.read(5)
        if (bsid !in 11..16) return null
        val sampleRate = fscodSampleRate(fscod)
        val numBlocks = intArrayOf(1, 2, 3, 6)[numblkscod]
        val bitrateKbps = if (sampleRate != null && numBlocks > 0) {
            (frameBytes * 8.0 * sampleRate / (numBlocks * 256.0) / 1000.0)
                .roundToInt().takeIf { it in 8..10000 }
        } else {
            null
        }
        var channels = acmodChannels(acmod, lfeOn).takeIf { it > 0 }
        var hasJoc = false

        // ---- rest of BSI, only to locate addbsi
        bits.skip(5) // dialnorm
        if (bits.read(1) == 1) bits.skip(8) // compre / compr
        if (acmod == 0) {
            bits.skip(5) // dialnorm2
            if (bits.read(1) == 1) bits.skip(8) // compr2
        }
        if (strmtyp == 1) {
            if (bits.read(1) == 1) { // chanmape / chanmap
                val chanmap = bits.read(16)
                // Dependent substream channel map: count set bits among the
                // defined speaker positions (top 9 bits are the chan_loc set).
                val counts = intArrayOf(2, 2, 1, 1, 2, 2, 2, 1, 1)
                var extra = 0
                for (bit in 0..8) {
                    if ((chanmap shr (15 - bit)) and 1 == 1) extra += counts[bit]
                }
                if (extra > 0) channels = (channels ?: 0) + extra
            }
        }
        var syntaxKnown = true
        if (bits.read(1) == 1) { // mixmdate
            if (acmod > 2) bits.skip(2) // dmixmod
            if ((acmod and 0x1) != 0 && acmod > 2) bits.skip(6) // ltrt/loro cmixlev
            if ((acmod and 0x4) != 0) bits.skip(6) // ltrt/loro surmixlev
            if (lfeOn && bits.read(1) == 1) bits.skip(5) // lfemixlevcod
            // Further mix metadata (pgmscl / mixdef / paninfo / frmmixcfg)
            // only exists for independent substreams and has variable
            // length; rather than risk misalignment, give up on JOC here.
            if (strmtyp == 0) syntaxKnown = false
        }
        if (syntaxKnown && bits.read(1) == 1) { // infomdate
            bits.skip(3 + 1 + 1) // bsmod, copyrightb, origbs
            if (acmod == 2) bits.skip(2) // dsurmod
            if (acmod >= 6) bits.skip(2) // dsurexmod
            if (bits.read(1) == 1) bits.skip(5 + 2 + 1) // audprodi: mixlevel, roomtyp, adconvtyp
            if (acmod == 0 && bits.read(1) == 1) bits.skip(5 + 2 + 1) // audprodi2
        }
        if (syntaxKnown) {
            if (fscod == 3) bits.skip(2) // fscod2 (reduced sample rate)
            if (strmtyp == 2) { // convsync / blkid
                if (bits.read(1) == 1) bits.skip(1)
            }
            if (bits.read(1) == 1) { // addbsie
                val addbsil = bits.read(6)
                if (addbsil >= 1 && bits.remaining >= 16) {
                    val reserved = bits.read(7)
                    val flag = bits.read(1)
                    val complexity = bits.read(8)
                    hasJoc = reserved == 0 && flag == 1 && complexity in 1..16 &&
                        ((strmtyp == 0 && substreamId == 0) || strmtyp == 1)
                }
            }
        }
        return Eac3Frame(strmtyp, substreamId, frameBytes, sampleRate, channels, bitrateKbps, hasJoc)
    }

    // ------------------------------------------- Should-tier format sniffing
    // APE / WavPack / WMA(ASF) / DTS / DSD: identify from the header magic
    // and report only what the header actually states.

    /** Monkey's Audio: "MAC " descriptor + header (format >= 3.98 layout). */
    private fun parseApe(source: ByteSource): AudioSpec? {
        val head = source.readCapped(0, 256)
        if (head.size < 8 || !head.startsWithAscii(0, "MAC ")) return null
        val version = head.u16le(4)
        if (version < 3980) {
            // Pre-3.98 headers use a different layout; report the codec
            // only rather than guessing field offsets.
            return AudioSpec(codec = "APE", container = "APE", isLossless = true)
        }
        // Descriptor after version(2) padding(2): descriptorBytes(4)
        // headerBytes(4) seekTableBytes(4) wavHeaderBytes(4)
        // audiodataBytes(4) audiodataBytesHigh(4) wavTerminatingBytes(4) md5(16)
        if (head.size < 52) return AudioSpec(codec = "APE", container = "APE", isLossless = true)
        // nDescriptorBytes counts from the start of the file (it includes
        // the "MAC " id), so the header begins at that absolute offset.
        val descriptorBytes = head.u32le(8).toInt()
        val headerStart = descriptorBytes
        if (headerStart < 0 || headerStart + 24 > head.size) {
            return AudioSpec(codec = "APE", container = "APE", isLossless = true)
        }
        // Header: compressionLevel(2) formatFlags(2) blocksPerFrame(4)
        // finalFrameBlocks(4) totalFrames(4) bitsPerSample(2) channels(2)
        // sampleRate(4)
        val bitDepth = head.u16le(headerStart + 16).takeIf { it in 1..32 }
        val channels = head.u16le(headerStart + 18).takeIf { it in 1..64 }
        val sampleRate = head.u32le(headerStart + 20).toInt().takeIf { it > 0 }
        return AudioSpec(
            codec = "APE", container = "APE",
            sampleRateHz = sampleRate, bitDepth = bitDepth, channels = channels,
            isLossless = true,
        )
    }

    /** WavPack block header "wvpk" + flags word. */
    private fun parseWavPack(source: ByteSource): AudioSpec? {
        val head = source.readCapped(0, 32)
        if (head.size < 32 || !head.startsWithAscii(0, "wvpk")) return null
        // blockSize(4) version(2) trackNo(1) indexNo(1) totalSamples(4)
        // blockIndex(4) blockSamples(4) flags(4) crc(4)
        val flags = head.u32le(24)
        val bytesPerSample = (flags and 0x3).toInt() + 1
        val mono = (flags shr 2) and 1L == 1L
        val hybrid = (flags shr 3) and 1L == 1L
        val floatData = (flags shr 7) and 1L == 1L
        val sampleRateIndex = ((flags shr 23) and 0xF).toInt() // bits 23-26
        val sampleRate = WAVPACK_SAMPLE_RATES.getOrNull(sampleRateIndex)
        return AudioSpec(
            codec = "WavPack", container = "WavPack",
            sampleRateHz = sampleRate,
            bitDepth = if (floatData) 32 else bytesPerSample * 8,
            channels = if (mono) 1 else 2,
            // Hybrid mode is lossy unless the correction file is present,
            // which a single file cannot prove.
            isLossless = !hybrid,
        )
    }

    private val WAVPACK_SAMPLE_RATES = intArrayOf(
        6000, 8000, 9600, 11025, 12000, 16000, 22050, 24000,
        32000, 44100, 48000, 64000, 88200, 96000, 192000,
    )

    private fun isAsfHead(head: ByteArray): Boolean =
        head.size >= 16 && head.copyOfRange(0, 16).contentEquals(ASF_HEADER_GUID)

    /** WMA inside ASF: walk header objects to the audio stream properties. */
    private fun parseAsf(source: ByteSource): AudioSpec? {
        val head = source.readCapped(0, 30)
        if (head.size < 30 || !isAsfHead(head)) return null
        val headerSize = head.u64leAt(16)
        if (headerSize < 30) return null
        var pos = 30L
        val limit = minOf(source.size, headerSize)
        var guard = 0
        while (pos + 24 <= limit && guard++ < 256) {
            val objectHead = source.readCapped(pos, 24)
            if (objectHead.size < 24) break
            val objectSize = objectHead.u64leAt(16)
            if (objectSize < 24) break
            if (objectHead.copyOfRange(0, 16).contentEquals(ASF_STREAM_PROPERTIES_GUID)) {
                val payload = source.readCapped(pos + 24, minOf(objectSize - 24, 4096))
                parseAsfStreamProperties(payload)?.let { return it }
            }
            pos += objectSize
        }
        return null
    }

    private fun parseAsfStreamProperties(payload: ByteArray): AudioSpec? {
        // streamType GUID(16) errorCorrection GUID(16) timeOffset(8)
        // typeSpecificLength(4) errorCorrectionLength(4) flags(2) reserved(4)
        // then WAVEFORMATEX for audio streams.
        if (payload.size < 54) return null
        if (!payload.copyOfRange(0, 16).contentEquals(ASF_AUDIO_MEDIA_GUID)) return null
        val waveFormat = 54
        if (payload.size < waveFormat + 18) return null
        val formatTag = payload.u16le(waveFormat)
        val channels = payload.u16le(waveFormat + 2).takeIf { it in 1..64 }
        val sampleRate = payload.u32le(waveFormat + 4).toInt().takeIf { it > 0 }
        val avgBytesPerSec = payload.u32le(waveFormat + 8)
        val bitsPerSample = payload.u16le(waveFormat + 14).takeIf { it in 1..32 }
        val (codec, lossless) = when (formatTag) {
            0x0161, 0x0162 -> "WMA" to false // WMA v2 / WMA Pro
            0x0163 -> "WMA" to true // WMA Lossless
            0x0001 -> "PCM" to true
            0x0055 -> "MP3" to false
            0x2000 -> "AC-3" to false
            else -> return null
        }
        return AudioSpec(
            codec = codec, container = "ASF",
            sampleRateHz = sampleRate,
            bitDepth = if (lossless) bitsPerSample else null,
            channels = channels,
            bitrateKbps = if (!lossless && avgBytesPerSec > 0) {
                (avgBytesPerSec * 8 / 1000).toInt()
            } else {
                null
            },
            isLossless = lossless,
        )
    }

    private fun ByteArray.u64leAt(off: Int): Long =
        u32le(off) or (u32le(off + 4) shl 32)

    // ASF GUIDs are stored little-endian field-wise; these are the raw bytes.
    private val ASF_HEADER_GUID = byteArrayOf(
        0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11,
        0xA6.toByte(), 0xD9.toByte(), 0x00, 0xAA.toByte(), 0x00, 0x62, 0xCE.toByte(), 0x6C,
    )
    private val ASF_STREAM_PROPERTIES_GUID = byteArrayOf(
        0x91.toByte(), 0x07, 0xDC.toByte(), 0xB7.toByte(), 0xB7.toByte(), 0xA9.toByte(),
        0xCF.toByte(), 0x11, 0x8E.toByte(), 0xE6.toByte(), 0x00, 0xC0.toByte(),
        0x0C, 0x20, 0x53, 0x65,
    )
    private val ASF_AUDIO_MEDIA_GUID = byteArrayOf(
        0x40, 0x9E.toByte(), 0x69, 0xF8.toByte(), 0x4D, 0x5B, 0xCF.toByte(), 0x11,
        0xA8.toByte(), 0xFD.toByte(), 0x00, 0x80.toByte(), 0x5F, 0x5C, 0x44, 0x2B,
    )

    private fun isDtsHead(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val word = head.u32be(0)
        // 16-bit big/little-endian core syncwords. 14-bit packed variants
        // are not decoded; they are reported only via extension hint.
        return word == 0x7FFE8001L || word == 0xFE7F0180L
    }

    /** DTS core frame header (ETSI TS 102 114). */
    private fun parseDts(source: ByteSource, startOffset: Long): AudioSpec? {
        val head = source.readCapped(startOffset, 16)
        if (head.size < 10 || !isDtsHead(head)) return null
        val littleEndian = head.u32be(0) == 0xFE7F0180L
        val bytes = if (littleEndian) {
            // Swap each 16-bit word to big-endian order.
            ByteArray(head.size) { i ->
                if (i % 2 == 0) head[i + 1] else head[i - 1]
            }
        } else {
            head
        }
        val bits = BitReader(bytes, startBit = 32) // skip syncword
        bits.skip(1 + 5 + 1) // FTYPE, SHORT, CPF
        bits.skip(7) // NBLKS
        bits.skip(14) // FSIZE
        val amode = bits.read(6)
        val sfreq = bits.read(4)
        val rate = bits.read(5)
        bits.skip(1 + 1 + 1 + 1 + 1) // MIX, DYNF, TIMEF, AUXF, HDCD
        bits.skip(3 + 1 + 1) // EXT_AUDIO, EXT_XCH, ASPF
        val lfe = bits.read(2)
        val channels = DTS_AMODE_CHANNELS.getOrNull(amode)?.plus(if (lfe in 1..2) 1 else 0)
        return AudioSpec(
            codec = "DTS", container = "DTS",
            sampleRateHz = DTS_SAMPLE_RATES.getOrNull(sfreq),
            channels = channels?.takeIf { it > 0 },
            bitrateKbps = DTS_BITRATES_KBPS.getOrNull(rate),
            // Rate code 31 signals lossless in the core header.
            isLossless = rate == 31,
        )
    }

    // ETSI TS 102 114 Table 5-5 (core sampling frequency codes).
    private val DTS_SAMPLE_RATES = arrayOf<Int?>(
        null, 8000, 16000, 32000, null, null, 11025, 22050,
        44100, null, null, 12000, 24000, 48000, null, null,
    )
    private val DTS_AMODE_CHANNELS = intArrayOf(
        1, 2, 2, 2, 2, 3, 3, 4, 4, 5, 6, 6, 6, 7, 8, 8,
    )
    private val DTS_BITRATES_KBPS = arrayOf<Int?>(
        32, 56, 64, 96, 112, 128, 192, 224, 256, 320, 384, 448, 512, 576, 640,
        768, 960, 1024, 1152, 1280, 1344, 1408, 1411, 1472, 1536, 1920, 2048,
        3072, 3840, null, null, null,
    )

    /** DSF: "DSD " chunk followed by an "fmt " chunk (Sony DSF spec). */
    private fun parseDsf(source: ByteSource): AudioSpec? {
        val head = source.readCapped(0, 28 + 52)
        if (head.size < 28 || !head.startsWithAscii(0, "DSD ")) return null
        val dsdChunkSize = head.u64leAt(4)
        val fmtOffset = dsdChunkSize.toInt()
        if (fmtOffset < 28 || fmtOffset + 52 > head.size) return null
        if (!head.startsWithAscii(fmtOffset, "fmt ")) return null
        // fmt payload: formatVersion(4) formatId(4) channelType(4)
        // channelNum(4) samplingFrequency(4) bitsPerSample(4)
        // sampleCount(8) blockSizePerChannel(4) reserved(4)
        val p = fmtOffset + 12 // skip chunk id + size
        val channels = head.u32le(p + 12).toInt().takeIf { it in 1..64 }
        val sampleRate = head.u32le(p + 16).toInt().takeIf { it > 0 }
        val bitsPerSample = head.u32le(p + 20).toInt()
        return AudioSpec(
            codec = "DSD", container = "DSF",
            sampleRateHz = sampleRate,
            // DSD is 1-bit sigma-delta, not lossless PCM; report the true
            // bit depth and do not claim the 24-bit lossless HR badge.
            bitDepth = if (bitsPerSample in 1..8) 1 else null,
            channels = channels,
            isLossless = false,
        )
    }

    /** DSDIFF: "FRM8" ... "DSD " with a PROP/SND chunk (Philips spec). */
    private fun parseDff(source: ByteSource): AudioSpec? {
        val head = source.readCapped(0, 16)
        if (head.size < 16 || !head.startsWithAscii(0, "FRM8")) return null
        if (!head.startsWithAscii(12, "DSD ")) return null
        var sampleRate: Int? = null
        var channels: Int? = null
        var compression: String? = null
        var pos = 16L
        var guard = 0
        while (pos + 12 <= source.size && guard++ < 256) {
            val chunkHead = source.readCapped(pos, 12)
            if (chunkHead.size < 12) break
            val id = chunkHead.fourCc(0)
            val size = chunkHead.u64be(4)
            if (size < 0) break
            if (id == "PROP") {
                val prop = source.readCapped(pos + 12, minOf(size, 65536))
                if (prop.size >= 4 && prop.startsWithAscii(0, "SND ")) {
                    var sub = 4
                    var subGuard = 0
                    while (sub + 12 <= prop.size && subGuard++ < 256) {
                        val subId = prop.fourCc(sub)
                        val subSize = prop.u64be(sub + 4)
                        if (subSize < 0 || sub + 12 + subSize > prop.size + 12) break
                        val data = sub + 12
                        when (subId) {
                            "FS  " -> if (data + 4 <= prop.size) {
                                sampleRate = prop.u32be(data).toInt().takeIf { it > 0 }
                            }
                            "CHNL" -> if (data + 2 <= prop.size) {
                                channels = prop.u16be(data).takeIf { it in 1..64 }
                            }
                            "CMPR" -> if (data + 4 <= prop.size) {
                                compression = prop.fourCc(data)
                            }
                        }
                        sub += 12 + subSize.toInt() + (subSize.toInt() and 1)
                    }
                }
                break
            }
            pos += 12 + size + (size and 1)
        }
        if (sampleRate == null && channels == null) return null
        val isDst = compression == "DST "
        return AudioSpec(
            codec = if (isDst) "DST" else "DSD", container = "DFF",
            sampleRateHz = sampleRate, bitDepth = 1, channels = channels,
            // DST is lossless compression of the DSD stream.
            isLossless = isDst,
        )
    }

    private val AAC_SAMPLE_RATES = intArrayOf(
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050,
        16000, 12000, 11025, 8000, 7350,
    )

    private val MP3_BITRATES_V1 = intArrayOf(
        0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0,
    )
    private val MP3_BITRATES_V2 = intArrayOf(
        0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0,
    )

    private val AC3_BITRATES_KBPS = intArrayOf(
        32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, 448, 512, 576, 640,
    )

    // AC-3 frame sizes in 16-bit words: [48kHz, 44.1kHz, 32kHz] per bitrate.
    private val AC3_FRAME_WORDS = arrayOf(
        intArrayOf(64, 69, 96), intArrayOf(80, 87, 120), intArrayOf(96, 104, 144),
        intArrayOf(112, 121, 168), intArrayOf(128, 139, 192), intArrayOf(160, 174, 240),
        intArrayOf(192, 208, 288), intArrayOf(224, 243, 336), intArrayOf(256, 278, 384),
        intArrayOf(320, 348, 480), intArrayOf(384, 417, 576), intArrayOf(448, 487, 672),
        intArrayOf(512, 557, 768), intArrayOf(640, 696, 960), intArrayOf(768, 835, 1152),
        intArrayOf(896, 975, 1344), intArrayOf(1024, 1114, 1536), intArrayOf(1152, 1253, 1728),
        intArrayOf(1280, 1393, 1920),
    )
}
