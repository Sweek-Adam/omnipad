package com.omnipad.shell

/** Player layout and gyro drift per source, carried from one hub to the next when the shell restarts. */
data class HubLayout(val players: PlayerLayout, val gyroBiases: Map<String, FloatArray>)

/** What a special button asks for (lot C); run by the bridge, never under the hub lock. */
sealed class HubAction {
    data object Screenshot : HubAction()
    data object RecordToggle : HubAction()
    data class QuickMenu(val slot: Int) : HubAction()
    data class MenuKey(val key: Int) : HubAction()
    data object NavHome : HubAction()
    data class NavScroll(val rx: Int, val ry: Int) : HubAction()
    data class Sleep(val keys: List<String>) : HubAction()
}

/** What the UI shows for one player. */
data class SlotInfo(val slot: Int, val sources: List<String>, val sideways: List<String>)

/**
 * One virtual pad per player. Assigns sources to players ([PlayerManager]), turns sideways Joy-Cons
 * into small full controllers, and routes inputs, motion and rumble to the right pad.
 * Player 1's pad exists from [start]; the others are created when first needed and kept until [stop],
 * so games never lose or reorder controllers mid-session. Only player 1 has the mouse / touchpad.
 */
class PlayerHub(
    private val profile: Profile,
    private val nintendoLayout: Boolean,
    cursorMode: Int,
    private val motion: Boolean,
    private val sink: InputSink = NativeSink,
    private val clockNs: () -> Long = System::nanoTime,
    private val ticker: Boolean = true,
    private val rumbleTarget: RumbleTarget,
    private val log: (String) -> Unit = {},
    /** Emulated type per player (shell.PlayerTypes); a player without one gets [profile]. */
    playerTypes: Map<Int, Int> = emptyMap(),
) : InputRouter {
    /** Player 1's pointer mode and the per-player types: changed live by [setPlayerTypes]. */
    private var cursorMode = cursorMode
    private var playerTypes: Map<Int, Int> = playerTypes
    /** Players whose pad is being recreated by [setPlayerTypes]: no pad for them until it recreates them in order. */
    private val recreating = HashSet<Int>()

    val players = PlayerManager()
    private val pads = HashMap<Int, VirtualPad>()
    private val routers = HashMap<Int, RumbleRouter>()
    private val inputs = LinkedHashMap<String, PadInput>()    // last raw input per connected source, in connection order
    private val rejected = HashSet<String>()                  // sources refused (4 players already), logged once
    private val placed = HashMap<String, Pair<Int, String>>() // source → (slot, key used on that pad)
    private val motionPlaced = HashMap<String, Int>()
    @Volatile private var remap = Remap.IDENTITY
    @Volatile private var stickCals = StickCals(emptyMap())
    @Volatile private var motionAxes = MotionAxes(emptyMap())
    /** Calibration type of a source (see calibrationType); the bridge plugs in the reader's device details. */
    @Volatile var calibrationType: (String) -> String = MotionAxes::typeOf
    @Volatile private var calibrating = false
    @Volatile private var calibrationTarget: String? = null
    private var speed = 1500
    private var sensitivity = 5
    private var stickDeadzone = 8
    private var stickExponent = 1.0
    private var stickShapes = StickShapes(emptyMap())
    private var turboButtons = 0
    private var turboRate = 10
    private var holdButtons = 0
    private var macros: List<Macro> = emptyList()
    /** Player whose pad records a macro now (0 = none). */
    private var recordingSlot = 0
    /** One-hand mode: bit 1 left Joy-Con, bit 2 right Joy-Con (alone in its player, upright). */
    private var oneHandMask = 0
    private val oneHandShifts = HashMap<String, OneHandShift>()
    /** Drift watch per source stick ("<key>.L" / "<key>.R"), and the sources whose stick drifts now. */
    private val driftDetectors = HashMap<String, DriftDetector>()
    private val drifting = HashSet<String>()
    private var gyroAimMode = 0
    private var gyroAimSensitivity = 5
    private var rumbleOn = true
    private var rumbleIntensity = 100
    @Volatile private var running = false

    /** Called when a gesture completed (for LED blinking / UI refresh). */
    @Volatile var onGesture: ((GestureEvent) -> Unit)? = null
    /** Called with (source key, player number) whenever a source's player changes. */
    @Volatile var onPlayer: ((String, Int) -> Unit)? = null

    // ---- Special buttons (lot C): read on the raw buttons of each source, stripped in route() ----
    /** Called (under the hub lock: hand it to another thread) when a special button asks for something. */
    @Volatile var onAction: ((HubAction) -> Unit)? = null
    /** Family of a full controller ("playstation"…), from the reader; null for Joy-Con. */
    @Volatile var familyOf: (String) -> String? = { null }
    /** True while the app in front is the home screen or the system UI (polled by the bridge). */
    @Volatile var navContext = false
    private var captureOn = false
    private var quickMenuOn = false
    private var navOn = false
    private var sleepMs = 0L
    private val captureWatch = HashMap<String, PressWatch>()
    private val homeWatch = HashMap<String, PressWatch>()
    private val homePulseUntil = HashMap<String, Long>()
    private val captureBitCache = HashMap<String, Int>()
    private val idle = IdleWatch()
    private var lastIdleCheckMs = 0L
    private var lastSwipeMs = 0L
    /** Player whose quick menu is open (0 = none), and the logical buttons it held at the last check. */
    private var menuSlot = 0
    private var menuPrev = 0
    /** Player whose menu just closed: kept muted until its menu buttons are released (0 = none). */
    private var menuReleaseSlot = 0

    /** Called with a source key when that source disconnects. */
    @Volatile var onDisconnect: ((String) -> Unit)? = null

    /**
     * Player 1's live state for the touch layout: neutral while its quick menu is open (or waiting for its buttons to
     * be released), so moving in the menu never taps the game nor turns the gyro camera: buttons, sticks, triggers,
     * motion (7..12) and physical buttons (13).
     */
    @Synchronized
    fun touchState(): IntArray? {
        val st = liveState(1) ?: return null
        if (menuFor(1)) for (i in 0..minOf(13, st.size - 1)) st[i] = 0
        return st
    }

    /** Capture button (screenshot / recording), quick menu on Home, Android navigation, sleep delay (0 = never). */
    @Synchronized
    fun setSpecials(capture: Boolean, quickMenu: Boolean, nav: Boolean, sleepMinutes: Int) {
        val ms = sleepMinutes.coerceAtLeast(0) * 60_000L
        if (ms != sleepMs) idle.restart(nowMs()) // a new delay counts from now
        sleepMs = ms
        if (capture == captureOn && quickMenu == quickMenuOn && nav == navOn) return
        captureWatch.clear(); homeWatch.clear(); homePulseUntil.clear()
        captureOn = capture; quickMenuOn = quickMenu; navOn = nav
        rerouteAll()
    }

    /** The app opened (slot) or closed (0) the quick menu: that player's pad is muted while it is open. */
    /** Every player's pad speaks once, in slot order (RetroArch ports follow). Not synchronized: it sleeps. */
    fun announcePads() {
        val ordered = synchronized(this) { pads.toSortedMap().values.toList() }
        for (p in ordered) { p.announce(); Thread.sleep(60) }
    }

    @Synchronized
    fun setQuickMenuSlot(slot: Int) {
        if (slot == menuSlot) return
        val closing = menuSlot
        menuSlot = slot
        // Whatever is held at the first input after opening is not a fresh press (Home still held, or a new hub
        // created while the menu stays open, e.g. after a type change from it).
        menuPrev = if (slot > 0) -1 else 0
        menuReleaseSlot = if (slot == 0) closing else 0
        releaseMenuMute()
        applyMutes()
    }

    private fun nowMs() = clockNs() / 1_000_000

    /** Buttons of [key] that count as its capture button: Create (Select) on a PlayStation controller. */
    private fun captureBits(key: String): Int = captureBitCache.getOrPut(key) {
        if (key.startsWith("F:") && familyOf(key) == "playstation") Btn.MINUS else Btn.CAPTURE or Btn.C
    }

    private fun homeHijacked() = quickMenuOn || menuSlot != 0 || (navOn && navContext)

    /** Raw buttons of [key] kept from the game now (nothing while the test screen mutes the pads). */
    private fun hijackMask(key: String): Int {
        if (muted) return 0
        var m = 0
        if (captureOn) m = m or captureBits(key)
        if (homeHijacked()) m = m or Btn.HOME
        return m
    }

    private fun act(a: HubAction) { onAction?.invoke(a) }

    private fun feedSpecials(key: String, buttons: Int, now: Long) {
        if (muted) { captureWatch.remove(key); homeWatch.remove(key); return }
        if (captureOn) captureWatch.getOrPut(key) { PressWatch(CAPTURE_LONG_MS) }
            .feed(now, buttons and captureBits(key) != 0)?.let { onCapture(it) }
        if (homeHijacked()) homeWatch.getOrPut(key) { PressWatch(HOME_LONG_MS) }
            .feed(now, buttons and Btn.HOME != 0)?.let { onHome(key, it) }
    }

    private fun onCapture(p: Press) = act(if (p == Press.SHORT) HubAction.Screenshot else HubAction.RecordToggle)

    private fun onHome(key: String, p: Press) {
        when {
            menuSlot != 0 -> act(HubAction.MenuKey(MENU_BACK))
            navOn && navContext -> act(HubAction.NavHome)
            quickMenuOn && p == Press.SHORT -> { homePulseUntil[key] = nowMs() + HOME_PULSE_MS; route(key) }
            quickMenuOn -> players.slotOf(key)?.let { act(HubAction.QuickMenu(it)) }
        }
    }

    /**
     * Menu keys of the open menu's player, from its pad's logical buttons (the pad is muted): what the player presses,
     * before auto-hold, macros and turbo.
     */
    private fun menuInput(key: String) {
        if (menuSlot == 0 || players.slotOf(key) != menuSlot) return
        val now = pads[menuSlot]?.menuButtons() ?: return
        val keys = menuKeys(menuPrev, now, nintendoLayout)
        menuPrev = now
        keys.forEach { act(HubAction.MenuKey(it)) }
    }

    private fun releaseMenuMute() {
        val slot = menuReleaseSlot.takeIf { it != 0 } ?: return
        val held = pads[slot]?.menuButtons() ?: 0
        if (held and MENU_BUTTONS != 0) return
        menuReleaseSlot = 0
        applyMutes()
    }

    private fun applyMutes() = pads.forEach { (slot, pad) -> pad.setMenu(menuFor(slot)); pad.setMuted(mutedFor(slot)) }

    /** Ticker part of the special buttons: long presses, the Home pulse, scrolling, sleep. */
    private fun tickSpecials(now: Long) {
        for (w in captureWatch.values.toList()) w.tick(now)?.let { if (captureOn && !muted) onCapture(it) }
        for ((k, w) in homeWatch.entries.toList()) w.tick(now)?.let { if (!muted) onHome(k, it) }
        for ((k, until) in homePulseUntil.entries.toList()) if (now >= until) { homePulseUntil.remove(k); route(k) }
        if (navOn && navContext && !muted && now - lastSwipeMs >= SWIPE_EVERY_MS) {
            var bx = 0; var by = 0
            for (pad in pads.values) {
                val st = pad.liveState()
                if (st[3].toLong() * st[3] + st[4].toLong() * st[4] > bx.toLong() * bx + by.toLong() * by) { bx = st[3]; by = st[4] }
            }
            if (navSwipe(bx, by, 1000, 1000) != null) { lastSwipeMs = now; act(HubAction.NavScroll(bx, by)) }
        }
        if (sleepMs > 0 && now - lastIdleCheckMs >= 1000) {
            lastIdleCheckMs = now
            for ((k, input) in inputs) idle.feed(k, now, input) // a button held without new events still counts
            val due = idle.idle(now, sleepMs)
            if (due.isNotEmpty()) for (keys in players.slots()) {
                if (keys.none { it in due }) continue
                val allIdle = keys.all { k -> (idle.lastActivity(k) ?: now) <= now - sleepMs }
                if (allIdle) act(HubAction.Sleep(keys)) else keys.forEach { idle.unreport(it) }
            }
        }
    }

    /** Creates player 1's pad; returns its handle (negative errno on failure). */
    @Synchronized
    fun start(): Int {
        running = true
        val fd = padFor(1)?.let { 0 } ?: -1
        if (ticker) Thread({
            while (running) {
                try { Thread.sleep(50) } catch (_: InterruptedException) { break }
                tick()
            }
        }, "player-hub").apply { isDaemon = true; start() }
        return fd
    }

    fun stop() {
        running = false
        val all = synchronized(this) { pads.values.toList().also { pads.clear() } }
        all.forEach { it.stopRumble() }
        // stopAll() outside the hub lock: it calls into the reader, whose thread may be calling update() (lock order).
        val allRouters = synchronized(this) { routers.values.toList().also { routers.clear() } }
        allRouters.forEach { it.stopAll() }
        all.forEach { it.close() }
    }

    @Synchronized
    fun setPointer(speed: Int, sensitivity: Int) {
        this.speed = speed; this.sensitivity = sensitivity
        pads.values.forEach { it.setPointer(speed, sensitivity) }
    }

    /** Dead zone (percent) and response curve (see [curveExponent]) of the sticks sent to games, on every pad. */
    @Synchronized
    fun setStickShape(deadzonePct: Int, curve: Int) {
        stickDeadzone = deadzonePct
        stickExponent = curveExponent(curve)
        pads.values.forEach { it.setStickShape(stickDeadzone, stickExponent) }
    }

    /** Per-model stick settings (by calibration type), on every pad. */
    @Synchronized
    fun setStickShapes(shapes: StickShapes) {
        stickShapes = shapes
        pads.values.forEach { it.setStickShapes(shapes) }
    }

    /** Turbo buttons ([Btn] bits) and speed (presses per second), on every pad. */
    @Synchronized
    fun setTurbo(buttons: Int, rate: Int) {
        turboButtons = buttons; turboRate = rate
        pads.values.forEach { it.setTurbo(buttons, rate) }
    }

    /** One-hand mode ([ONE_HAND_LEFT] / [ONE_HAND_RIGHT] bits) for a Joy-Con alone in its player. */
    @Synchronized
    fun setOneHand(mask: Int) {
        if (mask == oneHandMask) return
        oneHandMask = mask
        rerouteAll()
    }

    /** Macros; each pad gets those of its player. */
    @Synchronized
    fun setMacros(list: List<Macro>) {
        macros = list
        pads.forEach { (slot, pad) -> pad.setMacros(list.filter { it.player == slot }) }
    }

    /** Records the buttons of player [slot] (false when that player has no pad); another recording is dropped. */
    @Synchronized
    fun startMacroRecording(slot: Int): Boolean {
        pads[recordingSlot]?.stopRecording()
        val pad = pads[slot] ?: return false
        pad.startRecording()
        recordingSlot = slot
        return true
    }

    /** Steps recorded since [startMacroRecording] (shell.encodeMacroSteps text), "" when nothing was pressed. */
    @Synchronized
    fun stopMacroRecording(): String {
        val steps = pads[recordingSlot]?.stopRecording().orEmpty()
        recordingSlot = 0
        return steps
    }

    /** Auto-hold buttons ([Btn] bits), on every pad. */
    @Synchronized
    fun setHold(buttons: Int) {
        holdButtons = buttons
        pads.values.forEach { it.setHold(buttons) }
    }

    /** Gyro aim mode (VirtualPad.GYRO_AIM_*) and sensitivity 1..10, on every pad. */
    @Synchronized
    fun setGyroAim(mode: Int, sensitivity: Int) {
        gyroAimMode = mode; gyroAimSensitivity = sensitivity
        pads.values.forEach { it.setGyroAim(mode, sensitivity) }
    }

    @Synchronized
    fun setRumble(enabled: Boolean, intensity: Int) {
        rumbleOn = enabled; rumbleIntensity = intensity
        routers.values.forEach { it.setSettings(enabled, intensity) }
    }

    /**
     * Calibration assistant: the next source whose stick is clicked becomes the target.
     * Repeating it keeps an already picked target (the app re-asserts selection mode while polling).
     */
    @Synchronized
    fun startCalibration() {
        if (!calibrating) { calibrating = true; calibrationTarget = null }
    }

    @Synchronized
    fun stopCalibration() { calibrating = false; calibrationTarget = null }

    fun calibrationTarget(): String? = calibrationTarget

    /** Sources whose motion sensors are sending data (controllers without sensors never appear). */
    @Synchronized
    fun motionSources(): Set<String> = HashSet(motionPlaced.keys)

    /** Raw motion of a source (before orientation), or null. */
    @Synchronized
    fun rawMotion(key: String): FloatArray? {
        val m = motionPlaced[key]?.let { pads[it]?.rawMotion(key) } ?: return null
        return floatArrayOf(m.ax, m.ay, m.az, m.gx, m.gy, m.gz)
    }

    /** Raw sticks of a source (before stick calibration and remap): [lx, ly, rx, ry], or null. */
    @Synchronized
    fun rawSticks(key: String): IntArray? = inputs[key]?.let { intArrayOf(it.lx, it.ly, it.rx, it.ry) }

    @Synchronized
    fun setStickCals(c: StickCals) {
        if (c.serialize() == stickCals.serialize()) return
        stickCals = c
        rerouteAll()
    }

    @Synchronized
    fun setMotionAxes(a: MotionAxes) {
        motionAxes = a
        pads.values.forEach { it.motionAxes = a }
    }

    /** Active remap profile; applied to every source before routing (gestures still read raw buttons). */
    @Synchronized
    fun setRemap(r: Remap) {
        if (r.serialize() == remap.serialize()) return // unchanged (e.g. a speed slider update): no reroute
        remap = r
        rerouteAll()
    }

    @Synchronized
    fun setMergeAll(on: Boolean) {
        if (players.mergeAll == on) return
        players.mergeAll = on
        val keys = inputs.keys.toList()
        keys.forEach { players.disconnect(it) }
        keys.forEach { players.connect(it) }
        rerouteAll()
    }

    /** Players and gyro drifts now, for [restoreLayout] on the hub of the next start. */
    @Synchronized
    fun layout(): HubLayout {
        val biases = HashMap(restoredBiases)
        pads.values.forEach { biases.putAll(it.gyroBiases()) }
        return HubLayout(players.layout(), biases)
    }

    /** Gyro drifts of the previous hub, given to every pad (each keeps the ones of its own sources). */
    private var restoredBiases: Map<String, FloatArray> = emptyMap()

    /**
     * Takes over the previous hub's [layout] (call before any source connects): sources come back to the same
     * players, sideways or paired as before, with their gyro recentre.
     */
    @Synchronized
    fun restoreLayout(l: HubLayout) {
        players.restoreLayout(l.players)
        restoredBiases = l.gyroBiases
        pads.values.forEach { it.restoreGyroBiases(l.gyroBiases) }
    }

    @Synchronized
    fun recenterGyro() = pads.values.forEach { it.recenterGyro() }

    @Synchronized
    fun isConnected(key: String) = key in inputs

    @Synchronized
    fun snapshot(): List<SlotInfo> = players.slots().mapIndexed { i, keys ->
        SlotInfo(i + 1, keys, keys.filter { players.isSideways(it) })
    }

    /**
     * Test screen view of player [slot]: VirtualPad.liveState() (logical output) + the physical buttons pressed
     * on its sources (index 13), so a sideways Joy-Con still shows L / R, which have no mini-controller role.
     */
    @Synchronized
    fun liveState(slot: Int): IntArray? {
        val pad = pads[slot] ?: return null
        val live = pad.liveState()
        val physical = players.slots().getOrNull(slot - 1).orEmpty().fold(0) { acc, k -> acc or (inputs[k]?.buttons ?: 0) }
        return live + physical + latencyState(pad.latency())
    }

    /**
     * liveState indices 14..17: OmniPad's processing latency over the last ~2 s, [average, max, 95th percentile]
     * in microseconds then the sample count; [-1, -1, -1, 0] when no input came.
     */
    private fun latencyState(l: LatencySummary?): IntArray =
        if (l == null) intArrayOf(-1, -1, -1, 0)
        else intArrayOf(us(l.averageNs), us(l.maxNs), us(l.p95Ns), l.count)

    private fun us(ns: Long) = (ns / 1000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** DSU view of player [slot0] + 1 (slot0 = 0..3). */
    @Synchronized
    fun dsuSlot(slot0: Int, nowUs: Long): DsuSlot {
        val pad = pads[slot0 + 1]
        val connected = players.slots().getOrNull(slot0)?.isNotEmpty() == true
        val st = pad?.liveState() ?: IntArray(7)
        return DsuSlot(slot0, connected, st[0], st[1], st[2], st[3], st[4], st[5], st[6], pad?.lastMotion(), nowUs)
    }

    /** Last raw inputs per source (for the status panel). */
    @Synchronized
    fun inputsSnapshot(): Map<String, PadInput> = HashMap(inputs)

    /** UI actions: "split" (slot), "pair" (slot a, slot b), "move" (slot, delta), "sideways" (slot). */
    @Synchronized
    fun playerAction(action: String, a: Int, b: Int) {
        val slots = players.slots()
        when (action) {
            "split" -> players.split(a)
            "pair" -> {
                val x = slots.getOrNull(a - 1)?.firstOrNull { kindOf(it) != SourceKind.FULL }
                val y = slots.getOrNull(b - 1)?.firstOrNull { kindOf(it) != SourceKind.FULL }
                if (x != null && y != null) players.pair(x, y)
            }
            "move" -> players.move(a, b)
            "upright" -> slots.getOrNull(a - 1)?.firstOrNull { players.isSideways(it) }
                ?.let { players.setSideways(it, false) }
            "sideways" -> slots.getOrNull(a - 1)?.firstOrNull { kindOf(it) != SourceKind.FULL }
                ?.let { players.setSideways(it, true) }
        }
        rerouteAll()
    }

    override fun update(key: String, input: PadInput?) = update(key, input, 0L)

    /**
     * [update] for an input read [hopNs] before it reached the shell (Joy-Con 2: the app → shell binder hop), so
     * the processing latency includes it. The clock starts before the lock: waiting for it counts.
     */
    fun update(key: String, input: PadInput?, hopNs: Long) {
        val receivedNs = clockNs() - hopNs.coerceAtLeast(0)
        synchronized(this) { updateLocked(key, input, receivedNs) }
    }

    private fun updateLocked(key: String, input: PadInput?, receivedNs: Long) {
        if (input == null || !input.connected) {
            inputs.remove(key)
            rejected.remove(key)
            oneHandShifts.remove(key)
            captureWatch.remove(key); homeWatch.remove(key); homePulseUntil.remove(key); captureBitCache.remove(key)
            idle.forget(key)
            forgetDrift(key)
            onDisconnect?.invoke(key)
            unroute(key)
            players.disconnect(key)
            return
        }
        if (players.slotOf(key) == null) {
            val slot = players.connect(key)
            if (slot == null) {
                if (rejected.add(key)) log(ShellText.t("max_players"))
                return
            }
            rejected.remove(key)
            onPlayer?.invoke(key, slot)
        }
        val prevButtons = inputs[key]?.buttons ?: 0
        inputs[key] = input
        watchDrift(key, input)
        if (calibrating && calibrationTarget == null) {
            val clicked = input.buttons and (Btn.LS or Btn.RS) and prevButtons.inv()
            if (clicked != 0) calibrationTarget = key
        }
        val now = nowMs()
        idle.feed(key, now, input)
        feedSpecials(key, input.buttons, now)
        val gesture = players.onButtons(key, input.buttons, now)
        if (gesture != null) { rerouteAll(); onGesture?.invoke(gesture) } else route(key, receivedNs)
        menuInput(key)
        releaseMenuMute()
    }

    @Synchronized
    override fun updateMotion(key: String, m: Motion?) {
        val slot = if (m == null) null else motionSlot(key)
        val prev = motionPlaced[key]
        if (prev != null && prev != slot) pads[prev]?.updateMotion(key, null)
        if (slot == null) { motionPlaced.remove(key); return }
        motionPlaced[key] = slot
        padFor(slot)?.updateMotion(key, m)
    }

    /**
     * Player of a motion source. Joy-Con 2 motion uses the same key as its buttons; a Joy-Con 1 IMU node or a
     * DualSense motion node has its own /dev/input path, so it follows the first source of the same kind
     * ("R:jc1:", "L:jc1:", "F:pad:").
     */
    private fun motionSlot(key: String): Int? {
        players.slotOf(key)?.let { return it }
        val prefix = key.substringBeforeLast(':') + ":"
        val sibling = inputs.keys.firstOrNull { it.startsWith(prefix) } ?: return null
        return players.slotOf(sibling)
    }

    /** Completes held gestures (ticker, ~20 Hz). */
    @Synchronized
    fun tick() {
        // One-hand mode: a short trigger tap is sent briefly, then released here.
        for (k in oneHandShifts.filterValues { it.pending }.keys) route(k)
        // A drifting stick sends nothing new (evdev only reports changes): checked with the last values too.
        for ((k, input) in inputs) watchDrift(k, input)
        tickSpecials(nowMs())
        val gesture = players.tick(clockNs() / 1_000_000) ?: return
        rerouteAll()
        onGesture?.invoke(gesture)
    }

    private fun rerouteAll() {
        for (key in inputs.keys.toList()) route(key)
        for ((i, keys) in players.slots().withIndex()) keys.forEach { onPlayer?.invoke(it, i + 1) }
    }

    /** [receivedNs]: when this source's input was read (0 = a reroute, not measured). */
    private fun route(key: String, receivedNs: Long = 0L) {
        val raw = inputs[key] ?: return
        val mask = hijackMask(key)
        val pulse = if ((homePulseUntil[key] ?: 0L) > nowMs()) Btn.HOME else 0
        val input = if (mask == 0 && pulse == 0) raw else raw.copy(buttons = (raw.buttons and mask.inv()) or pulse)
        val slot = players.slotOf(key) ?: return
        val pad = padFor(slot) ?: return
        val side = players.isSideways(key)
        val padKey = if (side) "F:side:$key" else key
        val prev = placed[key]
        if (prev != null && prev != slot to padKey) pads[prev.first]?.update(prev.second, null)
        placed[key] = slot to padKey
        val calibrated = calibrateSticks(key, input)
        // Buttons are remapped before the sideways turn; stick options after it (on the stick the game sees).
        val out = if (side) {
            remap.applySidewaysStick(sideways(remap.applyButtons(calibrated), kindOf(key) == SourceKind.JOYCON_LEFT))
        } else {
            oneHandFor(key, slot, remap.apply(calibrated))
        }
        pad.update(padKey, out, receivedNs)
    }

    /** One-hand mode (after the remap) for a Joy-Con whose side is on and which is alone in its player. */
    private fun oneHandFor(key: String, slot: Int, input: PadInput): PadInput {
        val kind = kindOf(key)
        val bit = when (kind) {
            SourceKind.JOYCON_LEFT -> ONE_HAND_LEFT
            SourceKind.JOYCON_RIGHT -> ONE_HAND_RIGHT
            SourceKind.FULL -> 0
        }
        if (oneHandMask and bit == 0 || players.slots().getOrNull(slot - 1)?.size != 1) {
            oneHandShifts.remove(key)
            return input
        }
        return oneHandShifts.getOrPut(key) { OneHandShift(kind == SourceKind.JOYCON_LEFT) }.feed(clockNs() / 1_000_000, input)
    }

    /** Applies the saved stick calibration of this controller type ("<type>.L" / "<type>.R"). */
    private fun calibrateSticks(key: String, input: PadInput): PadInput {
        val type = calibrationType(key)
        var out = input
        stickCals.forKey("$type.L")?.apply(input.lx, input.ly)?.let { (x, y) -> out = out.copy(lx = x, ly = y) }
        stickCals.forKey("$type.R")?.apply(input.rx, input.ry)?.let { (x, y) -> out = out.copy(rx = x, ry = y) }
        return out
    }

    /** Sources whose stick drifts (off-centre, left alone, more than 2 s), for the test screen and controller card. */
    @Synchronized
    fun drifting(): Set<String> = HashSet(drifting)

    /** Feeds the drift watch of the stick(s) [key] owns, calibrated, against its model's dead zone. */
    private fun watchDrift(key: String, input: PadInput) {
        val c = calibrateSticks(key, input)
        val type = calibrationType(key)
        val dz = stickShapes.forType(type, StickShapeSetting(stickDeadzone, 0)).deadzonePct
        val now = clockNs() / 1_000_000
        fun feed(stick: String, x: Int, y: Int) =
            driftDetectors.getOrPut("$key.$stick") { DriftDetector(dz) }.also { it.deadzonePct = dz }.feed(now, x, y, input.buttons)
        val drift = when (kindOf(key)) {
            SourceKind.JOYCON_LEFT -> feed("L", c.lx, c.ly)
            SourceKind.JOYCON_RIGHT -> feed("R", c.rx, c.ry)
            SourceKind.FULL -> feed("L", c.lx, c.ly) or feed("R", c.rx, c.ry)
        }
        if (drift) drifting.add(key) else drifting.remove(key)
    }

    private fun forgetDrift(key: String) {
        driftDetectors.remove("$key.L"); driftDetectors.remove("$key.R")
        drifting.remove(key)
    }

    private fun unroute(key: String) {
        placed.remove(key)?.let { (slot, padKey) -> pads[slot]?.update(padKey, null) }
        motionPlaced.remove(key)?.let { pads[it]?.updateMotion(key, null) }
    }

    /**
     * Test screen "Vibration" button: player [slot]'s real controllers rumble for half a second, through the same
     * path as a game (held by the pad against its force-feedback polls). False when that player has no pad.
     */
    @Synchronized
    fun testRumble(slot: Int): Boolean {
        val pad = pads[slot] ?: return false
        pad.testRumble(500)
        return true
    }

    /** Explicit end of a test rumble (safety net: a Joy-Con 1 over Bluetooth vibrates until told to stop). */
    @Synchronized
    fun endTestRumble(slot: Int) {
        pads[slot]?.endTestRumble()
    }

    /** Players whose first rumble request was already logged. */
    private val rumbleLogged = java.util.Collections.synchronizedSet(HashSet<Int>())

    /** Test screen open: every pad (current and future) sends nothing to Android. */
    private var muted = false

    /** A touch layout is active: player 1's pad is muted, its logical state drives the touches (TouchInjector). */
    private var touchMuted = false

    private fun mutedFor(slot: Int) = muted || (touchMuted && slot == 1) || menuFor(slot)

    /** Player [slot]'s quick menu is open, or its buttons are still held after it closed. */
    private fun menuFor(slot: Int) = slot != 0 && (slot == menuSlot || slot == menuReleaseSlot)

    @Synchronized
    fun setMuted(on: Boolean) {
        muted = on
        pads.forEach { (slot, pad) -> pad.setMuted(mutedFor(slot)) }
    }

    @Synchronized
    fun setTouchMuted(on: Boolean) {
        touchMuted = on
        // On: muted first, so the state in touch mode (Select as a plain button, the real sticks) never reaches
        // the game. Off: back to normal mode while still muted, then unmuted with the normal state.
        if (on) {
            pads[1]?.setMuted(mutedFor(1))
            pads[1]?.setTouchMode(true)
        } else {
            pads[1]?.setTouchMode(false)
            pads[1]?.setMuted(mutedFor(1))
        }
    }

    /** Emulated type (shell.Profile id) of player [slot]'s pad. */
    @Synchronized
    fun typeOf(slot: Int): Int = effectiveType(profile.id, playerTypes, slot)

    private fun profileFor(slot: Int): Profile = playerTypes[slot]?.let { Profile.forId(it) } ?: profile

    /**
     * New per-player types (and player 1's pointer mode, which depends on its type): only the pads whose type
     * changes are recreated, with the pads of the later players, in player order (Android keeps the order of the
     * players). Same hub: the players, their layout and their gyro recentre stay.
     */
    fun setPlayerTypes(types: Map<Int, Int>, cursorMode: Int) {
        val old = synchronized(this) {
            val slots = padsToRecreate(pads.keys, profile.id, playerTypes, types, cursorMode != this.cursorMode)
            playerTypes = types
            this.cursorMode = cursorMode
            if (slots.isEmpty()) return
            if (recordingSlot in slots) recordingSlot = 0 // the recording was on the pad going away
            val biases = HashMap(restoredBiases)
            val gone = slots.mapNotNull { slot ->
                recreating += slot
                pads.remove(slot)?.let { pad -> biases.putAll(pad.gyroBiases()); slot to (pad to routers.remove(slot)) }
            }
            restoredBiases = biases
            gone
        }
        // Outside the hub lock, like stop(): stopAll() calls into the reader, whose thread may be calling update().
        old.forEach { (_, p) -> p.first.stopRumble() }
        old.forEach { (_, p) -> p.second?.stopAll() }
        old.forEach { (_, p) -> p.first.close() }
        synchronized(this) {
            val slots = old.map { it.first }
            recreating.clear()
            // Recreated in order now (padFor), each one before the inputs come back to it.
            for (slot in slots.sorted()) padFor(slot)
            log(ShellText.t("player_types_changed", slots.joinToString(", ")))
            rerouteAll()
        }
    }

    private fun padFor(slot: Int): VirtualPad? {
        pads[slot]?.let { return it }
        if (!running || slot in recreating) return null
        val pad = VirtualPad(
            profileFor(slot), nintendoLayout, cursorMode, phys = "omnipad/p$slot", sink = sink, clockNs = clockNs,
            ticker = ticker, motion = motion, withPointer = slot == 1, calibrationType = { calibrationType(it) },
        )
        pad.setPointer(speed, sensitivity)
        pad.setStickShape(stickDeadzone, stickExponent)
        pad.setStickShapes(stickShapes)
        pad.setTurbo(turboButtons, turboRate)
        pad.setHold(holdButtons)
        pad.setMacros(macros.filter { it.player == slot })
        pad.setGyroAim(gyroAimMode, gyroAimSensitivity)
        pad.motionAxes = motionAxes
        pad.restoreGyroBiases(restoredBiases)
        if (slot == 1) pad.setTouchMode(touchMuted)
        pad.setMenu(menuFor(slot))
        pad.setMuted(mutedFor(slot))
        val router = RumbleRouter(rumbleTarget, clockMs = { clockNs() / 1_000_000 })
        router.setSettings(rumbleOn, rumbleIntensity)
        pad.onRumble = { strong, weak ->
            // Once per player: proves the game (or browser) really asks this pad to vibrate.
            if ((strong > 0 || weak > 0) && rumbleLogged.add(slot)) log(ShellText.t("rumble_requested", slot))
            router.setSources(pad.snapshot().keys.map { it.removePrefix("F:side:") })
            router.update(strong, weak)
            router.tick()
        }
        if (pad.open() < 0) { log(ShellText.t("player_pad_failed", slot)); return null }
        pads[slot] = pad
        routers[slot] = router
        if (slot > 1) log(ShellText.t("player_new_pad", slot))
        return pad
    }

    private companion object {
        const val CAPTURE_LONG_MS = 600L
        const val HOME_LONG_MS = 800L
        const val HOME_PULSE_MS = 100L
        const val SWIPE_EVERY_MS = 450L
        const val MENU_BUTTONS = Btn.UP or Btn.DOWN or Btn.LEFT or Btn.RIGHT or Btn.A or Btn.B
    }
}
