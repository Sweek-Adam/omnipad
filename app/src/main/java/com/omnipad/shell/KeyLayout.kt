package com.omnipad.shell

import java.io.File

/**
 * Translates a real controller's evdev codes into logical buttons, using the very same
 * /system/usr/keylayout .kl file Android uses for that controller. This way an Xbox, DualSense,
 * DualShock 4, 8BitDo, … is decoded correctly whatever kernel driver handles it
 * (e.g. 0x133 is "X/left" on Xbox but "Triangle/top" on a DualSense).
 *
 * Logical buttons use Nintendo positions: Btn.B = bottom, Btn.A = right, Btn.Y = left, Btn.X = top.
 */
class KeyLayout(val file: String, private val keys: Map<Int, Int>, private val axes: Map<Int, Axis>) {

    enum class Axis { LX, LY, RX, RY, LT, RT, HAT_X, HAT_Y }

    fun button(code: Int): Int = keys[code] ?: 0
    fun axis(code: Int): Axis? = axes[code]

    companion object {
        private const val DIR = "/system/usr/keylayout"

        private val keycodes = mapOf(
            "BUTTON_A" to Btn.B, "BUTTON_B" to Btn.A, "BUTTON_X" to Btn.Y, "BUTTON_Y" to Btn.X,
            "BUTTON_L1" to Btn.L, "BUTTON_R1" to Btn.R, "BUTTON_L2" to Btn.ZL, "BUTTON_R2" to Btn.ZR,
            "BUTTON_SELECT" to Btn.MINUS, "BACK" to Btn.MINUS,
            "BUTTON_START" to Btn.PLUS, "MENU" to Btn.PLUS,
            "BUTTON_MODE" to Btn.HOME, "HOME" to Btn.HOME,
            "BUTTON_THUMBL" to Btn.LS, "BUTTON_THUMBR" to Btn.RS,
            "DPAD_UP" to Btn.UP, "DPAD_DOWN" to Btn.DOWN, "DPAD_LEFT" to Btn.LEFT, "DPAD_RIGHT" to Btn.RIGHT,
            "MEDIA_RECORD" to Btn.CAPTURE, "BUTTON_1" to Btn.CAPTURE,
        )

        private val axisNames = mapOf(
            "X" to Axis.LX, "Y" to Axis.LY, "Z" to Axis.RX, "RZ" to Axis.RY,
            "LTRIGGER" to Axis.LT, "BRAKE" to Axis.LT, "RTRIGGER" to Axis.RT, "GAS" to Axis.RT,
            "HAT_X" to Axis.HAT_X, "HAT_Y" to Axis.HAT_Y,
        )

        /** Which .kl file Android picked for each /dev/input/eventN, read from `dumpsys input`. */
        fun androidChoices(): Map<String, String> {
            val out = HashMap<String, String>()
            try {
                val p = ProcessBuilder("dumpsys", "input").redirectErrorStream(true).start()
                var path: String? = null
                p.inputStream.bufferedReader().forEachLine { raw ->
                    val line = raw.trim()
                    when {
                        line.startsWith("Path: /dev/input/") -> path = line.removePrefix("Path: ").trim()
                        line.startsWith("KeyLayoutFile:") -> {
                            val f = line.removePrefix("KeyLayoutFile:").trim()
                            path?.let { if (f.isNotEmpty()) out[it] = f }
                            path = null
                        }
                    }
                }
                p.waitFor()
            } catch (_: Exception) {
            }
            return out
        }

        /** Same lookup order as Android when `dumpsys` gave nothing. */
        fun resolve(vendor: Int, product: Int, version: Int): String {
            val candidates = listOf(
                "Vendor_%04x_Product_%04x_Version_%04x.kl".format(vendor, product, version),
                "Vendor_%04x_Product_%04x.kl".format(vendor, product),
                "Vendor_%04x_Product_%04x_fallback.kl".format(vendor, product),
            )
            for (c in candidates) {
                val f = File(DIR, c)
                if (f.canRead() && kernelConfigOk(f)) return f.path
            }
            return "$DIR/Generic.kl"
        }

        fun load(path: String): KeyLayout {
            val keys = HashMap<Int, Int>()
            val axes = HashMap<Int, Axis>()
            try {
                File(path).forEachLine { raw ->
                    val t = raw.substringBefore('#').trim().split(Regex("\\s+"))
                    if (t.size < 3) return@forEachLine
                    when (t[0]) {
                        "key" -> if (t[1] != "usage") {
                            val code = parseCode(t[1]) ?: return@forEachLine
                            keycodes[t[2]]?.let { keys[code] = it }
                        }
                        "axis" -> {
                            val code = parseCode(t[1]) ?: return@forEachLine
                            // "axis 0x01 invert Y" / "axis 0x02 split 0x7f LTRIGGER RTRIGGER" → keep the main axis
                            val name = when (t[2]) {
                                "invert" -> t.getOrNull(3)
                                "split" -> t.getOrNull(4)
                                else -> t[2]
                            }
                            axisNames[name]?.let { axes[code] = it }
                        }
                    }
                }
            } catch (_: Exception) {
            }
            return KeyLayout(path, keys, axes)
        }

        private fun parseCode(s: String): Int? =
            if (s.startsWith("0x")) s.drop(2).toIntOrNull(16) else s.toIntOrNull()

        private fun kernelConfigOk(f: File): Boolean {
            val required = f.readLines().firstOrNull { it.trim().startsWith("requires_kernel_config") }
                ?.trim()?.split(Regex("\\s+"))?.getOrNull(1) ?: return true
            return Profile.kernelHasConfig(required)
        }
    }
}
