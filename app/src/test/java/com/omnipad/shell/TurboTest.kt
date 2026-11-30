package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurboTest {
    @Test
    fun alternates_pressedThenReleased() {
        // 10 presses per second: 50 ms pressed, 50 ms released.
        assertEquals(
            listOf(true, false, true, false, true),
            listOf(0L, 50L, 100L, 150L, 200L).map { turboPressed(it, 10) },
        )
    }

    @Test
    fun periodEdges() {
        assertTrue(turboPressed(49, 10))
        assertFalse(turboPressed(50, 10))
        assertFalse(turboPressed(99, 10))
        assertTrue(turboPressed(100, 10))
    }

    @Test
    fun rate_setsThePeriod() {
        assertTrue(turboPressed(99, 5))
        assertFalse(turboPressed(100, 5))
        assertTrue(turboPressed(200, 5))
        assertTrue(turboPressed(33, 15))
        assertFalse(turboPressed(34, 15))
        assertTrue(turboPressed(67, 15))
    }

    @Test
    fun noRate_staysPressed() {
        assertTrue(turboPressed(50, 0))
    }
}
