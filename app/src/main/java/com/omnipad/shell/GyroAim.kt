package com.omnipad.shell

import kotlin.math.abs
import kotlin.math.roundToInt

/** Below this rotation speed (deg/s) the gyro is treated as still: kills the residual drift. */
const val GYRO_AIM_DEADZONE_DPS = 1.5f

/** Rotation speed (deg/s) giving a full stick deflection at sensitivity 5. */
private const val FULL_AT_SENSITIVITY_5_DPS = 100.0

/**
 * Right stick deflection for gyro aim, from the motion in the DualSense frame (deg/s):
 * [yawDps] (gy, positive = left turn) → X, a left turn pushes the stick left;
 * [pitchDps] (gx, positive = top of the controller going up) → Y, top up pushes the stick up (negative).
 * Linear, [sensitivity] 1..10 (5: 100 deg/s = full deflection), each axis clamped to ±32767.
 */
fun gyroToStick(pitchDps: Float, yawDps: Float, sensitivity: Int): Pair<Int, Int> {
    val gain = 32767.0 / FULL_AT_SENSITIVITY_5_DPS * sensitivity.coerceIn(1, 10) / 5.0
    fun axis(dps: Float): Int {
        if (abs(dps) < GYRO_AIM_DEADZONE_DPS) return 0
        return (-dps * gain).coerceIn(-32767.0, 32767.0).roundToInt()
    }
    return axis(yawDps) to axis(pitchDps)
}
