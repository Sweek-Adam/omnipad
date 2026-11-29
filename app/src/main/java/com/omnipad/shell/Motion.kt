package com.omnipad.shell

import kotlin.math.roundToLong

/** One motion sample in physical units: acceleration in g, rotation speed in degrees per second. */
data class Motion(val ax: Float, val ay: Float, val az: Float, val gx: Float, val gy: Float, val gz: Float)

/** Encodes motion like a DualSense under hid-playstation (what Android's 054c:0ce6 / 057e:2009 layouts expect). */
object MotionEncoder {
    const val ACCEL_RES = 8192          // per g
    const val ACCEL_RANGE = 4 * ACCEL_RES
    const val GYRO_RES = 1024           // per deg/s
    const val GYRO_RANGE = 2048 * GYRO_RES

    /** Values for ABS_X, ABS_Y, ABS_Z (accel) then ABS_RX, ABS_RY, ABS_RZ (gyro), clamped to the declared ranges. */
    fun toEvents(m: Motion): IntArray {
        fun enc(v: Float, res: Int, range: Int) = (v.toDouble() * res).roundToLong().coerceIn(-range.toLong(), range.toLong()).toInt()
        return intArrayOf(
            enc(m.ax, ACCEL_RES, ACCEL_RANGE), enc(m.ay, ACCEL_RES, ACCEL_RANGE), enc(m.az, ACCEL_RES, ACCEL_RANGE),
            enc(m.gx, GYRO_RES, GYRO_RANGE), enc(m.gy, GYRO_RES, GYRO_RANGE), enc(m.gz, GYRO_RES, GYRO_RANGE),
        )
    }
}

/** Converts raw evdev sensor values (ABS_X..ABS_RZ) with each axis' declared resolution. Resolution 0 → 0. */
fun motionFromEvdev(values: IntArray, res: IntArray): Motion {
    fun v(i: Int) = if (res[i] == 0) 0f else values[i].toFloat() / res[i]
    return Motion(v(0), v(1), v(2), v(3), v(4), v(5))
}
