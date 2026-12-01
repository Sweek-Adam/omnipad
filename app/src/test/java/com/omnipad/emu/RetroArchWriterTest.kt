package com.omnipad.emu

import com.omnipad.shell.PlayerPad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetroArchWriterTest {
    private val pkg = "com.retroarch.aarch64"
    private val main = "${filesDir(pkg)}/retroarch.cfg"
    private fun fixture() = javaClass.classLoader!!.getResourceAsStream("retroarch_default.cfg")!!.bufferedReader().readText()
    private fun pads(n: Int) = (1..n).map { PlayerPad(it, 20 + it, "Xbox Wireless Controller", it, "d$it", it) }
    private val idx = (1..4).map { "input_player${it}_joypad_index" }.toSet()

    /** New text of the main file (unchanged files are not returned). */
    private fun run(text: String, n: Int, previous: Int = 0) =
        RetroArchWriter.write(mapOf(main to text), pads(n), previous, WriteOptions())[main] ?: text

    @Test fun defaultsAlreadyFit_nothingWritten() =
        assertTrue(RetroArchWriter.write(mapOf(main to fixture()), pads(3), 0, WriteOptions()).isEmpty())

    @Test fun handChangedIndex_putBack() {
        val changed = setCfgKeys(fixture(), mapOf("input_player2_joypad_index" to "5"))
        assertEquals("1", readCfgKeys(run(changed, 2), idx)["input_player2_joypad_index"])
    }

    @Test fun files_mainAndCoreOverrides() {
        val dirs = mapOf(
            "${filesDir(pkg)}/config" to listOf("Snes9x", "notes.txt"),
            "${filesDir(pkg)}/config/Snes9x" to listOf("Snes9x.cfg", "Super Mario World.cfg", "Snes9x.opt"),
        )
        assertEquals(
            listOf(main, "${filesDir(pkg)}/config/Snes9x/Snes9x.cfg", "${filesDir(pkg)}/config/Snes9x/Super Mario World.cfg"),
            RetroArchWriter.files(pkg) { dirs[it] ?: emptyList() },
        )
    }

    @Test fun threePlayers_indexesFollowSlots() {
        val out = run(fixture(), 3)
        val r = readCfgKeys(out, idx + "input_autodetect_enable")
        assertEquals("0", r["input_player1_joypad_index"])
        assertEquals("1", r["input_player2_joypad_index"])
        assertEquals("2", r["input_player3_joypad_index"])
        assertEquals("true", r["input_autodetect_enable"])
    }

    @Test fun maxUsersRaisedNeverLowered() {
        val out = run(setCfgKeys(fixture(), mapOf("input_max_users" to "2")), 3)
        assertEquals("3", readCfgKeys(out, setOf("input_max_users"))["input_max_users"])
        val big = run(setCfgKeys(fixture(), mapOf("input_max_users" to "8")), 3)
        assertEquals("8", readCfgKeys(big, setOf("input_max_users"))["input_max_users"])
    }

    @Test fun playerLeft_portUnplugged() {
        val three = run(fixture(), 3)
        val two = run(three, 2, previous = 3)
        assertNull(readCfgKeys(two, idx)["input_player3_joypad_index"])
        assertEquals("1", readCfgKeys(two, idx)["input_player2_joypad_index"])
    }

    @Test fun otherSettingsUntouched() {
        val before = fixture().lines().filterNot { it.startsWith("input_player") || it.startsWith("input_max_users") || it.startsWith("input_autodetect_enable") }
        val out = run(setCfgKeys(fixture(), mapOf("input_player2_joypad_index" to "5")), 2)
        val after = out.lines().filterNot { it.startsWith("input_player") || it.startsWith("input_max_users") || it.startsWith("input_autodetect_enable") }
        assertEquals(before, after)
    }

    @Test fun overrideWithoutJoypadKeysIsLeftAlone() {
        val ov = "${filesDir(pkg)}/config/Snes9x/Snes9x.cfg"
        val out = RetroArchWriter.write(mapOf(main to fixture(), ov to "video_smooth = \"true\"\n"), pads(2), 0, WriteOptions())
        assertFalse(ov in out)
    }

    @Test fun overrideWithJoypadKeysFollows() {
        val ov = "${filesDir(pkg)}/config/Snes9x/Snes9x.cfg"
        val out = RetroArchWriter.write(mapOf(main to fixture(), ov to "input_player1_joypad_index = \"3\"\n"), pads(2), 0, WriteOptions())
        assertEquals("0", readCfgKeys(out[ov]!!, idx)["input_player1_joypad_index"])
        assertEquals("1", readCfgKeys(out[ov]!!, idx)["input_player2_joypad_index"])
    }

    @Test fun controllerKeys_coverWhatIsWritten() {
        val keys = RetroArchWriter.controllerKeys(main, fixture())[null]!!
        assertTrue(keys.containsAll(idx + "input_max_users" + "input_autodetect_enable"))
    }
}
