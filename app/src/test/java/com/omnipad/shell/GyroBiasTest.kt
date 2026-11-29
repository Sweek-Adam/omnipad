package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class GyroBiasTest {
    private fun still(gz: Float) = Motion(0f, 0f, 1f, 0.5f, -0.5f, gz)

    @Test
    fun stillSamples_setBias() {
        val b = GyroBias()
        b.startRecenter()
        repeat(100) { b.feed(still(2f)) }
        val out = b.feed(still(2f))
        assertEquals(0f, out.gz, 1e-4f)
        assertEquals(0f, out.gx, 1e-4f)
        assertEquals(1f, out.az, 1e-4f) // acceleration untouched
    }

    @Test
    fun movingSamples_keepOldBias() {
        val b = GyroBias()
        b.startRecenter()
        repeat(100) { b.feed(still(2f)) }          // bias gz = 2
        b.startRecenter()
        repeat(100) { i -> b.feed(still(if (i % 2 == 0) 50f else -50f)) } // moving
        assertEquals(8f, b.feed(still(10f)).gz, 1e-4f)
    }
}
