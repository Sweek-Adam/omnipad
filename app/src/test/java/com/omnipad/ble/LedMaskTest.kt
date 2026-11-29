package com.omnipad.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class LedMaskTest {
    @Test fun solid() = assertEquals(0x04, ledMask(3, blink = false))
    @Test fun blinking() = assertEquals(0x40, ledMask(3, blink = true))
    @Test fun clamped() = assertEquals(0x08, ledMask(9, blink = false))
}
