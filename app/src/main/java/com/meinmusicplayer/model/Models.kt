package com.meinmusicplayer.model

/** One local audio file known to the library. Pure data, no Android types. */
data class Track(
    val id: String,                 // stable key: content uri string
    val uri: String,                // content:// uri string playable by ExoPlayer
    val title: String,
    val artist: String,
    val artistEn: String? = null,   // English artist name from tags, if present
    val album: String,
    val albumArtist: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 1,
    val durationMs: Long = 0L,
    val folder: String = "",        // display folder path/name
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val mimeType: String? = null,
    val year: Int? = null,
    val genre: String? = null,
    val spec: AudioSpec? = null,    // filled lazily by header parsing
    val artworkUri: String? = null, // local artwork content uri if known
    val parentUri: String? = null,  // SAF parent folder document uri, if any
    val relativePath: String? = null, // MediaStore RELATIVE_PATH, if any
    val addedAtEpochMs: Long = 0L,  // for 加入時間 sorting
) {
    val extension: String get() = fileName.substringAfterLast('.', "").lowercase()
}

/** Real technical specification parsed from the file itself. */
data class AudioSpec(
    val codec: String,              // ALAC / AAC / FLAC / MP3 / WAV / AIFF / AC-3 / E-AC-3 ...
    val container: String = "",
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val bitrateKbps: Int? = null,
    val isLossless: Boolean = false,
    val isAtmos: Boolean = false,   // only true with E-AC-3 JOC evidence
    val isAppleLossless: Boolean = false,
) {
    val isHiRes: Boolean get() = isLossless && (bitDepth ?: 0) >= 24

    /** Short human label, e.g. "ALAC 24位元/48kHz" or "AAC 256kbps". */
    fun label(): String {
        val parts = mutableListOf(codec)
        if (bitDepth != null && sampleRateHz != null) {
            val khz = sampleRateHz / 1000.0
            val khzText = if (khz % 1.0 == 0.0) khz.toInt().toString() else khz.toString()
            parts += "${bitDepth}位元/${khzText}kHz"
        } else if (sampleRateHz != null) {
            val khz = sampleRateHz / 1000.0
            val khzText = if (khz % 1.0 == 0.0) khz.toInt().toString() else khz.toString()
            parts += "${khzText}kHz"
        }
        if (!isLossless && bitrateKbps != null) parts += "${bitrateKbps}kbps"
        return parts.joinToString(" ")
    }
}

data class AlbumGroup(
    val key: String,
    val title: String,
    val artist: String,
    val artistEn: String? = null,
    val tracks: List<Track>,
    val year: Int? = null,
) {
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
    /** Distinct quality labels actually present in this album. */
    val qualityLabels: List<String>
        get() = tracks.mapNotNull { it.spec?.label() }.distinct()
    val hasHiRes: Boolean get() = tracks.any { it.spec?.isHiRes == true }
    val hasAtmos: Boolean get() = tracks.any { it.spec?.isAtmos == true }
    val hasAppleLossless: Boolean get() = tracks.any { it.spec?.isAppleLossless == true }
}

data class ArtistGroup(
    val key: String,
    val name: String,
    val nameEn: String? = null,
    val tracks: List<Track>,
    val albumCount: Int,
)

data class FolderGroup(
    val key: String,
    val name: String,
    val tracks: List<Track>,
)

/** One lyric line; word timings present for TTML karaoke lines. */
data class LyricWord(val text: String, val startMs: Long, val endMs: Long)

data class LyricLine(
    val startMs: Long,
    val endMs: Long = 0L,
    val text: String,
    val translation: String? = null,
    val transliteration: String? = null,
    val words: List<LyricWord> = emptyList(),
)

data class Lyrics(
    val lines: List<LyricLine>,
    val source: String, // 內置 / LRC / TTML
) {
    fun lineIndexAt(positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var idx = lines.binarySearch { it.startMs.compareTo(positionMs) }
        if (idx < 0) idx = -idx - 2
        return idx.coerceIn(-1, lines.lastIndex)
    }
}

enum class RepeatMode { OFF, ALL, ONE }

data class PlaybackUiState(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val errorMessage: String? = null,
) {
    val current: Track? get() = queue.getOrNull(currentIndex)
}

/** User-created local playlist. Stored on device only. */
data class LocalPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val createdAtEpochMs: Long = 0L,
)

enum class SleepTimerMode { OFF, MINUTES, END_OF_TRACK }

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val endsAtEpochMs: Long = 0L,
)

data class ScanProgress(
    val scanned: Int = 0,
    val found: Int = 0,
    val currentName: String = "",
    val running: Boolean = false,
    val finishedMessage: String? = null,
)
