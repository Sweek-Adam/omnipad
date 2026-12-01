package com.omnipad.shell

import kotlin.math.hypot

/**
 * Stick drift: a stick left alone that stays off-centre. Flagged when its deflection is beyond the dead zone
 * ([deadzonePct], at least [MIN_PCT]) but small (at most [MAX_FRACTION]: holding a stick far out is play, not drift),
 * stays within [STILL_FRACTION] of where it started, with no button pressed, for more than [DELAY_MS].
 * Values in -32767..32767, [t] in ms.
 */
class DriftDetector(var deadzonePct: Int) {
    private var since = -1L
    private var startX = 0
    private var startY = 0

    fun feed(t: Long, x: Int, y: Int, buttons: Int): Boolean {
        val m = hypot(x.toDouble(), y.toDouble()) / 32767
        val low = maxOf(deadzonePct, MIN_PCT) / 100.0
        if (buttons != 0 || m <= low || m > MAX_FRACTION) { since = -1; return false }
        if (since < 0 || hypot((x - startX).toDouble(), (y - startY).toDouble()) / 32767 > STILL_FRACTION) {
            since = t; startX = x; startY = y
            return false
        }
        return t - since > DELAY_MS
    }

    companion object {
        const val DELAY_MS = 2000L
        const val MIN_PCT = 3
        const val MAX_FRACTION = 0.30
        const val STILL_FRACTION = 0.02
    }
}
