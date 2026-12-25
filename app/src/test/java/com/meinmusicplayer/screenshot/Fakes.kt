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
        Track("1", "content://media/1", "夜的第七章", "周杰倫", "Jay Chou", "依然范特西", "周杰倫", 1, 1, 226_000, "Music/周杰倫/依然范特西", "01 夜的第七章.m4a", 28_000_000, "audio/mp4", 2006, "流行", spec = spec("ALAC", 24, 48000, true, apple = true)),
        Track("2", "content://media/2", "聽媽媽的話", "周杰倫", "Jay Chou", "依然范特西", "周杰倫", 2, 1, 205_000, "Music/周杰倫/依然范特西", "02 聽媽媽的話.m4a", 25_000_000, "audio/mp4", 2006, "流行", spec = spec("ALAC", 24, 48000, true, apple = true)),
        Track("3", "content://media/3", "千里之外", "周杰倫", "Jay Chou", "依然范特西", "周杰倫", 3, 1, 257_000, "Music/周杰倫/依然范特西", "03 千里之外.m4a", 31_000_000, "audio/mp4", 2006, "流行", spec = spec("ALAC", 16, 44100, true, apple = true)),
        Track("4", "content://media/4", "Bohemian Rhapsody", "Queen", null, "A Night at the Opera", "Queen", 11, 1, 354_000, "Music/Queen", "11 Bohemian Rhapsody.flac", 92_000_000, "audio/flac", 1975, "Rock", spec = spec("FLAC", 24, 96000, true)),
        Track("5", "content://media/5", "Love of My Life", "Queen", null, "A Night at the Opera", "Queen", 9, 1, 218_000, "Music/Queen", "09 Love of My Life.flac", 58_000_000, "audio/flac", 1975, "Rock", spec = spec("FLAC", 24, 96000, true)),
        Track("6", "content://media/6", "Blinding Lights", "The Weeknd", null, "After Hours", "The Weeknd", 9, 1, 202_000, "Music/The Weeknd", "09 Blinding Lights.m4a", 6_500_000, "audio/mp4", 2020, "R&B", spec = spec("E-AC-3", null, 48000, false, atmos = true)),
        Track("7", "content://media/7", "稻香", "周杰倫", "Jay Chou", "魔杰座", "周杰倫", 1, 1, 223_000, "Music/周杰倫/魔杰座", "01 稻香.m4a", 7_100_000, "audio/mp4", 2008, "流行", spec = spec("AAC", null, 44100, false)),
        Track("8", "content://media/8", "給我一首歌的時間", "周杰倫", "Jay Chou", "魔杰座", "周杰倫", 2, 1, 253_000, "Music/周杰倫/魔杰座", "02 給我一首歌的時間.wav", 44_000_000, "audio/wav", 2008, "流行", spec = spec("WAV", 24, 48000, true)),
    )

    val lyrics = Lyrics(
        lines = listOf(
            LyricLine(0, 4000, "一九八三年小巷 十二月晴朗", "In December 1983, the alley was clear", "yi jiu ba san nian xiao xiang"),
            LyricLine(4000, 8000, "夜的第七章 打字機繼續推向", "Chapter Seven of the Night, the typewriter pushes on", "ye de di qi zhang da zi ji ji xu tui xiang"),
            LyricLine(8000, 12000, "接近事實的那下一行", "The next line, closer to the truth", "jie jin shi shi de na xia yi hang"),
            LyricLine(12000, 16000, "石楠煙斗的霧 飄向枯萎的樹", "Mist from the briar pipe drifts to the withered tree", "shi nan yan dou de wu piao xiang ku wei de shu"),
            LyricLine(16000, 20000, "沉默的對我哭訴", "Silently confiding its sorrow to me", "chen mo de dui wo ku su"),
            LyricLine(20000, 24000, "貝克街旁的圓形廣場", "The round square beside Baker Street", "bei ke jie pang de yuan xing guang chang"),
            LyricLine(24000, 28000, "盔甲騎士臂上 鳶尾花的徽章微亮", "The iris badge glimmers on the knight's arm", "kui jia qi shi bi shang yuan wei hua de hui zhang wei liang"),
            // Chorus block, repeated later so ChorusDetector finds it (64s).
            LyricLine(64000, 68000, "夜的第七章 副歌在此刻響起", "Chapter Seven, the chorus rises here", "ye de di qi zhang fu ge zai ci ke xiang qi"),
            LyricLine(68000, 72000, "真相揭曉之前 先聽這段旋律", "Before the truth is told, hear this melody", "zhen xiang jie xiao zhi qian xian ting zhe duan xuan lu"),
            LyricLine(128000, 132000, "夜的第七章 副歌在此刻響起", "Chapter Seven, the chorus rises here", "ye de di qi zhang fu ge zai ci ke xiang qi"),
            LyricLine(132000, 136000, "真相揭曉之前 先聽這段旋律", "Before the truth is told, hear this melody", "zhen xiang jie xiao zhi qian xian ting zhe duan xuan lu"),
        ),
        source = "TTML",
    )

    /** Same structure without translation/transliteration (two-line mode). */
    val lyricsPlain = Lyrics(
        lines = lyrics.lines.map { it.copy(translation = null, transliteration = null) },
        source = "LRC",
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

class FakeRepository(
    private val populated: Boolean = true,
    private val lyricsOverride: Lyrics? = null,
) : LibraryRepository {
    override val tracks: StateFlow<List<Track>> =
        MutableStateFlow(if (populated) FakeData.tracks else emptyList())
    override val scanProgress: StateFlow<ScanProgress> = MutableStateFlow(ScanProgress())
    override val favorites: StateFlow<Set<String>> = MutableStateFlow(setOf("1", "4"))
    override val playCounts: StateFlow<Map<String, Int>> = MutableStateFlow(mapOf("1" to 42, "4" to 17))
    override val lastPlayedAt: StateFlow<Map<String, Long>> =
        MutableStateFlow(mapOf("1" to 1766000000000L))
    override val recentIds: StateFlow<List<String>> = MutableStateFlow(listOf("1", "4", "6"))
    override val playlists: StateFlow<List<LocalPlaylist>> = MutableStateFlow(
        listOf(LocalPlaylist("p1", "夜晚聆聽", listOf("1", "4", "6"), 0L))
    )

    override suspend fun loadCached() {}
    override suspend fun scanMediaStore(silent: Boolean) {}
    override suspend fun scanSafFolder(treeUri: Uri) {}
    override suspend fun specFor(track: Track): AudioSpec? = track.spec
    override suspend fun artworkFor(track: Track, maxSizePx: Int): Bitmap =
        FakeData.artwork(track.album.hashCode(), minOf(maxSizePx, 600))
    override suspend fun dynamicCoverFor(track: Track, preferTall: Boolean): Uri? = null
    override suspend fun dynamicCoverDiagnostic(track: Track): String = "診斷範例"
    override suspend fun lyricsFor(track: Track): Lyrics = lyricsOverride ?: FakeData.lyrics
    override suspend fun trackTagsFor(track: Track) =
        com.meinmusicplayer.meta.TrackTags(
            composer = "周杰倫", comment = "範例註解", releaseDate = "2006-09-05",
        )
    override suspend fun artworkInfoFor(track: Track): String =
        "1000x1000 JPEG 已嵌入專輯封面 (133402 位元組)"
    override suspend fun analyzeAudio(track: Track): com.meinmusicplayer.meta.AudioAnalysisResult {
        // Screenshot-only: measure a synthetic tone with the real analyzer.
        val analyzer = com.meinmusicplayer.meta.AudioAnalyzer(48000, 2, 48000L * 8)
        val buf = FloatArray(4800 * 2)
        for (sec in 0 until 80) {
            for (i in 0 until 4800) {
                val t = (sec * 4800 + i) / 48000.0
                val env = 0.4 + 0.3 * kotlin.math.sin(2 * Math.PI * 0.25 * t)
                buf[i * 2] = (env * kotlin.math.sin(2 * Math.PI * 220 * t) +
                    0.2 * kotlin.math.sin(2 * Math.PI * 1760 * t)).toFloat()
                buf[i * 2 + 1] = (env * kotlin.math.sin(2 * Math.PI * 220 * t + 0.3) +
                    0.15 * kotlin.math.sin(2 * Math.PI * 3520 * t)).toFloat()
            }
            analyzer.feed(buf, 4800)
        }
        val result = analyzer.finish()!!
        // Mockup: 360RA analysis follows the libmpegh 32Bit default.
        return if (track.spec?.is360RA == true) result.copy(
            decodeFormatLabel = "PCM 32Bit 立體聲（libmpegh 解碼渲染）"
        ) else result
    }
    override fun toggleFavorite(trackId: String) {}
    override fun recordPlay(trackId: String) {}
    override fun createPlaylist(name: String) = LocalPlaylist("x", name)
    override fun deletePlaylist(playlistId: String) {}
    override fun addToPlaylist(playlistId: String, trackId: String) {}
    override fun removeFromPlaylist(playlistId: String, trackId: String) {}
    override fun importM3u(name: String, text: String) = LocalPlaylist("x", name)
    override fun exportM3u(playlistId: String) = "#EXTM3U\n"
    override fun removeFromLibrary(trackId: String) {}
    override suspend fun deleteTrackFile(track: Track) =
        com.meinmusicplayer.model.TrackDeleteResult.Deleted
}

class FakePlayer(private val firstTrack: Track? = null) : PlayerController {
    override val state: StateFlow<PlaybackUiState> = MutableStateFlow(
        PlaybackUiState(
            queue = if (firstTrack != null) listOf(firstTrack) + FakeData.tracks.take(2) else FakeData.tracks.take(3),
            currentIndex = 0,
            isPlaying = true,
            positionMs = 9_000,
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

class FakeSettings(
    lyricOffsets: Map<String, Long> = emptyMap(),
    fontScale: Float = 1f,
    songSort: String = "NAME",
    songSortDescending: Boolean = false,
    lyricCenterAlign: Boolean = false,
    hideStatusBar: Boolean = false,
) : SettingsStore {
    private val _songSortName = MutableStateFlow(songSort)
    override val songSortName: StateFlow<String> = _songSortName
    override fun setSongSortName(name: String) { _songSortName.value = name }
    private val _songSortDescending = MutableStateFlow(songSortDescending)
    override val songSortDescending: StateFlow<Boolean> = _songSortDescending
    override fun setSongSortDescending(descending: Boolean) {
        _songSortDescending.value = descending
    }
    private val _lyricFontScale = MutableStateFlow(fontScale)
    override val lyricFontScale: StateFlow<Float> = _lyricFontScale
    override val safFolderLabel: StateFlow<String?> = MutableStateFlow(null)
    private val _lyricOffsetsMs = MutableStateFlow(lyricOffsets)
    override val lyricOffsetsMs: StateFlow<Map<String, Long>> = _lyricOffsetsMs
    override fun setLyricFontScale(scale: Float) { _lyricFontScale.value = scale }
    override fun setSafFolder(uri: String?, label: String?) {}
    override fun safFolderUri(): String? = null
    override fun setLyricOffsetMs(key: String, ms: Long?) {
        _lyricOffsetsMs.value = if (ms == null) _lyricOffsetsMs.value - key
        else _lyricOffsetsMs.value + (key to ms)
    }
    private val _lyricFontWeight = MutableStateFlow(700)
    override val lyricFontWeight: StateFlow<Int> = _lyricFontWeight
    override fun setLyricFontWeight(weight: Int) { _lyricFontWeight.value = weight }
    private val _lyricCenterAlign = MutableStateFlow(lyricCenterAlign)
    override val lyricCenterAlign: StateFlow<Boolean> = _lyricCenterAlign
    override fun setLyricCenterAlign(center: Boolean) { _lyricCenterAlign.value = center }
    private val _lyricBlur = MutableStateFlow(true)
    override val lyricBlur: StateFlow<Boolean> = _lyricBlur
    override fun setLyricBlur(blur: Boolean) { _lyricBlur.value = blur }
    private val _lyricStaggerScroll = MutableStateFlow(true)
    override val lyricStaggerScroll: StateFlow<Boolean> = _lyricStaggerScroll
    override fun setLyricStaggerScroll(enabled: Boolean) { _lyricStaggerScroll.value = enabled }
    private val _mpeghDecoder = MutableStateFlow("libmpegh")
    override val mpeghDecoder: StateFlow<String> = _mpeghDecoder
    override fun setMpeghDecoder(name: String) { _mpeghDecoder.value = name }
    private val _mpeghPcmBits = MutableStateFlow(32)
    override val mpeghPcmBits: StateFlow<Int> = _mpeghPcmBits
    override fun setMpeghPcmBits(bits: Int) { _mpeghPcmBits.value = bits }
    private val _mpeghBinaural = MutableStateFlow(true)
    override val mpeghBinaural: StateFlow<Boolean> = _mpeghBinaural
    override fun setMpeghBinaural(enabled: Boolean) { _mpeghBinaural.value = enabled }
    private val _hideStatusBar = MutableStateFlow(hideStatusBar)
    override val hideStatusBar: StateFlow<Boolean> = _hideStatusBar
    override fun setHideStatusBar(enabled: Boolean) { _hideStatusBar.value = enabled }
}
