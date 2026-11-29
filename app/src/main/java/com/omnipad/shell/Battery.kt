package com.omnipad.shell

private val curve = listOf(3300 to 0, 3600 to 10, 3700 to 30, 3800 to 55, 3900 to 75, 4000 to 88, 4100 to 96, 4200 to 100)

/** Joy-Con 2 battery voltage (mV) → percent, Li-ion discharge curve, clamped to 0..100. */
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
