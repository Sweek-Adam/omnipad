package com.omnipad.shell

import android.os.Bundle
import com.omnipad.BridgeConfig
import com.omnipad.IBridge
import com.omnipad.IBridgeCallback
import kotlin.system.exitProcess

/**
 * Shizuku user service: runs in a separate process as the shell user (uid 2000), which is allowed
 * to open /dev/uinput (group uhid) and /dev/input/event* (group input).
 */
class BridgeService : IBridge.Stub() {

    @Volatile private var pad: VirtualPad? = null
    @Volatile private var reader: EvdevReader? = null
    private var profileLabel = ""
    @Volatile private var callback: IBridgeCallback? = null
    private val rumbleTarget = object : RumbleTarget {
        override fun rumble(sourceKey: String, strong: Int, weak: Int): Boolean = when {
            sourceKey == RumbleRouter.PHONE -> callAppRumble(-1, strong, weak)
            sourceKey.endsWith(":jc2") -> callAppRumble(if (sourceKey.startsWith("L:")) 0 else 1, strong, weak)
            else -> reader?.rumble(sourceKey, strong, weak) ?: false
        }
    }
    @Volatile private var router = newRouter()

    private fun newRouter() = RumbleRouter(rumbleTarget, clockMs = { System.nanoTime() / 1_000_000 })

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
        loadError?.let { return "Erreur: bibliothèque native introuvable ($it)" }
        stopInternal()
        val profile = Profile.forId(c.profileId)
        val p = VirtualPad(profile, c.nintendoLayout, c.cursorMode, phys = "omnipad/p1", motion = c.motionEnabled)
        p.setPointer(c.speed, c.sensitivity)
        val r = newRouter().also { router = it }
        r.setSettings(c.rumbleEnabled, c.rumbleIntensity)
        p.onRumble = { strong, weak ->
            r.setSources(p.snapshot().keys)
            r.update(strong, weak)
            r.tick()
        }
        val fd = p.open()
        if (fd < 0) return "Erreur: impossible de créer la manette virtuelle (errno ${-fd})"
        pad = p
        profileLabel = profile.label
        log("Manette virtuelle créée : ${profile.deviceName} + ${p.pointerDevice}")
        if (c.switch1 || c.gamepads) {
            reader = EvdevReader(p, c.switch1, c.gamepads, ::log).also { it.start() }
        }
        return "OK"
    }

    @Synchronized
    override fun stop() = stopInternal()

    /** Ordered teardown: no more rumble reports, controllers silenced, readers stopped, devices destroyed. */
    private fun stopInternal() {
        pad?.stopRumble()
        router.stopAll()
        reader?.stop()
        reader = null
        pad?.close()
        pad = null
    }

    override fun updateRemote(
        side: Int, buttons: Int, stickX: Int, stickY: Int, connected: Boolean, touchDx: Int, touchDy: Int,
    ) {
        val key = (if (side == 0) "L:" else "R:") + "jc2"
        val input = if (side == 0) {
            PadInput(connected, buttons, lx = stickX, ly = stickY, touchDx = touchDx, touchDy = touchDy)
        } else {
            PadInput(connected, buttons, rx = stickX, ry = stickY, touchDx = touchDx, touchDy = touchDy)
        }
        pad?.update(key, input)
        if (!connected) pad?.updateMotion(key, null)
    }

    override fun updateMotion(side: Int, motion: FloatArray) {
        if (motion.size < 6) return
        val key = (if (side == 0) "L:" else "R:") + "jc2"
        val p = pad ?: return
        // A late sample after the disconnect must not bring the source back.
        if (!p.snapshot().containsKey(key)) return
        p.updateMotion(key, Motion(motion[0], motion[1], motion[2], motion[3], motion[4], motion[5]))
    }

    override fun recenterGyro() {
        pad?.recenterGyro()
    }

    override fun updateConfig(bundle: Bundle) {
        val c = BridgeConfig.fromBundle(bundle)
        pad?.setPointer(c.speed, c.sensitivity)
        router.setSettings(c.rumbleEnabled, c.rumbleIntensity)
    }

    override fun setCallback(cb: IBridgeCallback?) {
        callback = cb
    }

    override fun status(): String {
        val p = pad
        val sb = StringBuilder()
        if (p == null) {
            sb.append("Manette virtuelle : arrêtée\n")
        } else {
            sb.append("Manette virtuelle : active ($profileLabel)\n")
            reader?.describe()?.forEach { sb.append(it).append('\n') }
            for ((k, s) in p.snapshot().toSortedMap()) {
                val label = when {
                    k.startsWith("F:") -> "Manette"
                    k.contains("jc2") -> (if (k.startsWith("L:")) "G" else "D") + " · Switch 2"
                    else -> (if (k.startsWith("L:")) "G" else "D") + " · Switch 1"
                }
                val (x, y) = if (k.startsWith("R:")) s.rx to s.ry else s.lx to s.ly
                sb.append("[$label] ${Btn.describe(s.buttons)}  stick ${x / 328},${y / 328}\n")
            }
        }
        synchronized(logLines) {
            if (logLines.isNotEmpty()) sb.append("-\n").append(logLines.joinToString("\n"))
        }
        return sb.toString()
    }

    override fun destroy() {
        stopInternal()
        exitProcess(0)
    }
}
