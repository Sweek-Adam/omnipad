package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemapTest {
    @Test fun identity_keepsInput() {
        val i = PadInput(true, Btn.A or Btn.L, lx = 100, ly = -200, rx = 300, ry = 400)
        assertEquals(i, Remap.IDENTITY.apply(i))
    }

    @Test fun swapAB() {
        val r = Remap(mapOf(Btn.A to Btn.B, Btn.B to Btn.A), false, false, false)
        assertEquals(Btn.B, r.apply(PadInput(true, Btn.A)).buttons)
        assertEquals(Btn.A, r.apply(PadInput(true, Btn.B)).buttons)
    }

    @Test fun twoToOne_bothPress() {
        val r = Remap(mapOf(Btn.X to Btn.A), false, false, false)
        assertEquals(Btn.A, r.apply(PadInput(true, Btn.X)).buttons)
        assertEquals(Btn.A, r.apply(PadInput(true, Btn.A)).buttons)
        assertEquals(Btn.A, r.apply(PadInput(true, Btn.A or Btn.X)).buttons)
    }

    @Test fun toNone_releases() {
        val r = Remap(mapOf(Btn.SL to 0), false, false, false)
        assertEquals(0, r.apply(PadInput(true, Btn.SL)).buttons)
    }

    @Test fun swapThenInvert() {
        val r = Remap(emptyMap(), swapSticks = true, invertLeftY = true, invertRightY = false)
        val out = r.apply(PadInput(true, 0, lx = 1, ly = 2, rx = 3, ry = 4))
        assertEquals(3, out.lx); assertEquals(-4, out.ly)
        assertEquals(1, out.rx); assertEquals(2, out.ry)
    }

    @Test fun roundTrip() {
        val r = Remap(mapOf(Btn.A to Btn.B, Btn.SL to 0, Btn.ZR to Btn.R), true, false, true)
        val back = Remap.parse(r.serialize())
        assertEquals(r.map, back.map)
        assertTrue(back.swapSticks && !back.invertLeftY && back.invertRightY)
    }

    @Test fun garbage_isIdentity() {
        val r = Remap.parse("%%%==;;A=;=B;FOO=BAR;swap=maybe")
        assertTrue(r.map.isEmpty())
        assertEquals(false, r.swapSticks)
        assertEquals(Remap.IDENTITY.map, Remap.parse("").map)
    }

    @Test fun analogTrigger_toButton() {
        val out = Remap(mapOf(Btn.ZL to Btn.A), false, false, false).apply(PadInput(true, 0, lt = 255))
        assertEquals(Btn.A, out.buttons)
        assertEquals(-1, out.lt)
    }

    @Test fun analogTrigger_toNone() {
        val out = Remap(mapOf(Btn.ZL to 0), false, false, false).apply(PadInput(true, Btn.ZL, lt = 200))
        assertEquals(0, out.buttons)
        assertEquals(-1, out.lt)
    }

    @Test fun analogTriggers_swap() {
        val out = Remap(mapOf(Btn.ZL to Btn.ZR, Btn.ZR to Btn.ZL), false, false, false).apply(PadInput(true, 0, lt = 255, rt = 10))
        assertEquals(10, out.lt); assertEquals(255, out.rt)
    }
}
