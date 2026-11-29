package com.omnipad.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class Jc2RumbleTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun frame_is17Bytes_withReportIdAndSequence() {
        val f = Jc2Rumble.encode(seq = 3, strong = 0, weak = 0)
        assertEquals(17, f.size)
        assertEquals(0x00, f[0].toInt())
        assertEquals(0x53, f[1].toInt() and 0xFF)
    }

    @Test
    fun fullStrong_setsLowAmplitude_inAllThreeSubframes() {
        val f = Jc2Rumble.encode(seq = 0, strong = 65535, weak = 0)
        val sub = bytes(0x87, 0x01, 0x20, 0x51, 0x70) // low amp 449 = 65535 * 450 >> 16
        for (i in 0 until 3) assertArrayEquals(sub, f.copyOfRange(2 + i * 5, 7 + i * 5))
    }

    @Test
    fun fullWeak_setsHighAmplitude() {
        val f = Jc2Rumble.encode(seq = 0, strong = 0, weak = 65535)
        assertArrayEquals(bytes(0x87, 0x05, 0x27, 0x11, 0x00), f.copyOfRange(2, 7)) // high amp 449
    }

    @Test
    fun silence_keepsFrequencies_zeroAmplitude() {
        val f = Jc2Rumble.encode(seq = 0, strong = 0, weak = 0)
        assertArrayEquals(bytes(0x87, 0x01, 0x20, 0x11, 0x00), f.copyOfRange(2, 7))
    }

    @Test
    fun sequence_wrapsAt16() {
        assertEquals(0x50, Jc2Rumble.encode(seq = 16, strong = 0, weak = 0)[1].toInt() and 0xFF)
    }
}
