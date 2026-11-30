package com.omnipad.shell

import kotlin.math.roundToInt

/**
 * Measured centre and travel of one stick (values in the source's ±32767 scale). [apply] re-centres and stretches
 * each half-axis separately so the real extremes reach full scale.
 */
data class StickCal(val cx: Int, val cy: Int, val minX: Int, val maxX: Int, val minY: Int, val maxY: Int) {
    fun apply(x: Int, y: Int): Pair<Int, Int> {
        fun axis(v: Int, c: Int, lo: Int, hi: Int): Int {
            val d = v - c
            val span = if (d >= 0) hi - c else c - lo
            if (span < MIN_SPAN) return v
            return (d.toDouble() / span * 32767).roundToInt().coerceIn(-32767, 32767)
        }
        return axis(x, cx, minX, maxX) to axis(y, cy, minY, maxY)
    }

    fun serialize() = "$cx,$cy,$minX,$maxX,$minY,$maxY"

    companion object {
        /** A half-axis must move at least this far from the centre to be trusted. */
        const val MIN_SPAN = 8000

        /** Centre = mean of the resting samples; range = extremes reached while circling. Null if barely moved. */
        fun fromSamples(rest: List<Pair<Int, Int>>, circle: List<Pair<Int, Int>>): StickCal? {
            if (rest.isEmpty() || circle.isEmpty()) return null
            val cx = rest.map { it.first }.average().roundToInt()
            val cy = rest.map { it.second }.average().roundToInt()
            val c = StickCal(cx, cy, circle.minOf { it.first }, circle.maxOf { it.first }, circle.minOf { it.second }, circle.maxOf { it.second })
            val spans = listOf(c.maxX - cx, cx - c.minX, c.maxY - cy, cy - c.minY)
            return if (spans.all { it >= MIN_SPAN }) c else null
        }

        fun parse(text: String): StickCal? {
            val v = text.split(',').map { it.trim().toIntOrNull() ?: return null }
            return if (v.size == 6) StickCal(v[0], v[1], v[2], v[3], v[4], v[5]) else null
        }
    }
}

/** Saved stick calibrations per "type.stick" ("jc2L.L", "jc2R.R", "pad.L", "pad.R"…). Text: "jc2L.L=cx,cy,…;…". */
class StickCals(val cals: Map<String, StickCal>) {
    fun forKey(key: String): StickCal? = cals[key]

    fun serialize(): String = cals.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value.serialize()}" }

    companion object {
        fun parse(text: String): StickCals = StickCals(
            text.split(';').mapNotNull { e ->
                val k = e.substringBefore('=', "").trim()
                val v = StickCal.parse(e.substringAfter('=', ""))
                if (k.isEmpty() || v == null) null else k to v
            }.toMap(),
        )
    }
}
