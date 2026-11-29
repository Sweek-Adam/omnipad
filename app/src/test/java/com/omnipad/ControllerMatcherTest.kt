package com.omnipad

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerMatcherTest {
    // android.bluetooth.BluetoothClass values
    private val peripheral = 0x0500
    private val gamepad = 0x0508
    private val audioVideo = 0x0400
    private val headset = 0x0404

    @Test fun joycon_isController() = assertTrue(isController("Joy-Con (L)", 0, 0))
    @Test fun proController_isController() = assertTrue(isController("Pro Controller", 0, 0))
    @Test fun gamepadClass_isController() = assertTrue(isController("Mystery pad", peripheral, gamepad))
    @Test fun headset_isNotController() = assertFalse(isController("WH-1000XM5", audioVideo, headset))
    @Test fun nullName_usesClass() = assertTrue(isController(null, peripheral, gamepad))
    @Test fun keyboard_isNotController() = assertFalse(isController("K380", peripheral, 0x0540))

    @Test fun xboxHeadset_isNotController() = assertFalse(isController("Xbox Wireless Headset", audioVideo, headset))
}
