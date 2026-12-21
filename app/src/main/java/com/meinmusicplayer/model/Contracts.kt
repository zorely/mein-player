package com.meinmusicplayer.model

import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.flow.StateFlow

/**
 * Shared contracts between the data/playback layer, the metadata parsers
 * and the Compose UI. Implemented from scratch for Mein Player.
 */

/** Local library: manual scan only, never scans on its own. */
interface LibraryRepository {
    val tracks: StateFlow<List<Track>>
    val scanProgress: StateFlow<ScanProgress>

    /** Load the previously scanned library from disk (no scanning). */
    suspend fun loadCached()

    /** User-triggered MediaStore scan. */
    suspend fun scanMediaStore()

    /** User-triggered scan of a SAF folder tree the user picked. */
    suspend fun scanSafFolder(treeUri: Uri)

    /** Lazily parse + cache the real audio spec for a track. */
    suspend fun specFor(track: Track): AudioSpec?

    /** Embedded artwork bitmap (large, unblurred) or null. */
    suspend fun artworkFor(track: Track, maxSizePx: Int = 1200): Bitmap?

    /** Local dynamic-cover video (mp4/mov/webm next to the album) or null. */
    suspend fun dynamicCoverFor(track: Track): Uri?

    /** Embedded / .ttml / .lrc lyrics from local sources only, or null. */
    suspend fun lyricsFor(track: Track): Lyrics?

    // --- Local-only personal data (favorites / history / playlists) ---
    val favorites: StateFlow<Set<String>>
    val playCounts: StateFlow<Map<String, Int>>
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
}
