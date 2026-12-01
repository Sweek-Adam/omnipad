package com.omnipad.shell

import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.omnipad.BridgeConfig
import com.omnipad.IBridge
import com.omnipad.IBridgeCallback
import kotlin.system.exitProcess

/**
 * Shizuku user service: runs in a separate process as the shell user (uid 2000), which is allowed
 * to open /dev/uinput (group uhid) and /dev/input/event* (group input).
 */
class BridgeService : IBridge.Stub() {

    @Volatile private var hub: PlayerHub? = null
    @Volatile private var reader: EvdevReader? = null
    @Volatile private var dsu: DsuServer? = null
    private var profileLabel = ""
    @Volatile private var callback: IBridgeCallback? = null
    private val rumbleTarget = object : RumbleTarget {
        override fun rumble(sourceKey: String, strong: Int, weak: Int): Boolean = when {
            sourceKey == RumbleRouter.PHONE -> callAppRumble(-1, strong, weak)
            sourceKey.endsWith(":jc2") -> callAppRumble(if (sourceKey.startsWith("L:")) 0 else 1, strong, weak)
            // Joy-Con 1: the kernel driver when it has force feedback, otherwise straight over Bluetooth.
            sourceKey.contains(":jc1:") -> jc1Route.rumble(sourceKey, strong, weak)
            else -> padRoute.rumble(sourceKey, strong, weak)
        }
    }

    /** Android input device per real-controller key (for the app's vibrator fallback), resolved once. */
    private val padIds = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Real controllers: the kernel when the shell may write to the node, otherwise the app (Android vibrator). */
    private val padRoute = RumbleRoute(
        kernel = { key, s, w -> reader?.rumble(key, s, w) == true },
        fallback = fallback@{ key, s, w ->
            val id = padIds[key] ?: reader?.padIdentity(key)
                ?.let { AndroidInputIds.forPad(it.name, it.vendor, it.product, it.btAddress.orEmpty()) }
                ?.also { padIds[key] = it }
                ?: return@fallback false
            runCatching { callback?.onPadRumble(id, s, w) }.isSuccess
        },
    )

    private val jc1Rumble by lazy { Jc1BluetoothRumble(::log) }
    private val jc1Route = RumbleRoute(
        kernel = { key, s, w -> reader?.rumble(key, s, w) == true },
        fallback = { key, s, w -> jc1Rumble.rumble(reader?.btAddress(key), key.startsWith("L:"), s, w) },
    )

    private fun callAppRumble(side: Int, strong: Int, weak: Int): Boolean {
        val cb = callback ?: return false
        return runCatching { cb.onRumble(side, strong, weak) }.isSuccess
    }
    private val logLines = ArrayDeque<String>()
    private val loadError: String? = try {
        System.loadLibrary("omnipad"); null
    } catch (t: Throwable) {
        t.toString()
    }

    private fun log(msg: String) = synchronized(logLines) {
        logLines.addLast(msg)
        while (logLines.size > 12) logLines.removeFirst()
    }

