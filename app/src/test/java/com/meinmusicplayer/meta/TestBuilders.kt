package com.meinmusicplayer.meta

import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/** Hand-built container bytes for tests, assembled from the public specs. */

class BitWriter {
    private val bytes = ArrayList<Int>()
    private var current = 0
    private var bitsFilled = 0

    fun write(value: Long, count: Int): BitWriter {
        for (i in count - 1 downTo 0) {
            val bit = ((value shr i) and 1L).toInt()
            current = (current shl 1) or bit
            bitsFilled++
            if (bitsFilled == 8) {
                bytes += current
                current = 0
                bitsFilled = 0
            }
        }
        return this
    }

    fun toByteArray(): ByteArray {
        val out = ArrayList(bytes)
        if (bitsFilled > 0) out += current shl (8 - bitsFilled)
        return ByteArray(out.size) { out[it].toByte() }
    }
}

fun u32be(value: Long): ByteArray = byteArrayOf(
    (value shr 24).toByte(), (value shr 16).toByte(),
    (value shr 8).toByte(), value.toByte(),
)

fun u16be(value: Int): ByteArray = byteArrayOf((value shr 8).toByte(), value.toByte())
fun u16le(value: Int): ByteArray = byteArrayOf(value.toByte(), (value shr 8).toByte())
fun u32le(value: Long): ByteArray = byteArrayOf(
    value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte(),
)

fun box(type: String, payload: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(u32be((payload.size + 8).toLong()))
    out.write(type.toByteArray(Charsets.ISO_8859_1))
    out.write(payload)
    return out.toByteArray()
}

fun concat(vararg parts: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    for (part in parts) out.write(part)
    return out.toByteArray()
}

/** Minimal MP4: ftyp + moov(mvhd, trak(...stsd(entry)), [udta/meta/ilst]). */
fun mp4File(entryType: String, entryChildren: ByteArray, ilst: ByteArray? = null,
            channels: Int = 2, sampleSize: Int = 16, sampleRate: Int = 44100): ByteArray {
    val entryPayload = concat(
        ByteArray(6), u16be(1), // reserved + data_reference_index
        u16be(0), u16be(0), u32be(0), // version, revision, vendor
        u16be(channels), u16be(sampleSize), u16be(0), u16be(0),
        u32be(sampleRate.toLong() shl 16),
        entryChildren,
    )
    val stsd = box("stsd", concat(u32be(0), u32be(1), box(entryType, entryPayload)))
    val stbl = box("stbl", stsd)
    val minf = box("minf", stbl)
    val hdlr = box("hdlr", concat(u32be(0), u32be(0), "soun".toByteArray(Charsets.US_ASCII), ByteArray(12)))
    val mdia = box("mdia", concat(hdlr, minf))
    val trak = box("trak", mdia)
    // mvhd v0: version/flags, creation, modification, timescale=1000, duration=180000
    val mvhd = box("mvhd", concat(u32be(0), u32be(0), u32be(0), u32be(1000), u32be(180000), ByteArray(80)))
    val moovChildren = if (ilst != null) {
        val meta = box("meta", concat(u32be(0), box("ilst", ilst)))
        val udta = box("udta", meta)
        concat(mvhd, trak, udta)
    } else {
        concat(mvhd, trak)
    }
    val ftyp = box("ftyp", concat("M4A ".toByteArray(Charsets.US_ASCII), u32be(0), "M4A ".toByteArray(Charsets.US_ASCII)))
    return concat(ftyp, box("moov", moovChildren))
}

fun ilstTextItem(type: String, text: String): ByteArray {
    val data = box("data", concat(u32be(1), u32be(0), text.toByteArray(Charsets.UTF_8)))
    return box(type, data)
}

fun ilstDataItem(type: String, dataType: Long, value: ByteArray): ByteArray {
    val data = box("data", concat(u32be(dataType), u32be(0), value))
    return box(type, data)
}

