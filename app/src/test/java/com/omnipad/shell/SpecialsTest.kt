package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpecialsTest {
    @Test fun shortPress_onRelease() {
        val w = PressWatch(600)
        assertNull(w.feed(0, true))
        assertNull(w.tick(300))
        assertEquals(Press.SHORT, w.feed(400, false))
        assertNull(w.feed(500, false))
    }

    @Test fun longPress_firesOnceWhileHeld_andNothingOnRelease() {
        val w = PressWatch(600)
        w.feed(0, true)
        assertNull(w.feed(599, true))
        assertEquals(Press.LONG, w.tick(600))
        assertNull(w.tick(900))
        assertNull(w.feed(1000, true))
        assertNull(w.feed(1200, false))
    }

    @Test fun longPress_seenOnlyAtRelease_isLong() {
        val w = PressWatch(800)
        w.feed(0, true)
        assertEquals(Press.LONG, w.feed(900, false))
    }

    @Test fun nextPress_startsAgain() {
        val w = PressWatch(600)
        w.feed(0, true); w.tick(700); w.feed(800, false)
        w.feed(1000, true)
        assertEquals(Press.SHORT, w.feed(1100, false))
    }

    @Test fun reset_forgetsAHeldPress() {
        val w = PressWatch(600)
        w.feed(0, true)
        w.reset()
        assertNull(w.feed(100, false))
    }

    @Test fun menuKeys_risingEdgesOnly_bottomConfirms() {
        assertEquals(listOf(MENU_DOWN, MENU_CONFIRM), menuKeys(0, Btn.DOWN or Btn.B, nintendo = false))
        assertEquals(emptyList<Int>(), menuKeys(Btn.DOWN, Btn.DOWN, nintendo = false))
        assertEquals(listOf(MENU_BACK), menuKeys(0, Btn.A, nintendo = false))
        assertEquals(listOf(MENU_UP, MENU_LEFT, MENU_RIGHT), menuKeys(0, Btn.UP or Btn.LEFT or Btn.RIGHT, nintendo = false))
    }

    @Test fun menuKeys_nintendoLayout_AConfirms() {
        assertEquals(listOf(MENU_CONFIRM), menuKeys(0, Btn.A, nintendo = true))
        assertEquals(listOf(MENU_BACK), menuKeys(0, Btn.B, nintendo = true))
    }

    private fun input(buttons: Int = 0, lx: Int = 0, ly: Int = 0, rx: Int = 0) = PadInput(true, buttons, lx, ly, rx, 0, 0, 0)

    @Test fun idle_afterTheLimit_reportedOnce() {
        val w = IdleWatch()
        w.feed("a", 0, input())
        assertEquals(emptySet<String>(), w.idle(59_999, 60_000))
        assertEquals(setOf("a"), w.idle(60_000, 60_000))
        assertEquals(emptySet<String>(), w.idle(120_000, 60_000))
    }

    @Test fun idle_noiseAndSameValuesDoNotCount_realMovesDo() {
        val w = IdleWatch()
        w.feed("a", 0, input())
        w.feed("a", 30_000, input(lx = 3000, rx = -3000)) // under 20 %
        assertEquals(setOf("a"), w.idle(60_000, 60_000))
        w.feed("a", 70_000, input(lx = 20_000))
        assertEquals(emptySet<String>(), w.idle(100_000, 60_000))
        w.feed("a", 110_000, input(lx = 20_000, buttons = Btn.A))
        assertEquals(emptySet<String>(), w.idle(160_000, 60_000))
        assertEquals(setOf("a"), w.idle(170_000, 60_000))
    }

    @Test fun idle_restartCountsFromNow_forgetDrops() {
        val w = IdleWatch()
        w.feed("a", 0, input())
        w.feed("b", 0, input())
        w.restart(100_000)
        assertEquals(emptySet<String>(), w.idle(150_000, 60_000))
        w.forget("b")
        assertEquals(setOf("a"), w.idle(160_000, 60_000))
    }

    @Test fun idle_lastActivity() {
        val w = IdleWatch()
        w.feed("a", 5, input())
        assertEquals(5L, w.lastActivity("a"))
        assertNull(w.lastActivity("z"))
    }

    @Test fun homePackage_fromResolveActivity() {
        assertEquals("com.sec.android.app.launcher", parseHomePackage("priority=0 preferredOrder=0\ncom.sec.android.app.launcher/.activities.LauncherActivity\n"))
        assertNull(parseHomePackage("No activity found\n"))
        assertNull(parseHomePackage(""))
    }

    @Test fun navSwipe_underThreshold_none() {
        assertNull(navSwipe(10_000, 10_000, 1000, 2000))
    }

    @Test fun navSwipe_stickDown_fingerMovesUp_fromTheCentre() {
        val s = navSwipe(0, 32767, 1000, 2000)!!
        assertEquals(listOf(500, 1000 + 400, 500, 1000 - 400), s.toList())
    }

    @Test fun navSwipe_stickRight_fingerMovesLeft() {
        val s = navSwipe(32767, 0, 1000, 2000)!!
        assertEquals(listOf(500 + 250, 1000, 500 - 250, 1000), s.toList())
    }

    @Test fun recordingFile_namedByStartAndPart() {
        assertEquals("/sdcard/Movies/OmniPad/OmniPad_20261201_213000_2.mp4", recordingFile("20261201_213000", 2))
    }

    @Test fun idle_heldButtonOrTriggerOrPushedStick_isActivity() {
        val w = IdleWatch()
        w.feed("a", 0, input(buttons = Btn.ZR))
        w.feed("a", 50_000, input(buttons = Btn.ZR))
        assertEquals(emptySet<String>(), w.idle(60_000, 60_000))
        val t = IdleWatch()
        t.feed("t", 0, PadInput(true, 0, rt = 200))
        t.feed("t", 50_000, PadInput(true, 0, rt = 200))
        assertEquals(emptySet<String>(), t.idle(60_000, 60_000))
    }
}
