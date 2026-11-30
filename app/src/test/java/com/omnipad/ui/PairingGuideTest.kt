package com.omnipad.ui

import com.omnipad.R
import com.omnipad.ui.pairing.PairingKind
import com.omnipad.ui.pairing.PairingSource
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingGuideTest {
    private fun names(tag: String, path: String): Map<String, Int> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val nodes = doc.getElementsByTagName(tag)
        return (0 until nodes.length).associate { i ->
            val n = nodes.item(i) as org.w3c.dom.Element
            n.getAttribute("name") to n.getElementsByTagName("item").length
        }
    }

    private fun nameOf(cls: Class<*>, id: Int) = cls.fields.first { it.getInt(null) == id }.name

    private val files = listOf("src/main/res/values/strings.xml", "src/main/res/values-fr/strings.xml", "src/main/res/values-ar/strings.xml")

    @Test fun everyKindHasStepsInEveryLanguage() {
        for (f in files) {
            val arrays = names("string-array", f)
            val strings = names("string", f)
            for (k in PairingKind.entries) {
                val steps = nameOf(R.array::class.java, k.steps)
                assertTrue("$f: ${k.name} steps $steps", (arrays[steps] ?: 0) >= 2)
                for (s in listOf(k.title, k.subtitle, k.press, k.source.label)) {
                    val n = nameOf(R.string::class.java, s)
                    assertTrue("$f: ${k.name} string $n", n in strings)
                }
            }
        }
    }

    @Test fun everyKindNeedsTheRightSource() {
        val expected = mapOf(
            PairingKind.JOYCON1 to PairingSource.SWITCH1,
            PairingKind.JOYCON2 to PairingSource.SWITCH2,
            PairingKind.COMPATIBLE to PairingSource.SWITCH1, // seen as Joy-Con by the kernel driver
            PairingKind.DUALSENSE to PairingSource.GAMEPADS,
            PairingKind.DUALSHOCK4 to PairingSource.GAMEPADS,
            PairingKind.XBOX to PairingSource.GAMEPADS,
            PairingKind.OTHER to PairingSource.GAMEPADS, // a Switch Pro too (EvdevReader: family "nintendo" pad)
        )
        assertEquals(PairingKind.entries.toSet(), expected.keys)
        for ((k, s) in expected) assertEquals(k.name, s, k.source)
    }

    @Test fun onlyJoyCon2SkipsSystemPairing() {
        assertFalse(PairingKind.JOYCON2.systemPairing)
        assertTrue(PairingKind.entries.filter { it != PairingKind.JOYCON2 }.all { it.systemPairing })
    }

    @Test fun spotsAreOnTheDrawing() {
        for (k in PairingKind.entries) {
            assertTrue(k.name, k.spots.isNotEmpty())
            for (s in k.spots) assertTrue(k.name, s.x in 0f..56f && s.y in 0f..56f)
        }
    }

    @Test fun sourceState() {
        assertTrue(PairingSource.SWITCH1.isOn(s1 = true, s2 = false, pads = false))
        assertFalse(PairingSource.SWITCH1.isOn(s1 = false, s2 = true, pads = true))
        assertTrue(PairingSource.SWITCH2.isOn(s1 = false, s2 = true, pads = false))
        assertTrue(PairingSource.GAMEPADS.isOn(s1 = false, s2 = false, pads = true))
        assertFalse(PairingSource.GAMEPADS.isOn(s1 = true, s2 = true, pads = false))
    }
}