/** ALACSpecificConfig inside an 'alac' full box. */
fun alacChild(bitDepth: Int, channels: Int, sampleRate: Int): ByteArray {
    val config = concat(
        u32be(4096), // frameLength
        byteArrayOf(0, bitDepth.toByte(), 40, 10, 14, channels.toByte()),
        u16be(255), // maxRun
        u32be(0), // maxFrameBytes
        u32be(900_000), // avgBitRate
        u32be(sampleRate.toLong()),
    )
    return box("alac", concat(u32be(0), config))
}

/** esds for AAC-LC with the given average bitrate. */
fun esdsChild(avgBitrate: Long, objectType: Int = 0x40): ByteArray {
    // AudioSpecificConfig: AAC LC(2) sfIndex 4 (44100) channels 2 -> 0x1210
    val decoderSpecific = concat(byteArrayOf(0x05, 2), byteArrayOf(0x12, 0x10))
    val decoderConfig = concat(
        byteArrayOf(0x04, (13 + decoderSpecific.size).toByte()),
        byteArrayOf(objectType.toByte(), 0x15), ByteArray(3),
        u32be(avgBitrate), u32be(avgBitrate),
        decoderSpecific,
    )
    val esDescriptor = concat(
        byteArrayOf(0x03, (3 + decoderConfig.size).toByte()),
        u16be(1), byteArrayOf(0),
        decoderConfig,
    )
    return box("esds", concat(u32be(0), esDescriptor))
}

/** dec3 payload; jocComplexity null = no JOC extension at all. */
fun dec3Child(jocComplexity: Int?, dataRate: Int = 768): ByteArray {
    val bits = BitWriter()
    bits.write(dataRate.toLong(), 13).write(0, 3) // data_rate, num_ind_sub
    bits.write(0, 2) // fscod 48kHz
        .write(16, 5) // bsid
        .write(0, 1).write(0, 1).write(0, 3) // reserved, asvc, bsmod
        .write(7, 3).write(1, 1) // acmod 3/2, lfeon
        .write(0, 3).write(0, 4).write(0, 1) // reserved, num_dep_sub, reserved
    if (jocComplexity != null) {
        bits.write(0, 7).write(1, 1).write(jocComplexity.toLong(), 8)
    }
    return box("dec3", bits.toByteArray())
}

fun flacStreamInfo(sampleRate: Int, channels: Int, bitDepth: Int): ByteArray {
    val head = concat(u16be(4096), u16be(4096), ByteArray(6))
    val bits = BitWriter()
    bits.write(sampleRate.toLong(), 20)
        .write((channels - 1).toLong(), 3)
        .write((bitDepth - 1).toLong(), 5)
        .write(0, 36) // total samples unknown
    return concat(head, bits.toByteArray(), ByteArray(16)) // + MD5
}

fun vorbisCommentPayload(entries: List<Pair<String, String>>): ByteArray {
    val out = ByteArrayOutputStream()
    val vendor = "mein-local-test".toByteArray(Charsets.UTF_8)
    out.write(u32le(vendor.size.toLong())); out.write(vendor)
    out.write(u32le(entries.size.toLong()))
    for ((key, value) in entries) {
        val entry = "$key=$value".toByteArray(Charsets.UTF_8)
        out.write(u32le(entry.size.toLong())); out.write(entry)
    }
    return out.toByteArray()
}

fun flacPicturePayload(image: ByteArray): ByteArray {
    val mime = "image/jpeg".toByteArray(Charsets.US_ASCII)
    return concat(
        u32be(3), // front cover
        u32be(mime.size.toLong()), mime,
        u32be(0), // description
        u32be(100), u32be(100), u32be(24), u32be(0),
        u32be(image.size.toLong()), image,
    )
}

fun flacFile(
    sampleRate: Int = 44100, channels: Int = 2, bitDepth: Int = 16,
    comments: List<Pair<String, String>> = emptyList(),
    picture: ByteArray? = null,
): ByteArray {
    val blocks = ArrayList<Pair<Int, ByteArray>>()
    blocks += 0 to flacStreamInfo(sampleRate, channels, bitDepth)
    if (comments.isNotEmpty()) blocks += 4 to vorbisCommentPayload(comments)
    if (picture != null) blocks += 6 to flacPicturePayload(picture)
    val out = ByteArrayOutputStream()
    out.write("fLaC".toByteArray(Charsets.US_ASCII))
    blocks.forEachIndexed { index, (type, payload) ->
        val last = if (index == blocks.lastIndex) 0x80 else 0
        out.write(last or type)
        out.write((payload.size shr 16) and 0xFF)
        out.write((payload.size shr 8) and 0xFF)
        out.write(payload.size and 0xFF)
        out.write(payload)
    }
    out.write(ByteArray(64)) // pretend audio frames
    return out.toByteArray()
}

