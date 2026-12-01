package com.omnipad.shell

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign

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
    /** Relative motion from the Joy-Con 2 optical sensor since the previous update. */
    val touchDx: Int = 0, val touchDy: Int = 0,
)

/**
 * Merges every source and feeds a uinput gamepad that impersonates the chosen [Profile].
 *
 * Pointer control (hold a "mouse" modifier):
 * - Joy-Cons: C or SL → left stick moves the cursor, right stick scrolls; SR → the opposite;
 * - full controllers (Xbox, PS, Stadia…): hold Select/View → left stick cursor, right stick scroll;
 *   a short tap on Select alone still reaches the game;
 * - while the modifier is held: L / R / stick click / Capture = left click, ZL / ZR = right click.
 *
 * [CURSOR_MOUSE] drives a virtual mouse (smooth pointer, any profile).
 * [CURSOR_TOUCHPAD] (DualSense only) drives an emulated DualSense touchpad instead, for games that read it.
 */
class VirtualPad(
    private val profile: Profile,
    private val nintendoLayout: Boolean,
    private val cursorMode: Int,
    private val phys: String = "omnipad/p1",
    private val sink: InputSink = NativeSink,
    private val clockNs: () -> Long = System::nanoTime,
    private val ticker: Boolean = true,
    /** Expose motion sensors (PS5 / Switch Pro profiles only). */
    private val motion: Boolean = false,
    /** Mouse / touchpad and their modifiers (player 1 only). */
    private val withPointer: Boolean = true,
    /** Calibration type of a source, which picks its gyroscope orientation. */
    private val calibrationType: (String) -> String = MotionAxes::typeOf,
) {
    private var motionFd = -1
    private val motionSelector = MotionSelector { clockNs() / 1_000_000 }
    private val gyroBiases = HashMap<String, GyroBias>() // one drift measurement per source
    private var lastMotionKey: String? = null
    private var lastAccel = intArrayOf(0, 0, 0)
    private var lastMotionValue: Motion? = null
    private val rawMotion = HashMap<String, Motion>()

    /** Orientation per controller type (calibrated in the app); defaults match the measured Joy-Con 2. */
    @Volatile var motionAxes = MotionAxes(emptyMap())

    /** Last raw (un-oriented) motion of a source, for the calibration assistant. */
    @Synchronized
    fun rawMotion(key: String): Motion? = rawMotion[key]

    /** Last motion sample sent (oriented, drift removed), for the DSU server; gyro 0 once the source is lost. */
    @Synchronized
    fun lastMotion(): Motion? = lastMotionValue

    private var fd = -1
    private var mouseFd = -1
    private var touchFd = -1
    private val sources = HashMap<String, PadInput>() // "L:jc1:/dev/input/event5", "R:jc2", "F:pad:/dev/input/event9"
    private val lastKeys = HashMap<Int, Int>()
    private val lastAxes = HashMap<Int, Int>()

    // Pointer settings (live adjustable)
    private var maxSpeed = 1500.0   // pixels per second at full stick deflection
    private var curve = 1.8         // response exponent: higher = finer control near the centre

    // Shape of the sticks sent to the game (live adjustable); the pointer keeps deadzone().
    private var stickDeadzonePct = 8
    private var stickExponent = 1.0
    /** Per-model settings (by calibration type of the source giving the stick); others use the global one. */
    private var stickShapes = StickShapes(emptyMap())

    // Turbo (live adjustable): buttons repeated while held, and when each started being held (ms, clockNs).
    private var turboButtons = 0
    private var turboRate = 10
    private val turboSince = HashMap<Int, Long>()

    // Auto-hold (live adjustable): buttons locked by one press, released by the next; turbo wins on a button.
    private var holdButtons = 0
    private val hold = HoldLatch()

    // Macros of this player (live adjustable), and the recording in progress (none = null).
    private val macros = MacroRunner()
    private var recorder: MacroRecorder? = null

    // Gyro aim (live adjustable): the motion of the player's controllers added to the right stick.
    private var gyroAimMode = GYRO_AIM_OFF
    private var gyroAimSensitivity = 5
    /** When (ms, clockNs) the motion sample in [lastMotionValue] arrived; older than [AIM_MAX_AGE_MS] = not aimed. */
    private var lastMotionAtMs = 0L
    /** True when the last flush added gyro aim, so a tick recentres it once the sample is too old. */
    private var aimApplied = false

    // Select used as a "mouse shift" on full controllers
    private class Shift(val downAt: Long, var used: Boolean = false)
    private val shifts = HashMap<String, Shift>()
    private var selectPulseUntil = 0L

    // Pointer state computed by flush(), consumed by pointerStep()
    private var pointerActive = false
    private var cursorX = 0; private var cursorY = 0
    private var scrollX = 0; private var scrollY = 0
    private var leftClick = false
    private var rightClick = false
    private var pendingDx = 0.0
    private var pendingDy = 0.0
    private var lastTick = 0L

    // Mouse accumulators (sub-pixel precision)
    private var accX = 0.0; private var accY = 0.0
    private var accWheel = 0.0; private var accHWheel = 0.0
    private var sentLeft = 0; private var sentRight = 0

    // Touchpad finger
    private var touching = false
    private var trackingId = 0
    private var fx = 0.0
    private var fy = 0.0
    private var lastTouch = IntArray(0)

    @Volatile private var tickerRunning = false

    /** Called (from a background thread) with the rumble the game wants, strong / weak 0..65535. */
    @Volatile var onRumble: ((Int, Int) -> Unit)? = null
    private val rumbleMixer = RumbleMixer()

    @Synchronized
    fun setPointer(speed: Int, sensitivity: Int) {
        maxSpeed = speed.coerceIn(200, 5000).toDouble()
        // sensitivity 1 (precise, slow start) … 10 (reacts strongly to small movements)
        curve = 3.0 - (sensitivity.coerceIn(1, 10) - 1) * (2.0 / 9.0)
    }

    /** Dead zone (percent) and response exponent of the sticks sent to the game; re-sends the sticks at once. */
    @Synchronized
    fun setStickShape(deadzonePct: Int, exponent: Double) {
        if (deadzonePct == stickDeadzonePct && exponent == stickExponent) return
        stickDeadzonePct = deadzonePct
        stickExponent = exponent
        flush(0, 0)
    }

    /** Per-model dead zone and curve; re-sends the sticks at once. */
    @Synchronized
    fun setStickShapes(shapes: StickShapes) {
        if (shapes == stickShapes) return
        stickShapes = shapes
        flush(0, 0)
    }

    /** Dead zone and exponent for the stick given by source [key] (a sideways Joy-Con keeps its own type). */
    private fun shapeFor(key: String?): Pair<Int, Double> {
        if (key == null || stickShapes.shapes.isEmpty()) return stickDeadzonePct to stickExponent
        val s = stickShapes.shapes[calibrationType(key.removePrefix("F:side:"))] ?: return stickDeadzonePct to stickExponent
        return s.deadzonePct to curveExponent(s.curve)
    }

    /** Buttons ([Btn] bits) repeated [rate] times per second while held; 0 turns turbo off. */
    @Synchronized
    fun setTurbo(buttons: Int, rate: Int) {
        if (buttons == turboButtons && rate == turboRate) return
        turboButtons = buttons
        turboRate = rate
        hold.mask = holdButtons and turboButtons.inv()
        flush(0, 0)
    }

    /** This player's macros (played by their trigger, see [MacroRunner]). */
    @Synchronized
    fun setMacros(list: List<Macro>) {
        if (list == macros.macros) return
        macros.macros = list
        flush(0, 0)
    }

    /** Starts recording the buttons pressed on this pad (macros do not play meanwhile). */
    @Synchronized
    fun startRecording() {
        recorder = MacroRecorder()
        flush(0, 0)
    }

    /** Ends the recording: its steps (see [encodeMacroSteps]), "" when nothing was pressed or none was running. */
    @Synchronized
    fun stopRecording(): String {
        val r = recorder ?: return ""
        recorder = null
        return encodeMacroSteps(r.finish(clockNs() / 1_000_000))
    }

    /** Auto-hold buttons ([Btn] bits, 0 = off); a turbo button is never held. */
    @Synchronized
    fun setHold(buttons: Int) {
        if (buttons == holdButtons) return
        holdButtons = buttons
        hold.mask = holdButtons and turboButtons.inv()
        flush(0, 0)
    }

    /** Gyro aim: [mode] GYRO_AIM_OFF / ALWAYS / ZL (while ZL is held), [sensitivity] 1..10; re-sends at once. */
    @Synchronized
    fun setGyroAim(mode: Int, sensitivity: Int) {
        if (mode == gyroAimMode && sensitivity == gyroAimSensitivity) return
        gyroAimMode = mode
        gyroAimSensitivity = sensitivity
        flush(0, 0)
    }

    @Synchronized
    fun open(): Int {
        val axes = ArrayList<Int>()
        fun axis(code: Int, min: Int, max: Int, fuzz: Int, flat: Int) {
            axes += listOf(code, min, max, fuzz, flat, 0)
        }
        axis(Codes.ABS_X, -32768, 32767, 16, 1024)
        axis(Codes.ABS_Y, -32768, 32767, 16, 1024)
        axis(profile.rightX, -32768, 32767, 16, 1024)
        axis(profile.rightY, -32768, 32767, 16, 1024)
        if (profile.leftTrigger >= 0) axis(profile.leftTrigger, 0, 255, 0, 0)
        if (profile.rightTrigger >= 0) axis(profile.rightTrigger, 0, 255, 0, 0)
        axis(Codes.ABS_HAT0X, -1, 1, 0, 0)
        axis(Codes.ABS_HAT0Y, -1, 1, 0, 0)

        fd = sink.create(
            DeviceSpec(
                profile.deviceName, Codes.BUS_USB, profile.vendor, profile.product, 0x0111,
                profile.keyCodes(), axes.toIntArray(), IntArray(0), phys, IntArray(0), ffEffects = FF_EFFECTS,
            ),
        )
        if (fd < 0) return fd
        if (withPointer) {
            if (cursorMode == CURSOR_TOUCHPAD && profile.id == Profile.DUALSENSE) openTouchpad() else openMouse()
        }
        if (motion && (profile.id == Profile.DUALSENSE || profile.id == Profile.SWITCH_PRO)) openMotion()
        if (ticker) { startTicker(); startRumbleThread() }
        return fd
    }

    private fun openMouse() {
        mouseFd = sink.create(
            DeviceSpec(
                "OmniPad Mouse", Codes.BUS_USB, 0x1d6b, 0x0104, 0x0001,
                intArrayOf(Codes.BTN_LEFT, Codes.BTN_RIGHT, Codes.BTN_MIDDLE), IntArray(0), IntArray(0),
                MOUSE_PHYS, intArrayOf(Codes.REL_X, Codes.REL_Y, Codes.REL_WHEEL, Codes.REL_HWHEEL),
            ),
        )
    }

    /**
     * Same shape as the "Motion Sensors" node hid-playstation creates. Same vendor/product/bus/version/phys
     * as the pad, so Android merges it into the pad's InputDevice (InputReader isSubDevice).
     */
    private fun openMotion() {
        val a = MotionEncoder.ACCEL_RANGE
        val g = MotionEncoder.GYRO_RANGE
        val axes = intArrayOf(
            Codes.ABS_X, -a, a, 16, 0, MotionEncoder.ACCEL_RES,
            Codes.ABS_Y, -a, a, 16, 0, MotionEncoder.ACCEL_RES,
            Codes.ABS_Z, -a, a, 16, 0, MotionEncoder.ACCEL_RES,
            Codes.ABS_RX, -g, g, 16, 0, MotionEncoder.GYRO_RES,
            Codes.ABS_RY, -g, g, 16, 0, MotionEncoder.GYRO_RES,
            Codes.ABS_RZ, -g, g, 16, 0, MotionEncoder.GYRO_RES,
        )
        motionFd = sink.create(
            DeviceSpec(
                profile.deviceName + " Motion Sensors", Codes.BUS_USB, profile.vendor, profile.product, 0x0111,
                IntArray(0), axes, intArrayOf(Codes.INPUT_PROP_ACCELEROMETER), phys, IntArray(0),
                msc = intArrayOf(Codes.MSC_TIMESTAMP),
            ),
        )
    }

    /** New motion sample from a source (null = the source went away). Only the chosen source is emitted. */
    @Synchronized
    fun updateMotion(key: String, m: Motion?) {
        if (m == null) { motionSelector.remove(key); rawMotion.remove(key); checkMotionLost(); return }
        rawMotion[key] = m
        motionSelector.update(key, m)
        if (motionSelector.currentKey() != key) return
        lastMotionKey = key
        val oriented = motionAxes.forType(calibrationType(key)).apply(m)
        val corrected = gyroBiases.getOrPut(key) { GyroBias() }.feed(oriented)
        lastMotionValue = corrected // also used by the DSU server, even without a motion node (Xbox profile)
        lastMotionAtMs = clockNs() / 1_000_000
        if (gyroAimMode != GYRO_AIM_OFF) flush(0, 0) // the right stick follows the new rotation speed
        if (motionFd < 0) return
        val v = MotionEncoder.toEvents(corrected)
        lastAccel = intArrayOf(v[0], v[1], v[2])
        emitMotion(v)
    }

    private fun emitMotion(v: IntArray) {
        val codes = intArrayOf(Codes.ABS_X, Codes.ABS_Y, Codes.ABS_Z, Codes.ABS_RX, Codes.ABS_RY, Codes.ABS_RZ)
        val ev = IntArray(6 * 3 + 3)
        for (i in 0 until 6) { ev[i * 3] = Native.EV_ABS; ev[i * 3 + 1] = codes[i]; ev[i * 3 + 2] = v[i] }
        ev[18] = Codes.EV_MSC; ev[19] = Codes.MSC_TIMESTAMP; ev[20] = (clockNs() / 1000).toInt()
        sink.emit(motionFd, ev)
    }

    /** The source that drove the node is gone and none replaces it: stop the rotation once (gyro 0). */
    private fun checkMotionLost() {
        if (lastMotionKey == null || motionSelector.currentKey() != null) return
        lastMotionKey = null
        lastMotionValue = lastMotionValue?.copy(gx = 0f, gy = 0f, gz = 0f)
        if (gyroAimMode != GYRO_AIM_OFF) flush(0, 0) // recentre what gyro aim added
        if (motionFd < 0) return
        emitMotion(intArrayOf(lastAccel[0], lastAccel[1], lastAccel[2], 0, 0, 0))
    }

    /** Gyro drift measured per source, to carry to the pads of the next start. */
    @Synchronized
    fun gyroBiases(): Map<String, FloatArray> = gyroBiases.mapValues { it.value.bias() }

    /** Drift measured by the pads of the previous start (a source keeps its recentre across a restart). */
    @Synchronized
    fun restoreGyroBiases(biases: Map<String, FloatArray>) {
        for ((k, b) in biases) gyroBiases.getOrPut(k) { GyroBias() }.setBias(b)
    }

    /** Measures the drift of the source currently driving the gyro (controller lying still). */
    @Synchronized
    fun recenterGyro() {
        val key = motionSelector.currentKey() ?: return
        gyroBiases.getOrPut(key) { GyroBias() }.startRecenter()
    }

    /** Same shape as the touchpad node hid-playstation creates for a real DualSense. */
    private fun openTouchpad() {
        val axes = intArrayOf(
            Codes.ABS_X, 0, TP_W - 1, 0, 0, 0,
            Codes.ABS_Y, 0, TP_H - 1, 0, 0, 0,
            Codes.ABS_MT_SLOT, 0, 1, 0, 0, 0,
            Codes.ABS_MT_TRACKING_ID, 0, 65535, 0, 0, 0,
            Codes.ABS_MT_POSITION_X, 0, TP_W - 1, 0, 0, 0,
            Codes.ABS_MT_POSITION_Y, 0, TP_H - 1, 0, 0, 0,
        )
        val keys = intArrayOf(Codes.BTN_LEFT, Codes.BTN_TOUCH, Codes.BTN_TOOL_FINGER, Codes.BTN_TOOL_DOUBLETAP)
        val props = intArrayOf(Codes.INPUT_PROP_POINTER, Codes.INPUT_PROP_BUTTONPAD)
        touchFd = sink.create(
            DeviceSpec(
                profile.deviceName + " Touchpad", Codes.BUS_USB, profile.vendor, profile.product, 0x0111,
                keys, axes, props, phys, IntArray(0),
            ),
        )
    }

    /** ~250 Hz: moves the pointer while a stick is held still, ends the short Select pulse. */
    private fun startTicker() {
        tickerRunning = true
        Thread({
            while (tickerRunning) {
                try { Thread.sleep(4) } catch (_: InterruptedException) { break }
                if (tickerRunning) tick()
            }
        }, "virtual-pad-ticker").apply { isDaemon = true; start() }
    }

    private var rumbleThread: Thread? = null
    @Volatile private var closed = false
    private val ffOut = IntArray(5 * 32)

    /** Reads the game's force-feedback requests (10 ms timeout) and reports the resulting rumble. */
    private fun startRumbleThread() {
        val handle = fd
        rumbleThread = Thread({
            while (!closed) {
                try {
                    rumbleStep(handle)
                } catch (t: Throwable) {
                    // Keep answering uploads: a dead loop would block games for 30 s per vibrate call.
                }
            }
        }, "virtual-pad-rumble").apply { isDaemon = true; start() }
    }

    /** End (ms, same clock) of a test-screen rumble, which the polls report instead of the game's rumble. */
    @Volatile private var testUntilMs = 0L

    /** Test screen "Vibration": full rumble for [ms], held against the 10 ms polls, then back to the game's level. */
    fun testRumble(ms: Long) {
        testUntilMs = clockNs() / 1_000_000 + ms
        onRumble?.invoke(0xFFFF, 0xFFFF)
    }

    /** Ends the test rumble now and reports the game's level again (safety net when no poll runs). */
    fun endTestRumble() {
        testUntilMs = 0
        if (closed) return
        val (strong, weak) = rumbleMixer.current(clockNs() / 1_000_000)
        onRumble?.invoke(strong, weak)
    }

    /** One poll of the force-feedback requests; reports the current rumble unless the pad is closed. */
    fun rumbleStep(handle: Int) {
        val n = sink.pollFf(handle, 10, ffOut)
        val now = clockNs() / 1_000_000
        for (i in 0 until n) {
            val r = i * 5
            when (ffOut[r]) {
                Native.FF_UPLOAD -> rumbleMixer.upload(ffOut[r + 1], ffOut[r + 2], ffOut[r + 3], ffOut[r + 4])
                Native.FF_ERASE -> rumbleMixer.erase(ffOut[r + 1])
                Native.FF_PLAY -> rumbleMixer.play(ffOut[r + 1], ffOut[r + 2], now)
                Native.FF_GAIN -> rumbleMixer.setGain(ffOut[r + 2])
            }
        }
        if (closed) return
        val (strong, weak) = if (now < testUntilMs) 0xFFFF to 0xFFFF else rumbleMixer.current(now)
        onRumble?.invoke(strong, weak)
    }

    /** Stops reporting rumble and waits for the rumble thread (call before tearing everything down). */
    fun stopRumble() {
        closed = true
        onRumble = null
        rumbleThread?.let { if (it !== Thread.currentThread()) it.join(500) }
        rumbleThread = null
    }

    /** One ticker step: ends the short Select pulse, alternates held turbo buttons and moves the pointer. */
    @Synchronized
    fun tick() {
        checkMotionLost()
        // A stalled source (no new sample, no input change): what gyro aim added goes back to the centre.
        if (aimApplied && !aimFresh()) flush(0, 0)
        if (selectPulseUntil != 0L && System.currentTimeMillis() >= selectPulseUntil) {
            selectPulseUntil = 0; flush(0, 0)
        } else if (turboSince.isNotEmpty() || macros.playing) {
            flush(0, 0)
        }
        pointerStep(clockNs())
    }

    fun close() {
        stopRumble() // outside the lock: the rumble thread must be able to finish its step
        closeDevices()
    }

    @Synchronized
    private fun closeDevices() {
        tickerRunning = false
        if (fd >= 0) sink.destroy(fd)
        if (mouseFd >= 0) sink.destroy(mouseFd)
        if (touchFd >= 0) sink.destroy(touchFd)
        if (motionFd >= 0) sink.destroy(motionFd)
        motionFd = -1
        fd = -1; mouseFd = -1; touchFd = -1
    }

    /**
     * New state of source [key]. [receivedNs] (clockNs, 0 = not measured): when the input was read, for the
     * processing latency ([latency]) taken once the resulting events are written.
     */
    @Synchronized
    fun update(key: String, state: PadInput?, receivedNs: Long = 0L) {
        val prev = sources[key]
        if (state == null || !state.connected) sources.remove(key) else sources[key] = state
        if (pointerModifiers() && key.startsWith("F:") && !key.startsWith("F:side:")) trackShift(key, prev, state)
        flush(state?.touchDx ?: 0, state?.touchDy ?: 0, receivedNs)
    }

    /** Processing latencies of the inputs this pad wrote (read → uinput write), last samples. */
    private val latencies = LatencyStats()

    /** Recent processing latency of this pad, null when no input came in the last 2 s. */
    @Synchronized
    fun latency(): LatencySummary? = latencies.summary(clockNs())

    private fun recordLatency(receivedNs: Long) {
        if (receivedNs == 0L) return
        val now = clockNs()
        latencies.add(now, now - receivedNs)
    }

    @Synchronized
    fun snapshot(): Map<String, PadInput> = HashMap(sources)

    private var live = IntArray(7)

    /**
     * What the pad currently sends, for the test screen: [logical buttons, lx, ly, rx, ry, lt, rt,
     * ax, ay, az (hundredths of g), gx, gy, gz (hundredths of deg/s)].
     */
    @Synchronized
    fun liveState(): IntArray {
        // A stalled source (no sample for a while) shows no rotation: the gyro camera must not keep sliding.
        val m = lastMotionValue?.let { if (aimFresh()) it else it.copy(gx = 0f, gy = 0f, gz = 0f) }
        fun c(v: Float?) = ((v ?: 0f) * 100).toInt()
        return live.copyOf() + intArrayOf(c(m?.ax), c(m?.ay), c(m?.az), c(m?.gx), c(m?.gy), c(m?.gz))
    }

    private fun trackShift(key: String, prev: PadInput?, now: PadInput?) {
        val was = prev != null && prev.buttons and Btn.MINUS != 0
        val isDown = now != null && now.connected && now.buttons and Btn.MINUS != 0
        val t = System.currentTimeMillis()
        if (!was && isDown) shifts[key] = Shift(t)
        if (was && !isDown) {
            val s = shifts.remove(key)
            // A short tap without using the mouse still reaches the game as Select.
            if (s != null && !s.used && t - s.downAt < 500) selectPulseUntil = t + 80
        }
        if (isDown && now != null) {
            val s = shifts[key] ?: return
            val moved = maxOf(hypot(now.lx.toDouble(), now.ly.toDouble()), hypot(now.rx.toDouble(), now.ry.toDouble())) > STICK_DZ
            if (moved || now.buttons and CLICK_BUTTONS != 0) s.used = true
        }
    }

    private fun flush(touchDx: Int, touchDy: Int, receivedNs: Long = 0L) {
        if (fd < 0) return
        var b = 0
        var lx = 0; var ly = 0; var rx = 0; var ry = 0
        var lKey: String? = null; var rKey: String? = null // sources giving each stick (per-model shape)
        var lt = 0; var rt = 0
        var shiftActive = false
        var sCx = 0; var sCy = 0; var sSx = 0; var sSy = 0
        var shiftButtons = 0
        for ((key, s) in sources) {
            if (shifts.containsKey(key)) {
                // Select held on a full controller: left stick = cursor, right stick = scroll.
                shiftActive = true
                if (mag(s.lx, s.ly) > mag(sCx, sCy)) { sCx = s.lx; sCy = s.ly }
                if (mag(s.rx, s.ry) > mag(sSx, sSy)) { sSx = s.rx; sSy = s.ry }
                shiftButtons = shiftButtons or s.buttons
                b = b or (s.buttons and (Btn.MINUS or CLICK_BUTTONS).inv())
                continue
            }
            b = b or s.buttons
            if (mag(s.lx, s.ly) > mag(lx, ly)) { lx = s.lx; ly = s.ly; lKey = key }
            if (mag(s.rx, s.ry) > mag(rx, ry)) { rx = s.rx; ry = s.ry; rKey = key }
            lt = maxOf(lt, s.lt); rt = maxOf(rt, s.rt)
        }
        if (System.currentTimeMillis() < selectPulseUntil) b = b or Btn.MINUS

        // Joy-Con mouse modifiers
        val leftMod = pointerModifiers() && b and (Btn.C or Btn.SL) != 0
        val rightMod = pointerModifiers() && b and Btn.SR != 0
        var cx = sCx; var cy = sCy; var scx = sSx; var scy = sSy
        if (leftMod) {
            if (mag(lx, ly) > mag(cx, cy)) { cx = lx; cy = ly }
            if (mag(rx, ry) > mag(scx, scy)) { scx = rx; scy = ry }
        } else if (rightMod) {
            if (mag(rx, ry) > mag(cx, cy)) { cx = rx; cy = ry }
            if (mag(lx, ly) > mag(scx, scy)) { scx = lx; scy = ly }
        }
        pointerActive = shiftActive || leftMod || rightMod
        val clickSource = (if (pointerActive) b else 0) or shiftButtons
        leftClick = clickSource and CLICK_BUTTONS != 0
        rightClick = clickSource and (Btn.ZL or Btn.ZR) != 0
        // PS5 profile: Capture has no gamepad equivalent, it clicks the pointer even without modifier.
        if (profile.id == Profile.DUALSENSE && b and Btn.CAPTURE != 0) leftClick = true
        val pressed = b or shiftButtons // what is really down, before the pointer takes its buttons (auto-hold)
        if (pointerActive) {
            // Sticks and click buttons drive the pointer, not the game.
            lx = 0; ly = 0; rx = 0; ry = 0
            b = b and (CLICK_BUTTONS or Btn.ZL or Btn.ZR).inv()
        }
        cursorX = cx; cursorY = cy; scrollX = scx; scrollY = scy
        pendingDx += touchDx * OPTICAL_SCALE * maxSpeed / 1500.0
        pendingDy += touchDy * OPTICAL_SCALE * maxSpeed / 1500.0

        fun on(bit: Int) = if (b and bit != 0) 1 else 0
        // Digital ZL/ZR (Joy-Cons) count as fully pressed analog triggers, and vice versa.
        if (pointerActive) { lt = 0; rt = 0 }
        if (on(Btn.ZL) == 1) lt = 255
        if (on(Btn.ZR) == 1) rt = 255
        if (lt > 128) b = b or Btn.ZL
        if (rt > 128) b = b or Btn.ZR
        // Auto-hold (after the triggers are folded into ZL / ZR): a held trigger stays fully pressed.
        if (sources.isEmpty()) hold.reset()
        val nowMs = clockNs() / 1_000_000
        recorder?.feed(nowMs, b) // what the player presses, before auto-hold and macros
        logical = b
        if (hold.mask != 0 && menu) {
            hold.track(b) // the buttons drive the quick menu: no toggling (nor a false press when it closes)
        } else if (hold.mask != 0 && pointerActive) {
            // The pointer uses the click buttons: no toggling now (nor a false press when it ends).
            b = b or (hold.track(pressed) and (CLICK_BUTTONS or Btn.ZL or Btn.ZR).inv())
        } else if (hold.mask != 0) {
            b = hold.feed(b)
            if (hold.mask and Btn.ZL != 0) lt = if (b and Btn.ZL != 0) 255 else 0
            if (hold.mask and Btn.ZR != 0) rt = if (b and Btn.ZR != 0) 255 else 0
        }
        // Macros (not while recording): trigger buttons hidden, the playing macro's buttons added.
        if (recorder == null && macros.triggers != 0 && menu) {
            macros.track(b) // nor macros, which would start (or play) under the menu
        } else if (recorder == null && macros.triggers != 0 && !pointerActive) {
            b = macros.feed(nowMs, b)
            // A trigger played by the macro is fully pressed; one used as a macro trigger is hidden; others stay analog.
            if (macros.played and Btn.ZL != 0) lt = 255 else if (macros.triggers and Btn.ZL != 0) lt = 0
            if (macros.played and Btn.ZR != 0) rt = 255 else if (macros.triggers and Btn.ZR != 0) rt = 0
        }
        // Checked before turbo, so a turbo ZL does not make the aim flicker; ZL itself still reaches the game.
        val aiming = !pointerActive && when (gyroAimMode) {
            GYRO_AIM_ALWAYS -> true
            GYRO_AIM_ZL -> b and Btn.ZL != 0
            else -> false
        }
        val turboOff = turboOffPhase(b)
        b = b and turboOff.inv()
        if (turboOff and Btn.ZL != 0) lt = 0
        if (turboOff and Btn.ZR != 0) rt = 0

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
        key(profile.home, on(Btn.HOME)); key(profile.capture, on(Btn.CAPTURE))
        key(profile.thumbL, on(Btn.LS)); key(profile.thumbR, on(Btn.RS))

        val axes = HashMap<Int, Int>()
        val (lDz, lExp) = shapeFor(lKey)
        val (rDz, rExp) = shapeFor(rKey)
        val (dlx, dly) = shapeStick(lx, ly, lDz, lExp)
        // The real stick is shaped first; gyro aim is added afterwards (it has its own drift threshold), so slow aim
        // is not swallowed by the stick dead zone.
        var (drx, dry) = shapeStick(rx, ry, rDz, rExp)
        val m = lastMotionValue
        aimApplied = aiming && m != null && aimFresh()
        if (aimApplied && m != null) {
            val (gx, gy) = gyroToStick(m.gx, m.gy, gyroAimSensitivity)
            drx = (drx + gx).coerceIn(-32767, 32767)
            dry = (dry + gy).coerceIn(-32767, 32767)
        }
        axes[Codes.ABS_X] = dlx; axes[Codes.ABS_Y] = dly
        axes[profile.rightX] = drx; axes[profile.rightY] = dry
        if (profile.leftTrigger >= 0) axes[profile.leftTrigger] = lt.coerceIn(0, 255)
        if (profile.rightTrigger >= 0) axes[profile.rightTrigger] = rt.coerceIn(0, 255)
        axes[Codes.ABS_HAT0X] = on(Btn.RIGHT) - on(Btn.LEFT)
        axes[Codes.ABS_HAT0Y] = on(Btn.DOWN) - on(Btn.UP)
        live = intArrayOf(b, dlx, dly, drx, dry, lt.coerceIn(0, 255), rt.coerceIn(0, 255))

        // Muted (test screen): the latency then stops where the uinput write would happen.
        if (muted) { recordLatency(receivedNs); return } // liveState is up to date; nothing reaches Android
        val events = ArrayList<Int>()
        for ((code, v) in keys) if (lastKeys[code] != v) { events += listOf(Native.EV_KEY, code, v); lastKeys[code] = v }
        for ((code, v) in axes) if (lastAxes[code] != v) { events += listOf(Native.EV_ABS, code, v); lastAxes[code] = v }
        if (events.isNotEmpty()) sink.emit(fd, events.toIntArray())
        recordLatency(receivedNs)

        pointerStep(clockNs())
    }

    private fun aimFresh() = clockNs() / 1_000_000 - lastMotionAtMs <= AIM_MAX_AGE_MS

    /**
     * Turbo buttons held in [b] that are in their "released" half-period now. Remembers when each turbo button
     * started being held and forgets it on release, so a released button is sent released at once.
     */
    private fun turboOffPhase(b: Int): Int {
        if (turboButtons == 0 && turboSince.isEmpty()) return 0
        val now = clockNs() / 1_000_000
        var off = 0
        for (i in 0 until 32) {
            val bit = 1 shl i
            if (turboButtons and b and bit == 0) { turboSince.remove(bit); continue }
            val since = turboSince.getOrPut(bit) { now }
            if (!turboPressed(now - since, turboRate)) off = off or bit
        }
        return off
    }

    /**
     * A touch layout drives the screen from this pad's logical state: the pointer modifiers (Select, C, SL, SR) are
     * off, so Select / minus stays a plain held button and the sticks are never taken over by the cursor.
     */
    private var touchMode = false

    private fun pointerModifiers() = withPointer && !touchMode

    @Synchronized
    fun setTouchMode(on: Boolean) {
        if (touchMode == on) return
        touchMode = on
        shifts.clear()
        selectPulseUntil = 0
        flush(0, 0)
    }

    /** What the player presses (logical buttons, before auto-hold, macros and turbo), for the quick menu. */
    private var logical = 0

    /**
     * A tiny burst of activity no game reacts to, so emulators that give ports in the order of the first event
     * (RetroArch) see this pad now: an analog trigger at 8/255 then back, or the left stick past Android's flat zone
     * (1024) for a moment when the pad has no analog trigger (Switch Pro).
     */
    fun announce() {
        if (fd < 0) return
        val code = if (profile.leftTrigger >= 0) profile.leftTrigger else Codes.ABS_X
        val bump = if (profile.leftTrigger >= 0) 8 else 2000
        val max = if (profile.leftTrigger >= 0) 255 else 32767
        synchronized(this) {
            if (fd < 0) return
            sink.emit(fd, intArrayOf(Native.EV_ABS, code, announceValue(lastAxes[code] ?: 0, bump, max)))
        }
        Thread.sleep(30)
        synchronized(this) { if (fd >= 0) sink.emit(fd, intArrayOf(Native.EV_ABS, code, lastAxes[code] ?: 0)) }
    }

    @Synchronized
    fun menuButtons(): Int = logical

    /** This player's quick menu is open: its buttons drive the menu, so auto-hold and macros are suspended. */
    private var menu = false

    /**
     * Opens (or closes) this player's quick menu on the pad (muted meanwhile, see [setMuted]). Opening releases the
     * auto-hold latches and stops a playing macro; buttons still held when it closes need a new press.
     */
    @Synchronized
    fun setMenu(on: Boolean) {
        if (menu == on) return
        menu = on
        if (on) { hold.reset(); macros.track(logical) }
        flush(0, 0)
    }

    /** True while the test screen is open: the pad and the pointer send nothing, liveState still updates. */
    private var muted = false

    /**
     * Mutes (or unmutes) everything this pad sends to Android. Muting releases what is held so nothing stays
     * pressed; unmuting sends the current state again.
     */
    @Synchronized
    fun setMuted(on: Boolean) {
        if (muted == on) return
        if (on) {
            releaseAll()
            muted = true
        } else {
            muted = false
            flush(0, 0)
        }
    }

    private fun releaseAll() {
        if (fd >= 0) {
            val ev = ArrayList<Int>()
            for ((code, v) in lastKeys) if (v != 0) { ev += listOf(Native.EV_KEY, code, 0); lastKeys[code] = 0 }
            for ((code, v) in lastAxes) if (v != 0) { ev += listOf(Native.EV_ABS, code, 0); lastAxes[code] = 0 }
            if (ev.isNotEmpty()) sink.emit(fd, ev.toIntArray())
        }
        accX = 0.0; accY = 0.0; accWheel = 0.0; accHWheel = 0.0; pendingDx = 0.0; pendingDy = 0.0
        if (mouseFd >= 0) {
            val ev = ArrayList<Int>()
            if (sentLeft != 0) { ev += listOf(Native.EV_KEY, Codes.BTN_LEFT, 0); sentLeft = 0 }
            if (sentRight != 0) { ev += listOf(Native.EV_KEY, Codes.BTN_RIGHT, 0); sentRight = 0 }
            if (ev.isNotEmpty()) sink.emit(mouseFd, ev.toIntArray())
        }
        if (touchFd >= 0 && touching) liftFinger()
    }

    private fun pointerStep(nowNs: Long) {
        if (muted) { lastTick = nowNs; return }
        val dt = if (lastTick == 0L) 0.0 else ((nowNs - lastTick) / 1e9).coerceIn(0.0, 0.05)
        lastTick = nowNs
        if (mouseFd >= 0) mouseStep(dt) else if (touchFd >= 0) touchStep(dt)
    }

    private fun mouseStep(dt: Double) {
        val ev = ArrayList<Int>(18)
        if (pointerActive) {
            val (vx, vy) = deadzone(cursorX, cursorY)
            accX += speed(vx) * dt + pendingDx
            accY += speed(vy) * dt + pendingDy
            val (wx, wy) = deadzone(scrollX, scrollY)
            accHWheel += wx / 32767.0 * WHEEL_RATE * dt
            accWheel += -wy / 32767.0 * WHEEL_RATE * dt // stick up = scroll up
        } else {
            accX = 0.0; accY = 0.0; accWheel = 0.0; accHWheel = 0.0
        }
        pendingDx = 0.0; pendingDy = 0.0
        val ix = accX.toInt(); val iy = accY.toInt()
        if (ix != 0) { ev += listOf(Native.EV_REL, Codes.REL_X, ix); accX -= ix }
        if (iy != 0) { ev += listOf(Native.EV_REL, Codes.REL_Y, iy); accY -= iy }
        val iw = accWheel.toInt(); val ih = accHWheel.toInt()
        if (iw != 0) { ev += listOf(Native.EV_REL, Codes.REL_WHEEL, iw); accWheel -= iw }
        if (ih != 0) { ev += listOf(Native.EV_REL, Codes.REL_HWHEEL, ih); accHWheel -= ih }
        val l = if (leftClick) 1 else 0
        val r = if (rightClick) 1 else 0
        if (l != sentLeft) { ev += listOf(Native.EV_KEY, Codes.BTN_LEFT, l); sentLeft = l }
        if (r != sentRight) { ev += listOf(Native.EV_KEY, Codes.BTN_RIGHT, r); sentRight = r }
        if (ev.isNotEmpty()) sink.emit(mouseFd, ev.toIntArray())
    }

    /**
     * Touchpad finger: the cursor stick gives a speed, the optical sensor a displacement. At an edge the
     * finger is lifted and put back in the centre (games reading the pad see a new swipe).
     * Holding the modifier briefly without moving = a tap, which Android treats as a click.
     */
    private fun touchStep(dt: Double) {
        val down = pointerActive || leftClick
        if (!down) {
            if (touching) liftFinger()
            pendingDx = 0.0; pendingDy = 0.0
            return
        }
        if (!touching) placeFinger()
        val (vx, vy) = deadzone(cursorX, cursorY)
        fx += speed(vx) * dt + pendingDx
        fy += speed(vy) * dt + pendingDy
        pendingDx = 0.0; pendingDy = 0.0
        if (fx < 0 || fx > TP_W - 1 || fy < 0 || fy > TP_H - 1) {
            liftFinger()
            placeFinger()
        }
        emitFinger()
    }

    private fun speed(v: Int): Double {
        val n = abs(v) / 32767.0
        return sign(v.toDouble()) * n.pow(curve) * maxSpeed
    }

    private fun placeFinger() {
        touching = true
        trackingId = (trackingId + 1) and 0xFFFF
        fx = TP_W / 2.0
        fy = TP_H / 2.0
        lastTouch = IntArray(0)
    }

    private fun emitFinger() {
        val x = fx.roundToInt().coerceIn(0, TP_W - 1)
        val y = fy.roundToInt().coerceIn(0, TP_H - 1)
        val click = if (leftClick) 1 else 0
        val state = intArrayOf(x, y, click)
        if (state.contentEquals(lastTouch)) return
        lastTouch = state
        sink.emit(
            touchFd,
            intArrayOf(
                Native.EV_ABS, Codes.ABS_MT_SLOT, 0,
                Native.EV_ABS, Codes.ABS_MT_TRACKING_ID, trackingId,
                Native.EV_ABS, Codes.ABS_MT_POSITION_X, x,
                Native.EV_ABS, Codes.ABS_MT_POSITION_Y, y,
                Native.EV_KEY, Codes.BTN_TOUCH, 1,
                Native.EV_KEY, Codes.BTN_TOOL_FINGER, 1,
                Native.EV_ABS, Codes.ABS_X, x,
                Native.EV_ABS, Codes.ABS_Y, y,
                Native.EV_KEY, Codes.BTN_LEFT, click,
            ),
        )
    }

    private fun liftFinger() {
        touching = false
        lastTouch = IntArray(0)
        sink.emit(
            touchFd,
            intArrayOf(
                Native.EV_ABS, Codes.ABS_MT_SLOT, 0,
                Native.EV_ABS, Codes.ABS_MT_TRACKING_ID, -1,
                Native.EV_KEY, Codes.BTN_TOUCH, 0,
                Native.EV_KEY, Codes.BTN_TOOL_FINGER, 0,
                Native.EV_KEY, Codes.BTN_LEFT, 0,
            ),
        )
    }

    private fun mag(x: Int, y: Int) = hypot(x.toDouble(), y.toDouble())

    /** Pointer dead zone: radial (8 %) with rescaling so the full range is still reachable. */
    private fun deadzone(x: Int, y: Int): Pair<Int, Int> {
        val m = mag(x, y)
        if (m < STICK_DZ) return 0 to 0
        val scale = ((m - STICK_DZ) / (32767 - STICK_DZ)).coerceAtMost(1.0) * 32767 / m
        fun c(v: Int) = (v * scale).roundToInt().coerceIn(-32767, 32767)
        return c(x) to c(y)
    }

    companion object {
        const val MOUSE_PHYS = "omnipad/mouse"
        /** Rumble effects a game can upload at once. */
        const val FF_EFFECTS = 8
        const val CURSOR_MOUSE = 0
        const val CURSOR_TOUCHPAD = 1
        /** Gyro aim modes (BridgeConfig.gyroAimMode). */
        const val GYRO_AIM_OFF = 0
        /** A motion sample older than this no longer aims (lost or stalled source). */
        const val AIM_MAX_AGE_MS = 150L
        const val GYRO_AIM_ALWAYS = 1
        const val GYRO_AIM_ZL = 2

        /** Buttons that act as a left click while a mouse modifier is held. */
        private const val CLICK_BUTTONS = Btn.L or Btn.R or Btn.LS or Btn.RS or Btn.CAPTURE

        // DualSense touchpad resolution, as declared by hid-playstation.
        const val TP_W = 1920
        const val TP_H = 1080
        private const val STICK_DZ = 32767 * 0.08
        /** Wheel notches per second at full deflection. */
        private const val WHEEL_RATE = 18.0
        /** Pointer pixels per optical-sensor count (at default speed). Untested guess, tune on hardware. */
        private const val OPTICAL_SCALE = 1.0
    }
}

/** The announce value: [bump] above [base], or below it when that would pass [max] (trigger or stick held). */
fun announceValue(base: Int, bump: Int, max: Int): Int = if (base + bump <= max) base + bump else base - bump
