package com.meinmusicplayer.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import com.meinmusicplayer.model.AudioSpec
import com.meinmusicplayer.model.LibraryRepository
import com.meinmusicplayer.model.LocalPlaylist
import com.meinmusicplayer.model.LyricLine
import com.meinmusicplayer.model.Lyrics
import com.meinmusicplayer.model.PlayerController
import com.meinmusicplayer.model.PlaybackUiState
import com.meinmusicplayer.model.RepeatMode
import com.meinmusicplayer.model.ScanProgress
import com.meinmusicplayer.model.SettingsStore
import com.meinmusicplayer.model.SleepTimerState
import com.meinmusicplayer.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Deterministic fake data so screenshots show the real UI populated. */
object FakeData {
    private fun spec(codec: String, bd: Int?, sr: Int, lossless: Boolean, atmos: Boolean = false, apple: Boolean = false) =
        AudioSpec(codec, "", sr, bd, 2, if (lossless) null else 256, lossless, atmos, apple)

    val tracks: List<Track> = listOf(
        Track("1", "content://media/1", "夜的第七章", "周杰倫", "Jay Chou", "依然范特西", "周杰倫", 1, 1, 226_000, "Music/周杰倫/依然范特西", "01 夜的第七章.m4a", 28_000_000, "audio/mp4", 2006, "流行", spec("ALAC", 24, 48000, true, apple = true)),
        Track("2", "content://media/2", "聽媽媽的話", "周杰倫", "Jay Chou", "依然范特西", "周杰倫", 2, 1, 205_000, "Music/周杰倫/依然范特西", "02 聽媽媽的話.m4a", 25_000_000, "audio/mp4", 2006, "流行", spec("ALAC", 24, 48000, true, apple = true)),
        Track("3", "content://media/3", "千里之外", "周杰倫", "Jay Chou", "依然范特西", "周杰倫", 3, 1, 257_000, "Music/周杰倫/依然范特西", "03 千里之外.m4a", 31_000_000, "audio/mp4", 2006, "流行", spec("ALAC", 16, 44100, true, apple = true)),
        Track("4", "content://media/4", "Bohemian Rhapsody", "Queen", null, "A Night at the Opera", "Queen", 11, 1, 354_000, "Music/Queen", "11 Bohemian Rhapsody.flac", 92_000_000, "audio/flac", 1975, "Rock", spec("FLAC", 24, 96000, true)),
        Track("5", "content://media/5", "Love of My Life", "Queen", null, "A Night at the Opera", "Queen", 9, 1, 218_000, "Music/Queen", "09 Love of My Life.flac", 58_000_000, "audio/flac", 1975, "Rock", spec("FLAC", 24, 96000, true)),
        Track("6", "content://media/6", "Blinding Lights", "The Weeknd", null, "After Hours", "The Weeknd", 9, 1, 202_000, "Music/The Weeknd", "09 Blinding Lights.m4a", 6_500_000, "audio/mp4", 2020, "R&B", spec("E-AC-3", null, 48000, false, atmos = true)),
        Track("7", "content://media/7", "稻香", "周杰倫", "Jay Chou", "魔杰座", "周杰倫", 1, 1, 223_000, "Music/周杰倫/魔杰座", "01 稻香.m4a", 7_100_000, "audio/mp4", 2008, "流行", spec("AAC", null, 44100, false)),
        Track("8", "content://media/8", "給我一首歌的時間", "周杰倫", "Jay Chou", "魔杰座", "周杰倫", 2, 1, 253_000, "Music/周杰倫/魔杰座", "02 給我一首歌的時間.wav", 44_000_000, "audio/wav", 2008, "流行", spec("WAV", 24, 48000, true)),
    )

    val lyrics = Lyrics(
        lines = listOf(
            LyricLine(0, 4000, "一九八三年小巷 十二月晴朗", "In December 1983, the alley was clear"),
            LyricLine(4000, 8000, "夜的第七章 打字機繼續推向", null),
            LyricLine(8000, 12000, "接近事實的那下一行", null),
            LyricLine(12000, 16000, "石楠煙斗的霧 飄向枯萎的樹", null),
            LyricLine(16000, 20000, "沉默的對我哭訴", null),
            LyricLine(20000, 24000, "貝克街旁的圓形廣場", null),
            LyricLine(24000, 28000, "盔甲騎士臂上 鳶尾花的徽章微亮", null),
        ),
        source = "TTML",
    )

