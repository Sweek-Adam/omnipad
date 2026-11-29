package com.omnipad.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnDeviceTest {
    @Test fun playerPad_isOwn() = assertTrue(isOwnDevice("omnipad/p3"))
    @Test fun mouse_isOwn() = assertTrue(isOwnDevice("omnipad/mouse"))
    @Test fun realController_isNotOwn() = assertFalse(isOwnDevice("usb-xhci-hcd.1.auto-1/input0"))
    @Test fun empty_isNotOwn() = assertFalse(isOwnDevice(""))
}
