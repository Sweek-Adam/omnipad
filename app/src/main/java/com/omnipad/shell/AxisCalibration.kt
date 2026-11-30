package com.omnipad.shell

import kotlin.math.abs

/**
 * How a controller's raw sensor axes map to the DualSense frame (X right, Y up out of the buttons, Z toward the
 * player). For each DualSense axis: the raw axis index (0 = x, 1 = y, 2 = z) and a sign. The gyro uses the same
 * mapping, times [gyroSign]. Text form: "+x,+z,-y" (DualSense x, y, z) and ",g-" when the gyro is inverted.
 */
class AxisMap(private val index: IntArray, private val sign: IntArray, private val gyroSign: Int = 1) {

    fun apply(m: Motion): Motion {
        val a = floatArrayOf(m.ax, m.ay, m.az)
        val g = floatArrayOf(m.gx, m.gy, m.gz)
        fun acc(i: Int) = 0f + sign[i] * a[index[i]]
        fun gyr(i: Int) = 0f + sign[i] * gyroSign * g[index[i]]
        return Motion(acc(0), acc(1), acc(2), gyr(0), gyr(1), gyr(2))
    }

    fun serialize(): String =
        (0..2).joinToString(",") { (if (sign[it] > 0) "+" else "-") + "xyz"[index[it]] } + if (gyroSign < 0) ",g-" else ""

    companion object {
        val IDENTITY = AxisMap(intArrayOf(0, 1, 2), intArrayOf(1, 1, 1))
        /** Measured on hardware for the right Joy-Con 2 (flat = raw +Z, standing = raw +Y, right side up = raw +X). */
        val JOYCON2 = AxisMap(intArrayOf(0, 2, 1), intArrayOf(1, 1, -1))
        /** Calibrated in the app (2026-11-30) on Adam's Joy-Con 1, left and right alike: "-y,+z,-x". */
        val JOYCON1 = AxisMap(intArrayOf(1, 2, 0), intArrayOf(-1, 1, -1))

        /** "+x,+z,-y[,g-]" → map, or null when invalid (unknown token or an axis used twice). */
        fun parse(text: String): AxisMap? {
            val parts = text.split(',').map { it.trim() }
            if (parts.size !in 3..4) return null
            val idx = IntArray(3); val sg = IntArray(3)
            for (i in 0..2) {
                val p = parts[i]
                if (p.length != 2 || p[0] !in "+-" || p[1] !in "xyz") return null
                sg[i] = if (p[0] == '+') 1 else -1
                idx[i] = "xyz".indexOf(p[1])
            }
            if (idx.toSet().size != 3) return null
            val gyro = when (parts.getOrNull(3)) { null, "g+" -> 1; "g-" -> -1; else -> return null }
            return AxisMap(idx, sg, gyro)
        }
    }
}

sealed class CalibrationResult {
    data class Ok(val map: AxisMap) : CalibrationResult()
    /** Two poses put gravity on the same raw axis (a pose was wrong or skipped). */
    object SameAxis : CalibrationResult()
    /** The poses describe a mirror image (usually the side pose on the wrong side). */
    object Mirror : CalibrationResult()
    /** The controller was not still enough / gravity not clear in a pose. */
    object Unclear : CalibrationResult()
    /** No clear left turn in the last step. */
    object NoRotation : CalibrationResult()
}

/**
 * Works out the axis mapping from the raw (un-oriented) averages of the calibration steps:
 * [flat] buttons up → DualSense +Y, [standing] buttons toward the player → -Z, [rightSideUp] → +X,
 * [turnLeft] a left turn lying flat, whose yaw must come out positive (otherwise the gyro is inverted).
 */
