package com.meinmusicplayer.meta

import com.meinmusicplayer.playback.AudioFxSettings
import com.meinmusicplayer.playback.VinylProcessor
import com.meinmusicplayer.playback.VolumeBalanceProcessor
import com.meinmusicplayer.playback.peakOf
import com.meinmusicplayer.playback.rmsOf
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class AudioFxTest {
    private fun sine(amp: Float, frames: Int = 48000): FloatArray =
        FloatArray(frames * 2) { i -> amp * sin(2.0 * Math.PI * 440.0 * (i / 2) / 48000.0).toFloat() }

    @Test fun balanceBoostsQuietAndCutsLoud() {
        val quiet = sine(0.02f)
        val p = VolumeBalanceProcessor()
        repeat(200) { p.applyBalance(quiet.copyOf()) }
        val boosted = quiet.copyOf(); p.applyBalance(boosted)
        assertTrue("quiet boosted", rmsOf(boosted) > rmsOf(quiet) * 1.5f)

        val loud = sine(0.9f)
        val p2 = VolumeBalanceProcessor()
        repeat(200) { p2.applyBalance(loud.copyOf()) }
        val cut = loud.copyOf(); p2.applyBalance(cut)
        assertTrue("loud cut", rmsOf(cut) < rmsOf(loud))
        assertTrue("no clip", peakOf(cut) <= 1f)
    }

    @Test fun vinylAddsNoiseToSilenceAndStaysBounded() {
        val silence = FloatArray(48000 * 2)
        VinylProcessor().applyVinyl(silence, 2, 48000, 1f)
        assertTrue("hiss/crackle present", peakOf(silence) > 0.0005f)
        assertTrue("bounded", peakOf(silence) <= 1f)
    }

    @Test fun bitPerfectDisablesFx() {
        AudioFxSettings.bitPerfect = true
        AudioFxSettings.vinylEnabled = true
        AudioFxSettings.balanceEnabled = true
        assertTrue(!AudioFxSettings.fxActive)
        AudioFxSettings.bitPerfect = false
        assertTrue(AudioFxSettings.fxActive)
        AudioFxSettings.vinylEnabled = false
        AudioFxSettings.balanceEnabled = false
    }
}