    fun artwork(seed: Int, size: Int = 600): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val palettes = listOf(
            intArrayOf(0xFF2B3A8F.toInt(), 0xFF7A4FA3.toInt(), 0xFFFFB454.toInt()),
            intArrayOf(0xFF0F4C5C.toInt(), 0xFF2A9D8F.toInt(), 0xFFE9C46A.toInt()),
            intArrayOf(0xFF5F0F40.toInt(), 0xFF9A031E.toInt(), 0xFFFB8B24.toInt()),
        )
        val colors = palettes[seed % palettes.size]
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), colors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        val circle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
        canvas.drawCircle(size * 0.72f, size * 0.28f, size * 0.34f, circle)
        canvas.drawCircle(size * 0.2f, size * 0.85f, size * 0.22f, circle)
        return bmp
    }
}

class FakeRepository(private val populated: Boolean = true) : LibraryRepository {
    override val tracks: StateFlow<List<Track>> =
        MutableStateFlow(if (populated) FakeData.tracks else emptyList())
    override val scanProgress: StateFlow<ScanProgress> = MutableStateFlow(ScanProgress())
    override val favorites: StateFlow<Set<String>> = MutableStateFlow(setOf("1", "4"))
    override val playCounts: StateFlow<Map<String, Int>> = MutableStateFlow(mapOf("1" to 42, "4" to 17))
    override val recentIds: StateFlow<List<String>> = MutableStateFlow(listOf("1", "4", "6"))
    override val playlists: StateFlow<List<LocalPlaylist>> = MutableStateFlow(
        listOf(LocalPlaylist("p1", "夜晚聆聽", listOf("1", "4", "6"), 0L))
    )

    override suspend fun loadCached() {}
    override suspend fun scanMediaStore() {}
    override suspend fun scanSafFolder(treeUri: Uri) {}
    override suspend fun specFor(track: Track): AudioSpec? = track.spec
    override suspend fun artworkFor(track: Track, maxSizePx: Int): Bitmap =
        FakeData.artwork(track.album.hashCode(), minOf(maxSizePx, 600))
    override suspend fun dynamicCoverFor(track: Track): Uri? = null
    override suspend fun lyricsFor(track: Track): Lyrics = FakeData.lyrics
    override fun toggleFavorite(trackId: String) {}
    override fun recordPlay(trackId: String) {}
    override fun createPlaylist(name: String) = LocalPlaylist("x", name)
    override fun deletePlaylist(playlistId: String) {}
    override fun addToPlaylist(playlistId: String, trackId: String) {}
    override fun removeFromPlaylist(playlistId: String, trackId: String) {}
    override fun importM3u(name: String, text: String) = LocalPlaylist("x", name)
    override fun exportM3u(playlistId: String) = "#EXTM3U\n"
}

class FakePlayer : PlayerController {
    override val state: StateFlow<PlaybackUiState> = MutableStateFlow(
        PlaybackUiState(
            queue = FakeData.tracks.take(3),
            currentIndex = 0,
            isPlaying = true,
            positionMs = 65_000,
            durationMs = 226_000,
            shuffle = false,
            repeat = RepeatMode.ALL,
        )
    )
    override val sleepTimer: StateFlow<SleepTimerState> = MutableStateFlow(SleepTimerState())
    override fun connect() {}
    override fun release() {}
    override fun playQueue(tracks: List<Track>, startIndex: Int) {}
    override fun togglePlayPause() {}
    override fun next() {}
    override fun previous() {}
    override fun seekTo(positionMs: Long) {}
    override fun setShuffle(enabled: Boolean) {}
    override fun cycleRepeat() {}
    override fun clearError() {}
    override fun playNext(track: Track) {}
    override fun addToQueue(track: Track) {}
    override fun moveQueueItem(fromIndex: Int, toIndex: Int) {}
    override fun removeQueueItem(index: Int) {}
    override fun setSleepTimerMinutes(minutes: Int) {}
    override fun setSleepTimerEndOfTrack() {}
    override fun cancelSleepTimer() {}
}

class FakeSettings : SettingsStore {
    override val lyricFontScale: StateFlow<Float> = MutableStateFlow(1f)
    override val safFolderLabel: StateFlow<String?> = MutableStateFlow(null)
    override fun setLyricFontScale(scale: Float) {}
    override fun setSafFolder(uri: String?, label: String?) {}
    override fun safFolderUri(): String? = null
}
