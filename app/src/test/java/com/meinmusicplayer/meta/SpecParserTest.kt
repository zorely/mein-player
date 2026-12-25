package com.meinmusicplayer.meta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecParserTest {

    private fun parse(bytes: ByteArray, ext: String = "", mime: String? = null) =
        SpecParser.parse(ByteArrayByteSource(bytes), ext, mime)

    @Test
    fun flac16bit441() {
        val spec = parse(flacFile(sampleRate = 44100, bitDepth = 16), "flac")!!
        assertEquals("FLAC", spec.codec)
        assertEquals(44100, spec.sampleRateHz)
        assertEquals(16, spec.bitDepth)
        assertEquals(2, spec.channels)
        assertTrue(spec.isLossless)
        assertFalse(spec.isHiRes)
    }

    @Test
    fun flac24bit48IsHiRes() {
        val spec = parse(flacFile(sampleRate = 48000, bitDepth = 24), "flac")!!
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(24, spec.bitDepth)
        assertTrue(spec.isLossless)
        assertTrue(spec.isHiRes)
    }

    @Test
    fun flac24bit96IsHiRes() {
        val spec = parse(flacFile(sampleRate = 96000, bitDepth = 24), "flac")!!
        assertEquals(96000, spec.sampleRateHz)
        assertEquals(24, spec.bitDepth)
        assertTrue(spec.isHiRes)
    }

    @Test
    fun contentWinsOverExtension() {
        // FLAC bytes in a file named .mp3 must still report FLAC.
        val spec = parse(flacFile(sampleRate = 48000, bitDepth = 24), "mp3", "audio/mpeg")!!
        assertEquals("FLAC", spec.codec)
    }

    @Test
    fun wavPcm24() {
        val spec = parse(wavFile(sampleRate = 48000, bitsPerSample = 24), "wav")!!
        assertEquals("PCM", spec.codec)
        assertEquals("WAV", spec.container)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(24, spec.bitDepth)
        assertTrue(spec.isLossless)
        assertTrue(spec.isHiRes)
    }

    @Test
    fun aiffComm() {
        val spec = parse(aiffFile(sampleRate = 44100.0, bitDepth = 16), "aiff")!!
        assertEquals("PCM", spec.codec)
        assertEquals(44100, spec.sampleRateHz)
        assertEquals(16, spec.bitDepth)
        assertEquals(2, spec.channels)
        assertTrue(spec.isLossless)
    }

    @Test
    fun aifcNone() {
        val spec = parse(aiffFile(sampleRate = 96000.0, bitDepth = 24, aifc = true), "aifc")!!
        assertEquals(96000, spec.sampleRateHz)
        assertEquals(24, spec.bitDepth)
        assertTrue(spec.isHiRes)
    }

    @Test
    fun mp4Alac() {
        val bytes = mp4File("alac", alacChild(bitDepth = 24, channels = 2, sampleRate = 48000),
            sampleSize = 24, sampleRate = 48000)
        val spec = parse(bytes, "m4a")!!
        assertEquals("ALAC", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(24, spec.bitDepth)
        assertEquals(2, spec.channels)
        assertTrue(spec.isLossless)
        assertTrue(spec.isAppleLossless)
        assertTrue(spec.isHiRes)
        assertFalse(spec.isAtmos)
    }

    @Test
    fun mp4AacFromEsds() {
        val bytes = mp4File("mp4a", esdsChild(avgBitrate = 256_000))
        val spec = parse(bytes, "m4a")!!
        assertEquals("AAC", spec.codec)
        assertEquals(44100, spec.sampleRateHz)
        assertEquals(2, spec.channels)
        assertEquals(256, spec.bitrateKbps)
        assertFalse(spec.isLossless)
    }

    @Test
    fun mp4Ec3WithJocIsAtmos() {
        val bytes = mp4File("ec-3", dec3Child(jocComplexity = 16),
            channels = 6, sampleRate = 48000)
        val spec = parse(bytes, "m4a")!!
        assertEquals("E-AC-3", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(6, spec.channels)
        assertEquals(768, spec.bitrateKbps)
        assertTrue(spec.isAtmos)
    }

    @Test
    fun mp4Ec3WithoutJocExtensionIsNotAtmos() {
        val bytes = mp4File("ec-3", dec3Child(jocComplexity = null),
            channels = 6, sampleRate = 48000)
        val spec = parse(bytes, "m4a")!!
        assertEquals("E-AC-3", spec.codec)
        assertFalse(spec.isAtmos)
    }

    @Test
    fun mp4Ec3JocFlagWithInvalidComplexityIsNotAtmos() {
        for (complexity in listOf(0, 17, 255)) {
            val bytes = mp4File("ec-3", dec3Child(jocComplexity = complexity),
                channels = 6, sampleRate = 48000)
            val spec = parse(bytes, "m4a")!!
            assertFalse("complexity=$complexity", spec.isAtmos)
        }
    }

    @Test
    fun mp4Mha1Is360RA() {
        // mhaC: configurationVersion, profileLevel, referenceChannelLayout,
        // configLength, config bytes.
        val mhaC = box("mhaC", concat(
            byteArrayOf(1, 0x0C, 0x13), u16be(2), byteArrayOf(0x40, 0x00),
        ))
        val spec = parse(mp4File("mha1", mhaC, channels = 2, sampleRate = 48000), "m4a")!!
        assertEquals("MPEG-H", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertTrue(spec.is360RA)
        assertEquals(0x0C, spec.mpegHProfileLevel)
        assertEquals(0x13, spec.mpegHChannelLayout)
        assertEquals(null, spec.objectCount)
    }

    @Test
    fun mp4Mhm1WithoutMhaCIsStill360RA() {
        val spec = parse(mp4File("mhm1", ByteArray(0), channels = 2, sampleRate = 48000), "mp4")!!
        assertTrue(spec.is360RA)
        assertEquals(null, spec.mpegHProfileLevel)
    }

    @Test
    fun mp4Ac3() {
        // dac3: fscod0 bsid8 bsmod0 acmod7 lfeon1 bit_rate_code10 (192kbps) reserved
        val bits = BitWriter()
        bits.write(0, 2).write(8, 5).write(0, 3).write(7, 3).write(1, 1).write(10, 5).write(0, 5)
        val bytes = mp4File("ac-3", box("dac3", bits.toByteArray()),
            channels = 6, sampleRate = 48000)
        val spec = parse(bytes, "m4a")!!
        assertEquals("AC-3", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(6, spec.channels)
        assertEquals(192, spec.bitrateKbps)
        assertFalse(spec.isAtmos)
    }

    @Test
    fun mp3Frame() {
        val bytes = concat(mp3Frame(bitrateIndex = 11, sampleRateIndex = 0), mp3Frame(11, 0))
        val spec = parse(bytes, "mp3")!!
        assertEquals("MP3", spec.codec)
        assertEquals(44100, spec.sampleRateHz)
        assertEquals(192, spec.bitrateKbps)
        assertEquals(2, spec.channels)
    }

    @Test
    fun mp3AfterId3() {
        val audio = concat(mp3Frame(9, 1), mp3Frame(9, 1))
        val bytes = id3File(listOf("TIT2" to id3TextFrame("歌名")), audio)
        val spec = parse(bytes, "mp3")!!
        assertEquals("MP3", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(128, spec.bitrateKbps)
    }

    @Test
    fun oggVorbis() {
        val packet = concat(
            byteArrayOf(1), "vorbis".toByteArray(Charsets.US_ASCII),
            u32le(0), byteArrayOf(2), u32le(44100),
            u32le(0), u32le(192_000), u32le(0),
        )
        val spec = parse(oggPage(packet), "ogg")!!
        assertEquals("Vorbis", spec.codec)
        assertEquals(44100, spec.sampleRateHz)
        assertEquals(2, spec.channels)
        assertEquals(192, spec.bitrateKbps)
    }

    @Test
    fun oggOpus() {
        val packet = concat(
            "OpusHead".toByteArray(Charsets.US_ASCII),
            byteArrayOf(1, 2), u16le(312), u32le(48000), u16le(0), byteArrayOf(0),
        )
        val spec = parse(oggPage(packet), "opus")!!
        assertEquals("Opus", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(2, spec.channels)
    }

    @Test
    fun rawAc3() {
        val spec = parse(concat(ac3Frame(), ac3Frame()), "ac3")!!
        assertEquals("AC-3", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(6, spec.channels)
        assertEquals(192, spec.bitrateKbps)
        assertFalse(spec.isAtmos)
    }

    @Test
    fun rawEac3WithoutJocIsNotAtmos() {
        val spec = parse(concat(eac3Frame(jocComplexity = null), eac3Frame(null)), "eac3")!!
        assertEquals("E-AC-3", spec.codec)
        assertEquals(48000, spec.sampleRateHz)
        assertEquals(6, spec.channels)
        assertEquals(192, spec.bitrateKbps)
        assertFalse(spec.isAtmos)
    }

    @Test
    fun rawEac3WithJocAddbsiIsAtmos() {
        val spec = parse(concat(eac3Frame(jocComplexity = 16), eac3Frame(16)), "eac3")!!
        assertEquals("E-AC-3", spec.codec)
        assertTrue(spec.isAtmos)
    }

    @Test
    fun rawEac3JocInvalidComplexityIsNotAtmos() {
        val spec = parse(eac3Frame(jocComplexity = 0), "eac3")!!
        assertFalse(spec.isAtmos)
    }

    @Test
    fun unknownContentReturnsNull() {
        assertNull(parse(ByteArray(1024) { 0x42 }, "bin"))
        assertNull(parse(ByteArray(0), "flac"))
        assertNull(parse("not audio at all".toByteArray(), "mp3"))
    }

    @Test
    fun truncatedMp4DoesNotCrash() {
        val full = mp4File("alac", alacChild(24, 2, 48000))
        for (cut in listOf(4, 8, 16, 40, full.size / 2)) {
            // Must not throw; may return null or a partial-but-valid spec.
            parse(full.copyOf(cut), "m4a")
        }
        assertNotNull(parse(full, "m4a"))
    }

    @Test
    fun corruptBoxSizesDoNotLoop() {
        // moov claiming a huge size, child claiming size smaller than header.
        val evil = concat(
            box("ftyp", "M4A ".toByteArray(Charsets.US_ASCII)),
            u32be(0xFFFFFFF0), "moov".toByteArray(Charsets.US_ASCII),
            u32be(4), "trak".toByteArray(Charsets.US_ASCII),
            ByteArray(64),
        )
        assertNull(parse(evil, "m4a"))
    }
}
