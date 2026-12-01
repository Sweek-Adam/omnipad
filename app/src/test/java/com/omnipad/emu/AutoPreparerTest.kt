package com.omnipad.emu

import com.omnipad.shell.PlayerPad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPreparerTest {
    private val pkg = "com.retroarch.aarch64"
    private val main = "${filesDir(pkg)}/retroarch.cfg"
    private fun pads(n: Int) = (1..n).map { PlayerPad(it, 20 + it, "Xbox Wireless Controller", it, "d$it", it) }

    @Test fun emptyPadRead_isRetriedAtTheNextTick() {
        val s = PreparerTest.MapState().apply { prep += "retroarch"; sigs["retroarch"] = padSignature(pads(3)); pl["retroarch"] = 3 }
        val b = PreparerTest.FakeBridge(emptyList(), mutableMapOf(main to "input_player3_joypad_index = \"2\"\n"))
        val auto = AutoPreparer(s) { setOf(pkg) }
        auto.tick(b, null, "players-2") {}
        b.pads = pads(2) // the dump is readable now, the players JSON did not change
        auto.tick(b, null, "players-2") {}
        assertEquals(padSignature(pads(2)), s.signature("retroarch"))
        assertFalse(b.files[main]!!.contains("input_player3_joypad_index"))
    }

    @Test fun failedWrite_isRetriedAtTheNextTick() {
        val s = PreparerTest.MapState().apply { prep += "retroarch"; sigs["retroarch"] = "old" }
        val b = PreparerTest.FakeBridge(pads(2), mutableMapOf(main to "input_player2_joypad_index = \"7\"\n")).apply { failWrites = true }
        val auto = AutoPreparer(s) { setOf(pkg) }
        auto.tick(b, null, "k") {}
        b.failWrites = false
        auto.tick(b, null, "k") {}
        assertEquals(padSignature(pads(2)), s.signature("retroarch"))
    }

    @Test fun pendingEmulatorStillOpen_padsNotReadAgain() {
        val s = PreparerTest.MapState().apply { prep += "retroarch"; sigs["retroarch"] = "old" }
        val b = PreparerTest.FakeBridge(pads(2), mutableMapOf(main to ""), running = true)
        val auto = AutoPreparer(s) { setOf(pkg) }
        auto.tick(b, null, "k") {} // marks pending
        val reads = b.padReads
        auto.tick(b, null, "k") {}
        auto.tick(b, null, "k") {}
        assertEquals(reads, b.padReads)
        b.running = false
        auto.tick(b, null, "k") {}
        assertEquals(padSignature(pads(2)), s.signature("retroarch"))
    }

    @Test fun retroArchNotPrepared_padsDoNotSpeak() {
        var spoke = false
        AutoPreparer(PreparerTest.MapState()) { setOf(pkg) }.tick(PreparerTest.FakeBridge(pads(2), mutableMapOf()), pkg, "k") { spoke = true }
        assertFalse(spoke)
    }

    @Test fun retroArchPrepared_padsSpeakWhenItComesToFront() {
        var spoke = false
        val s = PreparerTest.MapState().apply { prep += "retroarch"; sigs["retroarch"] = padSignature(pads(2)) }
        AutoPreparer(s) { setOf(pkg) }.tick(PreparerTest.FakeBridge(pads(2), mutableMapOf(main to "")), pkg, "k") { spoke = true }
        assertTrue(spoke)
    }
}
