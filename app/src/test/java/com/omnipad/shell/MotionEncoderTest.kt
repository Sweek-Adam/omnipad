package com.omnipad.shell

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MotionEncoderTest {
    @Test
    fun oneG_isResolution() {
        assertArrayEquals(intArrayOf(0, 0, 8192, 0, 0, 0), MotionEncoder.toEvents(Motion(0f, 0f, 1f, 0f, 0f, 0f)))
    }

    @Test
    fun degPerSec_scales() {
        assertEquals(92160, MotionEncoder.toEvents(Motion(0f, 0f, 0f, 0f, 0f, 90f))[5])
    }

    @Test
    fun clamps() {
        val e = MotionEncoder.toEvents(Motion(0f, -10f, 10f, 0f, -5000f, 5000f))
        assertEquals(-32768, e[1])
        assertEquals(32768, e[2])
        assertEquals(-2097152, e[4])
        assertEquals(2097152, e[5])
    }

    @Test
    fun evdev_usesResolution() {
        val m = motionFromEvdev(intArrayOf(0, 0, 4096, 0, 0, 14247), intArrayOf(4096, 4096, 4096, 14247, 14247, 14247))
        assertEquals(1f, m.az, 1e-4f)
        assertEquals(1f, m.gz, 1e-4f)
    }

    @Test
    fun evdev_zeroResolution_isZero() {
        val m = motionFromEvdev(intArrayOf(500, 0, 0, 0, 0, 0), intArrayOf(0, 1, 1, 1, 1, 1))
        assertEquals(0f, m.ax, 0f)
    }
}
