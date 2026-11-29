package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualPadTest {
    private var nowNs = 1_000_000_000L
    private val sink = FakeSink()

    private fun pad(phys: String = "omnipad/p1") = VirtualPad(
        Profile.forId(Profile.XBOX), nintendoLayout = false, cursorMode = VirtualPad.CURSOR_MOUSE,
        phys = phys, sink = sink, clockNs = { nowNs }, ticker = false,
    ).also { it.open() }

    @Test
    fun joyconHalves_merge() {
        val p = pad()
        p.update("L:jc2", PadInput(true, Btn.B))
        p.update("R:jc2", PadInput(true, 0, rx = 20000))
        val h = sink.handleNamed("Xbox Wireless Controller")
        assertEquals(listOf(1), sink.emitted(h, Native.EV_KEY, 304))
        assertTrue(sink.emitted(h, Native.EV_ABS, Codes.ABS_RX).last() > 0)
    }

    @Test
    fun mouseModifier_movesCursor_notStick() {
        val p = pad()
        p.update("L:jc2", PadInput(true, Btn.SL, lx = 32767))
        nowNs += 100_000_000L
        p.tick()
        val padH = sink.handleNamed("Xbox Wireless Controller")
        val mouseH = sink.handleNamed("OmniPad Mouse")
        assertTrue(sink.emitted(padH, Native.EV_ABS, Codes.ABS_X).all { it == 0 })
        assertTrue(sink.emitted(mouseH, Native.EV_REL, Codes.REL_X).any { it > 0 })
    }

    @Test
    fun playerPhys_isUsed() {
        pad(phys = "omnipad/p2")
        assertEquals("omnipad/p2", sink.specs.getValue(sink.handleNamed("Xbox Wireless Controller")).phys)
        assertEquals("omnipad/mouse", sink.specs.getValue(sink.handleNamed("OmniPad Mouse")).phys)
    }

    @Test
    fun rumbleStep_feedsMixer_andReportsMagnitudes() {
        val p = pad()
        val got = mutableListOf<Pair<Int, Int>>()
        p.onRumble = { s, w -> got += s to w }
        val h = sink.handleNamed("Xbox Wireless Controller")
        sink.ffQueue += intArrayOf(Native.FF_UPLOAD, 0, 40000, 20000, 0)
        sink.ffQueue += intArrayOf(Native.FF_PLAY, 0, 1, 0, 0)
        p.rumbleStep(h)
        sink.ffQueue += intArrayOf(Native.FF_PLAY, 0, 0, 0, 0)
        p.rumbleStep(h)
        assertEquals(listOf(40000 to 20000, 0 to 0), got)
    }

    @Test
    fun closedPad_reportsNoRumble() {
        val p = pad()
        val got = mutableListOf<Pair<Int, Int>>()
        p.onRumble = { s, w -> got += s to w }
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.close()
        sink.ffQueue += intArrayOf(Native.FF_UPLOAD, 0, 40000, 20000, 0)
        sink.ffQueue += intArrayOf(Native.FF_PLAY, 0, 1, 0, 0)
        p.rumbleStep(h)
        assertTrue(got.isEmpty())
    }
}
