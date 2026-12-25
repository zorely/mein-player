package com.meinmusicplayer.meta

import com.meinmusicplayer.model.AudioSpec
import com.meinmusicplayer.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 939-track library data-path smoke test (the user's real library size):
 * grouping and sorting must stay cheap enough to run once per data change,
 * never per frame / per position tick.
 */
class LargeLibraryTest {

    @Test
    fun groupingAndSorting939TracksIsCheap() {
        val spec = AudioSpec("ALAC", "", 48000, 24, 2, null, isLossless = true)
        val tracks = (1..939).map { i ->
            Track(
                id = "content://media/$i", uri = "content://media/$i",
                title = "歌曲 $i", artist = "歌手 ${i % 120}",
                artistEn = if (i % 120 == 0) "Artist Zero" else null,
                album = "專輯 ${i % 180}", albumArtist = "歌手 ${i % 120}",
                trackNumber = i % 12 + 1, durationMs = 200_000,
                folder = "Music/${i % 180}", fileName = "$i.m4a",
                sizeBytes = 20_000_000, spec = spec,
            )
        }
        val start = System.nanoTime()
        val albums = tracks.groupBy {
            (it.albumArtist ?: it.artist).lowercase() + "|" + it.album.lowercase()
        }
        val artists = tracks.groupBy { it.artist.lowercase() }
        val sorted = tracks.sortedBy { it.title.lowercase() }
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        println("939-track group+sort: ${elapsedMs}ms albums=${albums.size} artists=${artists.size}")
        assertEquals(939, sorted.size)
        assertTrue(albums.isNotEmpty())
        assertTrue("group+sort took ${elapsedMs}ms", elapsedMs < 2_000)
    }
}
