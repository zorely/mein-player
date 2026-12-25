package com.meinmusicplayer.meta

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioAnalyzerTest {

    @Test
    fun sineWaveMeasuresPeakRmsAndLoudness() {
        val sr = 48000
        val analyzer = AudioAnalyzer(sr, 2, sr * 4L)
        val buf = FloatArray(4800 * 2)
        for (chunk in 0 until 40) {
            for (i in 0 until 4800) {
                val t = (chunk * 4800 + i) / sr.toDouble()
                val v = (0.5 * sin(2 * PI * 1000 * t)).toFloat()
                buf[i * 2] = v; buf[i * 2 + 1] = v
            }
            analyzer.feed(buf, 4800)
        }
        val r = analyzer.finish()
        assertNotNull(r); r!!
        // 0.5 amplitude sine: peak -6.02 dBFS, RMS -9.03 dBFS.
        assertEquals(-6.02, r.peakDbfs, 0.1)
        assertEquals(-9.03, r.rmsDbfs, 0.1)
        assertTrue(r.truePeakDbtp >= r.peakDbfs - 0.01)
        assertEquals(1.0, r.correlation!!, 0.001)
        assertEquals(0.0, r.balanceDb!!, 0.01)
        assertEquals(0L, r.clippingSamples)
        assertNotNull(r.integratedLufs)
        // BS.1770 sums channel energies: identical stereo adds ~3 dB,
        // so -9.03 RMS -> about -6.7 LUFS after the -0.691 offset.
        assertTrue(abs(r.integratedLufs!! + 6.7) < 1.5)
        assertNotNull(r.spectralCutoffHz)
        assertTrue(r.spectralCutoffHz!! in 500.0..4000.0)
    }

    @Test
    fun silenceAndClippingDetected() {
        val sr = 44100
        val analyzer = AudioAnalyzer(sr, 1, sr * 3L)
        val silence = FloatArray(sr) // 1s silence
        analyzer.feed(silence, sr)
        val loud = FloatArray(sr) { 1.0f }
        analyzer.feed(loud, sr)
        analyzer.feed(silence, sr)
        val r = analyzer.finish()!!
        assertEquals(1.0, r.headSilenceSec, 0.05)
        assertEquals(1.0, r.tailSilenceSec, 0.05)
        assertTrue(r.clippingSamples > 0)
        assertEquals(0.0, r.peakDbfs, 0.01)
    }
}
