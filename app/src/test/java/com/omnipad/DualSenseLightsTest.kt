package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class DualSenseLightsTest {
    private val names = listOf("input9:rgb:indicator", "input9:white:player-1", "input9:white:player-2",
        "input9:white:player-3", "input9:white:player-4", "input9:white:player-5")
    private val rgb = listOf(true, false, false, false, false, false)
    private val on = 0xFF000000.toInt()

    @Test fun player1_blue_centreLed() {
        val s = dualSenseLightStates(1, names, rgb)
        assertEquals(dualSenseColor(1), s[0])
        assertEquals(listOf(0, 0, on, 0, 0), (1..5).map { s[it] })
    }

    @Test fun playerPatternsLikeAPs5() {
        assertEquals(listOf(0, on, 0, on, 0), (1..5).map { dualSenseLightStates(2, names, rgb)[it] })
        assertEquals(listOf(on, 0, on, 0, on), (1..5).map { dualSenseLightStates(3, names, rgb)[it] })
        assertEquals(listOf(on, on, 0, on, on), (1..5).map { dualSenseLightStates(4, names, rgb)[it] })
        assertEquals(List(5) { on }, (1..5).map { dualSenseLightStates(5, names, rgb)[it] })
    }

    @Test fun colours_ps5Order() {
        assertEquals(0xFF0040FF.toInt(), dualSenseColor(1))
        assertEquals(0xFFFF0000.toInt(), dualSenseColor(2))
        assertEquals(0xFF00FF00.toInt(), dualSenseColor(3))
        assertEquals(0xFFFF00C0.toInt(), dualSenseColor(4))
        assertEquals(dualSenseColor(1), dualSenseColor(5))
    }

    @Test fun dualShock4_lightBarOnly() {
        val s = dualSenseLightStates(2, listOf("input3:rgb:indicator"), listOf(true))
        assertEquals(mapOf(0 to dualSenseColor(2)), s)
    }

    @Test fun otherMonoLights_leftAlone() {
        assertEquals(emptyMap<Int, Int>(), dualSenseLightStates(1, listOf("input3:white:mic"), listOf(false)))
    }
}
