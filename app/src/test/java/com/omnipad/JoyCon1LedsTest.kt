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

    // Switch 1 style: player N lights LEDs 1..N.
    @Test
    fun player2_lightsTheFirstTwoLeds() {
        assertEquals(
            mapOf(0 to true, 1 to false, 2 to false, 3 to true, 4 to false),
            jc1LedStates(2, names),
        )
    }

    @Test
    fun player4_lightsAllFour() {
        assertEquals(mapOf(0 to true, 1 to true, 2 to false, 3 to true, 4 to true), jc1LedStates(4, names))
    }

    @Test
    fun homeRing_isTurnedOff() {
        // The driver may light the blue Home ring at connection; on a Switch it stays off.
        assertEquals(false, jc1LedStates(1, names)[2])
    }

    @Test
    fun noPlayerLeds_givesNothing() {
        assertEquals(emptyMap<Int, Boolean>(), jc1LedStates(1, listOf("battery", "foo")))
    }

    @Test
    fun homeRing_canBeTurnedOn() {
        assertEquals(true, jc1LedStates(1, names, homeRing = true)[2])
    }

    @Test
    fun player5_usesTheSwitchPattern() {
        // LED1 + LED4 (names list order: player-1, player-3, player-5 ring, player-2, player-4)
        assertEquals(mapOf(0 to true, 1 to false, 2 to false, 3 to false, 4 to true), jc1LedStates(5, names))
    }
}
