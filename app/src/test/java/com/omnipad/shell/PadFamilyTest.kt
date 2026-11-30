package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class PadFamilyTest {
    @Test fun dualSense_isPlayStation() = assertEquals("playstation", padFamily(0x054c, 0x0ce6))
    @Test fun xboxController_isXbox() = assertEquals("xbox", padFamily(0x045e, 0x0b13))
    @Test fun stadia_isStadia() = assertEquals("stadia", padFamily(0x18d1, 0x9400))
    @Test fun switchPro_isNintendo() = assertEquals("nintendo", padFamily(0x057e, 0x2009))
    @Test fun anythingElse_isOther() = assertEquals("other", padFamily(0x2dc8, 0x6012))
}
