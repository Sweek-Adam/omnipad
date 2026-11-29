package com.omnipad.shell

/** Physical frame of a motion source; [orient] brings every source to the DualSense frame. */
enum class MotionFrame { JOYCON_LEFT, JOYCON_RIGHT, DUALSENSE }

/**
 * Re-orients a sample to the DualSense frame used by hid-playstation.
 * The Joy-Con tables are the single place to adjust after hardware checks (plan 02, task 6).
 */
fun orient(m: Motion, frame: MotionFrame): Motion = when (frame) {
    MotionFrame.DUALSENSE -> m
    MotionFrame.JOYCON_RIGHT -> m
    MotionFrame.JOYCON_LEFT -> m
}

/** Picks which source drives the gyro: right Joy-Con (like the Switch) > full controller > left Joy-Con. */
class MotionSelector {
    private val latest = LinkedHashMap<String, Motion>()

    @Synchronized fun update(key: String, m: Motion) { latest[key] = m }
    @Synchronized fun remove(key: String) { latest.remove(key) }

    @Synchronized
    fun current(): Motion? {
        latest.entries.firstOrNull { it.key.startsWith("R:") }?.let { return it.value }
        latest.entries.firstOrNull { it.key.startsWith("F:") }?.let { return it.value }
        return latest.entries.firstOrNull { it.key.startsWith("L:") }?.value
    }

    /** Key of the source [current] uses, or null. */
    @Synchronized
    fun currentKey(): String? =
        latest.keys.firstOrNull { it.startsWith("R:") } ?: latest.keys.firstOrNull { it.startsWith("F:") }
            ?: latest.keys.firstOrNull { it.startsWith("L:") }
}

/**
 * Removes the gyro drift measured while the controller lies still.
 * [startRecenter] averages the next [SAMPLES] samples; the result becomes the new bias only if the
 * rotation stayed within [STILL_DPS] on every axis, otherwise the previous bias is kept.
 */
class GyroBias {
    private var bx = 0f; private var by = 0f; private var bz = 0f
    private var collecting = 0
    private val sum = FloatArray(3)
    private val min = FloatArray(3)
    private val max = FloatArray(3)

    @Synchronized
    fun startRecenter() {
        collecting = SAMPLES
        sum.fill(0f); min.fill(Float.MAX_VALUE); max.fill(-Float.MAX_VALUE)
    }

    @Synchronized
    fun feed(m: Motion): Motion {
        if (collecting > 0) {
            val g = floatArrayOf(m.gx, m.gy, m.gz)
            for (i in 0..2) { sum[i] += g[i]; min[i] = minOf(min[i], g[i]); max[i] = maxOf(max[i], g[i]) }
            if (--collecting == 0 && (0..2).all { max[it] - min[it] < STILL_DPS }) {
                bx = sum[0] / SAMPLES; by = sum[1] / SAMPLES; bz = sum[2] / SAMPLES
            }
        }
        return m.copy(gx = m.gx - bx, gy = m.gy - by, gz = m.gz - bz)
    }

    companion object {
        const val SAMPLES = 100
        const val STILL_DPS = 3f
    }
}
