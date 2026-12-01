package com.omnipad

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryCareTest {
    private val min = 60_000L

    @Test fun charged_onceWhenReaching100AfterBeingLower() {
        val w = ChargeWatch()
        assertFalse(w.check("a", 70))
        assertFalse(w.check("a", 95))
        assertTrue(w.check("a", 100))
        assertFalse(w.check("a", 100))
    }

    @Test fun charged_notForAFirstReadingOf100() {
        val w = ChargeWatch()
        assertFalse(w.check("a", 100))
        assertFalse(w.check("a", 100))
    }

    @Test fun charged_levelsFlappingBetweenHighAndFull_notifyOnce() {
        val w = ChargeWatch()
        assertFalse(w.check("a", 60))
        assertTrue(w.check("a", 100))
        for (i in 0 until 5) { assertFalse(w.check("a", 85)); assertFalse(w.check("a", 100)) }
        // Used down again, then charged again: a new notification.
        assertFalse(w.check("a", 40))
        assertTrue(w.check("a", 100))
    }

    @Test fun estimate_nullBefore20MinutesOrWithoutADrop() {
        val e = BatteryEstimator()
        e.add("a", 0, 80)
        e.add("a", 5 * min, 75)
        e.add("a", 15 * min, 70)
        assertNull(e.remainingMs("a", 16 * min)) // edges only 10 min apart
        val flat = BatteryEstimator()
        flat.add("b", 0, 80)
        assertNull(flat.remainingMs("b", 60 * min))
    }

    @Test fun estimate_fromTheStepEdges_countingDownSinceTheLastOne() {
        val e = BatteryEstimator()
        e.add("a", 0, 82) // first reading: mid-step, not an edge
        e.add("a", 10 * min, 80)
        for (t in 11..29) e.add("a", t * min, 80)
        e.add("a", 30 * min, 75) // 5 % in 20 min
        assertEquals(300 * min, e.remainingMs("a", 30 * min)) // 75 % at 0.25 %/min
        assertEquals(290 * min, e.remainingMs("a", 40 * min))
    }

    @Test fun estimate_resetsWhenTheLevelRises() {
        val e = BatteryEstimator()
        e.add("a", 0, 90); e.add("a", 10 * min, 85); e.add("a", 40 * min, 80)
        assertTrue(e.remainingMs("a", 40 * min) != null)
        e.add("a", 41 * min, 95) // charging
        assertNull(e.remainingMs("a", 41 * min))
    }

    @Test fun estimate_forgetsAControllerThatLeft() {
        val e = BatteryEstimator()
        e.add("a", 0, 90); e.add("a", 10 * min, 85); e.add("a", 40 * min, 80)
        e.retain(setOf("b"))
        assertNull(e.remainingMs("a", 40 * min))
    }

    @Test fun rough_remaining() {
        assertEquals(RoughTime(10, false), roughRemaining(3 * min))
        assertEquals(RoughTime(40, false), roughRemaining(44 * min))
        assertEquals(RoughTime(1, true), roughRemaining(50 * min))
        assertEquals(RoughTime(3, true), roughRemaining(185 * min))
        assertEquals(RoughTime(4, true), roughRemaining(215 * min))
    }

    @Test fun reminder_nextNinePmStrictlyAfterNow() {
        val zone = ZoneId.of("Europe/Paris")
        val at = { h: Int, m: Int -> ZonedDateTime.of(2026, 12, 1, h, m, 0, 0, zone) }
        assertEquals(at(21, 0), nextReminderAt(at(8, 0)))
        assertEquals(at(21, 0).plusDays(1), nextReminderAt(at(21, 0)))
        assertEquals(at(21, 0).plusDays(1), nextReminderAt(at(23, 30)))
    }

    @Test fun reminder_lowLevels_onlyRecentOnesUnder30_eachWithItsOwnAge() {
        val saved = mapOf("a" to SavedLevel(25, 0), "b" to SavedLevel(30, 0), "c" to SavedLevel(5, 0), "old" to SavedLevel(1, -37 * 60 * min))
        assertEquals(listOf("c", "a"), lowForReminder(saved, nowMs = 10 * min))
        assertEquals(emptyList<String>(), lowForReminder(saved, nowMs = 37 * 60 * min))
    }

    @Test fun levels_mergePerSource_soAControllerThatLeftIsKept() {
        val before = mapOf("L" to SavedLevel(10, 100), "R" to SavedLevel(80, 100))
        val after = mergeLevels(before, mapOf("R" to 75), nowMs = 200)
        assertEquals(mapOf("L" to SavedLevel(10, 100), "R" to SavedLevel(75, 200)), after)
        // Entries too old for any reminder are dropped.
        assertEquals(setOf("R"), mergeLevels(before, mapOf("R" to 75), nowMs = 100 + 37 * 60 * min).keys)
    }

    @Test fun levels_roundTrip() {
        val m = mapOf("L:jc2:AA" to SavedLevel(40, 1_700_000_000_000), "pad:1234" to SavedLevel(100, 5))
        assertEquals(m, decodeLevels(encodeLevels(m)))
        assertEquals(mapOf("x" to SavedLevel(5, 9)), decodeLevels("x\t5\t9\nbad\ny\t200\t1\nz\tq\t1\nw\t5"))
    }
}
