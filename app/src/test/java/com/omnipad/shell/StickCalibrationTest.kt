package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StickCalibrationTest {
    private val cal = StickCal(cx = 1000, cy = -500, minX = -20000, maxX = 21000, minY = -25000, maxY = 24500)

    @Test fun center_isZero() = assertEquals(0 to 0, cal.apply(1000, -500))
    @Test fun extremes_areFullScale() {
        assertEquals(32767 to 0, cal.apply(21000, -500))
        assertEquals(-32767 to 0, cal.apply(-20000, -500))
        assertEquals(0 to 32767, cal.apply(1000, 24500))
    }
    @Test fun beyondRange_isClamped() = assertEquals(32767 to -32767, cal.apply(30000, -30000))

    @Test fun fromSamples_measuresCenterAndRange() {
        val c = StickCal.fromSamples(listOf(990 to -490, 1010 to -510), listOf(-20000 to 0, 21000 to 0, 0 to -25000, 0 to 24500))!!
        assertEquals(1000, c.cx); assertEquals(-500, c.cy)
        assertEquals(-20000, c.minX); assertEquals(24500, c.maxY)
    }
    @Test fun stickNotMoved_isRejected() =
        assertNull(StickCal.fromSamples(listOf(0 to 0), listOf(3000 to 0, -3000 to 0, 0 to 3000, 0 to -3000)))

    @Test fun cals_roundTrip() {
        val s = StickCals(mapOf("jc2L.L" to cal))
        assertEquals(s.serialize(), StickCals.parse(s.serialize()).serialize())
        assertNull(StickCals.parse("garbage;x=1,2").forKey("jc2L.L"))
    }
}
