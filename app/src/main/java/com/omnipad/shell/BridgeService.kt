package com.omnipad.shell

import com.omnipad.IBridge
import kotlin.system.exitProcess

/**
 * Shizuku user service: runs in a separate process as the shell user (uid 2000), which is allowed
 * to open /dev/uinput (group uhid) and /dev/input/event* (group input).
 */
class BridgeService : IBridge.Stub() {

    private var pad: VirtualPad? = null
    private var reader: EvdevReader? = null
    private var profileLabel = ""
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
    override fun start(
        profileId: Int, nintendoLayout: Boolean, readSwitch1: Boolean, readGamepads: Boolean,
        cursorMode: Int, speed: Int, sensitivity: Int,
    ): String {
        loadError?.let { return "Erreur: bibliothèque native introuvable ($it)" }
        stopInternal()
        val profile = Profile.forId(profileId)
        val p = VirtualPad(profile, nintendoLayout, cursorMode)
        p.setPointer(speed, sensitivity)
        val fd = p.open()
        if (fd < 0) return "Erreur: impossible de créer la manette virtuelle (errno ${-fd})"
        pad = p
        profileLabel = profile.label
        log("Manette virtuelle créée : ${profile.deviceName} + ${p.pointerDevice}")
        if (readSwitch1 || readGamepads) {
            reader = EvdevReader(p, readSwitch1, readGamepads, ::log).also { it.start() }
        }
        return "OK"
    }

    @Synchronized
    override fun stop() = stopInternal()

    private fun stopInternal() {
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
    }

    override fun setPointer(speed: Int, sensitivity: Int) {
        pad?.setPointer(speed, sensitivity)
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
