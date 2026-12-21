package com.meinmusicplayer.meta

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmbeddedTest {

    // ------------------------------------------------------------ MP4 ilst

    @Test
    fun mp4EmbeddedLyricsUnsynced() {
        val ilst = ilstTextItem("\u00A9lyr", "第一行\n第二行")
        val bytes = mp4File("alac", alacChild(16, 2, 44100), ilst = ilst)
        val lyrics = EmbeddedLyrics.extract(ByteArrayByteSource(bytes), "m4a")!!
        assertEquals("內置歌詞（無同步）", lyrics.source)
        assertEquals(2, lyrics.lines.size)
        assertEquals(0L, lyrics.lines[0].startMs)
        assertEquals(1000L, lyrics.lines[1].startMs)
        assertEquals("第二行", lyrics.lines[1].text)
    }

    @Test
    fun mp4EmbeddedLrcKeepsTiming() {
        val ilst = ilstTextItem("\u00A9lyr", "[00:03.00]三秒\n[00:07.00]七秒")
        val bytes = mp4File("mp4a", esdsChild(256_000), ilst = ilst)
        val lyrics = EmbeddedLyrics.extract(ByteArrayByteSource(bytes), "m4a")!!
        assertEquals("內置歌詞", lyrics.source)
        assertEquals(3000L, lyrics.lines[0].startMs)
        assertEquals(7000L, lyrics.lines[1].startMs)
    }

    @Test
    fun mp4CovrLargest() {
        val small = fakeJpeg(100)
        val large = fakeJpeg(500)
        val covr = box(
            "covr",
            concat(
                box("data", concat(u32be(13), u32be(0), small)),
                box("data", concat(u32be(13), u32be(0), large)),
            ),
        )
        val bytes = mp4File("alac", alacChild(16, 2, 44100), ilst = covr)
        val artwork = EmbeddedArtwork.extract(ByteArrayByteSource(bytes), "m4a")
        assertArrayEquals(large, artwork)
    }

    @Test
    fun mp4Tags() {
        val ilst = concat(
            ilstTextItem("\u00A9nam", "歌名"),
            ilstTextItem("\u00A9ART", "歌手"),
            ilstTextItem("aART", "專輯歌手"),
            ilstTextItem("\u00A9alb", "專輯"),
            ilstDataItem("trkn", 0, concat(u16be(0), u16be(3), u16be(12), u16be(0))),
            ilstDataItem("disk", 0, concat(u16be(0), u16be(2), u16be(2), u16be(0))),
            ilstTextItem("\u00A9day", "2024-05-01"),
            ilstTextItem("\u00A9gen", "流行"),
        )
        val bytes = mp4File("alac", alacChild(16, 2, 44100), ilst = ilst)
        val tags = TagExtractor.extract(ByteArrayByteSource(bytes), "m4a")!!
        assertEquals("歌名", tags.title)
        assertEquals("歌手", tags.artist)
        assertEquals("專輯歌手", tags.albumArtist)
        assertEquals("專輯", tags.album)
        assertEquals(3, tags.trackNumber)
        assertEquals(2, tags.discNumber)
        assertEquals(2024, tags.year)
        assertEquals("流行", tags.genre)
    }

    // ----------------------------------------------------------------- ID3

    @Test
    fun id3UsltAndApic() {
        val jpeg = fakeJpeg(300)
        val uslt = concat(
            byteArrayOf(3), "eng".toByteArray(Charsets.US_ASCII), byteArrayOf(0),
            "歌詞一行\n歌詞二行".toByteArray(Charsets.UTF_8),
        )
        val apic = concat(
            byteArrayOf(3), "image/jpeg".toByteArray(Charsets.US_ASCII), byteArrayOf(0),
            byteArrayOf(3), byteArrayOf(0), jpeg,
        )
        val bytes = id3File(listOf("USLT" to uslt, "APIC" to apic))
        val lyrics = EmbeddedLyrics.extract(ByteArrayByteSource(bytes), "mp3")!!
        assertEquals("內置歌詞（無同步）", lyrics.source)
        assertEquals("歌詞一行", lyrics.lines[0].text)
        assertArrayEquals(jpeg, EmbeddedArtwork.extract(ByteArrayByteSource(bytes), "mp3"))
    }

    @Test
    fun id3SyltSynchronised() {
        fun entry(text: String, ms: Long) =
            concat(text.toByteArray(Charsets.UTF_8), byteArrayOf(0), u32be(ms))
        val sylt = concat(
            byteArrayOf(3), "zho".toByteArray(Charsets.US_ASCII),
            byteArrayOf(2, 1), // timestamp format ms, content type lyrics
            byteArrayOf(0), // descriptor
            entry("第一句", 1000), entry("第二句", 4500),
        )
        val bytes = id3File(listOf("SYLT" to sylt))
        val lyrics = EmbeddedLyrics.extract(ByteArrayByteSource(bytes), "mp3")!!
        assertEquals("內置歌詞", lyrics.source)
        assertEquals(1000L, lyrics.lines[0].startMs)
        assertEquals(4500L, lyrics.lines[1].startMs)
        assertEquals(4500L, lyrics.lines[0].endMs)
    }

    @Test
    fun id3Tags() {
        val bytes = id3File(
            listOf(
                "TIT2" to id3TextFrame("歌名"),
                "TPE1" to id3TextFrame("歌手"),
                "TALB" to id3TextFrame("專輯"),
                "TPE2" to id3TextFrame("專輯歌手"),
                "TRCK" to id3TextFrame("3/12"),
                "TPOS" to id3TextFrame("1/2"),
                "TDRC" to id3TextFrame("2023-11-02"),
                "TCON" to id3TextFrame("(17)"),
            )
        )
        val tags = TagExtractor.extract(ByteArrayByteSource(bytes), "mp3")!!
        assertEquals("歌名", tags.title)
        assertEquals("歌手", tags.artist)
        assertEquals("專輯", tags.album)
        assertEquals("專輯歌手", tags.albumArtist)
        assertEquals(3, tags.trackNumber)
        assertEquals(1, tags.discNumber)
        assertEquals(2023, tags.year)
        assertEquals("Rock", tags.genre)
    }

    // ---------------------------------------------------------------- FLAC

    @Test
    fun flacLyricsPictureAndTags() {
        val jpeg = fakeJpeg(400)
        val bytes = flacFile(
            sampleRate = 48000, bitDepth = 24,
            comments = listOf(
                "TITLE" to "歌名",
                "ARTIST" to "歌手",
                "ARTIST_EN" to "Singer EN",
                "ALBUM" to "專輯",
                "ALBUMARTIST" to "專輯歌手",
                "TRACKNUMBER" to "5/10",
                "DISCNUMBER" to "1",
                "DATE" to "2025-01-01",
                "GENRE" to "爵士",
                "LYRICS" to "[00:02.00]內置一行\n[00:06.00]內置二行",
            ),
            picture = jpeg,
        )
        val lyrics = EmbeddedLyrics.extract(ByteArrayByteSource(bytes), "flac")!!
        assertEquals("內置歌詞", lyrics.source)
        assertEquals(2000L, lyrics.lines[0].startMs)
        assertArrayEquals(jpeg, EmbeddedArtwork.extract(ByteArrayByteSource(bytes), "flac"))
        val tags = TagExtractor.extract(ByteArrayByteSource(bytes), "flac")!!
        assertEquals("歌名", tags.title)
        assertEquals("歌手", tags.artist)
        assertEquals("Singer EN", tags.artistEn)
        assertEquals("專輯", tags.album)
        assertEquals("專輯歌手", tags.albumArtist)
        assertEquals(5, tags.trackNumber)
        assertEquals(1, tags.discNumber)
        assertEquals(2025, tags.year)
        assertEquals("爵士", tags.genre)
    }

    @Test
    fun flacUnsyncedLyricsComment() {
        val bytes = flacFile(comments = listOf("UNSYNCEDLYRICS" to "一行\n二行"))
        val lyrics = EmbeddedLyrics.extract(ByteArrayByteSource(bytes), "flac")!!
        assertEquals("內置歌詞（無同步）", lyrics.source)
        assertEquals(2, lyrics.lines.size)
    }

    @Test
    fun noEmbeddedDataReturnsNull() {
        val bytes = flacFile()
        assertNull(EmbeddedLyrics.extract(ByteArrayByteSource(bytes), "flac"))
        assertNull(EmbeddedArtwork.extract(ByteArrayByteSource(bytes), "flac"))
        assertNull(TagExtractor.extract(ByteArrayByteSource(bytes), "flac"))
        assertNull(EmbeddedLyrics.extract(ByteArrayByteSource(ByteArray(100)), "mp3"))
    }
}
