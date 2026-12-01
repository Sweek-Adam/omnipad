package com.omnipad.shell

import java.io.File

/**
 * Reads controllers that Android already knows from /dev/input, grabs them (EVIOCGRAB) so games
 * only see the virtual pad, and feeds their state into the [VirtualPad]:
 * - Switch 1 Joy-Cons (paired in Bluetooth settings, kernel hid-nintendo driver), each one a half;
 * - optionally any other gamepad (Xbox, DualSense, DualShock 4, …), decoded through its Android .kl.
 */
class EvdevReader(
    private val pad: InputRouter,
    private val readJoyCons: Boolean,
    private val readGamepads: Boolean,
    private val log: (String) -> Unit,
) {
    private enum class Kind { JOYCON_LEFT, JOYCON_RIGHT, GAMEPAD, MOTION_LEFT, MOTION_RIGHT, MOTION_PAD, TOUCHPAD }

    private class AxisRange(val min: Int, val max: Int)

    private class Dev(val path: String, val fd: Int, val kind: Kind, val name: String, val layout: KeyLayout?) {
        /** For a motion node: the key of the button node of the same physical controller, once known. */
        var siblingKey: String? = null
        /** Bluetooth address from the node's unique id (Joy-Con 1), or "". */
        var uniq = ""
        /** Family of a full controller (see padFamily), shown in the app. */
        var family = "other"
        var vendor = 0
        var product = 0
        var buttons = 0
        var lx = 0; var ly = 0; var rx = 0; var ry = 0
        var lt = -1; var rt = -1
        val motionValues = IntArray(6)
        val motionRes = IntArray(6)
        val isMotion get() = kind == Kind.MOTION_LEFT || kind == Kind.MOTION_RIGHT || kind == Kind.MOTION_PAD
        /** The button node of a controller (not its motion or touchpad node, which share its key once linked). */
        val isButtons get() = kind == Kind.JOYCON_LEFT || kind == Kind.JOYCON_RIGHT || kind == Kind.GAMEPAD
        /** Motion and touchpad nodes follow the button node of the same controller. */
        val isSibling get() = isMotion || kind == Kind.TOUCHPAD
        val ranges = HashMap<Int, AxisRange>()
        val key get() = siblingKey ?: ownKey
        val ownKey get() = when (kind) {
            Kind.JOYCON_LEFT -> "L:jc1:$path"
            Kind.JOYCON_RIGHT -> "R:jc1:$path"
            Kind.GAMEPAD, Kind.MOTION_PAD -> "F:pad:$path"
            Kind.MOTION_LEFT -> "L:jc1:$path"
            Kind.MOTION_RIGHT -> "R:jc1:$path"
            Kind.TOUCHPAD -> "T:pad:$path"
        }
    }

    @Volatile private var running = false
    private val batteryLevels = HashMap<String, Int>()
    private var lastBatteryRead = 0L
    private var thread: Thread? = null
    /**
     * Open nodes. A leaf lock: the hub and the pads take it under their own lock (rumble, names…), so nothing may call
     * into them (pad.update, release) while holding it.
     */
    private val devices = ArrayList<Dev>()
    private val rejected = HashSet<String>()

    fun start() {
        running = true
        thread = Thread({ loop() }, "evdev-reader").apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        thread?.join(1500)
        thread = null
        // Released outside the device list's lock: release() calls into the hub (see [devices]).
        val all = synchronized(devices) { devices.toList().also { devices.clear() } }
        all.forEach { release(it) }
        rejected.clear()
    }

    fun describe(): List<String> = synchronized(devices) {
        devices.map {
            when (it.kind) {
                Kind.JOYCON_LEFT -> ShellText.t("reader_switch1_left", it.name)
                Kind.JOYCON_RIGHT -> ShellText.t("reader_switch1_right", it.name)
                Kind.GAMEPAD -> ShellText.t("reader_gamepad", it.name, it.layout?.file?.substringAfterLast('/') ?: "")
                Kind.TOUCHPAD -> ShellText.t("reader_touchpad", it.name)
                else -> ShellText.t("reader_sensors", it.name)
            }
        }
    }

    private fun loop() {
        val out = IntArray(4 * 256)
        var lastScan = 0L
        while (running) {
            val now = System.currentTimeMillis()
            if (now - lastScan > 1500) {
                val before = synchronized(devices) { devices.size }
                scan(); lastScan = now
                // read new controllers' battery right away, then every minute
                if (synchronized(devices) { devices.size } != before) lastBatteryRead = 0
            }
            if (now - lastBatteryRead > 60_000) { readBatteries(); lastBatteryRead = now }

            val snapshot = synchronized(devices) { devices.toList() }
            val fds = IntArray(snapshot.size) { snapshot[it].fd }
            val n = Native.evdevPoll(fds, 100, out)
            val dirty = HashSet<Dev>()
            val gone = HashSet<Dev>()
            for (i in 0 until n) {
                val dev = snapshot.getOrNull(out[i * 4]) ?: continue
                val type = out[i * 4 + 1]
                val code = out[i * 4 + 2]
                val value = out[i * 4 + 3]
                when (type) {
                    -1 -> gone += dev
                    0 -> dirty += dev // EV_SYN
                    Native.EV_KEY -> handleKey(dev, code, value)
                    Native.EV_ABS -> handleAbs(dev, code, value)
                }
            }
            for (d in dirty) if (d !in gone) {
                if (d.kind == Kind.TOUCHPAD) continue // display only (test screen), never sent to the game
                if (d.isMotion) pad.updateMotion(d.key, motionFromEvdev(d.motionValues, d.motionRes))
                else pad.update(d.key, PadInput(true, d.buttons, d.lx, d.ly, d.rx, d.ry, d.lt, d.rt))
            }
            for (d in gone) {
                log(ShellText.t("reader_disconnected", d.name))
                synchronized(devices) { devices.remove(d) }
                release(d) // outside the lock: it calls into the hub (see [devices])
            }
        }
    }

    private fun setBit(d: Dev, bit: Int, pressed: Boolean) {
        d.buttons = if (pressed) d.buttons or bit else d.buttons and bit.inv()
    }

    private fun handleKey(d: Dev, code: Int, value: Int) {
        val bit = when (d.kind) {
            Kind.MOTION_LEFT, Kind.MOTION_RIGHT, Kind.MOTION_PAD -> 0
            // DualSense touchpad node: its click (left button) is shown on the test screen as the touchpad click.
            Kind.TOUCHPAD -> if (code == Codes.BTN_LEFT) Btn.CAPTURE else 0
            // hid-nintendo: left_joycon_button_mappings / left_joycon_s_button_mappings
            Kind.JOYCON_LEFT -> when (code) {
                Codes.BTN_TL -> Btn.L
                Codes.BTN_TL2 -> Btn.ZL
                Codes.BTN_SELECT -> Btn.MINUS
                Codes.BTN_THUMBL -> Btn.LS
                Codes.BTN_DPAD_UP -> Btn.UP
                Codes.BTN_DPAD_DOWN -> Btn.DOWN
                Codes.BTN_DPAD_LEFT -> Btn.LEFT
                Codes.BTN_DPAD_RIGHT -> Btn.RIGHT
                Codes.BTN_Z -> Btn.CAPTURE
                Codes.BTN_TR -> Btn.SL
                Codes.BTN_TR2 -> Btn.SR
                else -> 0
            }
            // hid-nintendo: right_joycon_button_mappings / right_joycon_s_button_mappings
            Kind.JOYCON_RIGHT -> when (code) {
                Codes.BTN_EAST -> Btn.A
                Codes.BTN_SOUTH -> Btn.B
                Codes.BTN_NORTH -> Btn.X
                Codes.BTN_WEST -> Btn.Y
                Codes.BTN_TR -> Btn.R
                Codes.BTN_TR2 -> Btn.ZR
                Codes.BTN_START -> Btn.PLUS
                Codes.BTN_THUMBR -> Btn.RS
                Codes.BTN_MODE -> Btn.HOME
                Codes.BTN_TL -> Btn.SL
                Codes.BTN_TL2 -> Btn.SR
                else -> 0
            }
            Kind.GAMEPAD -> d.layout?.button(code)?.takeIf { it != 0 } ?: when (code) {
                // Extra buttons Android's .kl files leave unmapped (e.g. Google Stadia: Assistant, Capture).
                Codes.BTN_TRIGGER_HAPPY1 -> Btn.C
                Codes.BTN_TRIGGER_HAPPY2 -> Btn.CAPTURE
                else -> 0
            }
        }
        if (bit != 0) setBit(d, bit, value != 0)
    }

    private fun handleAbs(d: Dev, code: Int, value: Int) {
        if (d.isMotion) {
            if (code in 0..5) d.motionValues[code] = value
            return
        }
        if (d.kind != Kind.GAMEPAD) {
            when (code) {
                // hid-nintendo already calibrates sticks to ±32767 with up = negative.
                Codes.ABS_X, Codes.ABS_RX -> if (d.kind == Kind.JOYCON_LEFT) d.lx = value else d.rx = value
                Codes.ABS_Y, Codes.ABS_RY -> if (d.kind == Kind.JOYCON_LEFT) d.ly = value else d.ry = value
                Codes.ABS_HAT0X -> hat(d, value, Btn.LEFT, Btn.RIGHT)
                Codes.ABS_HAT0Y -> hat(d, value, Btn.UP, Btn.DOWN)
            }
            return
        }
        val range = d.ranges[code] ?: return
        when (d.layout?.axis(code)) {
            KeyLayout.Axis.LX -> d.lx = stick(value, range)
            KeyLayout.Axis.LY -> d.ly = stick(value, range)
            KeyLayout.Axis.RX -> d.rx = stick(value, range)
            KeyLayout.Axis.RY -> d.ry = stick(value, range)
            KeyLayout.Axis.LT -> d.lt = trigger(value, range)
            KeyLayout.Axis.RT -> d.rt = trigger(value, range)
            KeyLayout.Axis.HAT_X -> hat(d, value.compareTo((range.min + range.max) / 2), Btn.LEFT, Btn.RIGHT)
            KeyLayout.Axis.HAT_Y -> hat(d, value.compareTo((range.min + range.max) / 2), Btn.UP, Btn.DOWN)
            null -> {}
        }
    }

    private fun hat(d: Dev, value: Int, neg: Int, pos: Int) {
        d.buttons = (d.buttons and (neg or pos).inv()) or (if (value < 0) neg else if (value > 0) pos else 0)
    }

    private fun stick(v: Int, r: AxisRange): Int {
        if (r.max <= r.min) return 0
        val centre = (r.min + r.max) / 2.0
        val half = (r.max - r.min) / 2.0
        return ((v - centre) / half * 32767).toInt().coerceIn(-32767, 32767)
    }

    private fun trigger(v: Int, r: AxisRange): Int {
        if (r.max <= r.min) return 0
        return ((v - r.min) * 255L / (r.max - r.min)).toInt().coerceIn(0, 255)
    }

    private fun scan() {
        val nodes = File("/dev/input").listFiles { f -> f.name.startsWith("event") } ?: return
        val open = synchronized(devices) { devices.map { it.path }.toSet() }
        var androidKl: Map<String, String>? = null
        for (node in nodes) {
            val path = node.absolutePath
            if (path in open || path in rejected) continue
            val fd = Native.evdevOpen(path)
            if (fd < 0) { rejected += path; continue }
            val dev = classify(path, fd) { androidKl ?: KeyLayout.androidChoices().also { androidKl = it } }
            if (dev == null) {
                Native.closeFd(fd)
                rejected += path
                continue
            }
            // A touchpad node stays Android's (native mouse); OmniPad only watches its click.
            val grab = if (dev.kind == Kind.TOUCHPAD) 0 else Native.evdevGrab(fd, true)
            if (grab != 0) log(ShellText.t("reader_grab_failed", dev.name, grab))
            // Known before the hub can see the device: calibrationType never looks through the list.
            if (dev.kind == Kind.GAMEPAD) {
                typeCache[dev.key] = calibrationType(dev.key, dev.family, dev.vendor, dev.product, dev.uniq)
            }
            synchronized(devices) { devices += dev }
            log(ShellText.t("reader_detected", dev.name))
        }
        linkMotionSiblings()
        // Event nodes are reused when devices come and go: forget rejected nodes that vanished.
        rejected.retainAll(nodes.map { it.absolutePath }.toSet())
    }

    private fun classify(path: String, fd: Int, androidKl: () -> Map<String, String>): Dev? {
        if (isOwnDevice(Native.evdevPhys(fd))) return null // our own virtual devices
        val id = Native.evdevId(fd)
        val name = Native.evdevName(fd)
        val (vendor, product, version) = Triple(id[1], id[2], id[3])
        val isNintendo = vendor == 0x057e
        if (isNintendo && (product == 0x2006 || product == 0x2007)) {
            if (!readJoyCons) return null
            val left = product == 0x2006
            if (name.contains("IMU", ignoreCase = true)) {
                return motionDev(path, fd, if (left) Kind.MOTION_LEFT else Kind.MOTION_RIGHT, name)
            }
            return Dev(path, fd, if (left) Kind.JOYCON_LEFT else Kind.JOYCON_RIGHT, name, null)
                .also { it.uniq = runCatching { Native.evdevUniq(fd) }.getOrDefault("") }
        }
        // Touchpad node of a real DualSense / DualShock 4: watched (not grabbed) for its click.
        if (readGamepads && vendor == 0x054c && name.endsWith("Touchpad")) {
            return Dev(path, fd, Kind.TOUCHPAD, name, null).also { it.uniq = runCatching { Native.evdevUniq(fd) }.getOrDefault("") }
        }
        // Motion node of a real DualSense / DualShock 4 (hid-playstation / hid-sony).
        if (readGamepads && vendor == 0x054c && name.endsWith("Motion Sensors")) {
            return motionDev(path, fd, Kind.MOTION_PAD, name)
        }
        if (!readGamepads) return null
        // A gamepad has a south button and a left stick; this skips motion sensors and touchpads.
        val isGamepad = Native.evdevHasCode(fd, Native.EV_KEY, Codes.BTN_SOUTH) &&
            Native.evdevHasCode(fd, Native.EV_ABS, Codes.ABS_X)
        if (!isGamepad) return null
        val klFile = androidKl()[path] ?: KeyLayout.resolve(vendor, product, version)
        val dev = Dev(path, fd, Kind.GAMEPAD, name, KeyLayout.load(klFile))
        dev.uniq = runCatching { Native.evdevUniq(fd) }.getOrDefault("") // links a DualSense's motion node
        dev.family = padFamily(vendor, product)
        dev.vendor = vendor
        dev.product = product
        for (code in 0..0x11) {
            if (Native.evdevHasCode(fd, Native.EV_ABS, code)) {
                val info = Native.evdevAbsInfo(fd, code)
                dev.ranges[code] = AxisRange(info[1], info[2])
            }
        }
        return dev
    }

    /**
     * Lights the player LED of a Joy-Con 1 through hid-nintendo's LED class devices
     * (the brightness file of each "…:player-K" LED under /sys/class/input/eventN/device/device/leds). Best effort: sysfs may be read-only.
     */
    fun setPlayerLed(sourceKey: String, player: Int) {
        val path = sourceKey.substringAfter(":jc1:", "")
        if (path.isEmpty()) return
        val leds = File("/sys/class/input/${File(path).name}/device/device/leds").listFiles() ?: return
        for (led in leds) {
            val n = led.name.substringAfterLast("player-", "").toIntOrNull() ?: continue
            runCatching { File(led, "brightness").writeText(if (n == player) "1" else "0") }
        }
    }

    /** Name, ids and unique id of a full controller, to find it among Android's input devices; null otherwise. */
    fun padIdentity(sourceKey: String): AndroidPad? = synchronized(devices) {
        devices.firstOrNull { it.key == sourceKey && it.kind == Kind.GAMEPAD }
            ?.let { AndroidPad(-1, it.name, it.vendor, it.product, it.uniq) }
    }

    /** Source keys whose controller's touchpad is clicked right now (test screen only). */
    fun touchpadClicks(): Set<String> = synchronized(devices) {
        devices.filter { it.kind == Kind.TOUCHPAD && it.siblingKey != null && it.buttons and Btn.CAPTURE != 0 }
            .map { it.key }.toSet()
    }

    /** Family per full-controller source key ("playstation", "xbox"…), for the app's labels and colours. */
    fun families(): Map<String, String> = synchronized(devices) {
        devices.filter { it.kind == Kind.GAMEPAD }.associate { it.key to it.family }
    }

    private val typeCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * Calibration type of a source (per model, or per device for "other" controllers); called per event, under the
     * hub's or a pad's lock, so lock-free: full controllers are put in the cache by scan() before they are listed,
     * Joy-Con are known from the key alone.
     */
    fun calibrationType(sourceKey: String): String = typeCache[sourceKey] ?: when {
        sourceKey.startsWith("L:") || sourceKey.startsWith("R:") -> MotionAxes.typeOf(sourceKey).also { typeCache[sourceKey] = it }
        else -> MotionAxes.typeOf(sourceKey) // not known (yet, or any more): not cached
    }

    /** Name of each full controller, saved with its calibration so the app can show it. */
    fun names(): Map<String, String> = synchronized(devices) {
        devices.filter { it.kind == Kind.GAMEPAD }.associate { it.key to it.name }
    }

    /** Bluetooth address of a Joy-Con 1 source (its node's unique id), or null when unknown. */
    fun btAddress(sourceKey: String): String? = synchronized(devices) {
        devices.firstOrNull { it.key == sourceKey && it.isButtons }?.uniq
            ?.takeIf { it.matches(Regex("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}")) }
    }

    /** Battery percent per source key, from sysfs power_supply (refreshed every minute). */
    fun batteries(): Map<String, Int> = synchronized(batteryLevels) { HashMap(batteryLevels) }

    private fun readBatteries() {
        val list = synchronized(devices) { devices.filter { it.isButtons } }
        val found = HashMap<String, Int>()
        for (d in list) {
            val supplies = File("/sys/class/input/${File(d.path).name}/device/device/power_supply").listFiles() ?: continue
            for (ps in supplies) {
                val pct = runCatching { File(ps, "capacity").readText().trim().toInt() }.getOrNull()
                    ?: runCatching { levelToPercent(File(ps, "capacity_level").readText()) }.getOrNull()
                if (pct != null) { found[d.key] = pct.coerceIn(0, 100); break }
            }
        }
        synchronized(batteryLevels) { batteryLevels.clear(); batteryLevels.putAll(found) }
    }

    /** Makes one real controller vibrate (0/0 stops). Unknown keys are ignored. */
    fun rumble(sourceKey: String, strong: Int, weak: Int): Boolean = synchronized(devices) {
        // Under the lock: release() closes the fd (once the device is out of the list), whose number may be reused.
        // The button node: a linked motion node carries the same key but has no force feedback.
        val d = devices.firstOrNull { it.key == sourceKey && it.isButtons } ?: return false
        val r = Native.evdevRumble(d.fd, strong, weak, 0)
        if (r != 0 && (strong > 0 || weak > 0) && rumbleRefused.add(sourceKey)) {
            log(ShellText.t("rumble_refused", d.name, -r))
        }
        r == 0
    }

    /** Sources whose rumble failure was already reported (once each). */
    private val rumbleRefused = HashSet<String>()

    /** sysfs directory of the HID device behind an event node (shared by its button and motion nodes). */
    private fun hidParent(path: String): String? =
        runCatching { File("/sys/class/input/${File(path).name}/device/device").canonicalPath }.getOrNull()

    /** Links each motion node to the button node of the same controller, so its gyro follows that player. */
    private fun linkMotionSiblings() {
        val list = synchronized(devices) { devices.toList() }
        val unlinked = list.filter { it.isSibling && it.siblingKey == null }
        if (unlinked.isEmpty()) return
        val buttons = list.filter { it.isButtons }.map { ButtonNode(it.ownKey, it.uniq, hidParent(it.path)) }
        for (m in unlinked) m.siblingKey = pickSibling(m.uniq, hidParent(m.path), buttons) ?: continue
    }

    private fun motionDev(path: String, fd: Int, kind: Kind, name: String): Dev {
        val d = Dev(path, fd, kind, name, null)
        d.uniq = runCatching { Native.evdevUniq(fd) }.getOrDefault("")
        for (code in 0..5) d.motionRes[code] = Native.evdevAbsInfo(fd, code)[3]
        return d
    }

    /** Call without holding [devices] (it calls into the hub), once [d] is out of the list. */
    private fun release(d: Dev) {
        if (d.isButtons) typeCache.remove(d.key)
        // A touchpad node shares its controller's key: forgetting it must not disconnect the controller.
        if (d.isMotion) pad.updateMotion(d.key, null) else if (d.isButtons) pad.update(d.key, null)
        Native.evdevRumble(d.fd, 0, 0, 0)
        Native.evdevForgetRumble(d.fd)
        Native.evdevGrab(d.fd, false)
        Native.closeFd(d.fd)
    }
}

/** A button node a motion node may belong to: its source key, unique id (Bluetooth address) and HID sysfs parent. */
data class ButtonNode(val key: String, val uniq: String, val parent: String?)

/**
 * The button node of the same physical controller as a motion node: same Bluetooth address (unique id) first —
 * the sysfs parent cannot be read on some phones (Samsung) — then the same HID sysfs parent.
 */
fun pickSibling(motionUniq: String, motionParent: String?, buttons: List<ButtonNode>): String? {
    if (motionUniq.isNotEmpty()) buttons.firstOrNull { it.uniq.equals(motionUniq, ignoreCase = true) }?.let { return it.key }
    if (motionParent != null) buttons.firstOrNull { it.parent == motionParent }?.let { return it.key }
    return null
}

/** Controller family from its USB / Bluetooth ids: "playstation", "xbox", "stadia", "nintendo" (Pro) or "other". */
fun padFamily(vendor: Int, product: Int): String = when {
    vendor == 0x054c -> "playstation"
    vendor == 0x045e -> "xbox"
    vendor == 0x18d1 && product == 0x9400 -> "stadia"
    vendor == 0x057e -> "nintendo"
    else -> "other"
}
