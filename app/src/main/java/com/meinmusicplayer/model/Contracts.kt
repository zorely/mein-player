package com.meinmusicplayer.model

import android.graphics.Bitmap
import android.net.Uri
import com.meinmusicplayer.meta.AudioAnalysisResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Shared contracts between the data/playback layer, the metadata parsers
 * and the Compose UI. Implemented from scratch for Mein Player.
 */

/** Local library. With permission granted, MediaStore changes auto-refresh. */
interface LibraryRepository {
    val tracks: StateFlow<List<Track>>
    val scanProgress: StateFlow<ScanProgress>

    /** Load the previously scanned library from disk (no scanning). */
    suspend fun loadCached()

    /** MediaStore scan; silent=true for automatic refresh (no toast). */
    suspend fun scanMediaStore(silent: Boolean = false)

    /** User-triggered scan of a SAF folder tree the user picked. */
    suspend fun scanSafFolder(treeUri: Uri)

    /** Lazily parse + cache the real audio spec for a track. */
    suspend fun specFor(track: Track): AudioSpec?

    /** Embedded artwork bitmap (large, unblurred) or null. */
    suspend fun artworkFor(track: Track, maxSizePx: Int = 1200): Bitmap?

    /** Local dynamic-cover video (mp4/mov/webm next to the album) or null. */
    suspend fun dynamicCoverFor(track: Track, preferTall: Boolean = false): Uri?

    /** Human-readable dynamic-cover search diagnostic for bug reports. */
    suspend fun dynamicCoverDiagnostic(track: Track): String

    /** Embedded / .ttml / .lrc lyrics from local sources only, or null. */
    suspend fun lyricsFor(track: Track): Lyrics?

    /** Full text tags read from the file (composer/comment/date...). */
    suspend fun trackTagsFor(track: Track): com.meinmusicplayer.meta.TrackTags?

    /** Embedded cover description (size/format/bytes) or null. */
    suspend fun artworkInfoFor(track: Track): String?

    /** Real local PCM decode analysis, or null when undecodable. */
    suspend fun analyzeAudio(track: Track): AudioAnalysisResult?

    // --- Local-only personal data (favorites / history / playlists) ---
    val favorites: StateFlow<Set<String>>
    val playCounts: StateFlow<Map<String, Int>>
    val lastPlayedAt: StateFlow<Map<String, Long>>
    val recentIds: StateFlow<List<String>>
    val playlists: StateFlow<List<LocalPlaylist>>

    fun toggleFavorite(trackId: String)
    /** Called when a track actually starts playing. */
    fun recordPlay(trackId: String)

    fun createPlaylist(name: String): LocalPlaylist
    fun deletePlaylist(playlistId: String)
    fun addToPlaylist(playlistId: String, trackId: String)
    fun removeFromPlaylist(playlistId: String, trackId: String)
    /** Import .m3u text, matching entries to library tracks by file name/path. */
    fun importM3u(name: String, text: String): LocalPlaylist
    /** Export a playlist as .m3u text (relative paths / file names). */
    fun exportM3u(playlistId: String): String

    /**
     * Remove a track from the library only; the local file stays on the
     * device. Remembered across rescans (hidden-id list), so the track
     * does not come back on the next automatic refresh.
     */
    fun removeFromLibrary(trackId: String)

    /**
     * Delete the local file itself. On Android 11+ deleting another
     * app's MediaStore entry needs the user's system consent, reported
     * as [TrackDeleteResult.NeedsConsent]; after consent succeeds the
     * caller should also [removeFromLibrary] to clean the entry up.
     */
    suspend fun deleteTrackFile(track: Track): TrackDeleteResult
}

/** Outcome of deleting a track's local file. */
sealed interface TrackDeleteResult {
    data object Deleted : TrackDeleteResult
    data class NeedsConsent(val intentSender: android.content.IntentSender) : TrackDeleteResult
    data class Failed(val message: String) : TrackDeleteResult
}

/** Playback control surface used by the UI. Backed by Media3 MediaSession. */
interface PlayerController {
    val state: StateFlow<PlaybackUiState>
    fun connect()
    fun release()
    fun playQueue(tracks: List<Track>, startIndex: Int)
    fun togglePlayPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun setShuffle(enabled: Boolean)
    fun cycleRepeat()
    fun clearError()

    // --- Queue operations ---
    fun playNext(track: Track)
    fun addToQueue(track: Track)
    fun moveQueueItem(fromIndex: Int, toIndex: Int)
    fun removeQueueItem(index: Int)

    // --- Sleep timer ---
    val sleepTimer: StateFlow<SleepTimerState>
    fun setSleepTimerMinutes(minutes: Int)
    fun setSleepTimerEndOfTrack()
    fun cancelSleepTimer()
}

/** Small persisted settings (lyric font scale etc.). */
interface SettingsStore {
    val lyricFontScale: StateFlow<Float>
    fun setLyricFontScale(scale: Float)
    val safFolderLabel: StateFlow<String?>
    fun setSafFolder(uri: String?, label: String?)
    fun safFolderUri(): String?

    /**
     * Lyric time offsets in ms, keyed by track id, plus
     * [LYRIC_OFFSET_GLOBAL_KEY] for the all-songs value.
     * Positive = lyrics earlier, negative = lyrics later.
     */
    val lyricOffsetsMs: StateFlow<Map<String, Long>>
    /** Set (or clear, when ms == null) the offset for a track id or the global key. */
    fun setLyricOffsetMs(key: String, ms: Long?)

    /** Songs-page sort choice (SongSort name), remembered across launches. */
    val songSortName: StateFlow<String>
    fun setSongSortName(name: String)
    /** Descending direction for the songs-page sort, remembered too. */
    val songSortDescending: StateFlow<Boolean>
    fun setSongSortDescending(descending: Boolean)

    /** Lyric text weight 300..900, remembered. */
    val lyricFontWeight: StateFlow<Int>
    fun setLyricFontWeight(weight: Int)
    /** Centre-aligned lyric lines, remembered. */
    val lyricCenterAlign: StateFlow<Boolean>
    fun setLyricCenterAlign(center: Boolean)
    /** Blur non-current lyric lines, remembered. */
    val lyricBlur: StateFlow<Boolean>
    fun setLyricBlur(blur: Boolean)
    /** Staggered (cascading) lyric scroll animation, remembered. */
    val lyricStaggerScroll: StateFlow<Boolean>
    fun setLyricStaggerScroll(enabled: Boolean)

    /** 360RA decoder: "auto" | "fraunhofer" | "libmpegh" (coexisting). */
    val mpeghDecoder: StateFlow<String>
    fun setMpeghDecoder(name: String)
    /** libmpegh native PCM output bits: 24 or 32. */
    val mpeghPcmBits: StateFlow<Int>
    fun setMpeghPcmBits(bits: Int)
    /** libmpegh binaural rendering, remembered. */
    val mpeghBinaural: StateFlow<Boolean>
    fun setMpeghBinaural(enabled: Boolean)

    /** Hide the status bar app-wide (immersive); applied on next launch. */
    val hideStatusBar: StateFlow<Boolean>
    fun setHideStatusBar(enabled: Boolean)
}