    @Synchronized
    override fun start(bundle: Bundle): String {
        val c = BridgeConfig.fromBundle(bundle)
        ShellText.lang = c.lang
        loadError?.let { return ShellText.t("native_missing", it) }
        // A restart while running (another type for a per-app profile, the Type action) keeps the players as they
        // were: split, sideways, order and gyro recentre. After stop() there is no hub, so a start begins afresh.
        val previousLayout = hub?.layout()
        stopInternal()
        padIds.clear() // Android input device ids change when controllers reconnect
        val profile = Profile.forId(c.profileId)
        val h = PlayerHub(
            profile, c.nintendoLayout, c.cursorMode, c.motionEnabled, rumbleTarget = rumbleTarget, log = ::log,
            playerTypes = parsePlayerTypes(c.playerTypes),
        )
        h.setPointer(c.speed, c.sensitivity)
        h.setStickShape(c.stickDeadzone, c.stickCurve)
        h.setStickShapes(StickShapes.parse(c.stickShapes))
        h.setTurbo(c.turboButtons, c.turboRate)
        h.setGyroAim(c.gyroAimMode, c.gyroAimSensitivity)
        touch.gyroSensitivity = c.gyroAimSensitivity
        h.setHold(c.holdButtons)
        h.setOneHand(c.oneHand)
        h.setMacros(decodeMacros(c.macros))
        h.setRumble(c.rumbleEnabled, c.rumbleIntensity)
        h.players.mergeAll = c.mergeAll
        previousLayout?.let { h.restoreLayout(it) }
        h.players.gesturesEnabled = gesturesEnabled
        h.setMuted(testMode)
        h.setTouchMuted(touchActive)
        h.setRemap(Remap.parse(c.remap))
        h.setMotionAxes(MotionAxes.parse(c.motionAxes))
        h.setStickCals(StickCals.parse(c.stickCals))
        homeRing = c.homeRing
        padLightsSent.clear()
        specials = c
        h.familyOf = { reader?.families()?.get(it) }
        h.setSpecials(c.captureButton, c.quickMenu, c.androidNav, c.sleepMinutes)
        h.setQuickMenuSlot(menuSlot)
        h.onAction = { a ->
            if (a is HubAction.NavScroll) {
                // One swipe at a time (each `input` costs a VM start): extra ones are dropped, never queued.
                if (scrolling.compareAndSet(false, true)) scroller.execute { try { runCatching { handle(a) } } finally { scrolling.set(false) } }
            } else {
                actions.execute { runCatching { handle(a) } }
            }
        }
        h.onDisconnect = { key -> padLightsSent.forget(key); padIds.remove(key) }
        startNavPoll()
        h.onPlayer = { key, slot ->
            when {
                // Recorded as sent only once it reached the controller: a later reroute retries (Android id not known yet).
                key.startsWith("F:") -> if (padLightsSent.claim(key, slot)) actions.execute {
                    if (!sendPadLights(key, slot)) padLightsSent.failed(key, slot)
                }
                key.endsWith(":jc2") -> runCatching { callback?.onPlayerLed(if (key.startsWith("L:")) 0 else 1, slot) }
                key.contains(":jc1:") -> {
                    if (key.startsWith("R:")) jc1Rumble.homeRing(reader?.btAddress(key), homeRing)
                    // sysfs is often not writable from the shell (Samsung): the app sets it through Android.
                    reader?.setPlayerLed(key, slot)
                    val deviceId = reader?.btAddress(key)?.let { AndroidInputIds.forAddress(it) } ?: -1
                    runCatching { callback?.onJoyCon1Led(if (key.startsWith("L:")) 0 else 1, slot, deviceId) }
                }
            }
        }
        h.onGesture = {
            // Confirm pair / split / sideways on every Joy-Con 2 by blinking its (new) player number.
            for (info in h.snapshot()) for (k in info.sources) if (k.endsWith(":jc2")) {
                runCatching { callback?.onPlayerLedBlink(if (k.startsWith("L:")) 0 else 1, info.slot) }
            }
        }
        val fd = h.start()
        if (fd < 0) return ShellText.t("pad_create_failed")
        hub = h
        h.setTouchMuted(touchActive) // again: the injector may have changed it while the hub was being built
        profileLabel = profile.label
        log(ShellText.t("pad_created", profile.deviceName))
        if (c.switch1 || c.gamepads) {
            reader = EvdevReader(h, c.switch1, c.gamepads, ::log).also { r ->
                h.calibrationType = r::calibrationType
                r.start()
            }
        }
        if (c.dsu) dsu = DsuServer(h, ::log).also { it.start() }
        return "OK"
    }

    @Synchronized
    override fun stop() {
        touch.stop() // fingers up and touchscreen gone; the next start sends the layouts again
        recorder.stop() // the MP4 is finished before the service may go away
        menuSlot = 0
        stopInternal()
    }

    // ---- Special buttons (lot C) ----

