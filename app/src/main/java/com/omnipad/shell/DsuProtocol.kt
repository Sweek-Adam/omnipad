package com.omnipad.shell

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/** State of one DSU slot (= one player) to send. Sticks ±32767 (up = negative), triggers 0..255. */
data class DsuSlot(
    val slot: Int,
    val connected: Boolean,
    val buttons: Int,
    val lx: Int, val ly: Int, val rx: Int, val ry: Int,
    val lt: Int, val rt: Int,
    val motion: Motion?,
    val timestampUs: Long,
)

sealed class DsuRequest {
    object Version : DsuRequest()
    data class Ports(val slots: List<Int>) : DsuRequest()
    /** flags: 0 = all slots, 1 = the given slot (2 = by MAC, treated as all). */
    data class PadData(val flags: Int, val slot: Int) : DsuRequest()
}

/**
 * Cemuhook "DSU" protocol (UDP), server side. Header: "DSUS", version 1001, length (size - 16),
 * CRC32 computed with the CRC field at 0, server id; then the message type.
 */
object DsuProtocol {
    const val VERSION = 1001
    const val TYPE_VERSION = 0x100000
    const val TYPE_PORTS = 0x100001
    const val TYPE_DATA = 0x100002

    fun versionResponse(serverId: Int): ByteArray =
        packet(serverId, TYPE_VERSION, 2) { it.putShort(VERSION.toShort()) }

    fun portInfo(serverId: Int, s: DsuSlot): ByteArray =
        packet(serverId, TYPE_PORTS, 12) { b -> shared(b, s); b.put(0) }

    fun padData(serverId: Int, s: DsuSlot, packetNumber: Int): ByteArray = packet(serverId, TYPE_DATA, 80) { b ->
        shared(b, s)
        b.put(if (s.connected) 1 else 0)
        b.putInt(packetNumber)
        fun on(bit: Int) = s.buttons and bit != 0
        var b1 = 0
        if (on(Btn.MINUS)) b1 = b1 or 0x01            // Share
        if (on(Btn.LS)) b1 = b1 or 0x02
        if (on(Btn.RS)) b1 = b1 or 0x04
        if (on(Btn.PLUS)) b1 = b1 or 0x08             // Options
        if (on(Btn.UP)) b1 = b1 or 0x10
        if (on(Btn.RIGHT)) b1 = b1 or 0x20
        if (on(Btn.DOWN)) b1 = b1 or 0x40
        if (on(Btn.LEFT)) b1 = b1 or 0x80
        var b2 = 0
        val l2 = on(Btn.ZL) || s.lt > 128
        val r2 = on(Btn.ZR) || s.rt > 128
        if (l2) b2 = b2 or 0x01
        if (r2) b2 = b2 or 0x02
        if (on(Btn.L)) b2 = b2 or 0x04
        if (on(Btn.R)) b2 = b2 or 0x08
        if (on(Btn.X)) b2 = b2 or 0x10                // triangle = top
        if (on(Btn.A)) b2 = b2 or 0x20                // circle = right
        if (on(Btn.B)) b2 = b2 or 0x40                // cross = bottom
        if (on(Btn.Y)) b2 = b2 or 0x80                // square = left
        b.put(b1.toByte()); b.put(b2.toByte())
        b.put(if (on(Btn.HOME)) 1 else 0)
        b.put(if (on(Btn.CAPTURE)) 1 else 0)          // touchpad click
        b.put(axis(s.lx)); b.put(axis(-s.ly)); b.put(axis(s.rx)); b.put(axis(-s.ry))
        fun a(x: Boolean): Byte = if (x) 0xFF.toByte() else 0
        b.put(a(on(Btn.LEFT))); b.put(a(on(Btn.DOWN))); b.put(a(on(Btn.RIGHT))); b.put(a(on(Btn.UP)))
        b.put(a(on(Btn.Y))); b.put(a(on(Btn.B))); b.put(a(on(Btn.A))); b.put(a(on(Btn.X)))
        b.put(a(on(Btn.R))); b.put(a(on(Btn.L)))
        b.put(trigger(s.rt, r2)); b.put(trigger(s.lt, l2))
        repeat(12) { b.put(0) }                       // two touch points, inactive
        b.putLong(s.timestampUs)
        val m = s.motion?.let { toDsu(it) }
        b.putFloat(m?.ax ?: 0f); b.putFloat(m?.ay ?: 0f); b.putFloat(m?.az ?: 0f)
        b.putFloat(m?.gx ?: 0f); b.putFloat(m?.gy ?: 0f); b.putFloat(m?.gz ?: 0f) // pitch, yaw, roll
    }

    /**
     * hid-playstation frame → DSU convention. Confirmed: lying flat must read accel Y = -1 g (Dolphin maps
     * "Accel Up" to -Y). Other signs are kept as-is until checked in an emulator (single place to adjust).
     */
    fun toDsu(m: Motion): Motion = m.copy(ay = -m.ay)

    /** Client packet → request, or null when truncated, not "DSUC", or the CRC is wrong. */
    fun parseRequest(p: ByteArray): DsuRequest? {
        if (p.size < 20 || String(p, 0, 4, Charsets.US_ASCII) != "DSUC") return null
        val b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN)
        val crc = b.getInt(8)
        val copy = p.copyOf(); for (i in 8..11) copy[i] = 0
        if (CRC32().apply { update(copy) }.value.toInt() != crc) return null
        return when (b.getInt(16)) {
            TYPE_VERSION -> DsuRequest.Version
            TYPE_PORTS -> {
                if (p.size < 24) return null
                val n = b.getInt(20).coerceIn(0, 4)
                if (p.size < 24 + n) return null
                DsuRequest.Ports((0 until n).map { p[24 + it].toInt() and 0xFF })
            }
            TYPE_DATA -> if (p.size < 22) null else DsuRequest.PadData(p[20].toInt() and 0xFF, p[21].toInt() and 0xFF)
            else -> null
        }
    }

    private fun shared(b: ByteBuffer, s: DsuSlot) {
        b.put(s.slot.toByte())
        b.put(if (s.connected) 2 else 0)              // slot state
        b.put(if (s.connected) 2 else 0)              // model: full gyro
        b.put(if (s.connected) 2 else 0)              // connection: Bluetooth
        b.put(byteArrayOf(0, 0, 0, 0, 0, (s.slot + 1).toByte())) // MAC (fake, per slot)
        b.put(if (s.connected) 0x05 else 0)           // battery: full
    }

    private fun axis(v: Int): Byte = (128 + v.coerceIn(-32767, 32767) * 127 / 32767).toByte()
    private fun trigger(v: Int, pressed: Boolean): Byte = (if (v >= 0) v.coerceIn(0, 255) else if (pressed) 255 else 0).toByte()

    private fun packet(serverId: Int, type: Int, payload: Int, body: (ByteBuffer) -> Unit): ByteArray {
        val size = 20 + payload
        val b = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        b.put("DSUS".toByteArray(Charsets.US_ASCII)).putShort(VERSION.toShort()).putShort((size - 16).toShort())
            .putInt(0).putInt(serverId).putInt(type)
        body(b)
        val a = b.array()
        val crc = CRC32().apply { update(a) }.value.toInt()
        ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN).putInt(8, crc)
        return a
    }
}
