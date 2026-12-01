package com.omnipad.shell

import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Controller → touchscreen ("touch layouts" for touch-only mobile games). Pure logic, shared by the app (editor)
 * and the shell (injection):
 * - the layout model and its text form,
 * - display rotation → natural-orientation touchscreen coordinates,
 * - the per-tick step that turns player 1's logical state into finger down / move / up events, one slot per control.
 */

/** A control that can be placed on the screen. [code] is its name in the saved text. */
enum class TouchControl(val code: String, val button: Int) {
    A("A", Btn.A), B("B", Btn.B), X("X", Btn.X), Y("Y", Btn.Y),
    L("L", Btn.L), R("R", Btn.R), ZL("ZL", Btn.ZL), ZR("ZR", Btn.ZR),
    UP("UP", Btn.UP), DOWN("DOWN", Btn.DOWN), LEFT("LEFT", Btn.LEFT), RIGHT("RIGHT", Btn.RIGHT),
    MINUS("MINUS", Btn.MINUS), PLUS("PLUS", Btn.PLUS),
    /** Virtual joystick: finger at the centre, moved within the radius by the left stick. */
    LEFT_STICK("LS", 0),
    /** Camera drag: finger at the point, moved by the right stick's speed, re-placed at the edge of its area. */
    RIGHT_STICK("RS", 0),
    /** Gyro camera: finger at the point, moved by the controller's rotation, re-placed at the edge of its area. */
    GYRO_CAM("GC", 0);

    val isStick: Boolean get() = this == LEFT_STICK || this == RIGHT_STICK
    /** Has an area (radius): the sticks and the gyro camera. */
    val hasArea: Boolean get() = isStick || this == GYRO_CAM

    companion object {
        fun ofCode(code: String): TouchControl? = entries.firstOrNull { it.code == code }
    }
}

/**
 * One control on the screen. [x], [y] in 0..1 of the screen as shown at edit time (left / top = 0);
 * [radius] (controls with an area) in 0..1 of the screen's shorter side; [activation] (gyro camera only): the
 * button that turns it on while held, 0 = always on (one of [GYRO_CAM_ACTIVATIONS]).
 */
data class TouchPoint(val control: TouchControl, val x: Float, val y: Float, val radius: Float = 0f, val activation: Int = 0)

/** What can turn the gyro camera on: always (0), or while one of these buttons is held. */
val GYRO_CAM_ACTIVATIONS = listOf(0, Btn.ZL, Btn.ZR, Btn.L, Btn.R)

/** The controls of one app, placed on a screenshot taken at display rotation [rotation] (Surface.ROTATION_*, 0..3). */
data class TouchLayout(val rotation: Int, val points: List<TouchPoint>)

/** At most one finger per touchscreen slot. */
const val MAX_TOUCH_POINTS = 10
/** Stick radius of a new marker, in screen fractions. */
const val DEFAULT_STICK_RADIUS = 0.12f

private const val SCALE = 10000

/**
 * "rotation|CODE:x:y[:r]|…" with x, y, r in ten-thousandths (integers: no locale-dependent decimals),
 * e.g. "1|A:8500:7000|LS:2000:7000:1200". No tab, newline or ';' so it fits in [encodeTouchLayouts].
 */
fun encodeTouchLayout(layout: TouchLayout): String = buildString {
    append(layout.rotation.coerceIn(0, 3))
    for (p in layout.points.take(MAX_TOUCH_POINTS)) {
        append('|').append(p.control.code)
            .append(':').append(scaled(p.x)).append(':').append(scaled(p.y))
        if (p.control.hasArea) append(':').append(scaled(p.radius))
        if (p.control == TouchControl.GYRO_CAM && p.activation != 0) append(':').append(p.activation)
    }
}

private fun scaled(v: Float) = (v.coerceIn(0f, 1f) * SCALE).roundToInt()

/**
 * Layout read from [encodeTouchLayout] text; null when the rotation is unreadable. Unreadable points, later
 * duplicates of a control and points beyond [MAX_TOUCH_POINTS] are skipped; a stick without (or with a zero)
 * radius gets [DEFAULT_STICK_RADIUS].
 */
