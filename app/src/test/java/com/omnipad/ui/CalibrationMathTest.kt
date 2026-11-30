package com.omnipad.ui

import com.omnipad.shell.Motion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationMathTest {
    private fun m(ax: Float, ay: Float, az: Float, gz: Float = 0f) = Motion(ax, ay, az, 0f, 0f, gz)

    @Test fun mean_averagesEveryAxis() {
        val r = meanMotion(listOf(m(0f, 1f, 0f, 10f), m(0.2f, 0.8f, 0f, 30f)))
        assertEquals(0.1f, r.ax, 1e-5f)
        assertEquals(0.9f, r.ay, 1e-5f)
        assertEquals(20f, r.gz, 1e-5f)
    }

    @Test fun steady_whenWithinTolerance() {
        assertTrue(isSteady(listOf(m(0f, 1f, 0f), m(0.05f, 0.96f, 0.02f))))
    }

    @Test fun unsteady_whenOneAxisMoves() {
        assertFalse(isSteady(listOf(m(0f, 1f, 0f), m(0f, 1f, 0.3f))))
    }

    @Test fun unsteady_whenNoSamples() {
        assertFalse(isSteady(emptyList()))
    }
}
