package com.omnipad.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CloneDetectionTest {
    // Measured 2026-11-30: official Joy-Con 1 = classic Bluetooth only, class 0x000508;
    // NYXI = dual mode (classic + LE), class 0x002508 (limited discoverable bit).
    @Test fun officialJoyCon_isNotAClone() = assertEquals(false, isLikelyJoyConClone(type = 1, deviceClass = 0x000508))
    @Test fun nyxi_isAClone() = assertEquals(true, isLikelyJoyConClone(type = 3, deviceClass = 0x002508))
    @Test fun dualModeAlone_isAClone() = assertEquals(true, isLikelyJoyConClone(type = 3, deviceClass = 0x000508))
    @Test fun unknownDevice_isNotAClone() = assertEquals(false, isLikelyJoyConClone(type = 0, deviceClass = 0))
}
