package com.meinmusicplayer.meta

import com.meinmusicplayer.model.LYRIC_OFFSET_GLOBAL_KEY
import com.meinmusicplayer.model.Lyrics
import com.meinmusicplayer.model.LyricLine
import com.meinmusicplayer.model.effectiveLyricOffsetMs
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricOffsetTest {

    @Test
    fun perTrackWinsOverGlobal() {
        val offsets = mapOf(LYRIC_OFFSET_GLOBAL_KEY to 500L, "track1" to -300L)
        assertEquals(-300L, effectiveLyricOffsetMs(offsets, "track1"))
        assertEquals(500L, effectiveLyricOffsetMs(offsets, "other"))
        assertEquals(0L, effectiveLyricOffsetMs(emptyMap(), "track1"))
    }

    @Test
    fun perTrackZeroOverridesGlobal() {
        val offsets = mapOf(LYRIC_OFFSET_GLOBAL_KEY to 500L, "track1" to 0L)
        assertEquals(0L, effectiveLyricOffsetMs(offsets, "track1"))
    }

    @Test
    fun offsetClampedToLimit() {
        assertEquals(5_000L, effectiveLyricOffsetMs(mapOf("t" to 99_000L), "t"))
        assertEquals(-5_000L, effectiveLyricOffsetMs(mapOf("t" to -99_000L), "t"))
    }

    @Test
    fun positiveOffsetShowsLineEarlier() {
        val lyrics = Lyrics(
            listOf(LyricLine(0L, text = "a"), LyricLine(10_000L, text = "b")),
            "LRC",
        )
        // At 9.6s with +0.5s offset the second line is already current.
        assertEquals(0, lyrics.lineIndexAt(9_600L))
        assertEquals(1, lyrics.lineIndexAt(9_600L + 500L))
        // Negative offset delays it.
        assertEquals(0, lyrics.lineIndexAt(10_200L - 500L))
    }
}
