package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayLogTest {
    @Test fun add_sumsByDayPackageAndType_andRemembersWhenLastPlayed() {
        val log = PlayLog().add(100, "a.game", 0, 60, 5_000).add(100, "a.game", 0, 30, 6_000).add(100, "a.game", 1, 10, 7_000)
        assertEquals(90L, log.seconds[PlayKey(100, "a.game", 0)])
        assertEquals(10L, log.seconds[PlayKey(100, "a.game", 1)])
        assertEquals(7_000L, log.lastPlayed["a.game"])
    }

    @Test fun topWeek_isTheLastSevenDays_sortedByTotal_withTheSplitByType() {
        val log = PlayLog()
            .add(93, "old", 0, 9999, 1) // 8 days ago: out of the week
            .add(94, "b", 2, 100, 1)
            .add(100, "a", 0, 50, 1).add(99, "a", 1, 70, 1)
            .add(100, "c", 0, 10, 1)
        val top = log.topWeek(today = 100)
        assertEquals(listOf("a", "b", "c"), top.map { it.pkg })
        assertEquals(120L, top[0].total)
        assertEquals(listOf(50L, 70L, 0L), top[0].byType)
    }

    @Test fun topWeek_keepsAtMostN() {
        var log = PlayLog()
        for (i in 1..8) log = log.add(10, "p$i", 0, i.toLong(), 1)
        assertEquals(listOf("p8", "p7", "p6", "p5", "p4"), log.topWeek(10).map { it.pkg })
    }

    @Test fun prune_dropsDaysOlderThanTheKeptSpan() {
        val log = PlayLog().add(10, "a", 0, 5, 1).add(50, "a", 0, 5, 2).prune(today = 50, keepDays = 35)
        assertEquals(setOf(PlayKey(50, "a", 0)), log.seconds.keys)
        assertEquals(2L, log.lastPlayed["a"])
    }

    @Test fun encode_roundTrips_andUnreadableLinesAreSkipped() {
        val log = PlayLog().add(20000, "com.x.y", 2, 3600, 1_700_000_000_000).add(20001, "a_b", 0, 1, 5)
        assertEquals(log, decodePlayLog(encodePlayLog(log)))
        val messy = encodePlayLog(log) + "\nd\tzz\tbad pkg\t0\t1\nd\t1\tok.pkg\t7\t1\nl\tok.pkg\tx\ngarbage"
        assertEquals(log, decodePlayLog(messy))
        assertEquals(PlayLog(), decodePlayLog(""))
    }

    @Test fun delta_isCappedAndIgnoresAFirstTickOrAClockGoingBack() {
        assertEquals(0L, playDelta(null, 1000, 4000))
        assertEquals(2000L, playDelta(1000, 3000, 4000))
        assertEquals(4000L, playDelta(1000, 60_000, 4000)) // the phone slept: only one capped step counts
        assertEquals(0L, playDelta(5000, 3000, 4000))
    }

    @Test fun duration_isRoundedToMinutes() {
        assertEquals(PlayDuration(0, 0), playDuration(29))
        assertEquals(PlayDuration(0, 1), playDuration(30))
        assertEquals(PlayDuration(2, 15), playDuration(2 * 3600 + 15 * 60 + 10))
        assertTrue(playDuration(59 * 60 + 50).let { it.hours == 1 && it.minutes == 0 })
    }
}
