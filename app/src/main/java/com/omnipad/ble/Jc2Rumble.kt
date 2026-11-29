package com.omnipad.ble

/**
 * Joy-Con 2 rumble frame for the per-side vibration characteristic (write without response):
 *   0x00 (report id) · 0x50 | 4-bit sequence · 3 × 5-byte sub-frames (one ~4 ms slice each).
 * A sub-frame packs, little-endian over 40 bits: high freq (10 bits), high amp (10), low freq (10), low amp (10).
 * Format from community reverse engineering (linux-switch2 PROTOCOL.md, joycon2android docs) and the
 * Linux hid-nintendo Switch 2 driver; this is an independent implementation.
 */
object Jc2Rumble {
    private const val HI_FREQ = 0x187
    private const val LO_FREQ = 0x112
    /** Amplitude ceiling used by Linux / SDL (higher values strain the actuator). */
    private const val MAX_AMP = 450

    /** strong drives the low-frequency amplitude, weak the high-frequency one (0..65535 each). */
    fun encode(seq: Int, strong: Int, weak: Int): ByteArray {
        val hiAmp = (weak.coerceIn(0, 0xFFFF).toLong() * MAX_AMP shr 16)
        val loAmp = (strong.coerceIn(0, 0xFFFF).toLong() * MAX_AMP shr 16)
        val v = HI_FREQ.toLong() or (hiAmp shl 10) or (LO_FREQ.toLong() shl 20) or (loAmp shl 30)
        val frame = ByteArray(17)
        frame[0] = 0x00
        frame[1] = (0x50 or (seq and 0x0F)).toByte()
        for (s in 0 until 3) for (i in 0 until 5) frame[2 + s * 5 + i] = (v shr (8 * i)).toByte()
        return frame
    }
}

/**
 * Decides which rumble frame to write next on one Joy-Con 2 (called every ~12 ms).
 * - nothing before the controller is initialised ([ready]);
 * - while vibrating, one frame per call; the sequence only advances when a write succeeded;
 * - on stop, three silent frames (a dropped write must not leave the motor running), then idle.
 */
class Jc2RumbleStream {
    var ready = false
    private var strong = 0
    private var weak = 0
    private var seq = 0
    private var silentLeft = 0

    /** True while frames still have to be written. */
    val active get() = ready && (strong > 0 || weak > 0 || silentLeft > 0)

    fun set(strong: Int, weak: Int) {
        val wasOn = this.strong > 0 || this.weak > 0
        this.strong = strong
        this.weak = weak
        if (strong == 0 && weak == 0 && wasOn) silentLeft = SILENT_FRAMES
    }

    fun nextFrame(): ByteArray? {
        if (!active) return null
        return Jc2Rumble.encode(seq, strong, weak)
    }

    fun onWritten(ok: Boolean) {
        if (!ok) return
        seq = (seq + 1) and 0x0F
        if (strong == 0 && weak == 0 && silentLeft > 0) silentLeft--
    }

    companion object {
        const val SILENT_FRAMES = 3
    }
}
