package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RumbleMixerTest {
    private val m = RumbleMixer()

    @Test
    fun play_returnsMagnitudes() {
        m.upload(1, 40000, 20000, 500)
        m.play(1, 1, 0)
        assertEquals(40000 to 20000, m.current(100))
    }

    @Test
    fun expired_isSilent() {
        m.upload(1, 40000, 20000, 500)
        m.play(1, 1, 0)
        assertEquals(0 to 0, m.current(600))
    }

    @Test
    fun repeatCount_extendsDuration() {
        m.upload(1, 40000, 20000, 500)
        m.play(1, 3, 0)
        assertEquals(40000 to 20000, m.current(1400))
        assertEquals(0 to 0, m.current(1600))
    }

    @Test
    fun zeroLength_isInfinite() {
        m.upload(2, 30000, 0, 0)
        m.play(2, 1, 0)
        assertEquals(30000 to 0, m.current(60_000))
    }

    @Test
    fun max_ofTwo() {
        m.upload(1, 40000, 1000, 0)
        m.upload(2, 10000, 50000, 0)
        m.play(1, 1, 0); m.play(2, 1, 0)
        assertEquals(40000 to 50000, m.current(10))
    }

    @Test
    fun playZero_stopsEffect() {
        m.upload(1, 40000, 20000, 0)
        m.play(1, 1, 0)
        m.play(1, 0, 50)
        assertEquals(0 to 0, m.current(60))
    }

    @Test
    fun stopAll_silences() {
        m.upload(1, 40000, 20000, 0)
        m.play(1, 1, 0)
        m.stopAll()
        assertEquals(0 to 0, m.current(10))
    }

    @Test
    fun gain_scales() {
        m.upload(1, 40000, 20000, 0)
        m.play(1, 1, 0)
        m.setGain(0x8000)
        val (s, w) = m.current(10)
        assertTrue(s in 19900..20100)
        assertTrue(w in 9900..10100)
    }

    @Test
    fun erase_removes() {
        m.upload(1, 40000, 20000, 0)
        m.play(1, 1, 0)
        m.erase(1)
        assertEquals(0 to 0, m.current(10))
    }

    @Test
    fun reUpload_whilePlaying_updatesMagnitude() {
        m.upload(1, 40000, 20000, 0)
        m.play(1, 1, 0)
        m.upload(1, 10000, 5000, 0)
        assertEquals(10000 to 5000, m.current(10))
    }
}
