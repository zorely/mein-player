package com.meinmusicplayer.meta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MpeghDemuxTest {

    private fun box(type: String, content: ByteArray): ByteArray {
        val size = content.size + 8
        val out = ByteArray(size)
        out[0] = (size shr 24).toByte(); out[1] = (size shr 16).toByte()
        out[2] = (size shr 8).toByte(); out[3] = size.toByte()
        type.toByteArray(Charsets.US_ASCII).copyInto(out, 4)
        content.copyInto(out, 8)
        return out
    }

    private fun u32(v: Long): ByteArray = byteArrayOf(
        (v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte(),
    )

    /** ftyp + mdat(3 samples in 2 chunks) + moov with an mhm1 track. */
    private fun syntheticMp4(entryType: String = "mhm1"): ByteArray {
        val ftyp = box("ftyp", "isom".toByteArray() + u32(512))
        val sampleData = ByteArray(10) { it.toByte() } // sizes 3,3,4
        val mdat = box("mdat", sampleData)
        val mdatContentStart = ftyp.size + 8L

        // AudioSampleEntry: header(8) + 28 bytes fields, sampleRate at +32.
        val entry = ByteArray(36)
        val entrySize = 36 + 8 + 4 // + mhaC box (4 content bytes)
        u32(entrySize.toLong()).copyInto(entry, 0)
        entryType.toByteArray(Charsets.US_ASCII).copyInto(entry, 4)
        u32(48000L shl 16).copyInto(entry, 32)
        val stsd = box(
            "stsd",
            u32(0) + u32(1) + entry + box("mhaC", byteArrayOf(1, 0x11, 0, 0)),
        )
        val stsz = box("stsz", u32(0) + u32(0) + u32(3) + u32(3) + u32(3) + u32(4))
        val stsc = box(
            "stsc",
            u32(0) + u32(2) +
                u32(1) + u32(2) + u32(1) + // chunk1: 2 samples
                u32(2) + u32(1) + u32(1), // chunk2: 1 sample
        )
        val stco = box(
            "stco",
            u32(0) + u32(2) + u32(mdatContentStart) + u32(mdatContentStart + 6),
        )
        val stbl = box("stbl", stsd + stsz + stsc + stco)
        val moov = box("moov", box("trak", box("mdia", box("minf", stbl))))
        return ftyp + mdat + moov
    }

    private fun sourceOf(bytes: ByteArray) = object : ByteSource {
        override val size: Long = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray {
            if (offset >= bytes.size) return ByteArray(0)
            val end = minOf(bytes.size.toLong(), offset + length).toInt()
            return bytes.copyOfRange(offset.toInt(), end)
        }
    }

    @Test
    fun parsesMhm1SampleTableAndConfig() {
        val mp4 = syntheticMp4()
        val track = MpeghDemux.parse(sourceOf(mp4))
        assertNotNull(track); track!!
        assertEquals("mhm1", track.sampleEntryType)
        assertEquals(48000, track.sampleRateHz)
        assertEquals(4, track.mhaConfig?.size)
        assertEquals(3, track.samples.size)
        // Chunk1 at mdat content: samples (off,3),(off+3,3); chunk2: (off+6,4).
        val base = track.samples[0].first
        assertEquals(base + 3 to 3, track.samples[1])
        assertEquals(base + 6 to 4, track.samples[2])
        // Sample bytes round-trip.
        val joined = track.samples.flatMap { (off, size) ->
            mp4.copyOfRange(off.toInt(), off.toInt() + size).toList()
        }
        assertEquals((0..9).map { it.toByte() }, joined)
    }

    @Test
    fun rejectsNonMpeghTrack() {
        assertNull(MpeghDemux.parse(sourceOf(syntheticMp4("mp4a"))))
    }
}
