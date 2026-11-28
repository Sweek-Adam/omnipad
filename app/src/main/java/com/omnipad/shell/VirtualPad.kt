package com.omnipad.shell

import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * State reported by one source: a Joy-Con half (only its own stick is used), or a full controller.
 * Sticks are in -32767..32767 (up = negative), triggers in 0..255 (-1 = no analog trigger).
 */
data class PadInput(
    val connected: Boolean = false,
    val buttons: Int = 0,
    val lx: Int = 0, val ly: Int = 0,
    val rx: Int = 0, val ry: Int = 0,
    val lt: Int = -1, val rt: Int = -1,
    /** Relative finger motion for the touchpad (Joy-Con 2 optical sensor), consumed on each update. */
    val touchDx: Int = 0, val touchDy: Int = 0,
)

/**
 * Merges every source and feeds a uinput device that impersonates the chosen [Profile].
 * With the DualSense profile a second uinput device mimics the DualSense touchpad.
 */
class VirtualPad(private val profile: Profile, private val nintendoLayout: Boolean) {
    private var fd = -1
    private var touchFd = -1
    private val sources = HashMap<String, PadInput>() // "L:jc1:/dev/input/event5", "R:jc2", "F:pad:/dev/input/event9"
    private val lastKeys = HashMap<Int, Int>()
    private val lastAxes = HashMap<Int, Int>()

    // Touchpad state
    private var touching = false
    private var trackingId = 0
    private var fingerOffX = 0.0
    private var fingerOffY = 0.0
    private var lastTouch = IntArray(0)

    val hasTouchpad get() = touchFd >= 0

    @Synchronized
    fun open(): Int {
        val axes = ArrayList<Int>()
        fun axis(code: Int, min: Int, max: Int, fuzz: Int, flat: Int) {
            axes += listOf(code, min, max, fuzz, flat)
        }
        axis(Codes.ABS_X, -32768, 32767, 16, 1024)
        axis(Codes.ABS_Y, -32768, 32767, 16, 1024)
        axis(profile.rightX, -32768, 32767, 16, 1024)
        axis(profile.rightY, -32768, 32767, 16, 1024)
        if (profile.leftTrigger >= 0) axis(profile.leftTrigger, 0, 255, 0, 0)
        if (profile.rightTrigger >= 0) axis(profile.rightTrigger, 0, 255, 0, 0)
        axis(Codes.ABS_HAT0X, -1, 1, 0, 0)
        axis(Codes.ABS_HAT0Y, -1, 1, 0, 0)

        fd = Native.uinputCreate(
            profile.deviceName, Codes.BUS_USB, profile.vendor, profile.product, 0x0111,
            profile.keyCodes(), axes.toIntArray(), IntArray(0), Native.OUR_PHYS,
        )
        if (fd >= 0 && profile.id == Profile.DUALSENSE) openTouchpad()
        return fd
    }

    /** Same shape as the touchpad node hid-playstation creates for a real DualSense. */
    private fun openTouchpad() {
        val axes = intArrayOf(
            Codes.ABS_X, 0, TP_W - 1, 0, 0,
            Codes.ABS_Y, 0, TP_H - 1, 0, 0,
            Codes.ABS_MT_SLOT, 0, 1, 0, 0,
            Codes.ABS_MT_TRACKING_ID, 0, 65535, 0, 0,
            Codes.ABS_MT_POSITION_X, 0, TP_W - 1, 0, 0,
            Codes.ABS_MT_POSITION_Y, 0, TP_H - 1, 0, 0,
        )
        val keys = intArrayOf(Codes.BTN_LEFT, Codes.BTN_TOUCH, Codes.BTN_TOOL_FINGER, Codes.BTN_TOOL_DOUBLETAP)
        val props = intArrayOf(Codes.INPUT_PROP_POINTER, Codes.INPUT_PROP_BUTTONPAD)
        touchFd = Native.uinputCreate(
            profile.deviceName + " Touchpad", Codes.BUS_USB, profile.vendor, profile.product, 0x0111,
            keys, axes, props, Native.OUR_PHYS,
        )
    }

