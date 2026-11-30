package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class PickPadTest {
    // As on the S25: the real USB DualSense, OmniPad's own virtual DualSense (other name) and virtual Xbox pad.
    private val devices = listOf(
        AndroidPad(326, "Xbox Wireless Controller", 0x045e, 0x0b12, null),
        AndroidPad(330, "Sony Interactive Entertainment DualSense Wireless Controller", 0x054c, 0x0ce6, null),
        AndroidPad(321, "DualSense Wireless Controller", 0x054c, 0x0ce6, null),
    )

    @Test
    fun realDualSense_isFoundAndOurVirtualPadIsNot() =
        assertEquals(321, pickPad(devices, "DualSense Wireless Controller", 0x054c, 0x0ce6, "88:03:4c:38:01:27"))

    @Test
    fun bluetoothAddress_winsWhenTwoIdenticalPadsAreConnected() {
        val two = listOf(
            AndroidPad(400, "Xbox Wireless Controller", 0x045e, 0x0b13, "AA:AA:AA:AA:AA:AA"),
            AndroidPad(401, "Xbox Wireless Controller", 0x045e, 0x0b13, "BB:BB:BB:BB:BB:BB"),
        )
        assertEquals(401, pickPad(two, "Xbox Wireless Controller", 0x045e, 0x0b13, "bb:bb:bb:bb:bb:bb"))
    }

    @Test
    fun virtualXboxPad_isNotTakenForARealOne() =
        assertEquals(null, pickPad(devices, "Xbox Wireless Controller", 0x045e, 0x0b13, ""))
}