fun wavFile(channels: Int = 2, sampleRate: Int = 48000, bitsPerSample: Int = 24, audioFormat: Int = 1): ByteArray {
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val fmt = concat(
        u16le(audioFormat), u16le(channels), u32le(sampleRate.toLong()),
        u32le(byteRate.toLong()), u16le(channels * bitsPerSample / 8), u16le(bitsPerSample),
    )
    val data = ByteArray(1024)
    val body = concat(
        "WAVE".toByteArray(Charsets.US_ASCII),
        "fmt ".toByteArray(Charsets.US_ASCII), u32le(fmt.size.toLong()), fmt,
        "data".toByteArray(Charsets.US_ASCII), u32le(data.size.toLong()), data,
    )
    return concat("RIFF".toByteArray(Charsets.US_ASCII), u32le(body.size.toLong()), body)
}

fun extended80(value: Double): ByteArray {
    val exponent = Math.getExponent(value)
    val fraction = value / Math.pow(2.0, exponent.toDouble()) // in [1, 2)
    val mantissa = BigDecimal.valueOf(fraction)
        .multiply(BigDecimal(BigInteger.ONE.shiftLeft(63)))
        .toBigInteger()
    val out = ByteArray(10)
    val biased = exponent + 16383
    out[0] = (biased shr 8).toByte()
    out[1] = biased.toByte()
    val mantissaBytes = mantissa.toByteArray()
    val copyLen = minOf(8, mantissaBytes.size)
    System.arraycopy(mantissaBytes, mantissaBytes.size - copyLen, out, 2 + (8 - copyLen), copyLen)
    return out
}

fun aiffFile(channels: Int = 2, sampleRate: Double = 48000.0, bitDepth: Int = 24, aifc: Boolean = false): ByteArray {
    val comm = if (aifc) {
        concat(
            u16be(channels), u32be(48000), u16be(bitDepth), extended80(sampleRate),
            "NONE".toByteArray(Charsets.US_ASCII), byteArrayOf(0),
        )
    } else {
        concat(u16be(channels), u32be(48000), u16be(bitDepth), extended80(sampleRate))
    }
    fun chunk(id: String, payload: ByteArray): ByteArray {
        val padded = if (payload.size % 2 == 1) concat(payload, byteArrayOf(0)) else payload
        return concat(id.toByteArray(Charsets.US_ASCII), u32be(payload.size.toLong()), padded)
    }
    val formType = if (aifc) "AIFC" else "AIFF"
    val body = concat(formType.toByteArray(Charsets.US_ASCII), chunk("COMM", comm))
    return concat("FORM".toByteArray(Charsets.US_ASCII), u32be(body.size.toLong()), body)
}

fun id3File(frames: List<Pair<String, ByteArray>>, audio: ByteArray = ByteArray(256)): ByteArray {
    val body = ByteArrayOutputStream()
    for ((id, data) in frames) {
        body.write(id.toByteArray(Charsets.US_ASCII))
        body.write(u32be(data.size.toLong()))
        body.write(u16be(0))
        body.write(data)
    }
    val bodyBytes = body.toByteArray()
    val size = bodyBytes.size
    val header = concat(
        "ID3".toByteArray(Charsets.US_ASCII),
        byteArrayOf(3, 0, 0),
        byteArrayOf(
            ((size shr 21) and 0x7F).toByte(), ((size shr 14) and 0x7F).toByte(),
            ((size shr 7) and 0x7F).toByte(), (size and 0x7F).toByte(),
        ),
    )
    return concat(header, bodyBytes, audio)
}

