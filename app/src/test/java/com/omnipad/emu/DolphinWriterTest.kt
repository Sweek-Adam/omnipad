package com.omnipad.emu

import com.omnipad.shell.PlayerPad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DolphinWriterTest {
    private val pkg = "org.dolphinemu.dolphinemu"
    private val pad = "${filesDir(pkg)}/Config/GCPadNew.ini"
    private val core = "${filesDir(pkg)}/Config/Dolphin.ini"
    private val wii = "${filesDir(pkg)}/Config/WiimoteNew.ini"
    private val xbox = PlayerPad(1, 25, "Xbox Wireless Controller", 2, "d1", 1)
    private val ds = PlayerPad(2, 27, "Sony Interactive Entertainment DualSense Wireless Controller", 3, "d2", 2)
    private fun res(n: String) = javaClass.classLoader!!.getResourceAsStream(n)!!.bufferedReader().readText()
    private fun files() = mapOf(pad to res("dolphin_GCPadNew.ini"), core to res("dolphin_Dolphin.ini"), wii to res("dolphin_WiimoteNew.ini"))

    @Test fun twoPlayers_devicesUseControllerNumbers() {
        val out = DolphinWriter.write(files(), listOf(xbox, ds), 0, WriteOptions())
        assertEquals("Android/2/Xbox Wireless Controller", readIniKeys(out[pad]!!, "GCPad1", setOf("Device"))["Device"])
        assertEquals("Android/3/Sony Interactive Entertainment DualSense Wireless Controller", readIniKeys(out[pad]!!, "GCPad2", setOf("Device"))["Device"])
        assertEquals("`Button A`", readIniKeys(out[pad]!!, "GCPad1", setOf("Buttons/A"))["Buttons/A"])
        assertEquals("`Axis 1-`", readIniKeys(out[pad]!!, "GCPad2", setOf("Main Stick/Up"))["Main Stick/Up"])
    }

    @Test fun portsPluggedAsStandardController() {
        val out = DolphinWriter.write(files(), listOf(xbox, ds), 0, WriteOptions())
        assertEquals(mapOf("SIDevice0" to "6", "SIDevice1" to "6", "SIDevice2" to null), readIniKeys(out[core]!!, "Core", setOf("SIDevice0", "SIDevice1", "SIDevice2")))
    }

    @Test fun triggersFollowThePadType() {
        val out = DolphinWriter.write(files(), listOf(xbox, ds), 0, WriteOptions())[pad]!!
        assertEquals("`Axis 17+`", readIniKeys(out, "GCPad1", setOf("Triggers/L"))["Triggers/L"])
        assertEquals("`Button L2`", readIniKeys(out, "GCPad2", setOf("Triggers/L"))["Triggers/L"])
    }

    @Test fun playerLeft_portSetToNone() {
        val first = DolphinWriter.write(files(), listOf(xbox, ds), 0, WriteOptions())
        val out = DolphinWriter.write(files() + first, listOf(xbox), 2, WriteOptions())
        assertEquals("0", readIniKeys(out[core]!!, "Core", setOf("SIDevice1"))["SIDevice1"])
    }

    @Test fun wiiUntouchedUnlessAsked() {
        assertFalse(wii in DolphinWriter.write(files(), listOf(xbox), 0, WriteOptions()))
        val out = DolphinWriter.write(files(), listOf(xbox), 0, WriteOptions(wiiToo = true))[wii]!!
        assertEquals("1", readIniKeys(out, "Wiimote1", setOf("Source"))["Source"])
        assertEquals("True", readIniKeys(out, "Wiimote1", setOf("Options/Sideways Wiimote"))["Options/Sideways Wiimote"])
        assertEquals("None", readIniKeys(out, "Wiimote1", setOf("Extension"))["Extension"])
    }

    @Test fun otherSectionsUntouched() {
        val out = DolphinWriter.write(files(), listOf(xbox), 0, WriteOptions())
        assertEquals("True", readIniKeys(out[core]!!, "Analytics", setOf("Enabled"))["Enabled"])
        // Dolphin's own defaults (Triforce coin on the phone's accelerometer) stay.
        assertEquals("pulse(`Android/0/Device Sensors:Accel Down` > 15, 0.1)", readIniKeys(out[pad]!!, "GCPad1", setOf("Triforce/Coin"))["Triforce/Coin"])
    }

    @Test fun moreThanFourPlayers_onlyFourBound() {
        val five = (1..5).map { PlayerPad(it, 20 + it, "Xbox Wireless Controller", it, "d$it", it) }
        val out = DolphinWriter.write(files(), five, 0, WriteOptions())[pad]!!
        assertNull(readIniKeys(out, "GCPad5", setOf("Device"))["Device"])
    }
}