    @Synchronized
    fun close() {
        if (fd >= 0) Native.uinputDestroy(fd)
        if (touchFd >= 0) Native.uinputDestroy(touchFd)
        fd = -1
        touchFd = -1
    }

    @Synchronized
    fun update(key: String, state: PadInput?) {
        if (state == null || !state.connected) sources.remove(key) else sources[key] = state
        flush(state?.touchDx ?: 0, state?.touchDy ?: 0)
    }

    @Synchronized
    fun snapshot(): Map<String, PadInput> = HashMap(sources)

    private fun flush(touchDx: Int, touchDy: Int) {
        if (fd < 0) return
        var b = 0
        var lx = 0; var ly = 0; var rx = 0; var ry = 0
        var lt = 0; var rt = 0
        for (s in sources.values) {
            b = b or s.buttons
            if (hypot(s.lx.toDouble(), s.ly.toDouble()) > hypot(lx.toDouble(), ly.toDouble())) { lx = s.lx; ly = s.ly }
            if (hypot(s.rx.toDouble(), s.ry.toDouble()) > hypot(rx.toDouble(), ry.toDouble())) { rx = s.rx; ry = s.ry }
            lt = maxOf(lt, s.lt); rt = maxOf(rt, s.rt)
        }
        fun on(bit: Int) = if (b and bit != 0) 1 else 0
        // Digital ZL/ZR (Joy-Cons) count as fully pressed analog triggers, and vice versa.
        if (on(Btn.ZL) == 1) lt = 255
        if (on(Btn.ZR) == 1) rt = 255
        if (lt > 128) b = b or Btn.ZL
        if (rt > 128) b = b or Btn.ZR

        // Touchpad: hold C (Joy-Con 2) or SR to put a finger down; Capture clicks the pad.
        val touchMode = hasTouchpad && (on(Btn.C) == 1 || on(Btn.SR) == 1)
        val click = hasTouchpad && on(Btn.CAPTURE) == 1
        if (hasTouchpad) {
            updateTouchpad(touchMode, click, rx, ry, touchDx, touchDy)
            if (touchMode) { rx = 0; ry = 0 } // the right stick drives the finger, not the camera
        }

        val keys = HashMap<Int, Int>()
        fun key(code: Int, value: Int) {
            if (code >= 0) keys[code] = maxOf(keys[code] ?: 0, value)
        }
        // Positional by default (bottom button = Xbox A / Cross). "Nintendo layout" maps by label.
        if (nintendoLayout) {
            key(profile.south, on(Btn.A)); key(profile.east, on(Btn.B))
            key(profile.west, on(Btn.X)); key(profile.north, on(Btn.Y))
        } else {
            key(profile.south, on(Btn.B)); key(profile.east, on(Btn.A))
            key(profile.west, on(Btn.Y)); key(profile.north, on(Btn.X))
        }
        key(profile.l1, on(Btn.L)); key(profile.r1, on(Btn.R))
        key(profile.l2, on(Btn.ZL)); key(profile.r2, on(Btn.ZR))
        key(profile.select, on(Btn.MINUS)); key(profile.start, on(Btn.PLUS))
        key(profile.home, on(Btn.HOME))
        if (!hasTouchpad) key(profile.capture, on(Btn.CAPTURE))
        key(profile.thumbL, on(Btn.LS)); key(profile.thumbR, on(Btn.RS))

        val axes = HashMap<Int, Int>()
        val (dlx, dly) = deadzone(lx, ly)
        val (drx, dry) = deadzone(rx, ry)
        axes[Codes.ABS_X] = dlx; axes[Codes.ABS_Y] = dly
        axes[profile.rightX] = drx; axes[profile.rightY] = dry
        if (profile.leftTrigger >= 0) axes[profile.leftTrigger] = lt.coerceIn(0, 255)
        if (profile.rightTrigger >= 0) axes[profile.rightTrigger] = rt.coerceIn(0, 255)
        axes[Codes.ABS_HAT0X] = on(Btn.RIGHT) - on(Btn.LEFT)
        axes[Codes.ABS_HAT0Y] = on(Btn.DOWN) - on(Btn.UP)

        val events = ArrayList<Int>()
        for ((code, v) in keys) if (lastKeys[code] != v) { events += listOf(Native.EV_KEY, code, v); lastKeys[code] = v }
        for ((code, v) in axes) if (lastAxes[code] != v) { events += listOf(Native.EV_ABS, code, v); lastAxes[code] = v }
        if (events.isNotEmpty()) Native.uinputEmit(fd, events.toIntArray())
    }

