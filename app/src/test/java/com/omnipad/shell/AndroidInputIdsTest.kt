package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidInputIdsTest {
    @Test
    fun matchesTheAddressIgnoringCase() {
        // hid-nintendo's unique id is lower case, Android reports the address in upper case.
        val devices = listOf(126 to "64:B5:C6:24:00:37", 130 to "98:B6:E9:53:41:D8", 3 to null)
        assertEquals(130, pickDevice("98:b6:e9:53:41:d8", devices))
    }

    @Test
    fun unknownAddress_isNull() {
        assertEquals(null, pickDevice("00:11:22:33:44:55", listOf(126 to "64:B5:C6:24:00:37")))
    }
}
