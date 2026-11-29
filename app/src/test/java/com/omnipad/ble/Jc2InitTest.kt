package com.omnipad.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Jc2InitTest {
    /** Regression: "11 91 01 01" (a Linux USB-only query) made Joy-Con 2 go silent over BLE, then drop (status 8). */
    @Test fun noUsbOnlyRumbleQuery() =
        assertTrue(Jc2Init.commands().none { (it[0].toInt() and 0xFF) == 0x11 })

    @Test fun enablesReportsThenFeatures() {
        val c = Jc2Init.commands()
        assertEquals(2, c.size)
        assertEquals(listOf(0x0C, 0x91, 0x01, 0x02), c[0].take(4).map { it.toInt() and 0xFF })
        assertEquals(listOf(0x0C, 0x91, 0x01, 0x04), c[1].take(4).map { it.toInt() and 0xFF })
    }
}
