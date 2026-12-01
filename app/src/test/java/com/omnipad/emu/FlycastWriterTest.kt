package com.omnipad.emu

import com.omnipad.shell.PlayerPad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlycastWriterTest {
    private val pkg = "com.flycast.emulator"
    private val cfg = "${filesDir(pkg)}/emu.cfg"
    private fun pads(vararg d: String) = d.mapIndexed { i, s -> PlayerPad(i + 1, 20 + i, "Xbox Wireless Controller", i + 1, s, i) }

    @Test fun files_isEmuCfg() = assertEquals(listOf(cfg), FlycastWriter.files(pkg) { emptyList() })

    @Test fun descriptorsMapToPorts_inAnEmptyFile() {
        val out = FlycastWriter.write(mapOf(cfg to ""), pads("aa", "bb"), 0, WriteOptions())[cfg]!!
        assertEquals(mapOf("maple_aa" to "0", "maple_bb" to "1"), readIniKeys(out, "input", setOf("maple_aa", "maple_bb")))
    }

    @Test fun otherDeviceOnAnAssignedPort_removed() {
        val before = "[config]\nDynarec.Enabled = yes\n[input]\nmaple_old = 0\nmaple_keep = 3\n"
        val out = FlycastWriter.write(mapOf(cfg to before), pads("aa"), 0, WriteOptions())[cfg]!!
        assertEquals(mapOf("maple_old" to null, "maple_keep" to "3", "maple_aa" to "0"), readIniKeys(out, "input", setOf("maple_old", "maple_keep", "maple_aa")))
        assertEquals("yes", readIniKeys(out, "config", setOf("Dynarec.Enabled"))["Dynarec.Enabled"])
    }

    @Test fun fivePlayers_onlyFourPorts() {
        val out = FlycastWriter.write(mapOf(cfg to ""), pads("a", "b", "c", "d", "e"), 0, WriteOptions())[cfg]!!
        assertNull(readIniKeys(out, "input", setOf("maple_e"))["maple_e"])
    }

    @Test fun keysInSection_listsThemInOrder() =
        assertEquals(listOf("maple_x", "maple_y"), iniKeysInSection("[a]\nz = 1\n[input]\nmaple_x = 0\nmaple_y = 1\n", "input"))
}
