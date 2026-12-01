package com.omnipad.shell

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Looper
import java.lang.reflect.Method
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val NEUTRAL = "00014040"

/**
 * Joy-Con 1 rumble output report (0x10) as the hex string Android's HID host sends: id, [counter] (0..F), then
 * the same 4 bytes for both motors (a lone Joy-Con uses its own half). [strong] drives the low band (160 Hz),
 * [weak] the high band (320 Hz); both 0..65535, amplitudes scaled linearly to the Joy-Con maxima (0xC8 / 0x72).
 */
fun jc1RumblePacket(counter: Int, strong: Int, weak: Int): String {
    val motor = if (strong <= 0 && weak <= 0) NEUTRAL else {
        val hiAmp = (weak.coerceIn(0, 65535) * 0xC8 / 65535) and 0xFE
        val loAmp = 0x40 + strong.coerceIn(0, 65535) * 0x32 / 65535
        "%02X%02X%02X%02X".format(0x74, hiAmp, 0x3D, loAmp)
    }
    return "10%02X".format(counter and 0xF) + motor + motor
}

/**
 * Subcommand 0x38 "set HOME light" of a right Joy-Con 1: one 8 ms cycle, then held at the start intensity
 * (0xF = on, 0 = off). Set in the controller itself, so Android cannot turn it back on and it stays as set.
 */
fun jc1HomeRingPacket(counter: Int, on: Boolean): String =
    "01%02X".format(counter and 0xF) + NEUTRAL + NEUTRAL + "38" + if (on) "01F0F000" else "01000000"

/** Subcommand 0x48 "enable vibration" (output report 0x01), which a hid-nintendo built without rumble never sends. */
fun jc1EnableVibrationPacket(counter: Int): String = "01%02X".format(counter and 0xF) + NEUTRAL + NEUTRAL + "4801"

/**
 * Rumble for Joy-Con 1 sent straight over Bluetooth through Android's HID host, for phones whose hid-nintendo has
 * no force feedback (Samsung: the Joy-Con show no vibrator). Needs BLUETOOTH_PRIVILEGED, which the shell holds.
 * Started on the first rumble; the wanted level is re-sent every 50 ms (the Joy-Con stops otherwise). Each
 * Joy-Con is found by its Bluetooth address, or by name ("Joy-Con (L)" / "Joy-Con (R)") when the address is unknown.
 */
class Jc1BluetoothRumble(private val log: (String) -> Unit) {
    private val lock = Object()
    private val wanted = HashMap<String, Pair<Int, Int>>() // target (address, or "L" / "R") → strong, weak
    private val tail = HashMap<String, Int>() // silent packets still to send after a stop
    private val ring = HashMap<String, Boolean>() // target → Home ring state still to send
    private val disconnects = HashSet<String>() // addresses to disconnect (sleep), with their result callback
    private val disconnectDone = HashMap<String, (Boolean) -> Unit>()
    @Volatile private var stopped = false
    /** The HID host could not be reached: later requests fail at once instead of waiting forever. */
    @Volatile private var unavailable = false
    @Volatile private var thread: Thread? = null
    private var proxy: BluetoothProfile? = null
    private var send: Method? = null
    private var hidDisconnect: Method? = null
    private var counter = 0
    private val enabled = HashSet<String>()

    /** Queues a rumble level for the Joy-Con 1 at [address] (or any [left] / right one when null); 0/0 stops. */
    fun rumble(address: String?, left: Boolean, strong: Int, weak: Int): Boolean {
        if (stopped) return false
        val target = address?.uppercase() ?: if (left) "L" else "R"
        synchronized(lock) {
            wanted[target] = strong to weak
            lock.notifyAll()
        }
        start()
        return true
    }

    /** Turns the Home ring of the right Joy-Con 1 at [address] (any right one when null) on or off. */
    fun homeRing(address: String?, on: Boolean) {
        if (stopped) return
        synchronized(lock) {
            ring[address?.uppercase() ?: "R"] = on
            lock.notifyAll()
        }
        start()
    }

    /**
     * Disconnects the Bluetooth HID controller at [address] (any one Android's HID host knows: Joy-Con 1, DualSense,
     * Xbox…) through the hidden BluetoothHidHost.disconnect; [done] gets whether it was found and asked.
     */
    fun disconnect(address: String, done: (Boolean) -> Unit) {
        if (stopped || unavailable) { done(false); return }
        synchronized(lock) {
            val a = address.uppercase()
            disconnects += a
            disconnectDone[a] = done
            lock.notifyAll()
        }
        start()
    }

    private fun start() {
        if (thread == null) synchronized(this) {
            if (thread == null) thread = Thread(::run, "jc1-bluetooth").apply { isDaemon = true; start() }
        }
    }

    fun stop() {
        stopped = true
        synchronized(lock) { lock.notifyAll() }
    }

