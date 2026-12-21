package com.meinmusicplayer.meta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsParserTest {

    @Test
    fun lrcBasic() {
        val lyrics = LyricsParser.parseLrc(
            """
            [ti:歌名]
            [ar:歌手]
            [00:01.00]第一行
            [00:05.50]第二行
            [01:02.345]第三行
            """.trimIndent()
        )!!
        assertEquals("LRC", lyrics.source)
        assertEquals(3, lyrics.lines.size)
        assertEquals(1000L, lyrics.lines[0].startMs)
        assertEquals(5500L, lyrics.lines[1].startMs)
        assertEquals(62345L, lyrics.lines[2].startMs)
        assertEquals(5500L, lyrics.lines[0].endMs)
        assertEquals("第一行", lyrics.lines[0].text)
    }

    @Test
    fun lrcMultipleTimeTags() {
        val lyrics = LyricsParser.parseLrc("[00:10.00][00:40.00]副歌\n[00:20.00]主歌")!!
        assertEquals(3, lyrics.lines.size)
        assertEquals(listOf(10000L, 20000L, 40000L), lyrics.lines.map { it.startMs })
        assertEquals("副歌", lyrics.lines[0].text)
        assertEquals("副歌", lyrics.lines[2].text)
    }

    @Test
    fun lrcOffsetShiftsEarlier() {
        // [offset:+500] = show 500ms earlier.
        val lyrics = LyricsParser.parseLrc("[offset:+500]\n[00:10.00]一行")!!
        assertEquals(9500L, lyrics.lines[0].startMs)
        val delayed = LyricsParser.parseLrc("[offset:-500]\n[00:10.00]一行")!!
        assertEquals(10500L, delayed.lines[0].startMs)
    }

    @Test
    fun lrcSameTimestampSecondLineIsTranslation() {
        val lyrics = LyricsParser.parseLrc(
            "[00:10.00]Hello world\n[00:10.00]你好世界\n[00:15.00]Next"
        )!!
        assertEquals(2, lyrics.lines.size)
        assertEquals("Hello world", lyrics.lines[0].text)
        assertEquals("你好世界", lyrics.lines[0].translation)
    }

    @Test
    fun lrcEnhancedWordTags() {
        val lyrics = LyricsParser.parseLrc("[00:10.00]<00:10.00>你<00:10.50>好<00:11.00>嗎")!!
        val line = lyrics.lines[0]
        assertEquals("你好嗎", line.text)
        assertEquals(3, line.words.size)
        assertEquals("你", line.words[0].text)
        assertEquals(10000L, line.words[0].startMs)
        assertEquals(10500L, line.words[0].endMs)
        assertEquals(11000L, line.words[2].startMs)
    }

    @Test
    fun lrcNoTimestampsReturnsNull() {
        assertNull(LyricsParser.parseLrc("只是純文字\n沒有時間"))
        assertNull(LyricsParser.parseLrc(""))
    }

    @Test
    fun ttmlWordsAndTranslationSpan() {
        val ttml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xml:lang="en">
              <body>
                <div>
                  <p begin="00:00:10.000" end="00:00:14.000"><span begin="00:00:10.000" end="00:00:11.000">Hello </span><span begin="00:00:11.000" end="00:00:12.500">world</span><span ttm:role="x-translation" xml:lang="zh-Hant">你好世界</span></p>
                  <p begin="00:00:15.000" end="00:00:18.000">Second line</p>
                </div>
              </body>
            </tt>
        """.trimIndent()
        val lyrics = LyricsParser.parseTtml(ttml)!!
        assertEquals("TTML", lyrics.source)
        assertEquals(2, lyrics.lines.size)
        val first = lyrics.lines[0]
        assertEquals(10000L, first.startMs)
        assertEquals(14000L, first.endMs)
        assertEquals("Hello world", first.text)
        assertEquals("你好世界", first.translation)
        assertEquals(2, first.words.size)
        assertEquals("Hello", first.words[0].text)
        assertEquals(11000L, first.words[0].endMs)
        assertEquals("world", first.words[1].text)
        assertEquals("Second line", lyrics.lines[1].text)
    }

    @Test
    fun ttmlMetadataTranslationsAndTransliteration() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
              <head>
                <metadata>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <translations>
                      <translation xml:lang="zh-Hant">
                        <text for="L1">翻譯一行</text>
                      </translation>
                    </translations>
                    <transliterations>
                      <transliteration xml:lang="ja-Latn">
                        <text for="L1">honyaku ichigyou</text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body><div>
                <p itunes:key="L1" begin="5.5s" end="9s">元の歌詞</p>
              </div></body>
            </tt>
        """.trimIndent()
        val lyrics = LyricsParser.parseTtml(ttml)!!
        assertEquals(1, lyrics.lines.size)
        assertEquals(5500L, lyrics.lines[0].startMs)
        assertEquals(9000L, lyrics.lines[0].endMs)
        assertEquals("翻譯一行", lyrics.lines[0].translation)
        assertEquals("honyaku ichigyou", lyrics.lines[0].transliteration)
    }

    @Test
    fun ttmlOffsetTimesAndEntities() {
        val ttml = """
            <tt><body><div>
              <p begin="500ms" dur="2s">Fish &amp; Chips &lt;3</p>
              <p begin="00:01:02.250" end="00:01:05.000">Later</p>
            </div></body></tt>
        """.trimIndent()
        val lyrics = LyricsParser.parseTtml(ttml)!!
        assertEquals(500L, lyrics.lines[0].startMs)
        assertEquals(2500L, lyrics.lines[0].endMs)
        assertEquals("Fish & Chips <3", lyrics.lines[0].text)
        assertEquals(62250L, lyrics.lines[1].startMs)
    }

    @Test
    fun ttmlTransliterationSpan() {
        val ttml = """
            <tt xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div>
              <p begin="00:00:01.000" end="00:00:03.000">桜<span ttm:role="x-transliteration">sakura</span></p>
            </div></body></tt>
        """.trimIndent()
        val lyrics = LyricsParser.parseTtml(ttml)!!
        assertEquals("桜", lyrics.lines[0].text)
        assertEquals("sakura", lyrics.lines[0].transliteration)
    }

    @Test
    fun ttmlGarbageReturnsNull() {
        assertNull(LyricsParser.parseTtml("not xml at all"))
        assertNull(LyricsParser.parseTtml("<tt><body></body></tt>"))
        assertNull(LyricsParser.parseTtml(""))
    }
}
