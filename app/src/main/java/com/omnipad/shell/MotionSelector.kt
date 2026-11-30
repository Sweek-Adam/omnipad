package com.omnipad.shell

/** Physical frame of a motion source; [orient] brings every source to the DualSense frame. */
enum class MotionFrame { JOYCON_LEFT, JOYCON_RIGHT, JOYCON2_LEFT, JOYCON2_RIGHT, DUALSENSE }

/**
 * Re-orients a sample to the DualSense frame used by hid-playstation.
 * The Joy-Con tables are the single place to adjust after hardware checks (plan 02, task 6).
 */
fun orient(m: Motion, frame: MotionFrame): Motion = when (frame) {
    MotionFrame.DUALSENSE -> m
    // Switch 1 Joy-Cons (hid-nintendo IMU node): not measured yet.
    MotionFrame.JOYCON_RIGHT -> m
    MotionFrame.JOYCON_LEFT -> m
    // Switch 2 right Joy-Con, measured on hardware: lying flat (buttons up) reads gravity on raw +Z, standing
    // (buttons toward the player, R up) on +Y, rail up on -X. DualSense frame = (raw X, raw Z, -raw Y);
    // a proper rotation, so the gyro follows the same mapping.
    MotionFrame.JOYCON2_RIGHT -> Motion(m.ax, m.az, 0f - m.ay, m.gx, m.gz, 0f - m.gy)
    // Left Joy-Con 2: not measured yet; assumed to share the right one's sensor orientation.
    MotionFrame.JOYCON2_LEFT -> Motion(m.ax, m.az, 0f - m.ay, m.gx, m.gz, 0f - m.gy)
}

/**
 * Picks which source drives the gyro: right Joy-Con (like the Switch) > full controller > left Joy-Con.
 * A source silent for more than [STALE_MS] is ignored (lost link, frozen sensor, late sample after a disconnect).
 */
class MotionSelector(private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val latest = LinkedHashMap<String, Pair<Motion, Long>>()

    @Synchronized fun update(key: String, m: Motion) { latest[key] = m to clockMs() }
    @Synchronized fun remove(key: String) { latest.remove(key) }

    @Synchronized
    fun current(): Motion? = currentKey()?.let { latest[it]?.first }

    /** Key of the source [current] uses, or null. */
    @Synchronized
    fun currentKey(): String? {
        val now = clockMs()
        val fresh = latest.filter { now - it.value.second <= STALE_MS }.keys
        return fresh.firstOrNull { it.startsWith("R:") } ?: fresh.firstOrNull { it.startsWith("F:") }
            ?: fresh.firstOrNull { it.startsWith("L:") }
    }

    companion object {
        const val STALE_MS = 300L
    }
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

    /** Drift removed now [x, y, z], to carry it to the pad of the next start. */
    @Synchronized
    fun bias(): FloatArray = floatArrayOf(bx, by, bz)

    @Synchronized
    fun setBias(b: FloatArray) {
        if (b.size < 3) return
        bx = b[0]; by = b[1]; bz = b[2]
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
