package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionSiblingTest {
    // As on the S25: the HID sysfs parent cannot be read (null), both nodes carry the Joy-Con's address.
    private val buttons = listOf(
        ButtonNode("L:jc1:/dev/input/event20", "98:b6:e9:53:41:d8", null),
        ButtonNode("R:jc1:/dev/input/event22", "64:b5:c6:24:00:37", null),
    )

    @Test
    fun linkedByBluetoothAddress_whenSysfsIsUnreadable() =
        assertEquals("R:jc1:/dev/input/event22", pickSibling("64:b5:c6:24:00:37", null, buttons))

    @Test
    fun sysfsParent_isTheFallback() =
        assertEquals(
            "L:jc1:/dev/input/event5",
            pickSibling("", "/sys/devices/hid1", listOf(ButtonNode("L:jc1:/dev/input/event5", "", "/sys/devices/hid1"))),
        )

    @Test
    fun noMatch_isNull() = assertEquals(null, pickSibling("", null, buttons))
}
