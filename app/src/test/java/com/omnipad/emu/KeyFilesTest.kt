package com.omnipad.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyFilesTest {
    @Test fun setCfgKeys_keepsOtherLinesAndOrder() {
        val before = "video_vsync = \"true\"\ninput_player1_joypad_index = \"0\"\n# note\n"
        assertEquals(
            "video_vsync = \"true\"\ninput_player1_joypad_index = \"2\"\n# note\ninput_player2_joypad_index = \"3\"\n",
            setCfgKeys(before, mapOf("input_player1_joypad_index" to "2", "input_player2_joypad_index" to "3")),
        )
    }

    @Test fun setCfgKeys_nullRemoves() = assertEquals("a = \"1\"\n", setCfgKeys("a = \"1\"\nb = \"2\"\n", mapOf("b" to null)))

    @Test fun setCfgKeys_unchangedValues_sameText() {
        val t = "a = \"1\"\n"
        assertEquals(t, setCfgKeys(t, mapOf("a" to "1")))
    }

    @Test fun crlfAndMissingFinalNewlineSurvive() =
        assertEquals("a = \"1\"\r\nb = \"3\"", setCfgKeys("a = \"1\"\r\nb = \"2\"", mapOf("b" to "3")))

    @Test fun readCfgKeys_readsValuesAndAbsentAsNull() =
        assertEquals(mapOf("a" to "1", "z" to null), readCfgKeys("a = \"1\"\nb = 2\n", setOf("a", "z")))

    @Test fun setIniKeys_onlyTouchesItsSection() {
        val t = "[GCPad1]\nDevice = X\n[GCPad2]\nDevice = Y\n"
        assertEquals("[GCPad1]\nDevice = X\n[GCPad2]\nDevice = Z\n", setIniKeys(t, "GCPad2", mapOf("Device" to "Z")))
    }

    @Test fun setIniKeys_appendsMissingKeyAtEndOfSection() {
        val t = "[A]\nx = 1\n[B]\ny = 2\n"
        assertEquals("[A]\nx = 1\nz = 3\n[B]\ny = 2\n", setIniKeys(t, "A", mapOf("z" to "3")))
    }

    @Test fun setIniKeys_createsMissingSection() =
        assertTrue(setIniKeys("", "GCPad3", mapOf("Device" to "Z")).contains("[GCPad3]\nDevice = Z"))

    @Test fun setIniKeys_nullRemovesOnlyInSection() =
        assertEquals("[A]\n[B]\nx = 2\n", setIniKeys("[A]\nx = 1\n[B]\nx = 2\n", "A", mapOf("x" to null)))

    @Test fun readIniKeys_readsInSection() =
        assertEquals(mapOf("x" to "2", "q" to null), readIniKeys("[A]\nx = 1\n[B]\nx = 2\n", "B", setOf("x", "q")))
}