fun decodeTouchLayout(text: String): TouchLayout? {
    val parts = text.trim().split('|')
    val rotation = parts[0].toIntOrNull()?.takeIf { it in 0..3 } ?: return null
    val seen = HashSet<TouchControl>()
    val points = ArrayList<TouchPoint>()
    for (part in parts.drop(1)) {
        if (points.size >= MAX_TOUCH_POINTS) break
        val f = part.split(':')
        if (f.size !in 3..5) continue
        val control = TouchControl.ofCode(f[0]) ?: continue
        // The fifth field: the gyro camera's activation button.
        val activation = if (f.size == 5) {
            if (control != TouchControl.GYRO_CAM) continue
            f[4].toIntOrNull()?.takeIf { it in GYRO_CAM_ACTIVATIONS } ?: continue
        } else 0
        fun frac(s: String) = s.toIntOrNull()?.takeIf { it in 0..SCALE }?.let { it.toFloat() / SCALE }
        val x = frac(f[1]) ?: continue
        val y = frac(f[2]) ?: continue
        val r = if (f.size >= 4) frac(f[3]) ?: continue else 0f
        if (!seen.add(control)) continue
        val radius = if (control.hasArea) r.takeIf { it > 0f } ?: DEFAULT_STICK_RADIUS else 0f
        points += TouchPoint(control, x, y, radius, activation)
    }
    return TouchLayout(rotation, points)
}

private val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*")

/** Layouts by package, one per line: "package<TAB>layout". */
fun encodeTouchLayouts(layouts: Map<String, TouchLayout>): String =
    layouts.entries.joinToString("\n") { (pkg, l) -> pkg + "\t" + encodeTouchLayout(l) }

/** Layouts read from [encodeTouchLayouts] text; unreadable lines and later duplicates of a package are skipped. */
fun decodeTouchLayouts(text: String): Map<String, TouchLayout> {
    val out = LinkedHashMap<String, TouchLayout>()
    for (line in text.lines()) {
        val tab = line.indexOf('\t')
        if (tab <= 0) continue
        val pkg = line.substring(0, tab)
        if (!PACKAGE_NAME.matches(pkg) || pkg in out) continue
        val layout = decodeTouchLayout(line.substring(tab + 1)) ?: continue
        out[pkg] = layout
    }
    return out
}

/** The touchscreen in its natural orientation ([naturalW] x [naturalH] pixels) and the current display [rotation]. */
data class TouchGeometry(val naturalW: Int, val naturalH: Int, val rotation: Int) {
    private val odd get() = rotation and 1 == 1
    /** Size of the screen as currently shown (what the game draws on). */
    val displayW: Int get() = if (odd) naturalH else naturalW
    val displayH: Int get() = if (odd) naturalW else naturalH
}

/** True when the layout was made in the same orientation family (portrait / landscape) as [rotation]. */
fun orientationMatches(layout: TouchLayout, rotation: Int): Boolean = (layout.rotation and 1) == (rotation and 1)

/**
 * Rotation to save a layout with in the editor: the [known] one (saved layout or capture, 0..3), else, when only a
 * screenshot of [imageWidth] x [imageHeight] is there, one of the same parity as its aspect (1 landscape,
 * 0 portrait: [orientationMatches] only compares parity); -1 when neither is known.
 */
fun editorRotation(known: Int, imageWidth: Int, imageHeight: Int): Int = when {
    known >= 0 -> known
    imageWidth <= 0 || imageHeight <= 0 -> -1
    imageWidth > imageHeight -> 1
    else -> 0
}

/**
 * Display pixel ([px], [py] in the current orientation) → touchscreen pixel (natural orientation). Same convention
 * as Android's TouchInputMapper: at ROTATION_90 the logical top-left is the natural top-right.
 */
fun displayToNatural(px: Double, py: Double, g: TouchGeometry): Pair<Int, Int> {
    val w = g.naturalW - 1
    val h = g.naturalH - 1
    val (x, y) = when (g.rotation and 3) {
        1 -> (w - py) to px
        2 -> (w - px) to (h - py)
        3 -> py to (h - px)
        else -> px to py
    }
    return x.roundToInt().coerceIn(0, w) to y.roundToInt().coerceIn(0, h)
}

/** Stick deflection (each axis -32767..32767, up = negative) below which a stick counts as centred. */
const val TOUCH_STICK_ACTIVE = 0.06

/**
 * Finger position of a virtual joystick: [cx], [cy] moved by the stick ([sx], [sy] in -32767..32767), kept within
 * [radius] (all in pixels). Stick up = finger up.
 */
