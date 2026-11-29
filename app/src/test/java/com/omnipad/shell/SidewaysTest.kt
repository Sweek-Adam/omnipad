package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SidewaysTest {
    private fun has(b: Int, bit: Int) = b and bit != 0

    @Test
    fun left_stickUp_pointsLeft() {
        val out = sideways(PadInput(true, 0, lx = 0, ly = -32767), left = true)
        assertEquals(-32767, out.lx); assertEquals(0, out.ly)
    }

    @Test
    fun right_stickUp_pointsRight() {
        val out = sideways(PadInput(true, 0, rx = 0, ry = -32767), left = false)
        assertEquals(32767, out.lx); assertEquals(0, out.ly)
        assertEquals(0, out.rx)
    }

    @Test
    fun left_leftArrow_isSouth() = assertTrue(has(sideways(PadInput(true, Btn.LEFT), true).buttons, Btn.B))

    @Test
    fun left_downArrow_isEast() = assertTrue(has(sideways(PadInput(true, Btn.DOWN), true).buttons, Btn.A))

    @Test
    fun right_A_isSouth() = assertTrue(has(sideways(PadInput(true, Btn.A), false).buttons, Btn.B))

    @Test
    fun right_X_isEast() = assertTrue(has(sideways(PadInput(true, Btn.X), false).buttons, Btn.A))

    @Test
    fun slSr_becomeShoulders() {
        val b = sideways(PadInput(true, Btn.SL or Btn.SR), true).buttons
        assertTrue(has(b, Btn.L) && has(b, Btn.R))
        assertEquals(0, b and (Btn.SL or Btn.SR))
    }

    @Test
    fun minus_isStart_onLeft() {
        val b = sideways(PadInput(true, Btn.MINUS), true).buttons
        assertTrue(has(b, Btn.PLUS)); assertEquals(0, b and Btn.MINUS)
    }

    @Test
    fun capture_isHome_onLeft() = assertTrue(has(sideways(PadInput(true, Btn.CAPTURE), true).buttons, Btn.HOME))

    @Test
    fun rightStickClick_isLeftStickClick() = assertTrue(has(sideways(PadInput(true, Btn.RS), false).buttons, Btn.LS))

    @Test
    fun topShoulder_isAbsorbed() {
        assertEquals(0, sideways(PadInput(true, Btn.L), true).buttons)
        assertEquals(0, sideways(PadInput(true, Btn.R), false).buttons)
    }
}
