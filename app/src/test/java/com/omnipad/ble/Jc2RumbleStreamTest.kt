package com.omnipad.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Jc2RumbleStreamTest {
    private val stream = Jc2RumbleStream()

    @Test
    fun notReady_sendsNothing() {
        stream.set(40000, 0)
        assertNull(stream.nextFrame())
    }

    @Test
    fun active_sendsFrames_withAdvancingSequence() {
        stream.ready = true
        stream.set(40000, 0)
        val a = stream.nextFrame()!!; stream.onWritten(true)
        val b = stream.nextFrame()!!; stream.onWritten(true)
        assertEquals(0x50, a[1].toInt() and 0xFF)
        assertEquals(0x51, b[1].toInt() and 0xFF)
    }

    @Test
    fun failedWrite_doesNotAdvanceSequence() {
        stream.ready = true
        stream.set(40000, 0)
        stream.nextFrame(); stream.onWritten(false)
        assertEquals(0x50, stream.nextFrame()!![1].toInt() and 0xFF)
    }

    @Test
    fun stop_sendsThreeSilentFrames_thenIdles() {
        stream.ready = true
        stream.set(40000, 0)
        stream.nextFrame(); stream.onWritten(true)
        stream.set(0, 0)
        repeat(3) {
            val f = stream.nextFrame()!!; stream.onWritten(true)
            assertTrue(Jc2Rumble.encode(0, 0, 0).copyOfRange(2, 17).contentEquals(f.copyOfRange(2, 17)))
        }
        assertNull(stream.nextFrame())
        assertEquals(false, stream.active)
    }
}
