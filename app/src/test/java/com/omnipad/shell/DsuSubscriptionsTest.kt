package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DsuSubscriptionsTest {
    private var now = 0L
    private val subs = DsuSubscriptions { now }

    @Test fun expiresAfter5s() {
        subs.subscribe("client", DsuRequest.PadData(0, 0))
        now = 4_900
        assertEquals(listOf<Any>("client"), subs.targets(0))
        now = 5_100
        assertTrue(subs.targets(0).isEmpty())
    }

    @Test fun allSlotsFlag_subscribesEverySlot() {
        subs.subscribe("client", DsuRequest.PadData(0, 0))
        for (slot in 0..3) assertEquals(listOf<Any>("client"), subs.targets(slot))
    }

    @Test fun slotFlag_subscribesOne() {
        subs.subscribe("client", DsuRequest.PadData(1, 2))
        assertTrue(subs.targets(0).isEmpty())
        assertEquals(listOf<Any>("client"), subs.targets(2))
    }
}
