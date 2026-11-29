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
