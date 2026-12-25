package com.meinmusicplayer.util

import android.icu.text.Transliterator

/**
 * Display-layer Simplified -> Taiwan Traditional conversion for tag text.
 * Files are never modified. Uses Android ICU transliteration when
 * available; falls back to the original text otherwise.
 */
object TextConvert {
    // Display conversion runs for every visible row on every recomposition;
    // ICU transliteration is far too slow for that, so memoise results.
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val transliterator: Transliterator? by lazy {
        try {
            Transliterator.getInstance("Simplified-Traditional")
        } catch (t: Throwable) {
            try {
                Transliterator.getInstance("Hans-Hant")
            } catch (t2: Throwable) {
                null
            }
        }
    }

    fun toTraditional(text: String?): String {
        if (text.isNullOrEmpty()) return text ?: ""
        // Fast path: pure ASCII (English titles/names) stays untouched.
        if (text.all { it.code < 128 }) return text
        cache[text]?.let { return it }
        val tr = transliterator ?: return text
        val converted = try {
            tr.transliterate(text)
        } catch (t: Throwable) {
            text
        }
        if (cache.size > 8192) cache.clear()
        cache[text] = converted
        return converted
    }
}

/** Artist display: "歌手（English Name）" whenever an English name is known. */
object ArtistName {
    private val trailingLatin = Regex("""^(.+?)[\s·・\-–—(（]+([A-Za-z][A-Za-z0-9 .&'’\-]*[A-Za-z0-9])\)?）?$""")
    private val gluedLatin = Regex("""^([\u4E00-\u9FFF]+)([A-Z][A-Za-z0-9 .&'’\-]*[A-Za-z0-9])$""")

    fun split(rawArtist: String, rawArtistEn: String?): Pair<String, String?> {
        val artist = TextConvert.toTraditional(rawArtist.trim())
        val en = rawArtistEn?.trim()?.takeIf { it.isNotEmpty() }
        if (en != null) return artist to en
        // Tag like "周杰倫 Jay Chou", "周杰倫 (Jay Chou)" or "徐佳瑩LaLa Hsu":
        // split the trailing Latin name off the CJK name.
        if (artist.any { it.code in 0x4E00..0x9FFF }) {
            val m = trailingLatin.matchEntire(artist)
            if (m != null) {
                val name = m.groupValues[1].trim()
                val latin = m.groupValues[2].trim()
                if (name.isNotEmpty() && latin.length >= 2) return name to latin
            }
            val glued = gluedLatin.matchEntire(artist)
            if (glued != null) {
                val name = glued.groupValues[1].trim()
                val latin = glued.groupValues[2].trim()
                if (name.isNotEmpty() && latin.length >= 2) return name to latin
            }
        }
        return artist to null
    }

    fun format(artist: String, artistEn: String?): String {
        val (name, en) = split(artist, artistEn)
        return if (en.isNullOrEmpty() || en.equals(name, ignoreCase = true)) name
        else "$name（$en）"
    }
}

object Format {
    fun duration(ms: Long): String {
        if (ms <= 0) return "0:00"
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun fileSize(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
        else -> "$bytes B"
    }
}
