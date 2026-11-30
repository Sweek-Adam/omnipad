package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Motion is in the DualSense frame (X right, Y up out of the buttons, Z toward the player), right-handed
 * (calibrateAxes rejects mirrors). A left turn is a positive rotation about +Y (+gy, as calibrated).
 * Tilting the top of the controller up (the far end, -Z, rises toward +Y) is a positive rotation about +X:
 * the right-hand rule about +X takes -Z to +Y. So "top up" = +gx (pitch).
 */
class GyroAimTest {
    @Test
    fun still_givesCentre() {
        assertEquals(0 to 0, gyroToStick(0f, 0f, 5))
    }

    @Test
    fun drift_belowDeadzone_isIgnored() {
        assertEquals(0 to 0, gyroToStick(1.2f, -1.4f, 10))
    }

    @Test
    fun leftTurn_pushesStickLeft() {
        val (x, y) = gyroToStick(0f, 30f, 5)
        assertTrue(x < 0)
        assertEquals(0, y)
    }

    @Test
    fun topUp_pushesStickUp() {
        val (x, y) = gyroToStick(30f, 0f, 5)
        assertEquals(0, x)
        assertTrue(y < 0) // up = negative, as for the real sticks
    }

    @Test
    fun hundredDegreesPerSecond_atSensitivity5_isFullDeflection() {
        assertEquals(-32767 to 32767, gyroToStick(-100f, 100f, 5))
    }

    @Test
    fun fastTurn_isClamped() {
        assertEquals(32767 to -32767, gyroToStick(900f, -900f, 10))
    }

    @Test
    fun sensitivity_scalesLinearly() {
        val low = gyroToStick(0f, -20f, 2).first
        val high = gyroToStick(0f, -20f, 4).first
        assertTrue(low > 0)
        assertEquals(low * 2.0, high.toDouble(), 2.0)
    }

    @Test
    fun sensitivity_outOfRange_isBounded() {
        assertEquals(gyroToStick(0f, 10f, 1), gyroToStick(0f, 10f, -3))
        assertEquals(gyroToStick(0f, 10f, 10), gyroToStick(0f, 10f, 99))
    }
}
