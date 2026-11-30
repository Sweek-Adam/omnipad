package com.omnipad.shell

/**
 * Raw report value → percent. The Joy-Con 2 field (report 0x05, offset 0x1F) reads about 1/1.19 of its 4.4 V
 * high-voltage cell: a charged Joy-Con settles near 3680-3700 (measured: 3627 / 3602 on Joy-Con the Switch 2 shows
 * as full). Points are a 4.40 V → 3.40 V Li-ion HV discharge curve divided by 1.19.
 */
private val curve = listOf(
    2860 to 0, 2940 to 4, 3025 to 10, 3110 to 20, 3195 to 35, 3280 to 50,
    3360 to 63, 3445 to 75, 3530 to 85, 3615 to 93, 3697 to 100,
)

/** Joy-Con 2 battery field (see [curve]) → percent, clamped to 0..100. */
fun jc2BatteryPercent(mv: Int): Int {
    if (mv <= curve.first().first) return 0
    if (mv >= curve.last().first) return 100
    val i = curve.indexOfFirst { it.first >= mv }
    val (v0, p0) = curve[i - 1]
    val (v1, p1) = curve[i]
    return p0 + (mv - v0) * (p1 - p0) / (v1 - v0)
}

/** Linux power_supply "capacity_level" → approximate percent. */
fun levelToPercent(level: String): Int? = when (level.trim()) {
    "Critical" -> 5
    "Low" -> 20
    "Normal" -> 60
    "High" -> 85
    "Full" -> 100
    else -> null
}

/** Low-battery alert once per controller under [LOW] %, re-armed above [REARM] %. */
class BatteryAlerts {
    private val alerted = HashSet<String>()

    @Synchronized
    fun check(key: String, percent: Int): Boolean {
        if (percent >= REARM) { alerted.remove(key); return false }
        if (percent < LOW && alerted.add(key)) return true
        return false
    }

    companion object {
        const val LOW = 15
        const val REARM = 25
    }
}

/**
 * Steadies a Joy-Con 2 battery reading: moving average over the last [WINDOW] voltage samples,
 * percent rounded down to 5 %, and the shown value only goes up again on a clear rise (charging).
 */
class BatterySmoother {
    private val samples = ArrayDeque<Int>()
    private var shown = -1

    @Synchronized
    fun add(mv: Int): Int {
        samples.addLast(mv)
        while (samples.size > WINDOW) samples.removeFirst()
        val pct = jc2BatteryPercent(samples.sum() / samples.size) / 5 * 5
        shown = if (shown < 0 || pct < shown || pct >= shown + RISE) pct else shown
        return shown
    }

    companion object {
        const val WINDOW = 30
        const val RISE = 10
    }
}
