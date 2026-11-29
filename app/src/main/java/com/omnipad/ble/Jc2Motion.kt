package com.omnipad.ble

import com.omnipad.shell.Motion

/**
 * Motion data in a Joy-Con 2 input packet (community docs): accelerometer int16 × 3 at 0x30
 * (4096 = 1 g), gyroscope int16 × 3 at 0x36 (48000 = 360 deg/s). Raw sensor axes, not re-oriented.
 */
object Jc2Motion {
    private const val ACCEL_PER_G = 4096f
    private const val GYRO_PER_DPS = 48000f / 360f

    fun parse(p: ByteArray): Motion? {
        if (p.size < 0x3C) return null
        fun i16(off: Int) = ((p[off].toInt() and 0xFF) or (p[off + 1].toInt() shl 8)).toShort().toFloat()
        return Motion(
            i16(0x30) / ACCEL_PER_G, i16(0x32) / ACCEL_PER_G, i16(0x34) / ACCEL_PER_G,
            i16(0x36) / GYRO_PER_DPS, i16(0x38) / GYRO_PER_DPS, i16(0x3A) / GYRO_PER_DPS,
        )
    }
}
