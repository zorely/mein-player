package com.meinmusicplayer.meta

import com.meinmusicplayer.model.Lyrics

/**
 * Chorus ("副歌") start detection from lyric structure: the chorus is the
 * section that repeats. Finds the earliest start of a repeated block of
 * two or more consecutive lines; falls back to the first occurrence of
 * the most-repeated single line when it repeats at least three times.
 * Returns the start time in ms, or null when nothing repeats.
 */
object ChorusDetector {

    fun chorusStartMs(lyrics: Lyrics?): Long? {
        val lines = lyrics?.lines ?: return null
        if (lines.size < 4) return null
        val normalized = lines.map { normalize(it.text) }

        // Repeated consecutive block (2..6 lines), earliest first occurrence
        // that is repeated later; prefer longer blocks at the same start.
        var bestStart = -1
        var bestLength = 0
        for (length in 6 downTo 2) {
            if (lines.size < length * 2) continue
            val seen = HashMap<List<String>, Int>()
            for (i in 0..lines.size - length) {
                val block = normalized.subList(i, i + length)
                if (block.any { it.isEmpty() }) continue
                val first = seen[block]
                if (first != null) {
                    if (bestStart == -1 || first < bestStart ||
                        (first == bestStart && length > bestLength)
                    ) {
                        bestStart = first
                        bestLength = length
                    }
                } else {
                    seen[block] = i
                }
            }
            if (bestStart >= 0) break
        }
        if (bestStart >= 0) return lines[bestStart].startMs

        // Fallback: a hook line repeated three or more times.
        val counts = normalized.filter { it.length >= 4 }.groupingBy { it }.eachCount()
        val hook = counts.entries.filter { it.value >= 3 }
            .maxByOrNull { it.value }?.key ?: return null
        val index = normalized.indexOf(hook)
        return if (index >= 0) lines[index].startMs else null
    }

    private fun normalize(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() }
}
