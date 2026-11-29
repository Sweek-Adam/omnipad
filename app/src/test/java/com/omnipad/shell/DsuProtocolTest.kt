package com.omnipad.shell

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DsuProtocolTest {
    private fun le(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private fun slot(buttons: Int = 0, lx: Int = 0, ly: Int = 0, m: Motion? = null, connected: Boolean = true) =
        DsuSlot(0, connected, buttons, lx, ly, 0, 0, 0, 0, m, 1234L)

    @Test fun header_hasMagicVersionLengthCrc() {
        val p = DsuProtocol.padData(42, slot(), 7)
        assertEquals("DSUS", String(p, 0, 4))
        assertEquals(1001, le(p).getShort(4).toInt())
        assertEquals(p.size - 16, le(p).getShort(6).toInt())
        val copy = p.copyOf(); for (i in 8..11) copy[i] = 0
        val crc = CRC32().apply { update(copy) }.value.toInt()
        assertEquals(crc, le(p).getInt(8))
        assertEquals(42, le(p).getInt(12))
        assertEquals(0x100002, le(p).getInt(16))
    }

    @Test fun padData_is100Bytes() = assertEquals(100, DsuProtocol.padData(1, slot(), 0).size)

    @Test fun padData_encodesButtonsAndSticks() {
        val p = DsuProtocol.padData(1, slot(buttons = Btn.B or Btn.UP or Btn.PLUS, lx = 32767, ly = -32767), 0)
        assertTrue(p[37].toInt() and 0x40 != 0) // cross = bottom button (Btn.B)
        assertTrue(p[36].toInt() and 0x10 != 0) // D-pad up
        assertTrue(p[36].toInt() and 0x08 != 0) // Options = +
        assertEquals(255, p[40].toInt() and 0xFF) // LX right
        assertEquals(255, p[41].toInt() and 0xFF) // LY up
    }

    @Test fun padData_encodesMotion() {
        val p = DsuProtocol.padData(1, slot(m = Motion(0f, 0f, 1f, 0f, 0f, 90f)), 0)
        assertEquals(1234L, le(p).getLong(68))
        assertEquals(1f, le(p).getFloat(84), 1e-6f)  // accel Z (unchanged)
        assertEquals(90f, le(p).getFloat(96), 1e-6f) // roll
    }

    @Test fun emptySlot_isDisconnected() {
        val p = DsuProtocol.portInfo(1, slot(connected = false))
        assertEquals(32, p.size)
        assertEquals(0, p[21].toInt()) // slot state: not connected
    }

    private fun client(type: Int, body: ByteArray): ByteArray {
        val b = ByteBuffer.allocate(20 + body.size).order(ByteOrder.LITTLE_ENDIAN)
        b.put("DSUC".toByteArray()).putShort(1001).putShort((4 + body.size).toShort()).putInt(0).putInt(9).putInt(type).put(body)
        val a = b.array()
        val crc = CRC32().apply { update(a) }.value.toInt()
        ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN).putInt(8, crc)
        return a
    }

    @Test fun parseRequest_ports() {
        val body = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).putInt(2).put(0).put(3).array()
        assertEquals(DsuRequest.Ports(listOf(0, 3)), DsuProtocol.parseRequest(client(0x100001, body)))
    }

    @Test fun parseRequest_padData() {
        assertEquals(DsuRequest.PadData(1, 2), DsuProtocol.parseRequest(client(0x100002, byteArrayOf(1, 2, 0, 0, 0, 0, 0, 0))))
    }

    @Test fun badCrc_isRejected() {
        val p = client(0x100000, ByteArray(0)); p[8] = (p[8] + 1).toByte()
        assertNull(DsuProtocol.parseRequest(p))
    }

    @Test fun truncated_isRejected() = assertNull(DsuProtocol.parseRequest(ByteArray(10)))

    @Test fun flatPad_accelYIsMinus1g() {
        // hid-playstation frame: lying flat reads +1 g on Y; DSU clients (Dolphin "Accel Up" = -Y) expect -1 g.
        val p = DsuProtocol.padData(1, slot(m = Motion(0f, 1f, 0f, 0f, 0f, 0f)), 0)
        assertEquals(-1f, le(p).getFloat(80), 1e-6f)
    }
}
