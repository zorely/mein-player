package com.meinmusicplayer.meta

import com.meinmusicplayer.model.LyricLine
import com.meinmusicplayer.model.Lyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChorusDetectorTest {

    private fun lyricsOf(vararg texts: String): Lyrics =
        Lyrics(
            texts.mapIndexed { i, text -> LyricLine(i * 4000L, (i + 1) * 4000L, text) },
            "LRC",
        )

    @Test
    fun repeatedBlockIsChorus() {
        val lyrics = lyricsOf(
            "主歌第一句", "主歌第二句",
            "副歌第一句", "副歌第二句", "副歌第三句",
            "主歌第三句",
            "副歌第一句", "副歌第二句", "副歌第三句",
        )
        assertEquals(8000L, ChorusDetector.chorusStartMs(lyrics))
    }

    @Test
    fun hookLineRepeatedThrice() {
        val lyrics = lyricsOf(
            "開頭", "我們一起唱", "中段", "我們一起唱", "尾段", "我們一起唱",
        )
        assertEquals(4000L, ChorusDetector.chorusStartMs(lyrics))
    }

    @Test
    fun noRepeatReturnsNull() {
        assertNull(ChorusDetector.chorusStartMs(lyricsOf("一", "二", "三", "四", "五")))
        assertNull(ChorusDetector.chorusStartMs(null))
    }
}
