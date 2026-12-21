package com.meinmusicplayer.meta

import java.nio.charset.Charset

/**
 * Clean-room byte helpers for the metadata parsers. Everything here is
 * written from the public container specifications (ISO-BMFF, FLAC,
 * ID3v2, RIFF/WAV, AIFF, Ogg, ETSI TS 102 366). Pure Kotlin/JVM: no
 * android.* types so the parsers are unit-testable on the desktop JVM.
 */

/** Hard cap for any single read so a corrupt header cannot force a huge allocation. */
internal const val MAX_READ_BYTES = 32 * 1024 * 1024

internal fun ByteSource.readCapped(offset: Long, length: Long): ByteArray {
    if (offset < 0 || length <= 0 || offset >= size) return ByteArray(0)
    val want = minOf(length, MAX_READ_BYTES.toLong(), size - offset)
    if (want <= 0) return ByteArray(0)
    return try {
        read(offset, want.toInt())
    } catch (e: Exception) {
        ByteArray(0)
    }
}

internal fun ByteArray.u8(off: Int): Int =
    if (off in indices) this[off].toInt() and 0xFF else 0

internal fun ByteArray.u16be(off: Int): Int = (u8(off) shl 8) or u8(off + 1)
internal fun ByteArray.u16le(off: Int): Int = u8(off) or (u8(off + 1) shl 8)
internal fun ByteArray.u24be(off: Int): Int = (u8(off) shl 16) or (u8(off + 1) shl 8) or u8(off + 2)
internal fun ByteArray.u24le(off: Int): Int = u8(off) or (u8(off + 1) shl 8) or (u8(off + 2) shl 16)

internal fun ByteArray.u32be(off: Int): Long =
    (u8(off).toLong() shl 24) or (u8(off + 1).toLong() shl 16) or
        (u8(off + 2).toLong() shl 8) or u8(off + 3).toLong()

internal fun ByteArray.u32le(off: Int): Long =
    u8(off).toLong() or (u8(off + 1).toLong() shl 8) or
        (u8(off + 2).toLong() shl 16) or (u8(off + 3).toLong() shl 24)

internal fun ByteArray.u64be(off: Int): Long =
    (u32be(off) shl 32) or u32be(off + 4)

/** Four-character code at [off] as raw bytes decoded ISO-8859-1 (keeps 0xA9 etc.). */
internal fun ByteArray.fourCc(off: Int): String =
    if (off + 4 <= size) String(this, off, 4, Charsets.ISO_8859_1) else ""

internal fun ByteArray.ascii(off: Int, len: Int): String =
    if (off >= 0 && off + len <= size) String(this, off, len, Charsets.US_ASCII) else ""

internal fun ByteArray.startsWithAscii(off: Int, text: String): Boolean =
    ascii(off, text.length) == text

/** MSB-first bit reader over a byte array, used for AC-3/E-AC-3 BSI and dec3. */
internal class BitReader(private val bytes: ByteArray, startBit: Int = 0) {
    var bitPos: Int = startBit
        private set
    val totalBits: Int get() = bytes.size * 8
    val remaining: Int get() = totalBits - bitPos

    fun read(count: Int): Int {
        var value = 0
        repeat(count) {
            val byte = if (bitPos / 8 in bytes.indices) bytes[bitPos / 8].toInt() and 0xFF else 0
            val bit = (byte shr (7 - (bitPos % 8))) and 1
            value = (value shl 1) or bit
            bitPos++
        }
        return value
    }

    fun skip(count: Int) {
        bitPos += count
    }
}

/** Decode ID3-style text: 0=ISO-8859-1, 1=UTF-16 w/ BOM, 2=UTF-16BE, 3=UTF-8. */
internal fun decodeId3Text(bytes: ByteArray, off: Int, len: Int, encoding: Int): String {
    if (len <= 0 || off >= bytes.size) return ""
    val safeLen = minOf(len, bytes.size - off)
    val charset: Charset = when (encoding) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }
    return String(bytes, off, safeLen, charset).trimEnd('\u0000', ' ')
}

/**
 * Length in bytes of a NUL-terminated string starting at [off] under the
 * given ID3 text encoding, including the terminator. Returns -1 if the
 * terminator is not found within [limit].
 */
internal fun id3TerminatedLength(bytes: ByteArray, off: Int, limit: Int, encoding: Int): Int {
    val end = minOf(limit, bytes.size)
    if (encoding == 1 || encoding == 2) {
        var i = off
        // Keep 2-byte alignment relative to the string start.
        while (i + 1 < end) {
            if (bytes[i].toInt() == 0 && bytes[i + 1].toInt() == 0) return (i - off) + 2
            i += 2
        }
        return -1
    }
    var i = off
    while (i < end) {
        if (bytes[i].toInt() == 0) return (i - off) + 1
        i++
    }
    return -1
}

/** Decode text that may be UTF-8 / UTF-16(BOM) / ISO-8859-1 (MP4 ©lyr, FLAC comments). */
internal fun decodeLooseText(bytes: ByteArray): String {
    if (bytes.size >= 2) {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        if (b0 == 0xFF && b1 == 0xFE) return String(bytes, Charsets.UTF_16LE).trim('\uFEFF')
        if (b0 == 0xFE && b1 == 0xFF) return String(bytes, Charsets.UTF_16BE).trim('\uFEFF')
    }
    val utf8 = String(bytes, Charsets.UTF_8)
    // Replacement chars suggest it was not UTF-8; fall back to Latin-1.
    return if (utf8.contains('\uFFFD')) String(bytes, Charsets.ISO_8859_1) else utf8
}

/** Channel count from an AC-3/E-AC-3 acmod value plus the LFE flag. */
internal fun acmodChannels(acmod: Int, lfeOn: Boolean): Int {
    val base = when (acmod) {
        0 -> 2 // 1+1 dual mono
        1 -> 1 // center only
        2 -> 2 // L R
        3 -> 3 // L C R
        4 -> 3 // L R S
        5 -> 4 // L C R S
        6 -> 4 // L R Ls Rs
        7 -> 5 // L C R Ls Rs
        else -> 0
    }
    return base + if (lfeOn) 1 else 0
}

/** Sample rate for an AC-3/E-AC-3 fscod (3 = reduced rate, handled by caller). */
internal fun fscodSampleRate(fscod: Int): Int? = when (fscod) {
    0 -> 48000
    1 -> 44100
    2 -> 32000
    else -> null
}
