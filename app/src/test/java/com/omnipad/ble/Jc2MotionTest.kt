package com.omnipad.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Jc2MotionTest {
    private fun le16(b: ByteArray, off: Int, v: Int) { b[off] = v.toByte(); b[off + 1] = (v shr 8).toByte() }

    @Test
    fun parsesOffsets() {
        val p = ByteArray(64)
        le16(p, 0x34, 4096)   // accel Z = 1 g
        le16(p, 0x3A, 12000)  // gyro Z = 12000 * 360 / 48000 = 90 deg/s
        le16(p, 0x30, -2048)  // accel X = -0.5 g
        val m = Jc2Motion.parse(p)!!
        assertEquals(1f, m.az, 1e-4f)
        assertEquals(90f, m.gz, 1e-3f)
        assertEquals(-0.5f, m.ax, 1e-4f)
    }

    @Test
    fun shortPacket_isNull() {
        assertNull(Jc2Motion.parse(ByteArray(0x3B)))
    }
}
