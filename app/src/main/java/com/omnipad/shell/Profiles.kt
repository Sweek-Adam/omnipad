package com.omnipad.shell

import java.io.File
import java.util.zip.GZIPInputStream

/** Logical Joy-Con buttons, shared by the Switch 1 (evdev) and Switch 2 (BLE) sources. */
object Btn {
    const val A = 1 shl 0
    const val B = 1 shl 1
    const val X = 1 shl 2
    const val Y = 1 shl 3
    const val L = 1 shl 4
    const val R = 1 shl 5
    const val ZL = 1 shl 6
    const val ZR = 1 shl 7
    const val MINUS = 1 shl 8
    const val PLUS = 1 shl 9
    const val HOME = 1 shl 10
    const val CAPTURE = 1 shl 11
    const val LS = 1 shl 12
    const val RS = 1 shl 13
    const val UP = 1 shl 14
    const val DOWN = 1 shl 15
    const val LEFT = 1 shl 16
    const val RIGHT = 1 shl 17
    const val SL = 1 shl 18
    const val SR = 1 shl 19
    const val C = 1 shl 20

    fun describe(mask: Int): String {
        val names = listOf(
            A to "A", B to "B", X to "X", Y to "Y", L to "L", R to "R", ZL to "ZL", ZR to "ZR",
            MINUS to "-", PLUS to "+", HOME to "Home", CAPTURE to "Capture", LS to "LS", RS to "RS",
            UP to "↑", DOWN to "↓", LEFT to "←", RIGHT to "→", SL to "SL", SR to "SR", C to "C",
        )
        return names.filter { mask and it.first != 0 }.joinToString(" ") { it.second }
    }
}

/** Linux input event codes (linux/input-event-codes.h). */
object Codes {
    const val BTN_SOUTH = 0x130
    const val BTN_EAST = 0x131
    const val BTN_C = 0x132
    const val BTN_NORTH = 0x133
    const val BTN_WEST = 0x134
    const val BTN_Z = 0x135
    const val BTN_TL = 0x136
    const val BTN_TR = 0x137
    const val BTN_TL2 = 0x138
    const val BTN_TR2 = 0x139
    const val BTN_SELECT = 0x13a
    const val BTN_START = 0x13b
    const val BTN_MODE = 0x13c
    const val BTN_THUMBL = 0x13d
    const val BTN_THUMBR = 0x13e
    const val BTN_DPAD_UP = 0x220
    const val BTN_DPAD_DOWN = 0x221
    const val BTN_DPAD_LEFT = 0x222
    const val BTN_DPAD_RIGHT = 0x223
    const val KEY_RECORD = 167
    const val BTN_TRIGGER_HAPPY1 = 0x2c0
    const val BTN_TRIGGER_HAPPY2 = 0x2c1

    const val ABS_X = 0x00
    const val ABS_Y = 0x01
    const val ABS_Z = 0x02
    const val ABS_RX = 0x03
    const val ABS_RY = 0x04
    const val ABS_RZ = 0x05
    const val ABS_HAT0X = 0x10
    const val ABS_HAT0Y = 0x11

    const val BUS_USB = 0x03
    /** Neither USB nor Bluetooth: Android treats the device as internal (bound to the built-in display). */
    const val BUS_VIRTUAL = 0x06

    // Mouse
    const val BTN_LEFT = 0x110
    const val BTN_RIGHT = 0x111
    const val BTN_MIDDLE = 0x112
    const val REL_X = 0x00
    const val REL_Y = 0x01
    const val REL_HWHEEL = 0x06
    const val REL_WHEEL = 0x08

    // Touchpad
    const val BTN_TOOL_FINGER = 0x145
    const val BTN_TOUCH = 0x14a
    const val BTN_TOOL_DOUBLETAP = 0x14d
    const val ABS_MT_SLOT = 0x2f
    const val ABS_MT_POSITION_X = 0x35
    const val ABS_MT_POSITION_Y = 0x36
    const val ABS_MT_TRACKING_ID = 0x39
    const val INPUT_PROP_ACCELEROMETER = 0x06
    const val EV_MSC = 0x04
    const val MSC_TIMESTAMP = 0x05
    const val INPUT_PROP_POINTER = 0x00
    const val INPUT_PROP_BUTTONPAD = 0x02
    /** Touchscreen: touches land where they are on the display. */
    const val INPUT_PROP_DIRECT = 0x01
}

/**
 * What the virtual controller looks like to Android.
 *
 * Android picks /system/usr/keylayout/Vendor_XXXX_Product_YYYY.kl from the vendor/product id,
 * so every code below is chosen to match that layout file (checked against AOSP main).
 * Face buttons are keyed by *position* on the Joy-Con: south = B, east = A, west = Y, north = X.
 */
