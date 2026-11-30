package com.omnipad.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class LedMaskTest {
    @Test fun solid() = assertEquals(0x04, ledMask(3, blink = false))
    @Test fun blinking() = assertEquals(0x40, ledMask(3, blink = true))
    // Players 5..8: the Switch patterns (LED1+4, LED1+3, LED1+2+4, LED2+3).
    @Test fun player5to8() = assertEquals(listOf(0x09, 0x05, 0x0B, 0x06), (5..8).map { ledMask(it, blink = false) })
    // Beyond 8 (no player limit): the number in binary on the four LEDs.
    @Test fun player9_isBinary() = assertEquals(0x09, ledMask(9, blink = false))
    @Test fun player12_isBinary() = assertEquals(0x0C, ledMask(12, blink = false))
}
