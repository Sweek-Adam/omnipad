package com.omnipad.emu

import com.omnipad.shell.PlayerPad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreparerTest {
    class FakeBridge(var pads: List<PlayerPad>, val files: MutableMap<String, String>, var running: Boolean = false) : EmuBridge {
        val stopped = ArrayList<String>()
        var failWrites = false
        /** Paths that exist but cannot be read (binder failure). */
        val unreadable = HashSet<String>()
        var padReads = 0
        override fun exists(path: String) = path in files
        override fun pads(): List<PlayerPad> { padReads++; return pads }
        override fun read(path: String) = if (path in unreadable) null else files[path]
        override fun write(path: String, text: String): Boolean { if (failWrites) return false; files[path] = text; return true }
        override fun running(pkg: String) = running
        override fun forceStop(pkg: String) { stopped += pkg; running = false }
        override fun list(dir: String): List<String> = emptyList()
    }

    class MapState : StateStore {
        val prep = HashSet<String>(); val sigs = HashMap<String, String?>(); val pend = HashSet<String>(); val pl = HashMap<String, Int>(); var wii = false
        override fun prepared() = prep.toSet()
        override fun setPrepared(id: String, on: Boolean) { if (on) prep += id else prep -= id }
        override fun signature(id: String) = sigs[id]
        override fun setSignature(id: String, sig: String?) { sigs[id] = sig }
        override fun pending() = pend.toSet()
        override fun setPending(id: String, on: Boolean) { if (on) pend += id else pend -= id }
        override fun players(id: String) = pl[id] ?: 0
        override fun setPlayers(id: String, n: Int) { pl[id] = n }
        override fun wiiToo() = wii
        override fun setWiiToo(on: Boolean) { wii = on }
    }

    private val ra = EMULATORS.first { it.id == "retroarch" }
    private val pkg = "com.retroarch.aarch64"
    private val main = "${filesDir(pkg)}/retroarch.cfg"
    private val original = "video_vsync = \"true\"\ninput_player2_joypad_index = \"5\"\n"
    private fun pads(n: Int) = (1..n).map { PlayerPad(it, 20 + it, "Xbox Wireless Controller", it, "d$it", it) }

    @Test fun prepare_writesBackupOnceThenFile() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original))
        assertEquals(PrepareResult.Done(2), prepare(b, ra, pkg, MapState(), WriteOptions(), allowStop = false))
        assertEquals(original, b.files["$main.omnipad-backup"])
        assertEquals("1", readCfgKeys(b.files[main]!!, setOf("input_player2_joypad_index"))["input_player2_joypad_index"])
    }

    @Test fun prepare_secondTimeKeepsFirstBackup() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original))
        val s = MapState()
        prepare(b, ra, pkg, s, WriteOptions(), false)
        b.files[main] = setCfgKeys(b.files[main]!!, mapOf("input_player1_joypad_index" to "7"))
        prepare(b, ra, pkg, s, WriteOptions(), false)
        assertEquals(original, b.files["$main.omnipad-backup"])
    }

    @Test fun prepare_fileMissing_neverLaunched_writesNothing() {
        val b = FakeBridge(pads(2), mutableMapOf())
        assertEquals(PrepareResult.NeverLaunched, prepare(b, ra, pkg, MapState(), WriteOptions(), false))
        assertTrue(b.files.isEmpty())
    }

    @Test fun prepare_emulatorRunningWithoutPermission_emulatorOpen() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original), running = true)
        assertEquals(PrepareResult.EmulatorOpen, prepare(b, ra, pkg, MapState(), WriteOptions(), false))
        assertEquals(original, b.files[main])
        assertTrue(b.stopped.isEmpty())
    }

    @Test fun prepare_allowStop_forceStopsThenWrites() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original), running = true)
        assertEquals(PrepareResult.Done(2), prepare(b, ra, pkg, MapState(), WriteOptions(), true))
        assertEquals(listOf(pkg), b.stopped)
    }

    @Test fun prepare_noPads_notRunning() =
        assertEquals(PrepareResult.NotRunning, prepare(FakeBridge(emptyList(), mutableMapOf(main to original)), ra, pkg, MapState(), WriteOptions(), false))

    @Test fun prepare_writeFails_writeFailed_notPrepared() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original)).apply { failWrites = true }
        val s = MapState()
        assertEquals(PrepareResult.WriteFailed, prepare(b, ra, pkg, s, WriteOptions(), false))
        assertFalse("retroarch" in s.prepared())
    }

    @Test fun prepare_savesPreparedSignatureAndPlayerCount() {
        val s = MapState().apply { pend += "retroarch" }
        prepare(FakeBridge(pads(3), mutableMapOf(main to original)), ra, pkg, s, WriteOptions(), false)
        assertTrue("retroarch" in s.prepared())
        assertEquals(padSignature(pads(3)), s.signature("retroarch"))
        assertEquals(3, s.players("retroarch"))
        assertFalse("retroarch" in s.pending())
    }

    @Test fun prepare_passesPreviousPlayersToWriter() {
        val b = FakeBridge(pads(3), mutableMapOf(main to original))
        val s = MapState()
        prepare(b, ra, pkg, s, WriteOptions(), false)
        b.pads = pads(2)
        prepare(b, ra, pkg, s, WriteOptions(), false)
        assertNull(readCfgKeys(b.files[main]!!, setOf("input_player3_joypad_index"))["input_player3_joypad_index"])
    }

    @Test fun prepare_disabledEmulator_unsupported() {
        val eden = EMULATORS.first { it.id == "eden" }
        assertEquals(PrepareResult.Unsupported, prepare(FakeBridge(pads(1), mutableMapOf()), eden, "dev.eden.eden_emulator", MapState(), WriteOptions(), false))
    }

    @Test fun restore_putsBackOnlyControllerKeys() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original))
        val s = MapState()
        prepare(b, ra, pkg, s, WriteOptions(), false)
        b.files[main] = setCfgKeys(b.files[main]!!, mapOf("video_vsync" to "false")) // changed by the user afterwards
        assertEquals(PrepareResult.Done(0), restore(b, ra, pkg, s, allowStop = false))
        val r = readCfgKeys(b.files[main]!!, setOf("video_vsync", "input_player1_joypad_index", "input_player2_joypad_index", "input_autodetect_enable"))
        assertEquals("false", r["video_vsync"])
        assertEquals("5", r["input_player2_joypad_index"])
        assertNull(r["input_player1_joypad_index"])
        assertNull(r["input_autodetect_enable"])
    }

    @Test fun restore_clearsPrepared() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original))
        val s = MapState()
        prepare(b, ra, pkg, s, WriteOptions(), false)
        restore(b, ra, pkg, s, false)
        assertFalse("retroarch" in s.prepared())
        assertNull(s.signature("retroarch"))
    }

    @Test fun prepare_missingSecondaryFile_notCreated() {
        val dolphin = EMULATORS.first { it.id == "dolphin" }
        val dp = "org.dolphinemu.dolphinemu"
        val pad = "${filesDir(dp)}/Config/GCPadNew.ini"
        val core = "${filesDir(dp)}/Config/Dolphin.ini"
        val b = FakeBridge(pads(2), mutableMapOf(pad to "[GCPad1]\n", core to "[Core]\n"))
        prepare(b, dolphin, dp, MapState().apply { wii = true }, WriteOptions(wiiToo = true), false)
        assertFalse(b.files.containsKey("${filesDir(dp)}/Config/WiimoteNew.ini"))
    }

    @Test fun restore_emulatorRunningWithoutPermission_emulatorOpen_nothingStopped() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original))
        val s = MapState()
        prepare(b, ra, pkg, s, WriteOptions(), false)
        b.running = true
        assertEquals(PrepareResult.EmulatorOpen, restore(b, ra, pkg, s, allowStop = false))
        assertTrue(b.stopped.isEmpty())
    }

    @Test fun prepare_unreadableBackup_neverOverwritten() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original))
        val s = MapState()
        prepare(b, ra, pkg, s, WriteOptions(), false)
        b.unreadable += "$main.omnipad-backup"
        b.files[main] = setCfgKeys(b.files[main]!!, mapOf("input_player1_joypad_index" to "7"))
        prepare(b, ra, pkg, s, WriteOptions(), false)
        assertEquals(original, b.files["$main.omnipad-backup"])
    }

    @Test fun prepare_mainFileUnreadable_readFailed_notNeverLaunched() {
        val b = FakeBridge(pads(2), mutableMapOf(main to original)).apply { unreadable += main }
        assertEquals(PrepareResult.ReadFailed, prepare(b, ra, pkg, MapState(), WriteOptions(), false))
    }

    @Test fun signature_changesWithControllerNumber() =
        assertFalse(padSignature(pads(2)) == padSignature(pads(2).map { it.copy(controllerNumber = 9) }))
}
