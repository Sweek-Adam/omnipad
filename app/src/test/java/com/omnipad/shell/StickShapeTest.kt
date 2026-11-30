package com.omnipad.shell

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Test

class StickShapeTest {
    /** VirtualPad.deadzone() as it was before stick shaping (8 % radial dead zone, rescaled). */
    private fun legacyDeadzone(x: Int, y: Int): Pair<Int, Int> {
        val dz = 32767 * 0.08
        val m = hypot(x.toDouble(), y.toDouble())
        if (m < dz) return 0 to 0
        val scale = ((m - dz) / (32767 - dz)).coerceAtMost(1.0) * 32767 / m
        fun c(v: Int) = (v * scale).roundToInt().coerceIn(-32767, 32767)
        return c(x) to c(y)
    }

    private fun mag(p: Pair<Int, Int>) = hypot(p.first.toDouble(), p.second.toDouble())

    @Test
    fun centre_isZero_forEveryCurveAndDeadzone() {
        for (dz in listOf(0, 8, 30)) for (e in listOf(1.0, 1.5, 2.0)) {
            assertEquals(0 to 0, shapeStick(0, 0, dz, e))
        }
    }

    @Test
    fun insideDeadzone_isZero() {
        assertEquals(0 to 0, shapeStick(2000, 1000, 8, 1.0))
        assertEquals(0 to 0, shapeStick(9000, 0, 30, 2.0))
    }

    @Test
    fun fullDeflection_reachesFullMagnitude() {
        for (dz in listOf(0, 8, 30)) for (e in listOf(1.0, 1.5, 2.0)) {
            assertEquals(32767, shapeStick(32767, 0, dz, e).first)
            assertEquals(-32767, shapeStick(0, -32767, dz, e).second)
            assertEquals(32767.0, mag(shapeStick(23170, 23170, dz, e)), 2.0)
        }
    }

    @Test
    fun directionIsKept() {
        val (x, y) = shapeStick(12000, -7000, 8, 2.0)
        assertEquals(atan2(-7000.0, 12000.0), atan2(y.toDouble(), x.toDouble()), 1e-3)
    }

    @Test
    fun curve_reducesSmallDeflections() {
        val linear = mag(shapeStick(16000, 0, 8, 1.0))
        val soft = mag(shapeStick(16000, 0, 8, 1.5))
        val strong = mag(shapeStick(16000, 0, 8, 2.0))
        assert(strong < soft && soft < linear)
    }

    @Test
    fun zeroDeadzone_linear_isIdentity() {
        assertEquals(12345 to -6789, shapeStick(12345, -6789, 0, 1.0))
    }

    @Test
    fun defaults_matchTheFormerDeadzone() {
        val samples = listOf(0 to 0, 2621 to 0, 2622 to 0, 3000 to 100, 16000 to -8000, -20000 to 20000, 32767 to 32767, -1234 to 31000)
        for ((x, y) in samples) assertEquals("($x, $y)", legacyDeadzone(x, y), shapeStick(x, y, 8, 1.0))
    }

    @Test
    fun curveExponents() {
        assertEquals(1.0, curveExponent(0), 0.0)
        assertEquals(1.5, curveExponent(1), 0.0)
        assertEquals(2.0, curveExponent(2), 0.0)
        assertEquals(1.0, curveExponent(7), 0.0)
    }
}
