package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureTest {
    private val pm = PlayerManager().apply { connect("L:jc2"); connect("R:jc2") }

    @Test
    fun holdSlSr_splitsPair() {
        assertNull(pm.onButtons("R:jc2", Btn.SL or Btn.SR, 0))
        assertNull(pm.tick(1400))
        assertEquals(GestureEvent.Split(1), pm.tick(1500))
        assertEquals(2, pm.slots().size)
        assertTrue(pm.isSideways("L:jc2") && pm.isSideways("R:jc2"))
    }

    @Test
    fun shortSlSr_doesNotSplit() {
        pm.onButtons("R:jc2", Btn.SL or Btn.SR, 0)
        pm.onButtons("R:jc2", 0, 300)
        assertNull(pm.tick(2000))
        assertEquals(1, pm.slots().size)
    }

    @Test
    fun holdLR_pairsSidewaysJoycons() {
        pm.split(1)
        pm.onButtons("L:jc2", Btn.L, 0)
        assertNull(pm.onButtons("R:jc2", Btn.R, 100))
        assertNull(pm.tick(1000))
        val e = pm.tick(1100)
        assertTrue(e is GestureEvent.Paired)
        assertEquals(1, pm.slots().count { it.isNotEmpty() })
        assertTrue(!pm.isSideways("L:jc2") && !pm.isSideways("R:jc2"))
    }

    @Test
    fun lrOnPairedJoycons_doesNothing() {
        pm.onButtons("L:jc2", Btn.L, 0)
        pm.onButtons("R:jc2", Btn.R, 0)
        assertNull(pm.tick(5000))
    }

    @Test
    fun holdSlSr_onLoneJoycon_goesSideways() {
        val lone = PlayerManager().apply { connect("L:jc2") }
        lone.onButtons("L:jc2", Btn.SL or Btn.SR, 0)
        assertTrue(lone.tick(1500) is GestureEvent.Sideways)
        assertTrue(lone.isSideways("L:jc2"))
    }

    @Test
    fun splitWhenFull_reportsNothing() {
        val capped = PlayerManager(maxSlots = 4).apply { connect("L:jc2"); connect("R:jc2") }
        for (i in 1..3) capped.connect("F:pad:/dev/input/event$i")
        capped.onButtons("R:jc2", Btn.SL or Btn.SR, 0)
        assertNull(capped.tick(1500))
    }
}