    private fun run() {
        if (!connect()) {
            unavailable = true
            val pending = synchronized(lock) { disconnectDone.values.toList().also { disconnectDone.clear(); disconnects.clear() } }
            pending.forEach { it(false) }
            return
        }
        while (!stopped) {
            val snap = synchronized(lock) { HashMap(wanted) }
            val rings = synchronized(lock) { HashMap(ring).also { ring.clear() } }
            val leaving = synchronized(lock) { disconnects.associateWith { disconnectDone.remove(it) }.also { disconnects.clear() } }
            val joyCons = connectedJoyCons()
            for ((address, done) in leaving) {
                val device = joyCons.firstOrNull { it.first.address.equals(address, ignoreCase = true) }?.first
                val ok = device != null && hidDisconnect != null &&
                    runCatching { hidDisconnect?.invoke(proxy, device) as? Boolean ?: true }.getOrDefault(false)
                done?.invoke(ok)
            }
            for ((target, on) in rings) joyCons.filter { matches(it, target) }.forEach { sendRing(it.first, on) }
            for ((target, level) in snap) {
                val (s, w) = level
                val active = s > 0 || w > 0
                val left = tail[target] ?: 0
                if (active) tail[target] = 3 else if (left > 0) tail[target] = left - 1 else continue
                joyCons.filter { matches(it, target) }.forEach { send(it.first, if (active) s else 0, if (active) w else 0) }
            }
            synchronized(lock) {
                val idle = wanted.values.all { it.first <= 0 && it.second <= 0 } && tail.values.all { it == 0 } && ring.isEmpty() &&
                    disconnects.isEmpty()
                if (!stopped) lock.wait(if (idle) 0 else 50)
            }
        }
        runCatching { BluetoothAdapter.getDefaultAdapter()?.closeProfileProxy(HID_HOST, proxy) }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun send(device: BluetoothDevice, strong: Int, weak: Int) {
        val s = send ?: return
        runCatching {
            if (enabled.add(device.address)) s.invoke(proxy, device, jc1EnableVibrationPacket(counter++))
            s.invoke(proxy, device, jc1RumblePacket(counter++, strong, weak))
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun sendRing(device: BluetoothDevice, on: Boolean) {
        runCatching { send?.invoke(proxy, device, jc1HomeRingPacket(counter++, on)) }
    }

    /** Connected HID devices with their names; a Joy-Con that disconnects must be enabled again when it comes back. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun connectedJoyCons(): List<Pair<BluetoothDevice, String>> {
        val all = runCatching { proxy?.connectedDevices.orEmpty() }.getOrDefault(emptyList())
        enabled.retainAll(all.map { it.address }.toSet())
        return all.map { it to runCatching { it.name }.getOrNull().orEmpty() }
    }

    private fun matches(device: Pair<BluetoothDevice, String>, target: String): Boolean = when (target) {
        "L" -> device.second.contains("Joy-Con (L)")
        "R" -> device.second.contains("Joy-Con (R)")
        else -> device.first.address.equals(target, ignoreCase = true)
    }

    /**
     * Gets Android's HID host from the shell process: mainline modules (Bluetooth) are not initialised outside an
     * app, so do it, then use the system context as "com.android.shell" (the uid's own package).
     * Runs only in the Shizuku shell process (no hidden-API enforcement there; verified on the S25), never in the app.
     */
    @android.annotation.SuppressLint("BlockedPrivateApi", "PrivateApi", "DiscouragedPrivateApi", "MissingPermission")
    private fun connect(): Boolean = runCatching {
        if (Looper.getMainLooper() == null) startMainLooper()
        val at = Class.forName("android.app.ActivityThread")
        at.getDeclaredMethod("initializeMainlineModules").apply { isAccessible = true }.invoke(null)
        val current = at.getMethod("currentActivityThread").invoke(null) ?: at.getMethod("systemMain").invoke(null)
        val system = at.getMethod("getSystemContext").invoke(current) as Context
        val ctx = system.createPackageContext("com.android.shell", 0)
        val adapter = BluetoothAdapter.getDefaultAdapter()
            ?: BluetoothAdapter::class.java.getDeclaredMethod("createAdapter", Context::class.java)
                .apply { isAccessible = true }.invoke(null, ctx) as BluetoothAdapter?
            ?: error("no Bluetooth adapter")
        val ready = CountDownLatch(1)
        adapter.getProfileProxy(ctx, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, p: BluetoothProfile) {
                proxy = p
                send = p.javaClass.getMethod("sendData", BluetoothDevice::class.java, String::class.java)
                hidDisconnect = runCatching { p.javaClass.getMethod("disconnect", BluetoothDevice::class.java) }.getOrNull()
                ready.countDown()
            }
            override fun onServiceDisconnected(profile: Int) { proxy = null }
        }, HID_HOST)
        check(ready.await(5, TimeUnit.SECONDS)) { "HID host not available" }
        true
    }.getOrElse {
        log(ShellText.t("jc1_rumble_unavailable", it.message.toString()))
        false
    }

    private fun startMainLooper() {
        val ready = CountDownLatch(1)
        Thread({
            Looper.prepareMainLooper()
            ready.countDown()
            Looper.loop()
        }, "jc1-main-looper").apply { isDaemon = true; start() }
        ready.await(2, TimeUnit.SECONDS)
    }

    private companion object {
        const val HID_HOST = 4 // BluetoothProfile.HID_HOST (hidden)
    }
}
