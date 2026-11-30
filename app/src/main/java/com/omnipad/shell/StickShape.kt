package com.omnipad.shell

import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/** Response exponent of a stick curve setting: 0 linear, 1 soft (1.5), 2 strong (2); unknown → linear. */
fun curveExponent(curve: Int): Double = when (curve) {
    1 -> 1.5
    2 -> 2.0
    else -> 1.0
}

/**
 * Stick sent to the game: radial dead zone of [deadzonePct] % (0..30) rescaled so the full range stays reachable,
 * then the magnitude raised to [exponent] (finer control near the centre), direction kept, clamped to ±32767.
 * (8 %, 1.0) gives exactly the former fixed dead zone.
 */
fun shapeStick(x: Int, y: Int, deadzonePct: Int, exponent: Double): Pair<Int, Int> {
    val dz = 32767 * (deadzonePct.coerceIn(0, 30) / 100.0)
    val m = hypot(x.toDouble(), y.toDouble())
    if (m == 0.0 || m < dz) return 0 to 0
    val n = ((m - dz) / (32767 - dz)).coerceAtMost(1.0)
    val scale = n.pow(exponent) * 32767 / m
    fun c(v: Int) = (v * scale).roundToInt().coerceIn(-32767, 32767)
    return c(x) to c(y)
}
