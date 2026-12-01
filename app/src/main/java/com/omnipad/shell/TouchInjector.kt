package com.omnipad.shell

/**
 * Drives a virtual touchscreen ("OmniPad Touch") from player 1's logical state while an app with a touch layout
 * is in front.
 *
 * - The app sends every enabled layout keyed by package ([setLayouts]); the injector itself checks the app in front
 *   (and the display rotation) every [POLL_MS], so leaving the game stops the touches within half a second.
 * - While a layout is active, player 1's virtual pad is muted ([onActive] true) so the game does not get both the
 *   touches and the gamepad; touches come from its logical state ([state] = VirtualPad.liveState: remap, turbo,
 *   stick shape and gyro aim already applied), which keeps updating while muted.
 * - Fingers are always lifted before the pad is unmuted, the layout changes or the device goes away.
 * - The touchscreen is created on first use and kept until no layout is left.
 */
class TouchInjector(
    /** Player 1's [buttons, lx, ly, rx, ry, …], null when there is no player 1. */
    private val state: () -> IntArray?,
    /** True while touches replace player 1's pad. */
    private val onActive: (Boolean) -> Unit,
    private val foreground: () -> String = ForegroundApp::packageName,
    private val geometry: () -> TouchGeometry? = DisplayGeometry::read,
    private val sink: InputSink = NativeSink,
    private val clockNs: () -> Long = System::nanoTime,
    private val ticker: Boolean = true,
    private val log: (String) -> Unit = {},
) {
    private var layouts: Map<String, TouchLayout> = emptyMap()
    private var fd = -1
    private var createFailed = false
    private var device: TouchGeometry? = null // natural size the device was created with
    private var createdAtNs = 0L
    private var lastPollNs = 0L
    private var lastStepNs = 0L
    private var pkg = ""
    private var geom: TouchGeometry? = null
    private var mapper: TouchMapper? = null
    private var active = false
    private var warnedOrientation: String? = null
    @Volatile private var running = false
    /** Gyro camera sensitivity 1..10 (the gyro aim setting). */
    @Volatile var gyroSensitivity = 5
    /** Bumped for each ticker thread, so a thread from before a stop never ticks alongside a new one. */
    @Volatile private var generation = 0

    @Synchronized
    fun setLayouts(map: Map<String, TouchLayout>) {
        layouts = map.filterValues { it.points.isNotEmpty() }
        lastPollNs = 0L // check the app in front on the next tick
        warnedOrientation = null
        if (layouts.isEmpty()) {
            release()
            running = false
        } else if (ticker && !running) {
            running = true
            val gen = ++generation
            Thread({
                var delay = TICK_MS
                while (running && generation == gen) {
                    try { Thread.sleep(delay) } catch (_: InterruptedException) { break }
                    if (running && generation == gen) delay = tick()
                }
            }, "touch-injector").apply { isDaemon = true; start() }
        }
    }

    /** Lifts every finger, unmutes player 1 and destroys the touchscreen. */
    @Synchronized
    fun stop() {
        running = false
        release()
    }

    /**
     * One step; returns the delay (ms) before the next one: [TICK_MS] (~125 Hz) while a touch layout applies
     * (settling included, so activation is not late), else [POLL_MS], only to check the app in front again.
     */
    @Synchronized
    fun tick(): Long = if (step()) TICK_MS else POLL_MS

    /** True while the app in front has a layout that applies (touchscreen settling or active). */
    private fun step(): Boolean {
        val now = clockNs()
        if (lastPollNs == 0L || now - lastPollNs >= POLL_MS * 1_000_000) {
            lastPollNs = now
            pkg = foreground()
            geom = geometry()
        }
        val layout = layouts[pkg]
        val g = geom
        if (layout == null || g == null) { deactivate(); return false }
        if (!orientationMatches(layout, g.rotation)) {
            deactivate()
            if (warnedOrientation != pkg) { warnedOrientation = pkg; log(ShellText.t("touch_orientation")) }
            return false
        }
        if (mapper?.layout != layout) { deactivate(); mapper = TouchMapper(layout) }
        if (!ensureDevice(g, now)) return false
        if (now - createdAtNs < SETTLE_MS * 1_000_000) return true // let Android register the new device first
        if (!active) { active = true; onActive(true) }
        val m = mapper ?: return true
        val dev = device ?: return true
        val dt = if (lastStepNs == 0L) 0.0 else ((now - lastStepNs) / 1e9).coerceIn(0.0, 0.05)
        lastStepNs = now
        val st = state()
        val before = m.touching
        val events = if (st == null || st.size < 5) m.releaseAll()
        else m.step(
            st[0], st[1], st[2], st[3], st[4], dt, TouchGeometry(dev.naturalW, dev.naturalH, g.rotation),
            // liveState [10], [11]: pitch and yaw in hundredths of deg/s (0 when the motion is lost or stalled).
            gyroPitch = st.getOrElse(10) { 0 } / 100f, gyroYaw = st.getOrElse(11) { 0 } / 100f, gyroSensitivity = gyroSensitivity,
        )
        emit(events, before, m.touching)
        return true
    }

    private fun ensureDevice(g: TouchGeometry, now: Long): Boolean {
        if (fd >= 0) return true
        if (createFailed) return false
        val axes = intArrayOf(
            Codes.ABS_MT_SLOT, 0, MAX_TOUCH_POINTS - 1, 0, 0, 0,
            Codes.ABS_MT_TRACKING_ID, 0, 65535, 0, 0, 0,
            Codes.ABS_MT_POSITION_X, 0, g.naturalW - 1, 0, 0, 0,
            Codes.ABS_MT_POSITION_Y, 0, g.naturalH - 1, 0, 0, 0,
        )
        val h = sink.create(
            DeviceSpec(
                DEVICE_NAME, Codes.BUS_VIRTUAL, 0, 0, 1, intArrayOf(Codes.BTN_TOUCH), axes,
                intArrayOf(Codes.INPUT_PROP_DIRECT), PHYS, IntArray(0),
            ),
        )
        if (h < 0) {
            createFailed = true
            log(ShellText.t("touch_create_failed", h))
            return false
        }
        fd = h
        device = TouchGeometry(g.naturalW, g.naturalH, 0)
        createdAtNs = now
        lastStepNs = 0L
        log(ShellText.t("touch_created", g.naturalW, g.naturalH, g.rotation))
        return true
    }

    private fun emit(events: List<TouchEvent>, before: Boolean, after: Boolean) {
        if (events.isEmpty() || fd < 0) return
        sink.emit(fd, touchEvdev(events, before, after))
    }

    /** No layout for the app in front: fingers up, then player 1's pad back. */
    private fun deactivate() {
        mapper?.let { m -> val before = m.touching; emit(m.releaseAll(), before, false) }
        mapper = null
        lastStepNs = 0L
        if (active) { active = false; onActive(false) }
    }

    private fun release() {
        deactivate()
        if (fd >= 0) sink.destroy(fd)
        fd = -1
        device = null
        createFailed = false
    }

    companion object {
        const val DEVICE_NAME = "OmniPad Touch"
        const val PHYS = "omnipad/touch"
        private const val TICK_MS = 8L
        private const val POLL_MS = 500L
        private const val SETTLE_MS = 150L
    }
}