fun stickToFinger(cx: Double, cy: Double, radius: Double, sx: Int, sy: Int): Pair<Double, Double> {
    var nx = sx / 32767.0
    var ny = sy / 32767.0
    val m = hypot(nx, ny)
    if (m > 1.0) { nx /= m; ny /= m }
    return (cx + nx * radius) to (cy + ny * radius)
}

/** Camera drag speed at full deflection, in screen shorter sides per second. */
const val CAMERA_SPEED = 0.8

/** One camera drag step: the finger moves by the stick's speed for [dt] seconds; false once it left its area. */
fun cameraStep(
    pos: Pair<Double, Double>, anchor: Pair<Double, Double>, radius: Double, sx: Int, sy: Int, speedPx: Double, dt: Double,
): Pair<Pair<Double, Double>, Boolean> {
    val nx = pos.first + sx / 32767.0 * speedPx * dt
    val ny = pos.second + sy / 32767.0 * speedPx * dt
    val inside = hypot(nx - anchor.first, ny - anchor.second) <= radius
    return (nx to ny) to inside
}

/** Gyro camera: rotation (degrees) moving the finger by one screen shorter side, at sensitivity 5. */
const val GYRO_CAM_DEGREES_PER_SIDE = 90.0

/**
 * One gyro camera step: the finger moves with the controller's rotation for [dt] seconds, same directions as gyro
 * aim ([pitchDps] top up → finger up, [yawDps] left turn → finger left), each axis still below
 * [GYRO_AIM_DEADZONE_DPS]. [sensitivity] 1..10 scales it (5: [GYRO_CAM_DEGREES_PER_SIDE] per [sidePx]).
 * Returns the new position and false once it left its area ([radius] around [anchor]).
 */
fun gyroDrag(
    pos: Pair<Double, Double>, anchor: Pair<Double, Double>, radius: Double,
    pitchDps: Float, yawDps: Float, sensitivity: Int, sidePx: Double, dt: Double,
): Pair<Pair<Double, Double>, Boolean> {
    val pxPerDegree = sidePx / GYRO_CAM_DEGREES_PER_SIDE * sensitivity.coerceIn(1, 10) / 5.0
    fun axis(dps: Float) = if (kotlin.math.abs(dps) < GYRO_AIM_DEADZONE_DPS) 0.0 else -dps * pxPerDegree * dt
    val nx = pos.first + axis(yawDps)
    val ny = pos.second + axis(pitchDps)
    return (nx to ny) to (hypot(nx - anchor.first, ny - anchor.second) <= radius)
}

/** One finger change; [x], [y] in natural touchscreen pixels. */
data class TouchEvent(val slot: Int, val kind: Kind, val trackingId: Int = -1, val x: Int = 0, val y: Int = 0) {
    enum class Kind { DOWN, MOVE, UP }
}

/**
 * Turns player 1's logical state into finger events, one slot per point of [layout] (point i = slot i).
 * Buttons: finger down while held. Left stick: down at the centre, then follows the stick within the radius, up
 * when centred. Right stick: down at the point, moved by the stick's speed, lifted at the edge of its area (put back
 * at the point on the next step) and when centred.
 */
class TouchMapper(val layout: TouchLayout) {
    private class Finger {
        var down = false
        var x = 0.0
        var y = 0.0
        var sentX = -1
        var sentY = -1
    }

    private val points = layout.points.take(MAX_TOUCH_POINTS)
    private val fingers = List(points.size) { Finger() }
    private var nextId = 1

    /** True while at least one finger is down. */
    val touching: Boolean get() = fingers.any { it.down }

