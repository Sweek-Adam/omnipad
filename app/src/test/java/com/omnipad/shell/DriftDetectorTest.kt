package com.omnipad.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriftDetectorTest {
    private val pct10 = (32767 * 0.10).toInt()

    @Test
    fun smallSteadyOffset_flaggedAfterTwoSeconds() {
        val d = DriftDetector(8)
        assertFalse(d.feed(0, pct10, 0, 0))
        assertFalse(d.feed(1000, pct10, 0, 0))
        assertFalse(d.feed(2000, pct10 + 100, 0, 0))
        assertTrue(d.feed(2001, pct10, 0, 0))
        assertTrue(d.feed(5000, pct10, 0, 0))
    }

    @Test
    fun withinTheDeadZone_neverFlagged() {
        val d = DriftDetector(12)
        assertFalse(d.feed(0, pct10, 0, 0))
        assertFalse(d.feed(5000, pct10, 0, 0))
    }

    @Test
    fun fullDeflectionHeld_isPlayNotDrift() {
        val d = DriftDetector(8)
        assertFalse(d.feed(0, 0, -32767, 0))
        assertFalse(d.feed(5000, 0, -32767, 0))
        val half = DriftDetector(8)
        assertFalse(half.feed(0, 16000, 0, 0))
        assertFalse(half.feed(5000, 16000, 0, 0))
    }

    @Test
    fun aButtonPressed_restartsTheWait() {
        val d = DriftDetector(8)
        d.feed(0, pct10, 0, 0)
        assertFalse(d.feed(1500, pct10, 0, Btn.A))
        assertFalse(d.feed(3000, pct10, 0, 0))
        assertTrue(d.feed(5001, pct10, 0, 0))
    }

    @Test
    fun movingStick_isNotDrift() {
        val d = DriftDetector(8)
        var t = 0L
        var flagged = false
        for (i in 0..40) { flagged = flagged || d.feed(t, pct10 + (i % 2) * 2000, 0, 0); t += 100 }
        assertFalse(flagged)
    }

    @Test
    fun backToTheCentre_clearsTheFlag() {
        val d = DriftDetector(8)
        d.feed(0, pct10, 0, 0)
        assertTrue(d.feed(2500, pct10, 0, 0))
        assertFalse(d.feed(2600, 0, 0, 0))
    }

    @Test
    fun zeroDeadZone_ignoresTinyNoise() {
        val d = DriftDetector(0)
        d.feed(0, 300, 200, 0)
        assertFalse(d.feed(5000, 300, 200, 0))
    }
}
