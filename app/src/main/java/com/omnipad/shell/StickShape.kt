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

/** Dead zone (percent, 0..30) and curve (0..2, see [curveExponent]) of the sticks of one controller model. */
data class StickShapeSetting(val deadzonePct: Int, val curve: Int)

/**
 * Stick settings per calibration type ("jc2R", "playstation-054c-0ce6", "other-<address>"…); a type without its
 * own setting uses the global one. Text: "jc2R=12:1;pad=…".
 */
class StickShapes(val shapes: Map<String, StickShapeSetting>) {
    fun forType(type: String, global: StickShapeSetting): StickShapeSetting = shapes[type] ?: global

    /** The same settings with [type]'s set to [setting] (null = back to the global setting). */
    fun with(type: String, setting: StickShapeSetting?): StickShapes =
        StickShapes(if (setting == null) shapes - type else shapes + (type to setting))

    fun serialize(): String =
        shapes.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value.deadzonePct}:${it.value.curve}" }

    override fun equals(other: Any?) = other is StickShapes && shapes == other.shapes
    override fun hashCode() = shapes.hashCode()

    companion object {
        /** Unreadable or out-of-range entries are skipped (their type keeps the global setting). */
        fun parse(text: String): StickShapes = StickShapes(
            text.split(';').mapNotNull { e ->
                val k = e.substringBefore('=', "").trim()
                val v = e.substringAfter('=', "").split(':')
                val dz = v.getOrNull(0)?.trim()?.toIntOrNull()?.takeIf { it in 0..30 }
                val curve = v.getOrNull(1)?.trim()?.toIntOrNull()?.takeIf { it in 0..2 }
                if (k.isEmpty() || v.size != 2 || dz == null || curve == null) null else k to StickShapeSetting(dz, curve)
            }.toMap(),
        )
    }
}