    /** Runs what the hub asks for, off the hub lock and the reader thread (spawning `input` costs a VM start). */
    private val actions = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "hub-actions").apply { isDaemon = true } }

    private val scroller = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "nav-scroll").apply { isDaemon = true } }
    private val scrolling = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Settings of the last start / update (capture, quick menu, navigation, sleep delay). */
    @Volatile private var specials = BridgeConfig()

    /** Player whose quick menu the app shows (0 = none); kept for a hub created later (type change from the menu). */
    @Volatile private var menuSlot = 0

    /** Player last shown on each PlayStation controller's lights, so they are sent only on a change. */
    private val padLightsSent = LightsSent()

    private val recorder = ScreenRecorder(
        onStarted = {
            log(ShellText.t("record_started"))
            runCatching { callback?.onCapture(1, "") }
        },
        onStopped = { files ->
            log(ShellText.t("record_stopped", files.size))
            runCatching { callback?.onCapture(2, files.joinToString("\n")) }
        },
        onFailed = { why ->
            log(ShellText.t("record_failed", why))
            runCatching { callback?.onCapture(3, why) }
        },
    )

    private fun handle(a: HubAction) {
        when (a) {
            HubAction.Screenshot -> if (run("input", "keyevent", "120")) runCatching { callback?.onCapture(0, "") }
            HubAction.RecordToggle -> recorder.toggle()
            is HubAction.QuickMenu -> runCatching { callback?.onQuickMenu(a.slot) }
            is HubAction.MenuKey -> runCatching { callback?.onQuickMenuKey(a.key) }
            HubAction.NavHome -> run("input", "keyevent", "3")
            is HubAction.NavScroll -> {
                val g = DisplayGeometry.read() ?: return
                val (w, h) = if (g.rotation and 1 == 1) g.naturalH to g.naturalW else g.naturalW to g.naturalH
                val s = navSwipe(a.rx, a.ry, w, h) ?: return
                run("input", "swipe", s[0].toString(), s[1].toString(), s[2].toString(), s[3].toString(), "200")
            }
            is HubAction.Sleep -> sleep(a.keys)
        }
    }

    /** Runs a short shell command; true when it ended well within 5 s. */
    private fun run(vararg cmd: String): Boolean = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        p.outputStream.close()
        if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) { p.destroyForcibly(); false } else p.exitValue() == 0
    }.getOrDefault(false)

    /** Sleep of a whole idle player: Joy-Con 2 by the app (BLE), the others through Android's Bluetooth HID host. */
    private fun sleep(keys: List<String>) {
        val minutes = specials.sleepMinutes
        val names = reader?.names().orEmpty()
        for (key in keys) {
            val label = names[key] ?: key.substringBeforeLast(':')
            when {
                key.endsWith(":jc2") -> {
                    log(ShellText.t("sleep_done", label, minutes))
                    runCatching { callback?.onSleep(if (key.startsWith("L:")) 0 else 1, minutes) }
                }
                else -> {
                    val address = reader?.btAddress(key)
                    if (address == null) { log(ShellText.t("sleep_not_bluetooth", label)); continue }
                    jc1Rumble.disconnect(address) { ok -> log(ShellText.t(if (ok) "sleep_done" else "sleep_failed", label, minutes)) }
                }
            }
        }
    }

    /** PlayStation controller [key] shows player [slot] on its lights (the app drives them through Android). */
    /** False when the lights could not be sent (Android id not resolved yet, no app): to retry later. */
    private fun sendPadLights(key: String, slot: Int): Boolean {
        val family = reader?.families()?.get(key) ?: return false
        if (family != "playstation") return true // nothing to send, ever
        val id = padIds[key] ?: reader?.padIdentity(key)
            ?.let { AndroidInputIds.forPad(it.name, it.vendor, it.product, it.btAddress.orEmpty()) }
            ?.also { padIds[key] = it }
            ?: return false
        val cb = callback ?: return false
        return runCatching { cb.onPadLights(id, slot) }.isSuccess
    }

    @Volatile private var navThread: Thread? = null
    @Volatile private var homePackages: Set<String>? = null

    /** Every second while "Android navigation" is on: is the app in front the home screen or the system UI? */
    private fun startNavPoll() {
        if (navThread != null) return
        navThread = Thread({
            while (true) {
                try { Thread.sleep(1000) } catch (_: InterruptedException) { break }
                val h = hub ?: continue
                h.navContext = specials.androidNav && runCatching { ForegroundApp.packageName() in homes() }.getOrDefault(false)
            }
        }, "nav-poll").apply { isDaemon = true; start() }
    }

    /** Default home app (resolved once it answers) and the system UI. */
    private fun homes(): Set<String> {
        homePackages?.let { return it }
        val out = processOutput(
            listOf("cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME"),
            5000,
        )?.toString(Charsets.UTF_8) ?: return setOf(SYSTEM_UI)
        val home = parseHomePackage(out) ?: return setOf(SYSTEM_UI)
        return setOf(home, SYSTEM_UI).also { homePackages = it }
    }

    override fun setQuickMenuSlot(slot: Int) {
        menuSlot = slot
        hub?.setQuickMenuSlot(slot)
    }

    override fun stopScreenRecording() {
        Thread { recorder.stop() }.start()
    }

    override fun emulatorPads(): String = encodePlayerPads(currentPlayerPads())
    override fun readEmulatorFile(path: String): String? = EmulatorFiles.read(path)
    override fun emulatorFileExists(path: String): Boolean = EmulatorFiles.exists(path)
    override fun writeEmulatorFile(path: String, content: String): Boolean = EmulatorFiles.write(path, content)
    override fun isProcessRunning(pkg: String): Boolean = EmulatorFiles.running(pkg)
    override fun forceStop(pkg: String) = EmulatorFiles.forceStop(pkg)
    override fun listEmulatorDir(dir: String): Array<String> = EmulatorFiles.list(dir)
    // On its own thread: it sleeps ~90 ms per pad, and oneway calls (stick updates) would queue behind it.
    override fun announcePads() { Thread { hub?.announcePads() }.start() }

    /** Ordered teardown: no more rumble reports, controllers silenced, readers stopped, devices destroyed. */
    private fun stopInternal() {
        if (homeRing) setHomeRings(false) // a Joy-Con keeps its last state, even once disconnected
        dsu?.close()
        dsu = null
        val h = hub
        hub = null
        h?.stop() // silences rumble before the readers go away
        reader?.stop()
        reader = null
    }

    override fun updateRemote(
        side: Int, buttons: Int, stickX: Int, stickY: Int, connected: Boolean, touchDx: Int, touchDy: Int, sentNs: Long,
    ) {
        val key = (if (side == 0) "L:" else "R:") + "jc2"
        val input = if (side == 0) {
            PadInput(connected, buttons, lx = stickX, ly = stickY, touchDx = touchDx, touchDy = touchDy)
        } else {
            PadInput(connected, buttons, rx = stickX, ry = stickY, touchDx = touchDx, touchDy = touchDy)
        }
        hub?.update(key, input, remoteHopNs(sentNs, android.os.SystemClock.elapsedRealtimeNanos()))
    }

    override fun updateMotion(side: Int, motion: FloatArray) {
        if (motion.size < 6) return
        val key = (if (side == 0) "L:" else "R:") + "jc2"
        val h = hub ?: return
        // A late sample after the disconnect must not bring the source back.
        if (!h.isConnected(key)) return
        h.updateMotion(key, Motion(motion[0], motion[1], motion[2], motion[3], motion[4], motion[5]))
    }

    override fun foregroundPackage(): String = ForegroundApp.packageName()

    /** True while a touch layout drives the touches (player 1's pad muted); kept for a hub created later. */
    @Volatile private var touchActive = false

    private val touch = TouchInjector(
        state = { hub?.touchState() },
        onActive = { on -> touchActive = on; hub?.setTouchMuted(on) },
        log = ::log,
    )

    override fun setTouchLayouts(layouts: String) {
        touch.setLayouts(decodeTouchLayouts(layouts))
    }

    /** Last PNG captured, for [screenshotPart] when the app's file descriptor could not be written. */
    @Volatile private var lastScreenshot = ByteArray(0)

    override fun screenshot(file: ParcelFileDescriptor): Int {
        val rotation = DisplayGeometry.rotation().coerceAtLeast(0)
        lastScreenshot = ByteArray(0) // a copy never read by the app is dropped at the next capture
        // screencap can hang (secure display, busy surface flinger): destroyed after 10 s.
        val png = processOutput(listOf("screencap", "-p"), SCREENCAP_TIMEOUT_MS)
        if (png == null) {
            runCatching { file.close() }
            return -1
        }
        lastScreenshot = png
        val written = runCatching {
            ParcelFileDescriptor.AutoCloseOutputStream(file).use { it.write(png) }
        }.isSuccess
        if (written) lastScreenshot = ByteArray(0) else runCatching { file.close() } // kept only for screenshotPart
        return rotation
    }

    override fun screenshotPart(offset: Int): ByteArray {
        val png = lastScreenshot
        if (offset < 0) return ByteArray(0)
        if (offset >= png.size) {
            lastScreenshot = ByteArray(0) // read to the end: the copy is no longer needed
            return ByteArray(0)
        }
        return png.copyOfRange(offset, minOf(png.size, offset + 256 * 1024))
    }

    private companion object {
        const val SCREENCAP_TIMEOUT_MS = 10_000L
        const val SYSTEM_UI = "com.android.systemui"
    }

    override fun recenterGyro() {
        hub?.recenterGyro()
    }

    override fun updateConfig(bundle: Bundle) {
        val c = BridgeConfig.fromBundle(bundle)
        ShellText.lang = c.lang
        hub?.setPointer(c.speed, c.sensitivity)
        hub?.setStickShape(c.stickDeadzone, c.stickCurve)
        hub?.setStickShapes(StickShapes.parse(c.stickShapes))
        hub?.setTurbo(c.turboButtons, c.turboRate)
        hub?.setGyroAim(c.gyroAimMode, c.gyroAimSensitivity)
        touch.gyroSensitivity = c.gyroAimSensitivity
        hub?.setHold(c.holdButtons)
        hub?.setOneHand(c.oneHand)
        hub?.setMacros(decodeMacros(c.macros))
        hub?.setRumble(c.rumbleEnabled, c.rumbleIntensity)
        hub?.setMergeAll(c.mergeAll)
        hub?.setRemap(Remap.parse(c.remap))
        hub?.setMotionAxes(MotionAxes.parse(c.motionAxes))
        hub?.setStickCals(StickCals.parse(c.stickCals))
        specials = c
        hub?.setSpecials(c.captureButton, c.quickMenu, c.androidNav, c.sleepMinutes)
        // Another type for some players: only their pads are recreated (the global type needs a start).
        hub?.setPlayerTypes(parsePlayerTypes(c.playerTypes), c.cursorMode)
        if (c.homeRing != homeRing) {
            homeRing = c.homeRing
            setHomeRings(homeRing)
        }
    }

    /** Home ring of right Joy-Con 1 (setting "homeRing"); also turned off when OmniPad stops. */
    @Volatile private var homeRing = false

    private fun setHomeRings(on: Boolean) {
        val keys = hub?.snapshot()?.flatMap { it.sources }.orEmpty().filter { it.startsWith("R:") && it.contains(":jc1:") }
        for (k in keys) jc1Rumble.homeRing(reader?.btAddress(k), on)
    }

    override fun setCallback(cb: IBridgeCallback?) {
        callback = cb
    }

    override fun players(): String {
        val arr = org.json.JSONArray()
        val families = reader?.families().orEmpty()
        val motion = hub?.motionSources().orEmpty()
        val drift = hub?.drifting().orEmpty()
        val names = reader?.names().orEmpty()
        for (info in hub?.snapshot().orEmpty()) {
            val fam = org.json.JSONObject()
            for (k in info.sources) families[k]?.let { fam.put(k, it) }
            // Joy-Con 1 addresses, so the app can tell third-party copies (NYXI…) from official ones.
            val addr = org.json.JSONObject()
            for (k in info.sources) if (k.contains(":jc1:")) reader?.btAddress(k)?.let { addr.put(k, it) }
            arr.put(
                org.json.JSONObject().put("slot", info.slot)
                    .put("emulated", hub?.typeOf(info.slot) ?: -1)
                    .put("sources", org.json.JSONArray(info.sources))
                    .put("sideways", org.json.JSONArray(info.sideways))
                    .put("families", fam)
                    .put("addresses", addr)
                    .put("motion", org.json.JSONArray(info.sources.filter { it in motion }))
                    .put("drift", org.json.JSONArray(info.sources.filter { it in drift }))
                    .put("types", org.json.JSONObject().apply { for (k in info.sources) put(k, reader?.calibrationType(k) ?: MotionAxes.typeOf(k)) })
                    .put("names", org.json.JSONObject().apply { for (k in info.sources) names[k]?.let { put(k, it) } }),
            )
        }
        return arr.toString()
    }

    override fun batteries(): String = org.json.JSONObject(reader?.batteries().orEmpty() as Map<*, *>).toString()

    override fun liveState(slot: Int): IntArray {
        val h = hub ?: return IntArray(0)
        val st = h.liveState(slot) ?: return IntArray(0)
        // DualSense touchpad click (its own node, watched for display only): shown as the touchpad on the test screen.
        val clicks = reader?.touchpadClicks().orEmpty()
        if (clicks.isNotEmpty() && st.size > 13 && h.snapshot().firstOrNull { it.slot == slot }?.sources?.any { it in clicks } == true) {
            st[13] = st[13] or Btn.CAPTURE
        }
        return st
    }

    override fun startMacroRecording(slot: Int): Boolean = hub?.startMacroRecording(slot) ?: false
    override fun stopMacroRecording(): String = hub?.stopMacroRecording() ?: ""

    override fun startCalibration() { hub?.startCalibration() }
    override fun stopCalibration() { hub?.stopCalibration() }
    override fun calibrationTarget(): String = hub?.calibrationTarget() ?: ""
    override fun rawMotion(key: String): FloatArray = hub?.rawMotion(key) ?: FloatArray(0)
    override fun rawSticks(key: String): IntArray = hub?.rawSticks(key) ?: IntArray(0)

    /** Remembered so a hub created later (start) gets the current value. */
    @Volatile private var gesturesEnabled = false

    @Volatile private var testMode = false

    override fun testRumble(slot: Int): Boolean {
        val h = hub ?: return false
        if (!h.testRumble(slot)) return false
        // The pad holds the rumble for 500 ms then stops it; this explicit stop is a safety net.
        Thread {
            Thread.sleep(600)
            h.endTestRumble(slot)
        }.start()
        return true
    }

    override fun setTestMode(on: Boolean) {
        testMode = on
        hub?.setMuted(on)
    }

    override fun setGesturesEnabled(enabled: Boolean) {
        gesturesEnabled = enabled
        hub?.players?.gesturesEnabled = enabled
    }

    override fun playerAction(action: String, a: Int, b: Int) {
        hub?.playerAction(action, a, b)
    }

    override fun status(): String {
        val h = hub
        val sb = StringBuilder()
        if (h == null) {
            sb.append(ShellText.t("pad_stopped")).append('\n')
        } else {
            sb.append(ShellText.t("pad_active", profileLabel)).append('\n')
            reader?.describe()?.forEach { sb.append(it).append('\n') }
            val inputs = h.inputsSnapshot()
            for (info in h.snapshot()) for (k in info.sources) {
                val s = inputs[k] ?: continue
                val label = when {
                    k.startsWith("F:") -> ShellText.t("label_pad")
                    k.contains("jc2") -> ShellText.t(if (k.startsWith("L:")) "label_left" else "label_right") + " · Switch 2"
                    else -> ShellText.t(if (k.startsWith("L:")) "label_left" else "label_right") + " · Switch 1"
                }
                val (x, y) = if (k.startsWith("R:")) s.rx to s.ry else s.lx to s.ly
                sb.append(ShellText.t("player_line", info.slot, label, Btn.describe(s.buttons), x / 328, y / 328)).append('\n')
            }
        }
        synchronized(logLines) {
            if (logLines.isNotEmpty()) sb.append("-\n").append(logLines.joinToString("\n"))
        }
        return sb.toString()
    }

    override fun destroy() {
        touch.stop()
        recorder.stop()
        stopInternal()
        exitProcess(0)
    }
}