    /**
     * One finger on slot 0. Its position = pad centre + right stick (absolute) + optical sensor
     * motion accumulated since the finger went down.
     */
    private fun updateTouchpad(touchMode: Boolean, click: Boolean, rx: Int, ry: Int, dx: Int, dy: Int) {
        val down = touchMode || click
        if (down && !touching) {
            touching = true
            trackingId = (trackingId + 1) and 0xFFFF
            fingerOffX = 0.0; fingerOffY = 0.0
        }
        if (!down && !touching) return

        val ev = ArrayList<Int>()
        if (down) {
            fingerOffX = (fingerOffX + dx * OPTICAL_SCALE).coerceIn(-TP_W / 2.0, TP_W / 2.0)
            fingerOffY = (fingerOffY + dy * OPTICAL_SCALE).coerceIn(-TP_H / 2.0, TP_H / 2.0)
            val x = (TP_W / 2 + rx / 32767.0 * (TP_W / 2) + fingerOffX).roundToInt().coerceIn(0, TP_W - 1)
            val y = (TP_H / 2 + ry / 32767.0 * (TP_H / 2) + fingerOffY).roundToInt().coerceIn(0, TP_H - 1)
            val state = intArrayOf(x, y, if (click) 1 else 0)
            if (state.contentEquals(lastTouch)) return
            ev += listOf(Native.EV_ABS, Codes.ABS_MT_SLOT, 0)
            ev += listOf(Native.EV_ABS, Codes.ABS_MT_TRACKING_ID, trackingId)
            ev += listOf(Native.EV_ABS, Codes.ABS_MT_POSITION_X, x, Native.EV_ABS, Codes.ABS_MT_POSITION_Y, y)
            ev += listOf(Native.EV_KEY, Codes.BTN_TOUCH, 1, Native.EV_KEY, Codes.BTN_TOOL_FINGER, 1)
            ev += listOf(Native.EV_ABS, Codes.ABS_X, x, Native.EV_ABS, Codes.ABS_Y, y)
            ev += listOf(Native.EV_KEY, Codes.BTN_LEFT, if (click) 1 else 0)
            lastTouch = state
        } else {
            touching = false
            lastTouch = IntArray(0)
            ev += listOf(Native.EV_ABS, Codes.ABS_MT_SLOT, 0, Native.EV_ABS, Codes.ABS_MT_TRACKING_ID, -1)
            ev += listOf(Native.EV_KEY, Codes.BTN_TOUCH, 0, Native.EV_KEY, Codes.BTN_TOOL_FINGER, 0)
            ev += listOf(Native.EV_KEY, Codes.BTN_LEFT, 0)
        }
        Native.uinputEmit(touchFd, ev.toIntArray())
    }

    /** Radial dead zone (8 %) with rescaling so the full range is still reachable. */
    private fun deadzone(x: Int, y: Int): Pair<Int, Int> {
        val mag = hypot(x.toDouble(), y.toDouble())
        val dz = 32767 * 0.08
        if (mag < dz) return 0 to 0
        val scale = ((mag - dz) / (32767 - dz)).coerceAtMost(1.0) * 32767 / mag
        fun c(v: Int) = (v * scale).roundToInt().coerceIn(-32767, 32767)
        return c(x) to c(y)
    }

    companion object {
        // DualSense touchpad resolution, as declared by hid-playstation.
        const val TP_W = 1920
        const val TP_H = 1080
        /** Touchpad pixels per optical-sensor count. Untested guess, tune after trying on hardware. */
        const val OPTICAL_SCALE = 1.0
    }
}
