package com.meinmusicplayer.meta

import com.meinmusicplayer.model.Track
import com.meinmusicplayer.ui.SongSort
import com.meinmusicplayer.ui.sortTracks
import org.junit.Assert.assertEquals
import org.junit.Test

class SongSortTest {

    private fun track(
        id: String,
        fileName: String = "$id.m4a",
        sizeBytes: Long = 0L,
        durationMs: Long = 0L,
        modifiedAtEpochMs: Long = 0L,
    ) = Track(
        id = id, uri = "content://$id", title = id, artist = "artist",
        album = "album", fileName = fileName, sizeBytes = sizeBytes,
        durationMs = durationMs, modifiedAtEpochMs = modifiedAtEpochMs,
    )

    private val tracks = listOf(
        track("b", fileName = "02-b.m4a", sizeBytes = 300, durationMs = 30_000, modifiedAtEpochMs = 200),
        track("a", fileName = "01-a.m4a", sizeBytes = 100, durationMs = 10_000, modifiedAtEpochMs = 300),
        track("c", fileName = "", sizeBytes = 0, durationMs = 0, modifiedAtEpochMs = 100),
    )

    private fun ids(sort: SongSort, descending: Boolean = false) =
        sortTracks(tracks, sort, descending).map { it.id }

    @Test
    fun fileNameSortBlankLastAndDescending() {
        assertEquals(listOf("a", "b", "c"), ids(SongSort.FILE_NAME))
        assertEquals(listOf("c", "b", "a"), ids(SongSort.FILE_NAME, descending = true))
    }

    @Test
    fun sizeAndDurationSortUnknownLastAndDescending() {
        assertEquals(listOf("a", "b", "c"), ids(SongSort.SIZE))
        assertEquals(listOf("c", "b", "a"), ids(SongSort.SIZE, descending = true))
        assertEquals(listOf("a", "b", "c"), ids(SongSort.DURATION))
        assertEquals(listOf("c", "b", "a"), ids(SongSort.DURATION, descending = true))
    }

    @Test
    fun modifiedSortNewestFirstAndDescendingFlips() {
        assertEquals(listOf("a", "b", "c"), ids(SongSort.MODIFIED))
        assertEquals(listOf("c", "b", "a"), ids(SongSort.MODIFIED, descending = true))
    }

    @Test
    fun sortLabelsTraditional() {
        assertEquals("檔名", SongSort.FILE_NAME.label)
        assertEquals("大小", SongSort.SIZE.label)
        assertEquals("時長", SongSort.DURATION.label)
        assertEquals("修改時間", SongSort.MODIFIED.label)
    }
}