    /**
     * [gyroPitch], [gyroYaw]: the controller's rotation (deg/s, DualSense frame, drift removed) for the gyro camera,
     * with [gyroSensitivity] 1..10.
     */
    fun step(
        buttons: Int, lx: Int, ly: Int, rx: Int, ry: Int, dt: Double, g: TouchGeometry,
        gyroPitch: Float = 0f, gyroYaw: Float = 0f, gyroSensitivity: Int = 5,
    ): List<TouchEvent> {
        val out = ArrayList<TouchEvent>()
        val dw = g.displayW.toDouble()
        val dh = g.displayH.toDouble()
        val side = minOf(dw, dh)
        for ((i, p) in points.withIndex()) {
            val f = fingers[i]
            val px = p.x * (dw - 1)
            val py = p.y * (dh - 1)
            val r = p.radius * side
            when (p.control) {
                TouchControl.LEFT_STICK -> {
                    if (!active(lx, ly)) { lift(i, f, out); continue }
                    if (!f.down) { place(i, f, px, py, g, out); continue } // first frame: the game sees the centre
                    val (x, y) = stickToFinger(px, py, r, lx, ly)
                    move(i, f, x, y, g, out)
                }
                TouchControl.RIGHT_STICK -> {
                    if (!active(rx, ry)) { lift(i, f, out); continue }
                    if (!f.down) { place(i, f, px, py, g, out); continue }
                    val (pos, inside) = cameraStep(f.x to f.y, px to py, r, rx, ry, CAMERA_SPEED * side, dt)
                    if (inside) move(i, f, pos.first, pos.second, g, out) else lift(i, f, out)
                }
                TouchControl.GYRO_CAM -> {
                    if (p.activation != 0 && buttons and p.activation == 0) { lift(i, f, out); continue }
                    if (!f.down) { place(i, f, px, py, g, out); continue }
                    val (pos, inside) = gyroDrag(f.x to f.y, px to py, r, gyroPitch, gyroYaw, gyroSensitivity, side, dt)
                    if (inside) move(i, f, pos.first, pos.second, g, out) else lift(i, f, out)
                }
                else -> {
                    val held = buttons and p.control.button != 0
                    if (held && !f.down) place(i, f, px, py, g, out) else if (!held) lift(i, f, out)
                }
            }
        }
        return out
    }

    /** Lifts every finger down. */
    fun releaseAll(): List<TouchEvent> {
        val out = ArrayList<TouchEvent>()
        fingers.forEachIndexed { i, f -> lift(i, f, out) }
        return out
    }

    private fun active(x: Int, y: Int) = hypot(x / 32767.0, y / 32767.0) > TOUCH_STICK_ACTIVE

    private fun place(i: Int, f: Finger, x: Double, y: Double, g: TouchGeometry, out: MutableList<TouchEvent>) {
        f.down = true
        f.x = x; f.y = y
        val (nx, ny) = displayToNatural(x, y, g)
        f.sentX = nx; f.sentY = ny
        val id = nextId
        nextId = if (nextId >= 0xFFFF) 1 else nextId + 1
        out += TouchEvent(i, TouchEvent.Kind.DOWN, id, nx, ny)
    }

    private fun move(i: Int, f: Finger, x: Double, y: Double, g: TouchGeometry, out: MutableList<TouchEvent>) {
        f.x = x; f.y = y
        val (nx, ny) = displayToNatural(x, y, g)
        if (nx == f.sentX && ny == f.sentY) return
        f.sentX = nx; f.sentY = ny
        out += TouchEvent(i, TouchEvent.Kind.MOVE, x = nx, y = ny)
    }

    private fun lift(i: Int, f: Finger, out: MutableList<TouchEvent>) {
        if (!f.down) return
        f.down = false
        out += TouchEvent(i, TouchEvent.Kind.UP)
    }
}

/**
 * Evdev events ([type, code, value] triples, one frame) for [events]; BTN_TOUCH follows whether a finger is down
 * after them ([touchingAfter]) when that changed from [touchingBefore]. 10 slots fit the 63-event frame limit.
 */
fun touchEvdev(events: List<TouchEvent>, touchingBefore: Boolean, touchingAfter: Boolean): IntArray {
    val ev = ArrayList<Int>(events.size * 12 + 3)
    for (e in events) {
        ev += listOf(Native.EV_ABS, Codes.ABS_MT_SLOT, e.slot)
        when (e.kind) {
            TouchEvent.Kind.DOWN -> {
                ev += listOf(Native.EV_ABS, Codes.ABS_MT_TRACKING_ID, e.trackingId)
                ev += listOf(Native.EV_ABS, Codes.ABS_MT_POSITION_X, e.x, Native.EV_ABS, Codes.ABS_MT_POSITION_Y, e.y)
            }
            TouchEvent.Kind.MOVE ->
                ev += listOf(Native.EV_ABS, Codes.ABS_MT_POSITION_X, e.x, Native.EV_ABS, Codes.ABS_MT_POSITION_Y, e.y)
            TouchEvent.Kind.UP -> ev += listOf(Native.EV_ABS, Codes.ABS_MT_TRACKING_ID, -1)
        }
    }
    if (touchingBefore != touchingAfter) ev += listOf(Native.EV_KEY, Codes.BTN_TOUCH, if (touchingAfter) 1 else 0)
    return ev.toIntArray()
}
