package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AxisCalibrationTest {
    private fun g(x: Float, y: Float, z: Float) = Motion(x, y, z, 0f, 0f, 0f)

    @Test fun realRightJoycon2() {
        // Raw readings measured on the S25 (flat, standing, right side up), and a left turn on raw +Z.
        val r = calibrateAxes(g(-0.01f, 0.10f, 1.02f), g(0.04f, 1.00f, 0.12f), g(0.99f, 0.08f, 0.0f), Motion(0f, 0f, 1f, 0f, 0f, 30f))
        assertEquals("+x,+z,-y", (r as CalibrationResult.Ok).map.serialize())
    }

    @Test fun sameAxisTwice_isRejected() {
        val r = calibrateAxes(g(0f, 0f, 1f), g(0f, 0f, 1f), g(1f, 0f, 0f), Motion(0f, 0f, 1f, 0f, 0f, 30f))
        assertTrue(r is CalibrationResult.SameAxis)
    }

    @Test fun mirror_isRejected() {
        // pose 3 on the wrong side gives a mirror (determinant -1)
        val r = calibrateAxes(g(0f, 0f, 1f), g(0f, 1f, 0f), g(-1f, 0f, 0f), Motion(0f, 0f, 1f, 0f, 0f, 30f))
        assertTrue(r is CalibrationResult.Mirror)
    }

    @Test fun negativeYaw_flipsGyro() {
        val r = calibrateAxes(g(0f, 0f, 1f), g(0f, 1f, 0f), g(1f, 0f, 0f), Motion(0f, 0f, 1f, 0f, 0f, -30f)) as CalibrationResult.Ok
        assertEquals("+x,+z,-y,g-", r.map.serialize())
    }

    @Test fun tooSlowTurn_isRejected() {
        val r = calibrateAxes(g(0f, 0f, 1f), g(0f, 1f, 0f), g(1f, 0f, 0f), Motion(0f, 0f, 1f, 0f, 0f, 5f))
        assertTrue(r is CalibrationResult.NoRotation)
    }

    @Test fun apply_rotates() {
        val m = AxisMap.parse("+x,+z,-y")!!
        assertEquals(Motion(1f, 3f, -2f, 4f, 6f, -5f), m.apply(Motion(1f, 2f, 3f, 4f, 5f, 6f)))
    }
}

class MotionAxesTest {
    @Test fun roundTrip() {
        val a = MotionAxes(mapOf("jc2R" to AxisMap.parse("+x,+z,-y")!!, "pad" to AxisMap.parse("-y,+x,+z,g-")!!))
        assertEquals(a.serialize(), MotionAxes.parse(a.serialize()).serialize())
    }

    @Test fun defaults_forJoycon2() {
        assertEquals("+x,+z,-y", MotionAxes.parse("").forType("jc2L").serialize())
        assertEquals("-y,+z,-x", MotionAxes.parse("").forType("jc1R").serialize())
    }

    @Test fun garbage_usesDefaults() {
        assertEquals("+x,+z,-y", MotionAxes.parse("%%;jc2R=+q,+z;=;pad=").forType("jc2R").serialize())
    }

    @Test
    fun joyCon1Default_isAdamsMeasure() {
        // Calibrated in the app on 2026-11-30, left and right Joy-Con 1 alike (hid-nintendo IMU nodes).
        val axes = MotionAxes(emptyMap())
        assertEquals("-y,+z,-x", axes.forType("jc1L").serialize())
        assertEquals("-y,+z,-x", axes.forType("jc1R").serialize())
    }
}