fun id3TextFrame(text: String): ByteArray =
    concat(byteArrayOf(3), text.toByteArray(Charsets.UTF_8))

fun fakeJpeg(size: Int): ByteArray {
    val bytes = ByteArray(size) { 0x11 }
    bytes[0] = 0xFF.toByte(); bytes[1] = 0xD8.toByte()
    bytes[size - 2] = 0xFF.toByte(); bytes[size - 1] = 0xD9.toByte()
    return bytes
}

/** One MPEG-1 Layer III frame header + zero payload of the right length. */
fun mp3Frame(bitrateIndex: Int = 9, sampleRateIndex: Int = 0): ByteArray {
    // sync(11) version MPEG1(11) layer III(01) no CRC(1)
    // bitrateIndex(4) sampleRateIndex(2) padding(0) private(0) mode stereo(00)...
    val header = (0x7FF shl 21) or (3 shl 19) or (1 shl 17) or (1 shl 16) or
        (bitrateIndex shl 12) or (sampleRateIndex shl 10)
    val bitrateKbps = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)[bitrateIndex]
    val sampleRate = intArrayOf(44100, 48000, 32000)[sampleRateIndex]
    val frameLength = 144 * bitrateKbps * 1000 / sampleRate
    val frame = ByteArray(frameLength)
    System.arraycopy(u32be(header.toLong()), 0, frame, 0, 4)
    return frame
}

/** Raw E-AC-3 syncframe, 5.1, 48kHz, optionally with addbsi JOC flag. */
fun eac3Frame(jocComplexity: Int?, frameBytes: Int = 768): ByteArray {
    val bits = BitWriter()
    // No crc1 in E-AC-3: strmtyp follows the syncword directly.
    bits.write(0, 2).write(0, 3) // strmtyp independent, substreamid 0
    bits.write((frameBytes / 2 - 1).toLong(), 11) // frmsiz
    bits.write(0, 2) // fscod 48kHz
    bits.write(3, 2) // numblkscod: 6 blocks
    bits.write(7, 3).write(1, 1) // acmod 3/2, lfeon
    bits.write(16, 5) // bsid
    bits.write(0, 5) // dialnorm
    bits.write(0, 1) // compre
    bits.write(0, 1) // mixmdate
    bits.write(0, 1) // infomdate
    if (jocComplexity != null) {
        bits.write(1, 1) // addbsie
        bits.write(1, 6) // addbsil: 2 bytes follow
        bits.write(0, 7).write(1, 1) // reserved + flag_ec3_extension_type_a
        bits.write(jocComplexity.toLong(), 8)
    } else {
        bits.write(0, 1) // addbsie
    }
    val payload = bits.toByteArray()
    val frame = ByteArray(frameBytes)
    frame[0] = 0x0B; frame[1] = 0x77
    System.arraycopy(payload, 0, frame, 2, minOf(payload.size, frameBytes - 2))
    return frame
}

/** Raw AC-3 syncframe, 5.1, 48kHz, 192kbps (768-byte frames). */
fun ac3Frame(): ByteArray {
    val frame = ByteArray(768)
    frame[0] = 0x0B; frame[1] = 0x77
    frame[4] = 0x14 // fscod 0, frmsizecod 20 (192kbps)
    frame[5] = 0x40 // bsid 8, bsmod 0
    frame[6] = 0xF5.toByte() // acmod 7, cmixlev, surmixlev, lfeon
    return frame
}

fun oggPage(packet: ByteArray, sequence: Int = 0): ByteArray {
    val segments = ArrayList<Int>()
    var remaining = packet.size
    while (remaining >= 255) {
        segments += 255
        remaining -= 255
    }
    segments += remaining
    val header = concat(
        "OggS".toByteArray(Charsets.US_ASCII),
        byteArrayOf(0, 2), // version, header type (BOS)
        ByteArray(8), // granule
        u32le(1), u32le(sequence.toLong()), u32le(0), // serial, sequence, crc (unchecked)
        byteArrayOf(segments.size.toByte()),
        ByteArray(segments.size) { segments[it].toByte() },
    )
    return concat(header, packet)
}
