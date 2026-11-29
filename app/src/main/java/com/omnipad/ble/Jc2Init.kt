package com.omnipad.ble

/** Commands written (500 ms apart) after enabling notifications on a Joy-Con 2; the player LED follows. */
object Jc2Init {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    fun commands(): List<ByteArray> = listOf(
        bytes(0x0C, 0x91, 0x01, 0x02, 0x00, 0x04, 0x00, 0x00, 0xFF, 0x00, 0x00, 0x00),
        bytes(0x0C, 0x91, 0x01, 0x04, 0x00, 0x04, 0x00, 0x00, 0xFF, 0x00, 0x00, 0x00),
        // No "11 91 01 01" here: Linux sends it over USB before rumble, but over BLE it makes the
        // Joy-Con 2 stop reporting and the link drops ~5 s later (supervision timeout, status 8).
    )
}
