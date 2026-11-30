package com.omnipad

import com.omnipad.ui.PlayerRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerSummaryTest {
    private fun fmt(p: PlayerRow, level: Int?) = "P${p.slot}" + (level?.let { " $it %" } ?: "")

    @Test fun lowest_ofAPair() =
        assertEquals(72, lowestBattery(PlayerRow(1, listOf("L:jc2", "R:jc2"), emptySet()), mapOf("L:jc2" to 94, "R:jc2" to 72)))

    @Test fun lowest_unknown() = assertNull(lowestBattery(PlayerRow(1, listOf("F:pad:1"), emptySet()), mapOf("L:jc2" to 50)))

    @Test fun summaries_skipEmptyPlayers_andSortBySlot() {
        val players = listOf(
            PlayerRow(2, listOf("F:pad:1"), emptySet()),
            PlayerRow(3, emptyList(), emptySet()),
            PlayerRow(1, listOf("L:jc2", "R:jc2"), emptySet()),
        )
        val out = playerSummaries(players, mapOf("L:jc2" to 94, "R:jc2" to 91, "F:pad:1" to 72), ::fmt)
        assertEquals(listOf("P1 91 %", "P2 72 %"), out)
    }

    @Test fun summaries_withoutBattery() =
        assertEquals(listOf("P1"), playerSummaries(listOf(PlayerRow(1, listOf("F:pad:1"), emptySet())), emptyMap(), ::fmt))

    @Test fun summaries_none() = assertEquals(emptyList<String>(), playerSummaries(emptyList(), emptyMap(), ::fmt))

    @Test fun delay_firstPush_isImmediate() = assertEquals(0L, widgetUpdateDelay(-1, 1000, 3000))
    @Test fun delay_oldPush_isImmediate() = assertEquals(0L, widgetUpdateDelay(1000, 5000, 3000))
    @Test fun delay_recentPush_waitsTheRest() = assertEquals(2000L, widgetUpdateDelay(1000, 2000, 3000))
}