fun calibrateAxes(flat: Motion, standing: Motion, rightSideUp: Motion, turnLeft: Motion): CalibrationResult {
    fun dominant(m: Motion): Pair<Int, Int>? {
        val a = floatArrayOf(m.ax, m.ay, m.az)
        val i = (0..2).maxBy { abs(a[it]) }
        if (abs(a[i]) < 0.6f) return null
        return i to (if (a[i] > 0) 1 else -1)
    }
    val (iy, sy) = dominant(flat) ?: return CalibrationResult.Unclear
    val (iz, s2) = dominant(standing) ?: return CalibrationResult.Unclear
    val (ix, sx) = dominant(rightSideUp) ?: return CalibrationResult.Unclear
    val index = intArrayOf(ix, iy, iz)
    val sign = intArrayOf(sx, sy, -s2)
    if (index.toSet().size != 3) return CalibrationResult.SameAxis
    // Determinant of the signed permutation: +1 for a rotation, -1 for a mirror.
    fun e(i: Int) = IntArray(3).also { it[index[i]] = sign[i] }
    val r0 = e(0); val r1 = e(1); val r2 = e(2)
    val det = r0[0] * (r1[1] * r2[2] - r1[2] * r2[1]) - r0[1] * (r1[0] * r2[2] - r1[2] * r2[0]) +
        r0[2] * (r1[0] * r2[1] - r1[1] * r2[0])
    if (det < 0) return CalibrationResult.Mirror
    val g = floatArrayOf(turnLeft.gx, turnLeft.gy, turnLeft.gz)
    val yaw = sy * g[iy]
    if (abs(yaw) < 20f) return CalibrationResult.NoRotation
    return CalibrationResult.Ok(AxisMap(index, sign, if (yaw > 0) 1 else -1))
}

/** Saved orientations per controller type ("jc2R", "jc2L", "jc1R", "jc1L", "pad"). Text: "jc2R=+x,+z,-y;pad=…". */
class MotionAxes(val maps: Map<String, AxisMap>) {
    fun forType(type: String): AxisMap = maps[type] ?: when (type) {
        "jc2R", "jc2L" -> AxisMap.JOYCON2
        "jc1R", "jc1L" -> AxisMap.JOYCON1
        else -> AxisMap.IDENTITY
    }

    fun serialize(): String = maps.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value.serialize()}" }

    override fun equals(other: Any?) = other is MotionAxes && serialize() == other.serialize()
    override fun hashCode() = serialize().hashCode()

    companion object {
        /** Unreadable entries are skipped (their type keeps its default). */
        fun parse(text: String): MotionAxes = MotionAxes(
            text.split(';').mapNotNull { e ->
                val k = e.substringBefore('=', "").trim()
                val v = AxisMap.parse(e.substringAfter('=', ""))
                if (k.isEmpty() || v == null) null else k to v
            }.toMap(),
        )

        /** Controller type of a motion source key. */
        fun typeOf(key: String): String = when {
            key.startsWith("R:") && key.contains("jc2") -> "jc2R"
            key.startsWith("L:") && key.contains("jc2") -> "jc2L"
            key.startsWith("R:") -> "jc1R"
            key.startsWith("L:") -> "jc1L"
            else -> "pad"
        }
    }
}

private val KNOWN_FAMILIES = setOf("playstation", "xbox", "stadia", "nintendo")

/**
 * Calibration type of a source: Joy-Con by side and generation ("jc2L"…), known families by model
 * ("playstation-054c-0ce6": a DualSense and a DualShock 4 differ), other controllers by device (their Bluetooth
 * address, else their model). Never holds ';', '=' or '.', the separators of the saved calibrations.
 */
fun calibrationType(key: String, family: String, vendor: Int, product: Int, uniq: String): String {
    if (key.startsWith("L:") || key.startsWith("R:")) return MotionAxes.typeOf(key)
    val model = "%04x-%04x".format(vendor, product)
    if (family in KNOWN_FAMILIES) return "$family-$model"
    val id = uniq.lowercase().filter { it.isLetterOrDigit() }
    return if (id.isNotEmpty()) "other-$id" else "other-$model"
}

/** Readable name of each calibration type (the controller's own name), saved beside the calibrations. */
class CalibrationLabels(val labels: Map<String, String>) {
    fun serialize(): String = labels.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${clean(it.value)}" }

    companion object {
        private fun clean(s: String) = s.replace(';', ' ').replace('=', ' ')

        fun parse(text: String): CalibrationLabels = CalibrationLabels(
            text.split(';').mapNotNull { e ->
                val k = e.substringBefore('=', "").trim()
                if (k.isEmpty()) null else k to e.substringAfter('=')
            }.toMap(),
        )
    }
}
