package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputDevicesTest {
    private fun fixture(): String =
        javaClass.classLoader!!.getResourceAsStream("dumpsys_input_pads.txt")!!.bufferedReader().readText()

    @Test fun parsesGamepadsAndLocations() {
        val pads = parseInputDevices(fixture())
        assertTrue(pads.any { it.location == "omnipad/p1" && it.gamepad && it.controllerNumber == 2 })
        assertFalse(pads.first { it.id == 26 }.gamepad)
        assertEquals("Joy-Con (L)", pads.first { it.id == 20 }.name)
    }

    @Test fun inputReaderSectionIsIgnored() =
        assertEquals(1, parseInputDevices(fixture()).count { it.location == "omnipad/p1" })

    @Test fun playerPads_followSlotsAndCountRealControllersInRank() {
        val p = playerPads(parseInputDevices(fixture()))
        assertEquals(listOf(1, 2), p.map { it.slot })
        assertEquals(listOf(1, 2), p.map { it.gamepadRank }) // the grabbed Joy-Con (id 20) is rank 0
        assertEquals(3, p[1].controllerNumber)
        assertEquals("4444444444444444444444444444444444444444", p[1].descriptor)
    }

    @Test fun encodeDecode_roundTrip() {
        val p = playerPads(parseInputDevices(fixture()))
        assertEquals(p, decodePlayerPads(encodePlayerPads(p)))
    }

    @Test fun nameWithBar_survivesRoundTrip() {
        val p = listOf(PlayerPad(1, 3, "A|B", 1, "d", 0))
        assertEquals(p, decodePlayerPads(encodePlayerPads(p)))
    }

    @Test fun emptyDump_noPads() = assertEquals(emptyList<PlayerPad>(), playerPads(parseInputDevices("")))
}
