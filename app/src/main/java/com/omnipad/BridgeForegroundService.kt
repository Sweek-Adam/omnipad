package com.omnipad

import com.omnipad.shell.effectiveType
import com.omnipad.shell.encodePlayerTypes
import com.omnipad.shell.parsePlayerTypes
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.omnipad.ble.Switch2JoyCons
import com.omnipad.shell.BridgeService
import com.omnipad.shell.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku

/**
 * Foreground service that keeps the bridge alive while a game is in front:
 * binds the Shizuku user service (virtual pad + Switch 1 reader) and runs the Switch 2 BLE client.
 */
class BridgeForegroundService : Service() {

    companion object {
        private val _status = MutableStateFlow("")
        val status: StateFlow<String> = _status
        private val _batteries = MutableStateFlow<Map<String, Int>>(emptyMap())
        /** Battery percent per source key (Joy-Con 2 from BLE, others from the shell service). */
        val batteries: StateFlow<Map<String, Int>> = _batteries
        private val _players = MutableStateFlow("[]")
        /** Players as JSON (see IBridge.players). */
        val players: StateFlow<String> = _players
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
        private val _connected = MutableStateFlow(false)
        /** True while the shell service (Shizuku) is bound: "running" alone only means the app side started. */
        val connected: StateFlow<Boolean> = _connected
        private val _runningProfile = MutableStateFlow<Int?>(null)
        /**
         * Emulated type the shell runs now (null when stopped): differs from the saved type while a per-app rule
         * applies, so the screens describing the virtual pad use this one.
         */
        val runningProfile: StateFlow<Int?> = _runningProfile
        private val _runningPlayerTypes = MutableStateFlow<String?>(null)
        /** Per-player types the shell runs now (null when stopped): none while a per-app rule applies. */
        val runningPlayerTypes: StateFlow<String?> = _runningPlayerTypes
        private val _batteryEstimates = MutableStateFlow<Map<String, RoughTime>>(emptyMap())
        /** Rough battery time left per source key, once known (after 20 min of drop). */
        val batteryEstimates: StateFlow<Map<String, RoughTime>> = _batteryEstimates

        private const val EXTRA_CONFIG = "config"
        private const val EXTRA_ORIGIN = "origin"
        private const val EXTRA_ORIGIN_DETAIL = "originDetail"
        private const val ACTION_UPDATE = "update"
        private const val ACTION_RECENTER = "recenter"
        private const val ACTION_PLAYER = "player"
        private const val ACTION_NEXT_PROFILE = "next_profile"
        private const val ACTION_NEXT_TYPE = "next_type"
        private const val CHANNEL = "bridge"
        private const val ALERT_CHANNEL = "battery"
        private const val ACTION_STOP = "stop"
        private const val ACTION_STOP_RECORDING = "stop_recording"
        private const val CAPTURE_CHANNEL = "capture"
        private const val RECORDING_NOTIFICATION = 3

        /** Session pauses from the quick menu (not saved): apps whose touch layout is paused, turbo paused. */
        private val touchPaused = java.util.Collections.synchronizedSet(HashSet<String>())
        @Volatile private var turboPausedNow = false

        fun startIntent(context: Context, c: BridgeConfig, origin: StartOrigin = StartOrigin.APP, detail: String? = null): Intent =
            Intent(context, BridgeForegroundService::class.java).putExtra(EXTRA_CONFIG, c.toBundle())
                .putExtra(EXTRA_ORIGIN, origin.id).putExtra(EXTRA_ORIGIN_DETAIL, detail)

        /** Starts OmniPad; [origin] and [detail] (the controller that triggered an automatic start) go to its log. */
        fun start(context: Context, c: BridgeConfig, origin: StartOrigin = StartOrigin.APP, detail: String? = null) {
            context.startForegroundService(startIntent(context, c, origin, detail))
        }

        /** Applies live settings (pointer speed / sensitivity, rumble) to a running bridge. */
        fun update(context: Context, c: BridgeConfig) {
            if (!running.value) return
            context.startService(
                Intent(context, BridgeForegroundService::class.java).setAction(ACTION_UPDATE)
                    .putExtra(EXTRA_CONFIG, c.toBundle()),
            )
        }

        /** Measures the gyro drift now (controller lying still). */
        fun recenterGyro(context: Context) {
            if (!running.value) return
            context.startService(Intent(context, BridgeForegroundService::class.java).setAction(ACTION_RECENTER))
        }

        /**
         * Player card actions: "split", "pair", "move", "sideways", "upright". Sent straight to the shell on a worker
         * thread, then the players list is read again at once, so the card updates without waiting for the next poll.
         */
        fun playerAction(context: Context, action: String, a: Int, b: Int) {
            if (!running.value) return
            val s = instance
            if (s != null) { s.runPlayerAction(action, a, b); return }
            context.startService(
                Intent(context, BridgeForegroundService::class.java).setAction(ACTION_PLAYER)
                    .putExtra("action", action).putExtra("a", a).putExtra("b", b),
            )
        }

        /** The emulator file / process calls of the running shell, null when OmniPad is stopped. */
        fun emulatorBridge(): com.omnipad.emu.EmuBridge? = instance?.bridge?.let { com.omnipad.emu.ShellEmuBridge(it) }

        /** Live state of a player's virtual pad (test screen), null when unavailable. Blocking binder call. */
        fun liveState(slot: Int): IntArray? = instance?.bridge?.let { b ->
            runCatching { b.liveState(slot) }.getOrNull()?.takeIf { it.size >= 13 }
        }

        /** Calibration assistant: the next controller whose stick is clicked becomes the target. Blocking binder call. */
        fun startCalibration() {
            instance?.bridge?.let { b -> runCatching { b.startCalibration() } }
        }

        /** Leaves the stick-click selection mode. Blocking binder call. */
        fun stopCalibration() {
            instance?.bridge?.let { b -> runCatching { b.stopCalibration() } }
        }

        /** Source key of the clicked controller, null while none. Blocking binder call. */
        fun calibrationTarget(): String? = instance?.bridge?.let { b ->
            runCatching { b.calibrationTarget() }.getOrNull()?.takeIf { it.isNotEmpty() }
        }

        /** Raw motion [ax, ay, az (g), gx, gy, gz (deg/s)] of a source, null when unavailable. Blocking binder call. */
        fun rawMotion(key: String): FloatArray? = instance?.bridge?.let { b ->
            runCatching { b.rawMotion(key) }.getOrNull()?.takeIf { it.size >= 6 }
        }

        /** Raw sticks [lx, ly, rx, ry] of a source, null when unavailable. Blocking binder call. */
        fun rawSticks(key: String): IntArray? = instance?.bridge?.let { b ->
            runCatching { b.rawSticks(key) }.getOrNull()?.takeIf { it.size >= 4 }
        }

        /** Starts recording player [slot]'s buttons for a macro; false when not possible. Blocking binder call. */
        fun startMacroRecording(slot: Int): Boolean = instance?.bridge?.let { b ->
            runCatching { b.startMacroRecording(slot) }.getOrDefault(false)
        } ?: false

        /** Ends the recording: its steps (shell.encodeMacroSteps), "" when nothing. Blocking binder call. */
        fun stopMacroRecording(): String = instance?.bridge?.let { b ->
            runCatching { b.stopMacroRecording() }.getOrNull()
        }.orEmpty()

        @Volatile private var instance: BridgeForegroundService? = null

        /** Emulated type the running bridge uses (null when stopped), for the diagnostic report. */
        fun runningType(): Int? = _runningProfile.value

        /** True while a per-app rule chose what runs, for the diagnostic report. */
        fun appRuleApplied(): Boolean = instance?.appProfileActive == true

        /** Gestures wanted by the app (true while it is on screen); re-sent whenever the shell service (re)starts. */
        @Volatile private var gesturesWanted = false

        /** Test screen open (pads muted); re-sent whenever the shell service (re)starts. */
        @Volatile private var testModeWanted = false

        fun setTestMode(on: Boolean) {
            testModeWanted = on
            val b = instance?.bridge ?: return
            Thread { runCatching { b.setTestMode(on) } }.start()
        }

        /** Package of the app in front, null when unknown or not running. Blocking binder call (not on the main thread). */
        fun foregroundPackage(): String? = instance?.bridge?.let { b ->
            runCatching { b.foregroundPackage() }.getOrNull()?.takeIf { it.isNotEmpty() }
        }

        /**
         * Sends the touch layouts of the apps whose rule has touch on to the running shell (after an edit in the
         * Per-app profiles card or the layout editor). Also sent at every start.
         */
        fun pushTouchLayouts(context: Context) {
            val b = instance?.bridge ?: return
            val text = touchLayoutsText(context)
            Thread { runCatching { b.setTouchLayouts(text) } }.start()
        }

        /** Touch layouts of the apps whose rule has touch on, paused ones included. */
        private fun allTouchLayouts(context: Context): String {
            val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            return activeTouchLayouts(
                decodeAppRules(prefs.getString(APP_RULES_KEY, "") ?: ""), prefs.getString(TOUCH_LAYOUTS_KEY, "") ?: "",
            )
        }

        private fun touchLayoutsText(context: Context): String {
            return dropTouchLayouts(allTouchLayouts(context), synchronized(touchPaused) { touchPaused.toSet() })
        }

        /**
         * Screenshot of the screen as it is now, taken by the shell, into [file] (PNG). Returns the display rotation
         * (0..3), or -1 when OmniPad is not running or the capture failed. Blocking binder calls (not on the main thread).
         */
        fun screenshot(file: java.io.File): Int {
            val b = instance?.bridge ?: return -1
            val rotation = runCatching {
                android.os.ParcelFileDescriptor.open(
                    file,
                    android.os.ParcelFileDescriptor.MODE_WRITE_ONLY or android.os.ParcelFileDescriptor.MODE_CREATE or
                        android.os.ParcelFileDescriptor.MODE_TRUNCATE,
                ).use { pfd -> b.screenshot(pfd) }
            }.getOrDefault(-1)
            if (rotation < 0) return -1
            if (isImage(file)) return rotation
            // The shell could not write to the app's file: read the PNG it kept, in parts.
            return runCatching {
                file.outputStream().use { out ->
                    var offset = 0
                    while (true) {
                        val part = b.screenshotPart(offset)
                        if (part.isEmpty()) break
                        out.write(part)
                        offset += part.size
                    }
                }
                if (isImage(file)) rotation else -1
            }.getOrDefault(-1)
        }

        /** True when [file] holds an image Android can decode (a truncated or empty PNG is not one). */
        private fun isImage(file: java.io.File): Boolean {
            if (!file.exists() || file.length() == 0L) return false
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.path, bounds)
            return bounds.outWidth > 0 && bounds.outHeight > 0
        }

