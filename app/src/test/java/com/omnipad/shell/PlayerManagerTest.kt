package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerManagerTest {
    private val pm = PlayerManager()

    @Test
    fun firstController_isSlot1() = assertEquals(1, pm.connect("F:pad:/dev/input/event9"))

    @Test
    fun staggeredHalves_pairInSlot1() {
        assertEquals(1, pm.connect("L:jc2"))
        assertEquals(1, pm.connect("R:jc2"))
        assertEquals(listOf(listOf("L:jc2", "R:jc2")), pm.slots())
    }

    @Test
    fun fullPlusJoycons_twoPlayers() {
        pm.connect("F:pad:/dev/input/event9")
        assertEquals(2, pm.connect("L:jc2"))
        assertEquals(2, pm.connect("R:jc2"))
    }

    @Test
    fun mergeAll_singleSlot() {
        pm.mergeAll = true
        pm.connect("F:pad:/dev/input/event9")
        assertEquals(1, pm.connect("L:jc2"))
        assertEquals(1, pm.connect("R:jc2"))
    }

    @Test
    fun halfReconnects_sameSlot() {
        pm.connect("F:pad:/dev/input/event9")
        pm.connect("L:jc2"); pm.connect("R:jc2")
        pm.disconnect("R:jc2")
        assertEquals(2, pm.connect("R:jc2"))
    }

    @Test
    fun twoPairsOfJoycon1_twoPlayers() {
        assertEquals(1, pm.connect("L:jc1:/dev/input/event5"))
        assertEquals(1, pm.connect("R:jc1:/dev/input/event6"))
        assertEquals(2, pm.connect("L:jc1:/dev/input/event7"))
        assertEquals(2, pm.connect("R:jc1:/dev/input/event8"))
    }

    @Test
    fun fifthController_getsPlayer5() {
        // Five Joy-Con held sideways = five players (a Switch takes up to 8).
        for (i in 1..4) pm.connect("F:pad:/dev/input/event$i")
        assertEquals(5, pm.connect("F:pad:/dev/input/event5"))
    }

    @Test
    fun noPlayerLimit() {
        for (i in 1..11) pm.connect("F:pad:/dev/input/event$i")
        assertEquals(12, pm.connect("F:pad:/dev/input/event12"))
    }

    @Test
    fun cappedManager_ignoresTheExtraController() {
        val capped = PlayerManager(maxSlots = 4)
        for (i in 1..4) capped.connect("F:pad:/dev/input/event$i")
        assertNull(capped.connect("F:pad:/dev/input/event5"))
    }

    @Test
    fun move_swapsSlots() {
        pm.connect("F:pad:/dev/input/event9")
        pm.connect("F:pad:/dev/input/event10")
        pm.move(2, -1)
        assertEquals(1, pm.slotOf("F:pad:/dev/input/event10"))
        assertEquals(2, pm.slotOf("F:pad:/dev/input/event9"))
    }

    @Test
    fun slot1KeepsExistingAfterDisconnect() {
        pm.connect("F:pad:/dev/input/event9")
        pm.connect("F:pad:/dev/input/event10")
        pm.disconnect("F:pad:/dev/input/event9")
        assertEquals(2, pm.slotOf("F:pad:/dev/input/event10"))
        assertEquals(1, pm.connect("F:pad:/dev/input/event11"))
    }

    @Test
    fun sidewaysHalf_isNotPairedAutomatically() {
        pm.connect("L:jc2")
        pm.setSideways("L:jc2", true)
        assertEquals(2, pm.connect("R:jc2"))
    }

    @Test
    fun sidewaysHalf_reconnectsSideways() {
        pm.connect("L:jc2"); pm.connect("R:jc2")
        pm.split(1)
        pm.disconnect("R:jc2")
        assertEquals(2, pm.connect("R:jc2"))
        assertEquals(true, pm.isSideways("R:jc2"))
    }

    @Test
    fun splitWhenFull_changesNothing() {
        val capped = PlayerManager(maxSlots = 4)
        capped.connect("L:jc2"); capped.connect("R:jc2")
        for (i in 1..3) capped.connect("F:pad:/dev/input/event$i")
        capped.split(1)
        assertEquals(listOf("L:jc2", "R:jc2"), capped.slots()[0])
        assertEquals(false, capped.isSideways("L:jc2"))
    }

    @Test
    fun upright_clearsSideways() {
        pm.connect("L:jc2"); pm.connect("R:jc2")
        pm.split(1)
        pm.disconnect("R:jc2")
        pm.setSideways("L:jc2", false)
        assertEquals(false, pm.isSideways("L:jc2"))
        assertEquals(1, pm.slotOf("L:jc2"))
    }

    @Test
    fun gesturesDisabled_lrHoldDoesNotPair() {
        // Two players with sideways halves press L and R together in a game: nothing must change.
        pm.connect("L:jc2"); pm.connect("R:jc2")
        pm.split(1)
        pm.gesturesEnabled = false
        pm.onButtons("L:jc2", Btn.L, 0)
        pm.onButtons("R:jc2", Btn.R, 0)
        assertEquals(null, pm.tick(5_000))
        assertEquals(true, pm.isSideways("L:jc2"))
        assertEquals(true, pm.isSideways("R:jc2"))
    }

    @Test
    fun gesturesDisabled_slSrHoldDoesNotSplit() {
        pm.connect("L:jc2"); pm.connect("R:jc2")
        pm.gesturesEnabled = false
        pm.onButtons("L:jc2", Btn.SL or Btn.SR, 0)
        assertEquals(null, pm.tick(5_000))
        assertEquals(listOf("L:jc2", "R:jc2"), pm.slots()[0])
    }

    @Test
    fun gesturesReenabled_needAFreshHold() {
        pm.connect("L:jc2"); pm.connect("R:jc2")
        pm.gesturesEnabled = false
        pm.onButtons("L:jc2", Btn.SL or Btn.SR, 0)
        pm.gesturesEnabled = true
        assertEquals(null, pm.tick(5_000)) // the hold started while disabled does not count
    }

    @Test
    fun halves_preferTheSameGeneration() {
        // A lone left Joy-Con 2 (player 1) and a lone left Joy-Con 1 (player 2) are waiting.
        pm.connect("L:jc2")
        pm.connect("L:jc1:/dev/input/event5")
        assertEquals(2, pm.connect("R:jc1:/dev/input/event6")) // joins the Joy-Con 1, not the first lone left
        assertEquals(1, pm.connect("R:jc2"))
    }

    @Test
    fun halves_mixGenerationsWhenNoTwinIsWaiting() {
        pm.connect("L:jc2")
        assertEquals(1, pm.connect("R:jc1:/dev/input/event6"))
    }

    // Layout kept across a restart of the shell (new PlayerManager, sources reconnecting in any order).

    @Test
    fun restoredLayout_splitPairComesBackSideways_evenRightFirst() {
        pm.connect("L:jc2"); pm.connect("R:jc2")
        pm.split(1)
        val next = PlayerManager()
        next.restoreLayout(pm.layout())
        assertEquals(2, next.connect("R:jc2"))
        assertEquals(1, next.connect("L:jc2"))
        assertEquals(listOf(listOf("L:jc2"), listOf("R:jc2")), next.slots())
        assertEquals(true, next.isSideways("L:jc2"))
        assertEquals(true, next.isSideways("R:jc2"))
    }

    @Test
    fun restoredLayout_movedFullControllersKeepTheirOrder() {
        pm.connect("F:pad:/dev/input/event9"); pm.connect("F:pad:/dev/input/event10")
        pm.move(1, 1) // event10 is now player 1
        val next = PlayerManager()
        next.restoreLayout(pm.layout())
        assertEquals(2, next.connect("F:pad:/dev/input/event9"))
        assertEquals(1, next.connect("F:pad:/dev/input/event10"))
    }

    @Test
    fun restoredLayout_pairedHalvesStayOnePlayer() {
        pm.connect("F:pad:/dev/input/event9"); pm.connect("L:jc2"); pm.connect("R:jc2")
        pm.move(2, -1) // Joy-Con pair is player 1
        val next = PlayerManager()
        next.restoreLayout(pm.layout())
        assertEquals(2, next.connect("F:pad:/dev/input/event9"))
        assertEquals(1, next.connect("R:jc2"))
        assertEquals(1, next.connect("L:jc2"))
        assertEquals(false, next.isSideways("R:jc2"))
    }
}
