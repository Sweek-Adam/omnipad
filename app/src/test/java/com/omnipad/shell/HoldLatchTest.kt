package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class HoldLatchTest {
    @Test
    fun pressLatches_nextPressReleases() {
        val h = HoldLatch()
        h.mask = Btn.A
        assertEquals(Btn.A, h.feed(Btn.A))
        assertEquals(Btn.A, h.feed(0))       // released: stays held
        assertEquals(Btn.A, h.feed(0))
        assertEquals(0, h.feed(Btn.A))       // second press: released, even while still down
        assertEquals(0, h.feed(0))
        assertEquals(Btn.A, h.feed(Btn.A))   // and again
    }

    @Test
    fun repeatedFeedsWithTheSameButtons_doNotToggle() {
        val h = HoldLatch()
        h.mask = Btn.ZL
        repeat(5) { assertEquals(Btn.ZL, h.feed(Btn.ZL)) }
    }

    @Test
    fun otherButtonsPassThrough() {
        val h = HoldLatch()
        h.mask = Btn.A
        assertEquals(Btn.B, h.feed(Btn.B))
        assertEquals(Btn.A or Btn.B, h.feed(Btn.A or Btn.B))
        assertEquals(Btn.A, h.feed(0))
    }

    @Test
    fun buttonLeavingTheMask_isReleased() {
        val h = HoldLatch()
        h.mask = Btn.A or Btn.B
        h.feed(Btn.A); h.feed(0)
        h.mask = Btn.B
        assertEquals(0, h.feed(0))
        h.mask = Btn.A or Btn.B
        assertEquals(0, h.feed(0)) // not latched again by itself
    }

    @Test
    fun reset_releasesEverything_andAHeldButtonNeedsANewPress() {
        val h = HoldLatch()
        h.mask = Btn.A
        h.feed(Btn.A)
        h.reset()
        assertEquals(0, h.feed(0))
        assertEquals(Btn.A, h.feed(Btn.A))
    }

    @Test
    fun emptyMask_isTransparent() {
        val h = HoldLatch()
        assertEquals(Btn.A or Btn.ZR, h.feed(Btn.A or Btn.ZR))
    }

    @Test
    fun track_neverToggles_andAButtonStillDownAfterwardsIsNoNewPress() {
        val h = HoldLatch()
        h.mask = Btn.L
        assertEquals(0, h.track(Btn.L))
        assertEquals(0, h.feed(Btn.L)) // still the same press
        assertEquals(Btn.L, h.feed(0).let { h.feed(Btn.L) })
    }
}