        /** How often the app in front is checked for a per-app profile. */
        private const val APP_PROFILE_POLL_MS = 2000L

        /** How often the play time counted is written to the preferences. */
        private const val PLAY_FLUSH_MS = 60_000L

        /** Test screen "Vibration": rumbles player [slot]'s controllers. Blocking binder call (IO thread). */
        fun testRumble(slot: Int): Boolean = instance?.bridge?.let { b -> runCatching { b.testRumble(slot) }.getOrDefault(false) } ?: false

        fun setGesturesEnabled(enabled: Boolean) {
            gesturesWanted = enabled
            val b = instance?.bridge ?: return
            Thread { runCatching { b.setGesturesEnabled(enabled) } }.start()
        }

        /** Time given to Shizuku to start the shell service before retrying (its own starter gives up after 5 s). */
        private const val BIND_TIMEOUT_MS = 12_000L

        fun stop(context: Context) {
            context.startService(Intent(context, BridgeForegroundService::class.java).setAction(ACTION_STOP))
        }

        /** The Stop action (notification, widget). */
        fun stopPendingIntent(context: Context): PendingIntent = PendingIntent.getService(
            context, 1, Intent(context, BridgeForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

        /**
         * Start button of the widget: goes through [GameLaunchActivity] (no game), which checks Shizuku and the
         * Bluetooth permissions like the tile and reads the saved configuration when tapped, so a setting changed
         * while OmniPad was stopped is never replaced by the one current when the widget was drawn.
         */
        fun widgetStartPendingIntent(context: Context): PendingIntent = GameLaunchActivity.pendingIntent(context, null, 8)

        /**
         * Saves [type] as the default emulated type (type widget). While OmniPad runs, the bridge is recreated with it
         * like with the notification's Type action; while stopped it is only saved. Main thread.
         */
        fun setDefaultType(context: Context, type: Int) {
            val s = instance
            if (s != null && running.value) { s.applyDefaultType(type); return }
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("profile", type).apply()
            Widgets.refreshStatus(context.applicationContext)
        }

        /**
         * Makes [name] the active remap profile (automation command). While OmniPad runs it applies at once, like the
         * notification's profile action; while stopped it is only saved. Main thread.
         */
        fun setRemapProfile(context: Context, name: String) {
            RemapStore.setActive(context, name)
            val s = instance
            if (s != null && running.value) s.applyActiveRemap()
        }

        /** Widgets redrawn at most this often while OmniPad runs (start and stop are drawn at once). */
        private const val WIDGET_MIN_INTERVAL_MS = 3000L
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    private fun runPlayerAction(action: String, a: Int, b: Int) {
        val br = bridge ?: return
        worker.execute {
            runCatching { br.playerAction(action, a, b) }
            runCatching { br.players() }.getOrNull()?.let { _players.value = it }
        }
    }
    @Volatile private var bridge: IBridge? = null
    /** What the shell runs: the controller type it was started with and the last settings sent (main thread). */
    @Volatile private var config: BridgeConfig? = null
        set(value) {
            field = value
            _runningProfile.value = value?.profileId
            _runningPlayerTypes.value = value?.playerTypes
        }
    /** App whose per-app rule chose [config]'s controller type and remap, null when none applies. */
    @Volatile private var appRulePackage: String? = null
    /** True while a per-app rule chose [config]'s controller type or remap. */
    private val appProfileActive get() = appRulePackage != null
    private var switch2: Switch2JoyCons? = null
    private var jc1Leds: JoyCon1Leds? = null
    private val appLog = ArrayDeque<String>()

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, BridgeService::class.java.name))
            .daemon(false)
            .processNameSuffix("bridge")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val b = IBridge.Stub.asInterface(binder ?: return)
            bridge = b
            _connected.value = true
            main.removeCallbacks(bindWatchdog)
            runCatching { b.setCallback(bridgeCallback) }
            config?.let { startPad(b, it) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            bridge = null
            _connected.value = false
            silenceRumble() // nobody will send the "stop" any more
            log(getString(R.string.notif_shizuku_service_stopped))
        }
    }

    private fun startPad(b: IBridge, c: BridgeConfig) = Thread {
        runCatching { b.setGesturesEnabled(gesturesWanted) }
        runCatching { b.setTestMode(testModeWanted) }
        runCatching { b.setTouchLayouts(touchLayoutsText(this)) }
        val result = runCatching { b.start(shellConfig(c, turboPausedNow).toBundle()) }
            .getOrElse { getString(R.string.notif_error, it.message.toString()) }
        log(if (result == "OK") getString(R.string.notif_virtual_pad_ready) else result)
    }.start()

    /** Rumble requests coming back from the shell service. */
    private val bridgeCallback = object : IBridgeCallback.Stub() {
        override fun onRumble(side: Int, strong: Int, weak: Int) {
            if (side >= 0) switch2?.rumble(side, strong, weak) else main.post { phoneRumble(strong, weak) }
        }

        override fun onPlayerLed(side: Int, player: Int) {
            switch2?.setPlayerLed(side, player)
        }

        override fun onPlayerLedBlink(side: Int, player: Int) {
            switch2?.blinkPlayerLed(side, player)
        }

        override fun onPadRumble(deviceId: Int, strong: Int, weak: Int) {
            main.post { padRumble(deviceId, strong, weak) }
        }

        override fun onJoyCon1Led(side: Int, player: Int, deviceId: Int) {
            main.post { jc1Leds?.set(side, player, deviceId) }
        }

        override fun onCapture(event: Int, detail: String?) {
            main.post { captureEvent(event, detail.orEmpty()) }
        }

        override fun onQuickMenu(slot: Int) {
            // The app in front is read off the main thread (blocking binder call), then the menu is shown.
            worker.execute {
                menuPackage = foregroundPackage()
                main.post { openQuickMenu(slot) }
            }
        }

        override fun onQuickMenuKey(key: Int) {
            main.post { quickMenu.key(key) }
        }

        override fun onSleep(side: Int, minutes: Int) {
            switch2?.disconnect(side, minutes)
        }

        override fun onPadLights(deviceId: Int, player: Int) {
            main.post { padLights?.set(deviceId, player) }
        }
    }

    // ---- Lot C: capture button, quick menu, PlayStation lights ----

    private var padLights: DualSenseLights? = null

    /** Package in front when the quick menu opened (its touch layout is the one the menu pauses). */
    @Volatile private var menuPackage: String? = null

    private val quickMenu by lazy {
        QuickMenu(this, object : QuickMenuHost {
            override fun batteryLines(): List<String> = expandedText(_batteries.value).lines().filter { it.isNotBlank() }
            override fun typeLabel(slot: Int): String {
                val c = config
                val type = effectiveType(c?.profileId ?: savedType(), parsePlayerTypes(c?.playerTypes.orEmpty()), slot)
                return PROFILE_LABELS.getOrElse(type) { PROFILE_LABELS[0] }
            }
            override fun nextType(slot: Int) {
                val c = config
                val change = quickMenuTypeChange(c?.profileId ?: savedType(), parsePlayerTypes(c?.playerTypes.orEmpty()), slot)
                if (c == null || change.global != c.profileId) applyDefaultType(change.global) else applyPlayerTypes(change.playerTypes)
            }
            override fun touchPaused(): Boolean? {
                val pkg = menuPackage
                return if (!hasTouchLayout(allTouchLayouts(this@BridgeForegroundService), pkg)) null else pkg in touchPaused
            }
            override fun toggleTouch() {
                val pkg = menuPackage ?: return
                if (touchPaused() == null) return
                if (!touchPaused.remove(pkg)) touchPaused += pkg
                pushTouchLayouts(this@BridgeForegroundService)
            }
            override fun turboPaused(): Boolean? = if ((config?.turboButtons ?: 0) == 0) null else turboPausedNow
            override fun toggleTurbo() {
                val c = config ?: return
                if (c.turboButtons == 0) return
                turboPausedNow = !turboPausedNow
                bridge?.let { b -> runCatching { b.updateConfig(shellConfig(c, turboPausedNow).toBundle()) } }
            }
            override fun nintendoLayout(): Boolean = config?.nintendoLayout == true
            override fun menuShown(slot: Int) {
                bridge?.let { b -> runCatching { b.setQuickMenuSlot(slot) } }
            }
        })
    }

    private fun openQuickMenu(slot: Int) {
        if (!_running.value) return
        if (!quickMenu.show(slot)) {
            android.widget.Toast.makeText(this, getString(R.string.quick_menu_no_permission), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** Capture button events from the shell (main thread): toasts, the recording notification, the media scan. */
    private fun captureEvent(event: Int, detail: String) {
        val nm = getSystemService(NotificationManager::class.java)
        fun toast(text: String) = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
        when (event) {
            0 -> toast(getString(R.string.capture_screenshot_toast))
            1 -> {
                nm.createNotificationChannel(NotificationChannel(CAPTURE_CHANNEL, getString(R.string.notif_channel_capture), NotificationManager.IMPORTANCE_LOW))
                val stop = PendingIntent.getService(
                    this, 6, Intent(this, BridgeForegroundService::class.java).setAction(ACTION_STOP_RECORDING),
                    PendingIntent.FLAG_IMMUTABLE,
                )
                nm.notify(
                    RECORDING_NOTIFICATION,
                    Notification.Builder(this, CAPTURE_CHANNEL).setSmallIcon(R.drawable.ic_gamepad)
                        .setContentTitle(getString(R.string.capture_recording_title))
                        .setContentText(getString(R.string.capture_recording_text))
                        .setOngoing(true).setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis())
                        .addAction(Notification.Action.Builder(null, getString(R.string.capture_recording_stop), stop).build())
                        .build(),
                )
            }
            2 -> {
                nm.cancel(RECORDING_NOTIFICATION)
                val files = detail.lines().filter { it.isNotBlank() }
                if (files.isNotEmpty()) {
                    android.media.MediaScannerConnection.scanFile(this, files.toTypedArray(), null, null)
                    toast(getString(R.string.capture_saved_toast))
                }
            }
            3 -> {
                nm.cancel(RECORDING_NOTIFICATION)
                toast(getString(R.string.capture_failed_toast, detail))
            }
        }
    }

    /**
     * Vibrates a real controller through Android (the shell may not write to its node on Samsung): the first motor
     * gets the strong level, the second the weak one, as long as the game asks (stopped by a 0/0 request).
     */
    private fun padRumble(deviceId: Int, strong: Int, weak: Int) {
        val vm = android.view.InputDevice.getDevice(deviceId)?.vibratorManager ?: return
        val ids = vm.vibratorIds
        if (ids.isEmpty()) return
        if (strong <= 0 && weak <= 0) { vm.cancel(); return }
        fun amp(level: Int) = (level shr 8).coerceIn(0, 255)
        val combo = android.os.CombinedVibration.startParallel()
        var any = false
        ids.forEachIndexed { i, id ->
            val a = if (ids.size == 1) amp(maxOf(strong, weak)) else amp(if (i == 0) strong else weak)
            if (a > 0) { combo.addVibrator(id, android.os.VibrationEffect.createOneShot(10_000, a)); any = true }
        }
        if (any) vm.vibrate(combo.combine()) else vm.cancel()
    }

    /** Vibrates the phone when no controller can (option "Vibrate the phone"). */
    private fun phoneRumble(strong: Int, weak: Int) {
        val vibrator = getSystemService(android.os.VibratorManager::class.java).defaultVibrator
        val amp = (maxOf(strong, weak) shr 8).coerceIn(0, 255)
        if (amp == 0 || config?.phoneRumbleFallback != true) {
            vibrator.cancel()
        } else {
            vibrator.vibrate(android.os.VibrationEffect.createOneShot(10_000, amp))
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            refreshStatus()
            if (autoStopIfIdle()) return
            main.postDelayed(this, 500)
        }
    }

    /** Every 2 s: the app in front is read on the worker thread, and its profile applied on the main thread. */
    private val appProfilePoll = object : Runnable {
        override fun run() {
            main.postDelayed(this, APP_PROFILE_POLL_MS)
            val wasActive = appProfileActive
            worker.execute { checkAppProfile(wasActive) }
        }
    }

    private val autoPreparer by lazy {
        com.omnipad.emu.AutoPreparer(com.omnipad.emu.EmuState(this)) { com.omnipad.emu.installedCatalogPackages(this) }
    }

    /** Worker thread: emulators prepared once are kept in step with the players (automatic update). */
    private fun emulatorTick(foreground: String?) {
        val br = bridge ?: return
        runCatching {
            autoPreparer.tick(com.omnipad.emu.ShellEmuBridge(br), foreground, _players.value) { runCatching { br.announcePads() } }
        }
    }

    /** App in front at the previous poll (worker thread), for [stablePackage]. */
    private var lastForeground: String? = null

    /**
     * Worker thread: works out the per-app configuration; does nothing at all while there are no rules. Acts only
     * on an app seen at two polls in a row, and builds the full configuration (and the labels) only when the
     * controller type, the remap or the rule applied changes.
     */
    private fun checkAppProfile(overrideActive: Boolean) {
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val rules = decodeAppRules(prefs.getString(APP_RULES_KEY, "") ?: "")
        // Polled even without rules: the play time counts the game in front.
        val polled = foregroundPackage() // null = unknown: keep what runs
        countPlayTime(polled, rules)
        emulatorTick(polled)
        if (rules.isEmpty() && !overrideActive) { lastForeground = null; return }
        val pkg = stablePackage(lastForeground, polled)
        lastForeground = polled
        if (pkg == null) return
        if (pkg == packageName) return // OmniPad itself in front: no switch while the user is in its settings
        val applied = config ?: return
        val remaps = RemapStore.profiles(this)
        val remapText = { name: String -> remaps.firstOrNull { it.name == name }?.text }
        val rule = rules.firstOrNull { it.packageName == pkg }
        // Only the per-app fields first: nothing else is read while what runs is already right.
        val activeName = RemapStore.activeName(this)
        val activeRemap = remaps.firstOrNull { it.name == activeName }?.text ?: ""
        val perApp = configFor(
            BridgeConfig(profileId = prefs.getInt("profile", 0), remap = activeRemap, playerTypes = prefs.getString(ConfigStore.PLAYER_TYPES, "") ?: ""),
            rules, pkg, remapText,
        )
        if (profileSwitch(applied, perApp) == ProfileSwitch.NONE && rule?.packageName == appRulePackage) return
        val base = ConfigStore.load(this)
        var target = configFor(base, rules, pkg, remapText)
        // The touchpad cursor only exists when player 1 is a PS5 (ConfigStore decides it from the saved types).
        target = target.copy(cursorMode = cursorFor(target.profileId, target.playerTypes, prefs.getInt("cursor", 0)))
        val profileLabel = PROFILE_LABELS.getOrElse(target.profileId) { PROFILE_LABELS[0] } +
            (rule?.remapName?.takeIf { n -> remaps.any { it.name == n } }?.let { " · " + RemapStore.displayName(this, it) } ?: "")
        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
        main.post { applyAppProfile(target, rule?.packageName, appLabel, profileLabel) }
    }

    /** Play time not yet written (worker thread): milliseconds by bucket, last poll and last write (elapsedRealtime). */
    private val playPending = HashMap<PlayKey, Long>()
    private var playTickMs: Long? = null
    private var playFlushMs = 0L
    /** Whether a package is a game (category Game), by package: it does not change while installed (worker thread). */
    private val gameCategory = HashMap<String, Boolean>()

    /**
     * Worker thread, every poll: the time since the previous poll goes to the game in front ([pkg]) with the
     * emulated type running. Only a game (category Game, or an app with a per-app rule) counts, never OmniPad, the
     * launcher or any app while the screen is off. Written to the preferences once a minute and at the stop.
     */
    private fun countPlayTime(pkg: String?, rules: List<AppRule>) {
        val now = android.os.SystemClock.elapsedRealtime()
        val delta = playDelta(playTickMs, now, 2 * APP_PROFILE_POLL_MS)
        playTickMs = now
        val type = config?.profileId
        if (pkg != null && pkg != packageName && type != null && delta > 0 && isGame(pkg, rules) &&
            getSystemService(android.os.PowerManager::class.java).isInteractive
        ) {
            val key = PlayKey(java.time.LocalDate.now().toEpochDay(), pkg, type)
            playPending[key] = (playPending[key] ?: 0L) + delta
        }
        if (now - playFlushMs >= PLAY_FLUSH_MS) flushPlayTime()
    }

    private fun isGame(pkg: String, rules: List<AppRule>): Boolean = rules.any { it.packageName == pkg } ||
        gameCategory.getOrPut(pkg) {
            runCatching { packageManager.getApplicationInfo(pkg, 0).category == android.content.pm.ApplicationInfo.CATEGORY_GAME }
                .getOrDefault(false)
        }

    /** Worker thread: adds the whole seconds counted so far to the saved play time (today's leftover ms are kept). */
    private fun flushPlayTime() {
        playFlushMs = android.os.SystemClock.elapsedRealtime()
        if (playPending.isEmpty()) return
        val prefs = getSharedPreferences(PLAY_STATS_PREFS, MODE_PRIVATE)
        var log = decodePlayLog(prefs.getString(PLAY_LOG_KEY, "") ?: "")
        val today = java.time.LocalDate.now().toEpochDay()
        val wall = System.currentTimeMillis()
        val left = HashMap<PlayKey, Long>()
        for ((k, ms) in playPending) {
            if (ms >= 1000) log = log.add(k.day, k.pkg, k.type, ms / 1000, wall)
            if (k.day == today && ms % 1000 > 0) left[k] = ms % 1000
        }
        playPending.clear()
        playPending.putAll(left)
        prefs.edit().putString(PLAY_LOG_KEY, encodePlayLog(log.prune(today))).apply()
    }

    /** Main thread: one restart for another controller type, a live update for another remap or other per-player types, else nothing. */
    private fun applyAppProfile(target: BridgeConfig, rulePackage: String?, appLabel: String, profileLabel: String) {
        val b = bridge ?: return
        val applied = config ?: return
        when (profileSwitch(applied, target)) {
            ProfileSwitch.NONE -> {}
            ProfileSwitch.RESTART -> {
                config = target
                startPad(b, target) // same path as a start: the virtual pads are recreated with the new type
                log(getString(R.string.notif_app_profile, appLabel, profileLabel))
            }
            ProfileSwitch.UPDATE -> {
                config = applied.copy(remap = target.remap, playerTypes = target.playerTypes, cursorMode = target.cursorMode)
                runCatching { b.updateConfig(shellConfig(config!!, turboPausedNow).toBundle()) }
                log(getString(R.string.notif_app_profile, appLabel, profileLabel))
            }
        }
        appRulePackage = rulePackage
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * `adb shell dumpsys activity service com.omnipad/.BridgeForegroundService`: the same diagnostic report as
     * Settings > About, for support (a release build cannot be inspected otherwise). Bluetooth addresses redacted.
     */
    override fun dump(fd: java.io.FileDescriptor?, writer: java.io.PrintWriter, args: Array<out String>?) {
        writer.print(DiagnosticsCollector.report(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_NEXT_TYPE) {
            if (!_running.value) { stopSelf(); return START_NOT_STICKY }
            applyDefaultType(nextControllerType(savedType()))
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_NEXT_PROFILE) {
            val names = RemapStore.profiles(this).map { it.name }
            RemapStore.setActive(this, nextProfile(names, RemapStore.activeName(this)))
            applyActiveRemap()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_PLAYER) {
            val action = intent.getStringExtra("action") ?: return START_NOT_STICKY
            runPlayerAction(action, intent.getIntExtra("a", 0), intent.getIntExtra("b", 0))
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RECENTER) {
            bridge?.let { b -> runCatching { b.recenterGyro() } }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_UPDATE) {
            val c = intent.getBundleExtra(EXTRA_CONFIG)?.let { BridgeConfig.fromBundle(it) } ?: return START_NOT_STICKY
            // A new delay counts from now, so turning the option on never stops OmniPad on the spot.
            if (c.autoStopMinutes != config?.autoStopMinutes) lastPlayerSeenMs = android.os.SystemClock.elapsedRealtime()
            // A live update cannot change the controller type: keep the one running (started, chosen from the
            // notification or a widget, or by a per-app rule); the touchpad cursor only exists on the PS5 type.
            val prefs = getSharedPreferences("settings", MODE_PRIVATE)
            val remaps = RemapStore.profiles(this)
            val merged = liveUpdate(
                config, c, decodeAppRules(prefs.getString(APP_RULES_KEY, "") ?: ""), appRulePackage,
                prefs.getInt("cursor", 0),
            ) { name -> remaps.firstOrNull { it.name == name }?.text }
            config = merged
            padLights?.enabled = merged.padLights
            bridge?.let { b -> runCatching { b.updateConfig(shellConfig(merged, turboPausedNow).toBundle()) } }
            if (_running.value) getSystemService(NotificationManager::class.java).notify(1, buildNotification())
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP_RECORDING) {
            bridge?.let { b -> runCatching { b.stopScreenRecording() } }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        val c = intent?.getBundleExtra(EXTRA_CONFIG)?.let { BridgeConfig.fromBundle(it) } ?: ConfigStore.load(this)
        switch2?.stop()
        switch2 = null
        jc1Leds?.close()
        jc1Leds = if (c.switch1) JoyCon1Leds(this) else null
        padLights?.close()
        padLights = if (c.gamepads) DualSenseLights(this, c.padLights) else null
        config = c
        appRulePackage = null
        _running.value = true
        lastPlayerSeenMs = android.os.SystemClock.elapsedRealtime()
        logStart(intent)

        val b = bridge
        if (b != null) {
            startPad(b, c)
        } else {
            bindWhenShizukuReady()
        }
        if (c.switch2) {
            switch2 = Switch2JoyCons(this, { side, buttons, x, y, connected, dx, dy ->
                // Called right as the BLE packet is decoded: the stamp lets the shell count the binder hop.
                val sentNs = android.os.SystemClock.elapsedRealtimeNanos()
                runCatching { bridge?.updateRemote(side, buttons, x, y, connected, dx, dy, sentNs) }
            }, ::log, onMotion = { side, m -> runCatching { bridge?.updateMotion(side, m) } }).also { it.start() }
            log(getString(R.string.notif_searching_joycon2))
        }
        main.removeCallbacks(poll)
        main.post(poll)
        main.removeCallbacks(appProfilePoll)
        main.postDelayed(appProfilePoll, APP_PROFILE_POLL_MS)
        updateWidgets(force = true)
        BatteryReminder.schedule(this)
        return START_NOT_STICKY
    }

    /**
     * Sends the active remap profile (just changed by the notification or an automation command) to the running
     * bridge. Same path as a live update: under a per-app rule with its own remap, that remap keeps running.
     */
    private fun applyActiveRemap() {
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val remaps = RemapStore.profiles(this)
        val c = remapCycle(
            config, config ?: ConfigStore.load(this), RemapStore.activeText(this),
            decodeAppRules(prefs.getString(APP_RULES_KEY, "") ?: ""), appRulePackage, prefs.getInt("cursor", 0),
        ) { name -> remaps.firstOrNull { it.name == name }?.text }
        config = c
        bridge?.let { b -> runCatching { b.updateConfig(shellConfig(c, turboPausedNow).toBundle()) } }
        getSystemService(NotificationManager::class.java).notify(1, buildNotification())
    }

    /** Emulated type saved as the default (the app's type selector, the notification and the widgets write it). */
    private fun savedType(): Int = getSharedPreferences("settings", MODE_PRIVATE).getInt("profile", Profile.XBOX)
        .let { if (it in PROFILE_LABELS.indices) it else Profile.XBOX }

    /**
     * Saves [type] as the default emulated type and, while OmniPad runs without a per-app rule applied, recreates
     * the virtual pads with it (same path as a per-app profile switch). While a rule applies, only the default
     * changes: it is used when the user leaves that app.
     */
    private fun applyDefaultType(type: Int) {
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        prefs.edit().putInt("profile", type).apply()
        val label = PROFILE_LABELS.getOrElse(type) { PROFILE_LABELS[0] }
        val applied = config
        if (applied != null && appProfileActive) {
            log(getString(R.string.notif_type_default_saved, label))
        } else if (applied != null && applied.profileId != type) {
            val target = applied.copy(profileId = type, cursorMode = cursorFor(type, applied.playerTypes, prefs.getInt("cursor", 0)))
            config = target
            bridge?.let { startPad(it, target) } // without the shell yet, it starts with [config] once bound
            log(getString(R.string.notif_type_changed, label))
        }
        if (_running.value) getSystemService(NotificationManager::class.java).notify(1, buildNotification())
        Widgets.refreshStatus(applicationContext)
    }

    /**
     * Saves the per-player [types] (quick menu: a player with its own type turned it) and sends them live: only the
     * pads whose type changes are recreated by the shell.
     */
    private fun applyPlayerTypes(types: Map<Int, Int>) {
        val text = encodePlayerTypes(types)
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        prefs.edit().putString(ConfigStore.PLAYER_TYPES, text).apply()
        val applied = config ?: return
        val target = applied.copy(playerTypes = text, cursorMode = cursorFor(applied.profileId, text, prefs.getInt("cursor", 0)))
        config = target
        bridge?.let { b -> runCatching { b.updateConfig(shellConfig(target, turboPausedNow).toBundle()) } }
    }

    /** Last time (elapsedRealtime) a player had at least one controller; start time until then. */
    private var lastPlayerSeenMs = 0L

    /**
     * Automatic stop (setting in minutes): stops OmniPad, like its Stop action, once no controller has been
     * connected for that long. Returns true when it stopped.
     */
    private fun autoStopIfIdle(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (com.omnipad.ui.parsePlayers(_players.value).any { it.sources.isNotEmpty() }) lastPlayerSeenMs = now
        val minutes = config?.autoStopMinutes ?: 0
        if (!shouldAutoStop(minutes, lastPlayerSeenMs, now)) return false
        log(getString(R.string.notif_auto_stop, minutes))
        shutdown()
        stopSelf()
        return true
    }

    /** Writes what started OmniPad (app, tile, or a controller connecting) at the top of its log. */
    private fun logStart(intent: Intent?) {
        val detail = intent?.getStringExtra(EXTRA_ORIGIN_DETAIL)
        log(
            when (StartOrigin.parse(intent?.getStringExtra(EXTRA_ORIGIN))) {
                StartOrigin.APP -> getString(R.string.notif_started_app)
                StartOrigin.TILE -> getString(R.string.notif_started_tile)
                StartOrigin.WIDGET -> getString(R.string.notif_started_widget)
                StartOrigin.LIBRARY -> getString(R.string.notif_started_library)
                StartOrigin.AUTOMATION -> getString(R.string.notif_started_automation)
                StartOrigin.AUTO -> getString(R.string.notif_started_auto, detail ?: getString(R.string.notif_started_auto_unknown))
            },
        )
    }

    /** Stops every vibration the app drives (Joy-Con 2 and phone). */
    private fun silenceRumble() {
        switch2?.rumble(0, 0, 0)
        switch2?.rumble(1, 0, 0)
        main.post { getSystemService(android.os.VibratorManager::class.java).defaultVibrator.cancel() }
    }

    private var shizukuListener: Shizuku.OnBinderReceivedListener? = null
    private var bindRetried = false

    /**
     * The shell service never answered: on Samsung phones the Shizuku app is often frozen in the background and
     * its starter gives up after 5 s ("server binder not received"). Retry once, then explain what to change.
     */
    private val bindWatchdog: Runnable = Runnable {
        if (bridge != null || config == null) return@Runnable
        runCatching { Shizuku.unbindUserService(userServiceArgs, connection, true) }
        if (!bindRetried) {
            bindRetried = true
            log(getString(R.string.notif_bridge_retry))
            bindWhenShizukuReady()
        } else {
            log(getString(R.string.notif_bridge_no_answer))
        }
    }

    /**
     * Binds the shell service as soon as Shizuku answers: right after a cold process start (auto-start,
     * tile, notification) its binder arrives asynchronously. Gives up after 8 s with a message.
     */
    private fun bindWhenShizukuReady() {
        fun tryBind(): Boolean {
            if (!Shizuku.pingBinder()) return false
            if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                log(getString(R.string.notif_shizuku_not_allowed))
                return true
            }
            Shizuku.bindUserService(userServiceArgs, connection)
            main.removeCallbacks(bindWatchdog)
            main.postDelayed(bindWatchdog, BIND_TIMEOUT_MS)
            return true
        }
        if (tryBind()) return
        val l = Shizuku.OnBinderReceivedListener {
            main.post {
                shizukuListener?.let { Shizuku.removeBinderReceivedListener(it) }
                shizukuListener = null
                if (config != null) tryBind()
            }
        }
        shizukuListener = l
        Shizuku.addBinderReceivedListenerSticky(l)
        main.postDelayed({
            if (shizukuListener === l) {
                Shizuku.removeBinderReceivedListener(l)
                shizukuListener = null
                log(getString(R.string.notif_shizuku_not_running))
            }
        }, 8000)
    }

    private fun shutdown() {
        shizukuListener?.let { Shizuku.removeBinderReceivedListener(it) }
        shizukuListener = null
        getSystemService(NotificationManager::class.java).let { nm -> alertIds.forEach { nm.cancel(it) } }
        silenceRumble()
        switch2?.stop()
        switch2 = null
        jc1Leds?.close()
        jc1Leds = null
        padLights?.close()
        padLights = null
        if (quickMenu.shown) quickMenu.close()
        touchPaused.clear()
        turboPausedNow = false
        getSystemService(NotificationManager::class.java).cancel(RECORDING_NOTIFICATION)
        bridge?.let { b -> Thread { runCatching { b.stop() } }.start() }
        if (bridge != null || config != null) {
            runCatching { Shizuku.unbindUserService(userServiceArgs, connection, true) }
        }
        bridge = null
        config = null
        _running.value = false
        _connected.value = false
        _batteryEstimates.value = emptyMap()
        bindRetried = false
        main.removeCallbacks(bindWatchdog)
        main.removeCallbacks(poll)
        main.removeCallbacks(appProfilePoll)
        appRulePackage = null
        // The play time counted so far is written, and the next start counts from its own first poll.
        runCatching { worker.execute { flushPlayTime(); playTickMs = null } }
        updateWidgets(force = true)
    }

    override fun onDestroy() {
        instance = null
        shutdown()
        refreshStatus()
        worker.shutdown()
        super.onDestroy()
    }

    private fun log(msg: String) {
        main.post {
            appLog.addLast(msg)
            while (appLog.size > 8) appLog.removeFirst()
            refreshStatus()
        }
    }

    private fun refreshStatus() {
        _players.value = bridge?.let { b -> runCatching { b.players() }.getOrNull() } ?: "[]"
        refreshBatteries()
        val shell = bridge?.let { b -> runCatching { b.status() }.getOrNull() } ?: (getString(R.string.notif_virtual_pad_not_connected) + "\n")
        val ble = switch2?.describe()?.joinToString("\n")?.takeIf { it.isNotEmpty() }
        _status.value = buildString {
            append(shell.trimEnd())
            if (ble != null) append("\n").append(ble)
            if (appLog.isNotEmpty()) append("\n-\n").append(appLog.joinToString("\n"))
        }
        updateWidgets()
    }

    /** What the widgets showed last (running, players, batteries) and when they were last redrawn (-1 = never). */
    private var widgetKey = ""
    private var widgetLastMs = -1L
    private val widgetPush = Runnable {
        widgetLastMs = android.os.SystemClock.elapsedRealtime()
        Widgets.refreshStatus(applicationContext)
    }

    /**
     * Redraws the widgets when what they show changed: at once when [force]d (start, stop), else at most every
     * [WIDGET_MIN_INTERVAL_MS] (a change in between is sent when that time is up).
     */
    private fun updateWidgets(force: Boolean = false) {
        val key = "${_running.value}|${_players.value}|${_batteries.value}"
        if (!force && key == widgetKey) return
        widgetKey = key
        main.removeCallbacks(widgetPush)
        if (force) { widgetPush.run(); return }
        main.postDelayed(widgetPush, widgetUpdateDelay(widgetLastMs, android.os.SystemClock.elapsedRealtime(), WIDGET_MIN_INTERVAL_MS))
    }

    private val batteryAlerts = com.omnipad.shell.BatteryAlerts()
    private val alertIds = HashSet<Int>()
    private var lastNotificationText = ""

    private fun refreshBatteries() {
        val map = HashMap<String, Int>()
        switch2?.batteries()?.let { map.putAll(it) }
        bridge?.let { b ->
            runCatching { org.json.JSONObject(b.batteries()) }.getOrNull()?.let { o ->
                o.keys().forEach { k -> map[k] = o.getInt(k) }
            }
        }
        _batteries.value = map
        trackBatteries(map)
        val nm = getSystemService(NotificationManager::class.java)
        for ((k, pct) in map) if (batteryAlerts.check(k, pct)) {
            nm.createNotificationChannel(NotificationChannel(ALERT_CHANNEL, getString(R.string.notif_channel_low_battery), NotificationManager.IMPORTANCE_HIGH))
            val id = 100 + (k.hashCode() and 0xFFFF)
            alertIds += id
            nm.notify(
                id, Notification.Builder(this, ALERT_CHANNEL).setSmallIcon(R.drawable.ic_gamepad)
                    .setContentTitle(getString(R.string.notif_low_battery_title))
                    .setContentText(getString(R.string.notif_low_battery_text, com.omnipad.ui.sourceLabel(this, k), pct))
                    .setAutoCancel(true).build(),
            )
        }
        val text = batteryText(map)
        val expanded = expandedText(map)
        if ((text != lastNotificationText || expanded != lastExpandedText) && _running.value) {
            lastNotificationText = text
            lastExpandedText = expanded
            nm.notify(1, buildNotification())
        }
    }

    private var lastExpandedText = ""

    private val chargeWatch = ChargeWatch()
    private val estimator = BatteryEstimator()
    private var savedLevels: Map<String, Int> = emptyMap()

    /**
     * Main thread, every status poll: "controller charged" notification, time-left estimates, and the levels saved
     * for the evening reminder (only when they change).
     */
    private fun trackBatteries(map: Map<String, Int>) {
        val now = android.os.SystemClock.elapsedRealtime()
        estimator.retain(map.keys)
        for ((k, pct) in map) {
            estimator.add(k, now, pct)
            if (chargeWatch.check(k, pct)) BatteryReminder.notifyCharged(this, k)
        }
        _batteryEstimates.value = map.keys.mapNotNull { k -> estimator.remainingMs(k, now)?.let { k to roughRemaining(it) } }.toMap()
        if (map.isNotEmpty() && map != savedLevels) {
            savedLevels = HashMap(map)
            BatteryReminder.saveLevels(this, map)
        }
    }

    /** Expanded notification: one line per player, "P1 · Joy-Con 2 · pair · Left 94 % · Right 91 %". */
    private fun expandedText(map: Map<String, Int>): String {
        val players = com.omnipad.ui.parsePlayers(_players.value)
        return playerSummaries(players, map) { p, _ ->
            val name = com.omnipad.ui.playerTitle(this, p, p.clones(this))
            val battery = com.omnipad.ui.batteryText(this, p, map)
            getString(R.string.notif_player_line, p.slot, if (battery == null) name else "$name · $battery")
        }.joinToString("\n")
    }

    /** "P1: Left Joy-Con 2 80 % · Right Joy-Con 2 75 %" (or the default text without battery info). */
    private fun batteryText(map: Map<String, Int>): String {
        if (map.isEmpty()) return getString(R.string.notif_default_text)
        val players = com.omnipad.ui.parsePlayers(_players.value)
        return players.filter { it.sources.isNotEmpty() }.joinToString("  ·  ") { p ->
            getString(
                R.string.notif_player_entry, p.slot,
                p.sources.joinToString(", ") { k -> com.omnipad.ui.sourceLabel(this, k) + (map[k]?.let { " $it %" } ?: "") },
            )
        }.ifEmpty { map.entries.joinToString(" · ") { "${com.omnipad.ui.sourceLabel(this, it.key)} ${it.value} %" } }
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.notif_channel_main), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = stopPendingIntent(this)
        val nextType = PendingIntent.getService(
            this, 5, Intent(this, BridgeForegroundService::class.java).setAction(ACTION_NEXT_TYPE),
            PendingIntent.FLAG_IMMUTABLE,
        )
        // The saved default type, so a tap always changes the label (while a per-app rule applies it is the type
        // used after leaving that app).
        val typeLabel = getString(R.string.notif_type, PROFILE_LABELS.getOrElse(savedType()) { PROFILE_LABELS[0] })
        val contentText = lastNotificationText.ifEmpty { getString(R.string.notif_default_text) }
        // At most 3 actions are shown: Stop, Type, then the remap profile (when there are several).
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_gamepad)
            .setContentTitle(getString(R.string.notif_active_title))
            .setContentText(contentText)
            .also { b -> if (lastExpandedText.isNotEmpty()) b.setStyle(Notification.BigTextStyle().bigText(lastExpandedText)) }
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, getString(R.string.notif_stop), stop).build())
            .addAction(Notification.Action.Builder(null, typeLabel, nextType).build())
            .also { b ->
                if (RemapStore.profiles(this).size > 1) {
                    val next = PendingIntent.getService(
                        this, 4, Intent(this, BridgeForegroundService::class.java).setAction(ACTION_NEXT_PROFILE),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                    val label = getString(R.string.notif_profile, RemapStore.displayName(this, RemapStore.activeName(this)))
                    b.addAction(Notification.Action.Builder(null, label, next).build())
                }
            }
            .setOngoing(true)
            .build()
    }
}
