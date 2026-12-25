package com.meinmusicplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SeekMathTest {

    @Test
    fun fractionClampsToStrip() {
        assertEquals(0f, seekFraction(-50f, 400f), 0.001f)
        assertEquals(0.5f, seekFraction(200f, 400f), 0.001f)
        assertEquals(1f, seekFraction(999f, 400f), 0.001f)
        assertEquals(0f, seekFraction(10f, 0f), 0.001f)
    }

    @Test
    fun targetMsFollowsFraction() {
        assertEquals(0L, seekTargetMs(0f, 212_000L))
        assertEquals(106_000L, seekTargetMs(0.5f, 212_000L))
        assertEquals(212_000L, seekTargetMs(1f, 212_000L))
        assertEquals(212_000L, seekTargetMs(1.5f, 212_000L))
        assertEquals(0L, seekTargetMs(0.5f, 0L))
    }
}
