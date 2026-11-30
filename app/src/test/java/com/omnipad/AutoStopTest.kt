package com.omnipad

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoStopTest {
    private val min = 60_000L

    @Test
    fun off_neverStops() {
        assertFalse(shouldAutoStop(0, lastPlayerSeenMs = 0, nowMs = 1000 * min))
    }

    @Test
    fun beforeDelay_keepsRunning() {
        assertFalse(shouldAutoStop(2, lastPlayerSeenMs = 10 * min, nowMs = 12 * min - 1))
    }

    @Test
    fun afterDelay_stops() {
        assertTrue(shouldAutoStop(2, lastPlayerSeenMs = 10 * min, nowMs = 12 * min))
        assertTrue(shouldAutoStop(5, lastPlayerSeenMs = 10 * min, nowMs = 20 * min))
    }

    @Test
    fun playerBack_resetsTheDelay() {
        // The service moves lastPlayerSeen forward while a player is present.
        assertFalse(shouldAutoStop(10, lastPlayerSeenMs = 30 * min, nowMs = 31 * min))
    }
}