data class Profile(
    val id: Int,
    val label: String,
    val deviceName: String,
    val vendor: Int,
    val product: Int,
    val south: Int, val east: Int, val west: Int, val north: Int,
    val l1: Int, val r1: Int,
    /** Digital ZL/ZR key codes, -1 if the layout only uses analog triggers. */
    val l2: Int, val r2: Int,
    val select: Int, val start: Int, val home: Int, val capture: Int,
    val thumbL: Int, val thumbR: Int,
    val rightX: Int, val rightY: Int,
    /** Analog trigger axes, -1 if none. */
    val leftTrigger: Int, val rightTrigger: Int,
) {
    fun keyCodes(): IntArray = listOf(
        south, east, west, north, l1, r1, l2, r2, select, start, home, capture, thumbL, thumbR,
    ).filter { it >= 0 }.distinct().toIntArray()

    companion object {
        const val XBOX = 0
        const val DUALSENSE = 1
        const val SWITCH_PRO = 2

        // Vendor_045e_Product_0b12.kl (Xbox Series X|S controller)
        private val xbox = Profile(
            XBOX, "Xbox", "Xbox Wireless Controller", 0x045e, 0x0b12,
            south = 304, east = 305, west = 307, north = 308,
            l1 = 310, r1 = 311, l2 = -1, r2 = -1,
            select = 314, start = 315, home = 316, capture = Codes.KEY_RECORD,
            thumbL = 317, thumbR = 318,
            rightX = Codes.ABS_RX, rightY = Codes.ABS_RY,
            leftTrigger = Codes.ABS_Z, rightTrigger = Codes.ABS_RZ,
        )

        // Vendor_054c_Product_0ce6.kl (kernel with CONFIG_HID_PLAYSTATION)
        private val dualSense = Profile(
            DUALSENSE, "DualSense", "Sony Interactive Entertainment DualSense Wireless Controller",
            0x054c, 0x0ce6,
            south = 0x130, east = 0x131, west = 0x134, north = 0x133,
            l1 = 0x136, r1 = 0x137, l2 = 0x138, r2 = 0x139,
            select = 0x13a, start = 0x13b, home = 0x13c, capture = -1,
            thumbL = 0x13d, thumbR = 0x13e,
            rightX = Codes.ABS_RX, rightY = Codes.ABS_RY,
            leftTrigger = Codes.ABS_Z, rightTrigger = Codes.ABS_RZ,
        )

        // Vendor_054c_Product_0ce6_fallback.kl (kernel without CONFIG_HID_PLAYSTATION)
        private val dualSenseFallback = dualSense.copy(
            south = 305, east = 306, west = 304, north = 307,
            l1 = 308, r1 = 309, l2 = 310, r2 = 311,
            select = 312, start = 313, home = 316, capture = 317,
            thumbL = 314, thumbR = 315,
            rightX = Codes.ABS_Z, rightY = Codes.ABS_RZ,
            leftTrigger = Codes.ABS_RX, rightTrigger = Codes.ABS_RY,
        )

        // Vendor_057e_Product_2009.kl (Switch Pro Controller, hid-nintendo codes)
        // As on a real Pro Controller, Home sends Android's HOME key and Capture sends BUTTON_MODE.
        private val switchPro = Profile(
            SWITCH_PRO, "Switch Pro", "Nintendo Switch Pro Controller", 0x057e, 0x2009,
            south = 0x130, east = 0x131, west = 0x134, north = 0x133,
            l1 = 0x136, r1 = 0x137, l2 = 0x138, r2 = 0x139,
            select = 0x13a, start = 0x13b, home = 0x13c, capture = 0x135,
            thumbL = 0x13d, thumbR = 0x13e,
            rightX = Codes.ABS_RX, rightY = Codes.ABS_RY,
            leftTrigger = -1, rightTrigger = -1,
        )

        fun forId(id: Int): Profile = when (id) {
            DUALSENSE -> if (kernelHasConfig("CONFIG_HID_PLAYSTATION")) dualSense else dualSenseFallback
            SWITCH_PRO -> switchPro
            else -> xbox
        }

        /** Same source Android uses to resolve `requires_kernel_config` in .kl files. Defaults to true (GKI). */
        fun kernelHasConfig(name: String): Boolean = try {
            GZIPInputStream(File("/proc/config.gz").inputStream()).bufferedReader().useLines { lines ->
                lines.any { it.startsWith("$name=y") || it.startsWith("$name=m") }
            }
        } catch (_: Exception) {
            true
        }
    }
}
