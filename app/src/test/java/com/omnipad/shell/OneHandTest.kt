package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneHandTest {
    @Test
    fun left_withoutShift_onlyDropsTheTrigger() {
        val i = PadInput(true, Btn.UP or Btn.L or Btn.ZL, lx = 100, ly = -200)
        assertEquals(PadInput(true, Btn.UP or Btn.L, lx = 100, ly = -200), oneHand(i, left = true, shiftHeld = false))
    }

    @Test
    fun left_shift_crossBecomesFaceButtons_stickBecomesRightStick() {
        val i = PadInput(true, Btn.UP or Btn.RIGHT or Btn.DOWN or Btn.LEFT or Btn.ZL, lx = 100, ly = -200)
        val o = oneHand(i, left = true, shiftHeld = true)
        assertEquals(Btn.X or Btn.A or Btn.B or Btn.Y, o.buttons)
        assertEquals(listOf(0, 0, 100, -200), listOf(o.lx, o.ly, o.rx, o.ry))
    }

    @Test
    fun left_shift_otherSideButtons() {
        val o = oneHand(PadInput(true, Btn.L or Btn.LS or Btn.MINUS or Btn.CAPTURE or Btn.ZL), left = true, shiftHeld = true)
        assertEquals(Btn.R or Btn.RS or Btn.PLUS or Btn.HOME, o.buttons)
    }

    @Test
    fun right_shift_faceButtonsBecomeCross_stickBecomesLeftStick() {
        val i = PadInput(true, Btn.X or Btn.A or Btn.B or Btn.Y or Btn.R or Btn.RS or Btn.PLUS or Btn.HOME or Btn.ZR, rx = 300, ry = 400)
        val o = oneHand(i, left = false, shiftHeld = true)
        assertEquals(Btn.UP or Btn.RIGHT or Btn.DOWN or Btn.LEFT or Btn.L or Btn.LS or Btn.MINUS or Btn.CAPTURE, o.buttons)
        assertEquals(listOf(300, 400, 0, 0), listOf(o.lx, o.ly, o.rx, o.ry))
    }

    @Test
    fun shortTapAlone_sendsTheTriggerBriefly() {
        val s = OneHandShift(left = true)
        assertEquals(0, s.feed(0, PadInput(true, Btn.ZL)).buttons)
        assertEquals(Btn.ZL, s.feed(150, PadInput(true, 0)).buttons)
        assertTrue(s.pending)
        assertEquals(Btn.ZL, s.feed(200, PadInput(true, 0)).buttons)
        assertEquals(0, s.feed(150 + OneHandShift.PULSE_MS, PadInput(true, 0)).buttons)
        assertFalse(s.pending)
    }

    @Test
    fun shiftUsedWithAButton_sendsNoTrigger() {
        val s = OneHandShift(left = true)
        s.feed(0, PadInput(true, Btn.ZL))
        assertEquals(Btn.A, s.feed(50, PadInput(true, Btn.ZL or Btn.RIGHT)).buttons)
        assertEquals(0, s.feed(100, PadInput(true, 0)).buttons)
        assertFalse(s.pending)
    }

    @Test
    fun shiftUsedWithTheStick_sendsNoTrigger() {
        val s = OneHandShift(left = false)
        s.feed(0, PadInput(true, Btn.ZR))
        s.feed(50, PadInput(true, Btn.ZR, rx = 20000))
        assertEquals(0, s.feed(100, PadInput(true, 0)).buttons)
    }

    @Test
    fun longHoldAlone_sendsNoTrigger() {
        val s = OneHandShift(left = true)
        s.feed(0, PadInput(true, Btn.ZL))
        assertEquals(0, s.feed(OneHandShift.TAP_MS + 1, PadInput(true, 0)).buttons)
    }
}
