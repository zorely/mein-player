package com.meinmusicplayer.meta

import com.meinmusicplayer.model.AudioSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Badge rules: 16Bit lossless = HiFi only; 24Bit lossless = Hi-Res and HiFi. */
class BadgeRulesTest {

    private fun spec(
        codec: String,
        bitDepth: Int?,
        sampleRate: Int,
        lossless: Boolean,
        bitrate: Int? = null,
    ) = AudioSpec(
        codec = codec, container = "", sampleRateHz = sampleRate,
        bitDepth = bitDepth, channels = 2, bitrateKbps = bitrate,
        isLossless = lossless,
    )

    @Test
    fun alac16IsHiFiWithSpecCapsule() {
        val s = spec("ALAC", 16, 44100, lossless = true)
        assertTrue(s.isHiFi)
        assertFalse(s.isHiRes)
        assertEquals("ALAC 16Bit 44.1kHz", s.label())
    }

    @Test
    fun alac24IsHiResWithSpecCapsule() {
        val s = spec("ALAC", 24, 48000, lossless = true)
        assertTrue(s.isHiRes)
        assertTrue(s.isHiFi) // Hi-Res is also HiFi
        assertEquals("ALAC 24Bit 48kHz", s.label())
    }

    @Test
    fun flacAndPcmFollowBitDepth() {
        assertTrue(spec("FLAC", 16, 44100, true).isHiFi)
        assertTrue(spec("FLAC", 24, 96000, true).isHiRes)
        val pcm16 = spec("PCM", 16, 44100, true)
        assertTrue(pcm16.isHiFi)
        assertEquals("PCM 16Bit 44.1kHz", pcm16.label())
        val pcm24 = spec("PCM", 24, 48000, true)
        assertTrue(pcm24.isHiRes)
        assertEquals("PCM 24Bit 48kHz", pcm24.label())
    }

    @Test
    fun lossyGetsCodecCapsuleAndDetailText() {
        val aac = spec("AAC", null, 48000, lossless = false, bitrate = 319)
        assertFalse(aac.isHiFi)
        assertFalse(aac.isHiRes)
        assertEquals("AAC", aac.codec)
        assertEquals("48kHz 319Kbps", aac.detailLabel())
        val mp3 = spec("MP3", null, 44100, lossless = false, bitrate = 320)
        assertEquals("44.1kHz 320Kbps", mp3.detailLabel())
    }

    @Test
    fun eac3LabelKeepsCodecWord() {
        // User 2026-12-25: 規格膠囊補格式，E-AC-3 48kHz 768Kbps.
        val atmos = spec("E-AC-3", null, 48000, lossless = false, bitrate = 768)
        assertEquals("E-AC-3 48kHz 768Kbps", atmos.label())
        assertEquals("48kHz 768Kbps", atmos.detailLabel())
    }

    @Test
    fun mp4FreeformArtistEnIsRead() {
        fun freeform(name: String, value: String): ByteArray {
            val mean = box(
                "mean",
                concat(u32be(0), "com.apple.iTunes".toByteArray(Charsets.UTF_8)),
            )
            val nameBox = box("name", concat(u32be(0), name.toByteArray(Charsets.UTF_8)))
            val data = box("data", concat(u32be(1), u32be(0), value.toByteArray(Charsets.UTF_8)))
            return box("----", concat(mean, nameBox, data))
        }
        val ilst = concat(
            ilstTextItem("\u00A9ART", "徐佳瑩"),
            ilstTextItem("\u00A9alb", "聲音的隱喻"),
            freeform("ARTIST_EN", "LaLa Hsu"),
        )
        val bytes = mp4File("alac", alacChild(24, 2, 48000), ilst)
        val tags = TagExtractor.extract(ByteArrayByteSource(bytes), "m4a")
        assertEquals("徐佳瑩", tags?.artist)
        assertEquals("LaLa Hsu", tags?.artistEn)
    }
}
