package com.meinmusicplayer.meta

import com.meinmusicplayer.model.AudioSpec
import com.meinmusicplayer.model.Lyrics

/**
 * Clean-room metadata parsing API. Implementations parse public container
 * formats (MP4/M4A boxes, FLAC, ID3, WAV, AIFF, Ogg) from the file bytes
 * themselves. No network, no account data is ever read or shown.
 */

/** Random-access byte source over a local file. */
interface ByteSource {
    val size: Long
    /** Read up to [length] bytes starting at [offset]; shorter at EOF. */
    fun read(offset: Long, length: Int): ByteArray
}

class ByteArrayByteSource(private val bytes: ByteArray) : ByteSource {
    override val size: Long get() = bytes.size.toLong()
    override fun read(offset: Long, length: Int): ByteArray {
        if (offset >= bytes.size) return ByteArray(0)
        val from = offset.toInt().coerceAtLeast(0)
        val to = minOf(bytes.size, from + length)
        return bytes.copyOfRange(from, to)
    }
}

interface SpecParserApi {
    fun parse(source: ByteSource, extension: String, mimeType: String?): AudioSpec?
}

interface EmbeddedLyricsApi {
    fun extract(source: ByteSource, extension: String): Lyrics?
}

interface EmbeddedArtworkApi {
    /** Raw encoded image bytes (jpeg/png) of embedded cover, or null. */
    fun extract(source: ByteSource, extension: String): ByteArray?
}

/** Text tags read directly from the file (Vorbis comment / ID3 / MP4 ilst). */
data class TrackTags(
    val title: String? = null,
    val artist: String? = null,
    val artistEn: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val composer: String? = null,
    val comment: String? = null,
    val releaseDate: String? = null,
)

interface TagExtractorApi {
    fun extract(source: ByteSource, extension: String): TrackTags?
}

interface LyricsParserApi {
    fun parseLrc(text: String): Lyrics?
    fun parseTtml(text: String): Lyrics?
}
