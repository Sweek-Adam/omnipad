package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class JoyCon1LedsTest {
    // Names as Android lists them for a right Joy-Con 1 (hid-nintendo), including the blue Home ring.
    private val names = listOf(
        "0005:057E:2007.000D:green:player-1",
        "0005:057E:2007.000D:green:player-3",
        "0005:057E:2007.000D:blue:player-5",
        "0005:057E:2007.000D:green:player-2",
        "0005:057E:2007.000D:green:player-4",
    )

    @Test
    fun player2_lightsOnlyTheSecondLed() {
        assertEquals(
            mapOf(0 to false, 1 to false, 3 to true, 4 to false),
            jc1LedStates(2, names),
        )
    }

    @Test
    fun homeRing_isLeftAlone() {
        assertEquals(false, jc1LedStates(1, names).containsKey(2))
    }

    @Test
    fun noPlayerLeds_givesNothing() {
        assertEquals(emptyMap<Int, Boolean>(), jc1LedStates(1, listOf("battery", "foo")))
    }
}
