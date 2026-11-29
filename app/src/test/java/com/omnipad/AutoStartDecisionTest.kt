package com.omnipad

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoStartDecisionTest {
    private val on = BridgeConfig(autoStart = true, switch1 = true, gamepads = true)
    @Test fun optionOff_never() = assertFalse(shouldAutoStart(on.copy(autoStart = false), "Joy-Con (L)", 0, 0))
    @Test fun joyconNeedsSwitch1() {
        assertTrue(shouldAutoStart(on, "Joy-Con (L)", 0, 0))
        assertFalse(shouldAutoStart(on.copy(switch1 = false), "Joy-Con (L)", 0, 0))
    }
    @Test fun xboxNeedsGamepads() {
        assertTrue(shouldAutoStart(on, "Xbox Wireless Controller", 0x0500, 0x0508))
        assertFalse(shouldAutoStart(on.copy(gamepads = false), "Xbox Wireless Controller", 0x0500, 0x0508))
    }
    @Test fun bothUnchecked_never() =
        assertFalse(shouldAutoStart(on.copy(switch1 = false, gamepads = false), "Pro Controller", 0x0500, 0x0508))
}
