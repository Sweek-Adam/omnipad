package com.omnipad.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPrepareTest {
    @Test fun notPrepared_none() = assertEquals(AutoAction.NONE, autoAction(false, "a", "b", running = false, pending = false))
    @Test fun sameSignature_none() = assertEquals(AutoAction.NONE, autoAction(true, "a", "a", running = false, pending = false))
    @Test fun changed_notRunning_write() = assertEquals(AutoAction.WRITE, autoAction(true, "a", "b", running = false, pending = false))
    @Test fun changed_running_pending() = assertEquals(AutoAction.MARK_PENDING, autoAction(true, "a", "b", running = true, pending = false))
    @Test fun pending_stillRunning_staysPending() = assertEquals(AutoAction.MARK_PENDING, autoAction(true, "a", "a", running = true, pending = true))
    @Test fun pending_processGone_write() = assertEquals(AutoAction.WRITE, autoAction(true, "a", "a", running = false, pending = true))
    @Test fun noPads_neverWrites() = assertEquals(AutoAction.NONE, autoAction(true, "a", "", running = false, pending = false))

    private val ra = setOf("com.retroarch", "com.retroarch.aarch64")
    @Test fun retroArchComesToFront_announce() = assertTrue(shouldAnnounce("com.android.launcher", "com.retroarch.aarch64", ra))
    @Test fun sameAppStaysInFront_noAnnounce() = assertFalse(shouldAnnounce("com.retroarch.aarch64", "com.retroarch.aarch64", ra))
    @Test fun otherAppInFront_noAnnounce() = assertFalse(shouldAnnounce("com.retroarch.aarch64", "com.whatsapp", ra))
}
