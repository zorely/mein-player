package com.meinmusicplayer.meta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Should-tier formats: APE / WavPack / WMA(ASF) / DTS / DSD identification. */
class ShouldFormatsTest {

    private fun parse(bytes: ByteArray, ext: String) =
        SpecParser.parse(ByteArrayByteSource(bytes), ext, null)

    @Test
    fun apeHeader() {
        val descriptor = concat(
            u16le(3990), u16le(0), // version, padding
            u32le(52), u32le(24), u32le(0), u32le(0), // descriptor/header/seek/wav bytes
            u32le(0), u32le(0), u32le(0), ByteArray(16), // audio bytes, high, terminating, md5
        )
        val header = concat(
            u16le(2000), u16le(0), // compression level, format flags
            u32le(73728), u32le(0), u32le(100), // blocks per frame, final, total frames
            u16le(24), u16le(2), u32le(48000),
        )
        val bytes = concat("MAC ".toByteArray(Charsets.US_ASCII), descriptor, header, ByteArray(64))
        val spec = parse(bytes, "ape")!!
        assertEquals("APE", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(24, spec.bitDepth)
        assertEquals(2, spec.channels)
        assertTrue(spec.isLossless)
        assertTrue(spec.isHiRes)
    }

    @Test
    fun wavPackLossless() {
        // flags: bytesPerSample-1 = 2 (24-bit), sampleRateIndex 9 (44100)
        val flags = 2L or (9L shl 23)
        val bytes = concat(
            "wvpk".toByteArray(Charsets.US_ASCII),
            u32le(24), u16le(0x410), byteArrayOf(0, 0),
            u32le(44100), u32le(0), u32le(44100),
            u32le(flags), u32le(0),
            ByteArray(64),
        )
        val spec = parse(bytes, "wv")!!
        assertEquals("WavPack", spec.codec)
        assertEquals(44100, spec.sampleRateHz)
        assertEquals(24, spec.bitDepth)
        assertEquals(2, spec.channels)
        assertTrue(spec.isLossless)
    }

    @Test
    fun wavPackHybridIsNotClaimedLossless() {
        val flags = 1L or (1L shl 3) or (9L shl 23) // 16-bit, hybrid, 44100
        val bytes = concat(
            "wvpk".toByteArray(Charsets.US_ASCII),
            u32le(24), u16le(0x410), byteArrayOf(0, 0),
            u32le(44100), u32le(0), u32le(44100),
            u32le(flags), u32le(0),
        )
        val spec = parse(bytes, "wv")!!
        assertFalse(spec.isLossless)
    }

    @Test
    fun wmaInAsf() {
        val headerGuid = byteArrayOf(
            0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11,
            0xA6.toByte(), 0xD9.toByte(), 0x00, 0xAA.toByte(), 0x00, 0x62, 0xCE.toByte(), 0x6C,
        )
        val streamPropsGuid = byteArrayOf(
            0x91.toByte(), 0x07, 0xDC.toByte(), 0xB7.toByte(), 0xB7.toByte(), 0xA9.toByte(),
            0xCF.toByte(), 0x11, 0x8E.toByte(), 0xE6.toByte(), 0x00, 0xC0.toByte(),
            0x0C, 0x20, 0x53, 0x65,
        )
        val audioGuid = byteArrayOf(
            0x40, 0x9E.toByte(), 0x69, 0xF8.toByte(), 0x4D, 0x5B, 0xCF.toByte(), 0x11,
            0xA8.toByte(), 0xFD.toByte(), 0x00, 0x80.toByte(), 0x5F, 0x5C, 0x44, 0x2B,
        )
        fun u64le(v: Long) = concat(u32le(v), u32le(v shr 32))
        val waveFormat = concat(
            u16le(0x0161), u16le(2), u32le(44100), u32le(24000),
            u16le(1), u16le(16), u16le(0),
        )
        val streamPropsPayload = concat(
            audioGuid, ByteArray(16), // stream type, error correction
            u64le(0), // time offset
            u32le(waveFormat.size.toLong()), u32le(0),
            u16le(1), u32le(0),
            waveFormat,
        )
        val streamProps = concat(
            streamPropsGuid, u64le((24 + streamPropsPayload.size).toLong()), streamPropsPayload,
        )
        val headerSize = 30 + streamProps.size
        val bytes = concat(
            headerGuid, u64le(headerSize.toLong()), u32le(1), byteArrayOf(1, 2),
            streamProps,
        )
        val spec = parse(bytes, "wma")!!
        assertEquals("WMA", spec.codec)
        assertEquals("ASF", spec.container)
        assertEquals(44100, spec.sampleRateHz)
        assertEquals(2, spec.channels)
        assertEquals(192, spec.bitrateKbps)
        assertFalse(spec.isLossless)
    }

    @Test
    fun dtsCoreHeader() {
        val bits = BitWriter()
        bits.write(0, 1).write(0, 5).write(0, 1) // FTYPE, SHORT, CPF
        bits.write(15, 7) // NBLKS
        bits.write(1023, 14) // FSIZE
        bits.write(9, 6) // AMODE: C L R SL SR (5 channels)
        bits.write(13, 4) // SFREQ code 13: 48000
        bits.write(15, 5) // RATE: 768 kbps
        bits.write(0, 5) // MIX DYNF TIMEF AUXF HDCD
        bits.write(0, 3).write(0, 1).write(0, 1) // EXT_AUDIO EXT_XCH ASPF
        bits.write(1, 2) // LFE present
        bits.write(0, 1) // PRED_HISTORY
        val bytes = concat(u32be(0x7FFE8001), bits.toByteArray(), ByteArray(256))
        val spec = parse(bytes, "dts")!!
        assertEquals("DTS", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(6, spec.channels)
        assertEquals(768, spec.bitrateKbps)
        assertFalse(spec.isLossless)
    }

    @Test
    fun dsfHeader() {
        fun u64le(v: Long) = concat(u32le(v), u32le(v shr 32))
        val fmt = concat(
            "fmt ".toByteArray(Charsets.US_ASCII), u64le(52),
            u32le(1), u32le(0), // format version, format id
            u32le(2), u32le(2), // channel type stereo, channel num
            u32le(2822400), u32le(1), // sampling frequency, bits per sample
            u64le(2822400), // sample count
            u32le(4096), u32le(0),
        )
        val bytes = concat(
            "DSD ".toByteArray(Charsets.US_ASCII), u64le(28),
            u64le((28 + fmt.size).toLong()), u64le(0),
            fmt,
        )
        val spec = parse(bytes, "dsf")!!
        assertEquals("DSD", spec.codec)
        assertEquals("DSF", spec.container)
        assertEquals(2822400, spec.sampleRateHz)
        assertEquals(2, spec.channels)
        assertEquals(1, spec.bitDepth)
        assertFalse(spec.isHiRes)
    }

    @Test
    fun dffHeader() {
        fun chunk(id: String, payload: ByteArray): ByteArray {
            val size = payload.size.toLong()
            val sizeBytes = ByteArray(8)
            for (i in 0..7) sizeBytes[i] = (size shr (56 - 8 * i)).toByte()
            val padded = if (payload.size % 2 == 1) concat(payload, byteArrayOf(0)) else payload
            return concat(id.toByteArray(Charsets.US_ASCII), sizeBytes, padded)
        }
        val propPayload = concat(
            "SND ".toByteArray(Charsets.US_ASCII),
            chunk("FS  ", u32be(5644800)),
            chunk("CHNL", concat(u16be(2), "SLFT".toByteArray(Charsets.US_ASCII), "SRGT".toByteArray(Charsets.US_ASCII))),
            chunk("CMPR", concat("DSD ".toByteArray(Charsets.US_ASCII), byteArrayOf(0))),
        )
        val body = concat("DSD ".toByteArray(Charsets.US_ASCII), chunk("PROP", propPayload))
        val sizeBytes = ByteArray(8)
        for (i in 0..7) sizeBytes[i] = (body.size.toLong() shr (56 - 8 * i)).toByte()
        val bytes = concat("FRM8".toByteArray(Charsets.US_ASCII), sizeBytes, body)
        val spec = parse(bytes, "dff")!!
        assertEquals("DSD", spec.codec)
        assertEquals("DFF", spec.container)
        assertEquals(5644800, spec.sampleRateHz)
        assertEquals(2, spec.channels)
    }
}
