package com.omnipad.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.omnipad.R
import com.omnipad.shell.Btn
import java.util.UUID
import kotlin.math.abs

/**
 * Switch 2 Joy-Cons talk BLE with a vendor GATT protocol (not HID), so Android never sees them as
 * controllers. This class connects to them and decodes their input packets.
 *
 * Protocol facts (community reverse engineering, cross-checked with the Linux hid-nintendo
 * Switch 2 "unified" button layout):
 * - advertisement: manufacturer id 0x0553, payload 01 00 03 7E 05 <pid LE>, pid 0x2067 = left, 0x2066 = right
 * - notify  ab7de9be-…-7fd2 : 63-byte input packets
 * - write   649d4ac9-…-f005 : commands (write without response)
 * - packet: buttons bytes 4..6, left stick bytes 10..12, right stick bytes 13..15 (2 × 12 bit packed),
 *   optical (mouse) sensor counters int16 LE at 0x10 (X) and 0x12 (Y) - used for the touchpad
 */
@SuppressLint("MissingPermission")
class Switch2JoyCons(
    context: Context,
    private val onState: (side: Int, buttons: Int, x: Int, y: Int, connected: Boolean, touchDx: Int, touchDy: Int) -> Unit,
    private val log: (String) -> Unit,
    /** Motion of one side (raw sensor axes), at most every [MOTION_INTERVAL_MS]. */
    private val onMotion: (side: Int, motion: FloatArray) -> Unit = { _, _ -> },
) {
    private val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val appContext = context.applicationContext
    private fun str(id: Int, vararg args: Any): String = appContext.getString(id, *args)
    private fun sideName(side: Int): String = str(if (side == 0) R.string.ble_joycon2_left else R.string.ble_joycon2_right)
    private val main = Handler(Looper.getMainLooper())
    private val links = arrayOfNulls<Link>(2) // 0 = left, 1 = right
    private var scanning = false
    private val retryAt = LongArray(2)
    private val failures = IntArray(2)
    private val syncHintShown = BooleanArray(2)
    private var running = false

    fun start() {
        running = true
        startScan()
    }

    fun stop() {
        running = false
        stopScan()
        links.forEachIndexed { i, l -> l?.close(); links[i] = null }
    }

    /** Rumble for one side (0 = left, 1 = right), strong / weak 0..65535; 0/0 stops. */
    fun rumble(side: Int, strong: Int, weak: Int) {
        main.post { links.getOrNull(side)?.rumble(strong, weak) }
    }

    /** Blinks the player LEDs of one side (gesture confirmation). */
    fun blinkPlayerLed(side: Int, player: Int) {
        main.post { links.getOrNull(side)?.blink(player) }
    }

    /** Shows the player number on one side's LEDs (see ledMask). */
    fun setPlayerLed(side: Int, player: Int) {
        main.post { links.getOrNull(side)?.setPlayer(player) }
    }

    /**
     * Sleep of an unused Joy-Con 2 ([minutes] without input): disconnected like a lost link, then not reconnected for
     * a while (it only comes back from its sync button anyway).
     */
    fun disconnect(side: Int, minutes: Int) {
        main.post {
            if (links.getOrNull(side) == null) return@post
            log(str(R.string.ble_sleep, sideName(side), minutes))
            linkLost(side, true)
            retryAt[side] = System.currentTimeMillis() + SLEEP_RETRY_MS
        }
    }

    /** Battery percent per side key ("L:jc2", "R:jc2") of connected Joy-Con 2. */
    fun batteries(): Map<String, Int> = links.mapIndexedNotNull { i, l ->
        l?.battery?.let { (if (i == 0) "L:jc2" else "R:jc2") to it }
    }.toMap()

    fun describe(): List<String> = links.mapIndexedNotNull { i, l ->
        l?.let { str(if (i == 0) R.string.ble_describe_left else R.string.ble_describe_right, it.stateText) }
    }

    private fun startScan() {
        if (!running || scanning || links.all { it != null }) return
        val scanner = adapter?.bluetoothLeScanner ?: return log(str(R.string.ble_bluetooth_off))
        val filter = ScanFilter.Builder().setManufacturerData(NINTENDO_COMPANY_ID, byteArrayOf()).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(listOf(filter), settings, scanCallback)
            scanning = true
        } catch (e: SecurityException) {
            log(str(R.string.ble_permission_missing))
        }
    }

    private fun stopScan() {
        if (!scanning) return
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        scanning = false
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val data = result.scanRecord?.getManufacturerSpecificData(NINTENDO_COMPANY_ID) ?: return
            if (data.size < 7 || data[3] != 0x7E.toByte() || data[4] != 0x05.toByte()) return
            val pid = (data[5].toInt() and 0xFF) or ((data[6].toInt() and 0xFF) shl 8)
            val side = when (pid) {
                PID_LEFT -> 0
                PID_RIGHT -> 1
                else -> return
            }
            if (links[side] != null || !result.isConnectable) return
            // Bytes 10..15 hold the bonded host address; they are zeroed only while SYNC is held.
            // Connecting to a "wake" advert (non-zero host) always fails with GATT error 133.
            if (data.size >= 16 && (10..15).any { data[it] != 0.toByte() }) {
                if (!syncHintShown[side]) {
                    syncHintShown[side] = true
                    log(str(R.string.ble_seen_hold_sync, sideName(side)))
                }
                return
            }
            if (System.currentTimeMillis() < retryAt[side]) return
            syncHintShown[side] = false
            log(str(R.string.ble_found_connecting, sideName(side)))
            links[side] = Link(side, result.device).also { it.connect() }
            if (links.all { it != null }) stopScan()
        }

        override fun onScanFailed(errorCode: Int) {
            scanning = false
            log(str(R.string.ble_scan_failed, errorCode))
        }
    }

    private fun linkLost(side: Int, everConnected: Boolean) {
        if (everConnected) failures[side] = 0 else failures[side]++
        // Back off after failed attempts so a controller that is not in pairing mode doesn't loop.
        retryAt[side] = System.currentTimeMillis() + minOf(1000L * failures[side], 5000L)
        if (failures[side] == 3) {
            log(str(R.string.ble_repeated_failures, sideName(side)))
        }
        links[side]?.close()
        links[side] = null
        onState(side, 0, 0, 0, false, 0, 0)
        if (running) main.postDelayed({ startScan() }, 500)
    }

    private inner class Link(val side: Int, val device: BluetoothDevice) : BluetoothGattCallback() {
        private var gatt: BluetoothGatt? = null
        private var writeChar: BluetoothGattCharacteristic? = null
        private var vibChar: BluetoothGattCharacteristic? = null
        private val rumbleStream = Jc2RumbleStream()
        private var rumbleScheduled = false

        // While vibrating, a frame (~12 ms of rumble) must be written every 12 ms or the motor stops.
        private val rumbleTick = object : Runnable {
            override fun run() {
                val frame = rumbleStream.nextFrame()
                if (frame == null) { rumbleScheduled = false; return }
                rumbleStream.onWritten(writeRumble(frame))
                main.postDelayed(this, RUMBLE_PERIOD_MS)
            }
        }

        fun rumble(strong: Int, weak: Int) {
            rumbleStream.set(strong, weak)
            scheduleRumble()
        }

        private fun scheduleRumble() {
            if (!rumbleScheduled && rumbleStream.active) {
                rumbleScheduled = true
                main.post(rumbleTick)
            }
        }

        private fun writeRumble(frame: ByteArray): Boolean {
            val g = gatt ?: return false
            val c = vibChar ?: return false
            return g.writeCharacteristic(c, frame, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) ==
                android.bluetooth.BluetoothStatusCodes.SUCCESS
        }

        private var player = 1
        private var initDone = false

        fun setPlayer(p: Int) {
            player = p.coerceAtLeast(1) // no player limit: ledMask shows 5+ with patterns
            if (initDone) send(ledCommand(player))
        }

        private val blinkEnd = Runnable { if (gatt != null) send(ledCommand(player)) }

        /** Blinks the player LED for 1.5 s (gesture confirmation), then back to solid. */
        fun blink(p: Int) {
            player = p.coerceAtLeast(1) // no player limit: ledMask shows 5+ with patterns
            if (!initDone) return
            // Spaced from the solid LED write sent just before (GATT refuses overlapping writes).
            main.removeCallbacks(blinkEnd)
            main.postDelayed({ if (gatt != null) send(ledCommand(player, blink = true)) }, 150)
            main.postDelayed(blinkEnd, 1650)
        }

        @Volatile var battery: Int? = null
        private val batterySmoother = com.omnipad.shell.BatterySmoother()
        private var lastBatterySampleMs = 0L
        var stateText = str(R.string.ble_state_connecting)
        var streaming = false
        private val cal = arrayOf(AxisCal(), AxisCal())
        private var lastMotionMs = 0L
        private var lastMouseX = Int.MIN_VALUE
        private var lastMouseY = 0

        fun connect() {
            gatt = device.connectGatt(appContext, false, this, BluetoothDevice.TRANSPORT_LE)
            // Free the slot if the controller never starts streaming (e.g. not in pairing mode).
            main.postDelayed({
                if (!streaming && links[side] === this) {
                    log(str(R.string.ble_no_data_retry, sideName(side)))
                    linkLost(side, false)
                }
            }, 10_000)
        }

        fun close() {
            main.removeCallbacks(rumbleTick)
            rumbleScheduled = false
            gatt?.disconnect()
            gatt?.close()
            gatt = null
        }

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                stateText = str(R.string.ble_state_initializing)
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                main.post { g.requestMtu(247) }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                main.post {
                    log(str(R.string.ble_disconnected, sideName(side), status))
                    if (links[side] === this) linkLost(side, streaming)
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            main.post { g.discoverServices() }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val chars = g.services.flatMap { it.characteristics }
            val notify = chars.firstOrNull { it.uuid == INPUT_NOTIFY }
            writeChar = chars.firstOrNull { it.uuid == COMMAND_WRITE }
            vibChar = chars.firstOrNull { it.uuid == if (side == 0) VIBRATION_LEFT else VIBRATION_RIGHT }
            if (notify == null || writeChar == null) {
                stateText = str(R.string.ble_state_no_service)
                log(str(R.string.ble_gatt_missing))
                main.post { if (links[side] === this) linkLost(side, false) }
                return
            }
            g.setCharacteristicNotification(notify, true)
            val cccd = notify.getDescriptor(CCCD) ?: return
            g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            // Enable input reports, then light the LED of the player this Joy-Con belongs to.
            val commands = Jc2Init.commands()
            commands.forEachIndexed { i, cmd -> main.postDelayed({ send(cmd) }, 300L + 500L * i) }
            // Rumble only once the init commands are out (they share the GATT write queue).
            // LED last, built when sent: the player number may have changed during the init.
            main.postDelayed({ send(ledCommand(player)) }, 300L + 500L * commands.size)
            main.postDelayed({ rumbleStream.ready = true; initDone = true; scheduleRumble() }, 300L + 500L * (commands.size + 1))
            stateText = str(R.string.ble_state_connected)
        }

        private fun send(cmd: ByteArray) {
            val g = gatt ?: return
            val c = writeChar ?: return
            g.writeCharacteristic(c, cmd, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (c.uuid != INPUT_NOTIFY || value.size < 16) return
            streaming = true
            val b4 = value[4].toInt() and 0xFF
            val b5 = value[5].toInt() and 0xFF
            val b6 = value[6].toInt() and 0xFF
            var buttons = 0
            fun bit(byte: Int, mask: Int, btn: Int) { if (byte and mask != 0) buttons = buttons or btn }
            if (side == 1) {
                bit(b4, 0x01, Btn.Y); bit(b4, 0x02, Btn.X); bit(b4, 0x04, Btn.B); bit(b4, 0x08, Btn.A)
                bit(b4, 0x10, Btn.SR); bit(b4, 0x20, Btn.SL); bit(b4, 0x40, Btn.R); bit(b4, 0x80, Btn.ZR)
                bit(b5, 0x02, Btn.PLUS); bit(b5, 0x04, Btn.RS); bit(b5, 0x10, Btn.HOME); bit(b5, 0x40, Btn.C)
            } else {
                bit(b5, 0x01, Btn.MINUS); bit(b5, 0x08, Btn.LS); bit(b5, 0x20, Btn.CAPTURE)
                bit(b6, 0x01, Btn.DOWN); bit(b6, 0x02, Btn.UP); bit(b6, 0x04, Btn.RIGHT); bit(b6, 0x08, Btn.LEFT)
                bit(b6, 0x10, Btn.SR); bit(b6, 0x20, Btn.SL); bit(b6, 0x40, Btn.L); bit(b6, 0x80, Btn.ZL)
            }
            val o = if (side == 0) 10 else 13
            val s0 = value[o].toInt() and 0xFF
            val s1 = value[o + 1].toInt() and 0xFF
            val s2 = value[o + 2].toInt() and 0xFF
            val rawX = s0 or ((s1 and 0x0F) shl 8)
            val rawY = (s1 shr 4) or (s2 shl 4)
            // Optical sensor: wrapping 16-bit counters → per-packet motion.
            var dx = 0
            var dy = 0
            if (value.size >= 0x14) {
                val mx = ((value[0x10].toInt() and 0xFF) or (value[0x11].toInt() shl 8)).toShort().toInt()
                val my = ((value[0x12].toInt() and 0xFF) or (value[0x13].toInt() shl 8)).toShort().toInt()
                if (lastMouseX != Int.MIN_VALUE) {
                    dx = (mx - lastMouseX).toShort().toInt()
                    dy = (my - lastMouseY).toShort().toInt()
                }
                lastMouseX = mx; lastMouseY = my
            }
            if (value.size > 0x20) {
                val mv = (value[0x1F].toInt() and 0xFF) or ((value[0x20].toInt() and 0xFF) shl 8)
                val t = android.os.SystemClock.uptimeMillis()
                // one sample per second into a moving average: rumble makes the raw voltage jump
                if (mv in 2500..4500 && t - lastBatterySampleMs >= 1000) {
                    lastBatterySampleMs = t
                    battery = batterySmoother.add(mv)
                }
            }
            val nowMs = android.os.SystemClock.uptimeMillis()
            if (nowMs - lastMotionMs >= MOTION_INTERVAL_MS) {
                Jc2Motion.parse(value)?.let { m ->
                    lastMotionMs = nowMs
                    onMotion(side, floatArrayOf(m.ax, m.ay, m.az, m.gx, m.gy, m.gz))
                }
            }
            // Raw Y grows upwards; Linux/Android sticks use up = negative.
            onState(side, buttons, cal[0].map(rawX), -cal[1].map(rawY), true, dx, dy)
        }

        @Deprecated("Pre-Android 13 callback")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            onCharacteristicChanged(g, c, c.value ?: return)
        }
    }

    /** Learns the stick centre from the first samples and widens the range as the stick is moved. */
    private class AxisCal {
        private var samples = 0
        private var center = 2048.0
        private var spanPos = 1250.0
        private var spanNeg = 1250.0

        fun map(raw: Int): Int {
            if (samples < 10) {
                if (raw in 1200..2900) {
                    center = if (samples == 0) raw.toDouble() else (center * samples + raw) / (samples + 1)
                    samples++
                }
                return 0
            }
            val d = raw - center
            if (d > spanPos) spanPos = d
            if (-d > spanNeg) spanNeg = -d
            val v = if (d >= 0) d / spanPos else d / spanNeg
            return (v * 32767).toInt().coerceIn(-32767, 32767).let { if (abs(it) < 200) 0 else it }
        }
    }

    companion object {
        private const val NINTENDO_COMPANY_ID = 0x0553
        private const val SLEEP_RETRY_MS = 10_000L
        private const val PID_LEFT = 0x2067
        private const val PID_RIGHT = 0x2066
        private val INPUT_NOTIFY = UUID.fromString("ab7de9be-89fe-49ad-828f-118f09df7fd2")
        private val COMMAND_WRITE = UUID.fromString("649d4ac9-8eb7-4e6c-af44-1ea54fe5f005")
        private val VIBRATION_LEFT = UUID.fromString("289326cb-a471-485d-a8f4-240c14f18241")
        private val VIBRATION_RIGHT = UUID.fromString("fa19b0fb-cd1f-46a7-84a1-bbb09e00c149")
        private const val RUMBLE_PERIOD_MS = 12L
        private const val MOTION_INTERVAL_MS = 8L
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

        /** Player LEDs: low nibble = solid LEDs, bit (player - 1). */
        private fun ledCommand(player: Int, blink: Boolean = false) =
            bytes(0x09, 0x91, 0x01, 0x07, 0x00, 0x08, 0x00, 0x00, ledMask(player, blink), 0, 0, 0, 0, 0, 0, 0)
    }
}

/** Joy-Con 2 player LED mask: bit (player - 1) in the low nibble = solid, in the high nibble = blinking. */
fun ledMask(player: Int, blink: Boolean): Int {
    val bits = com.omnipad.shell.playerLedBits(player, cumulative = false)
    return if (blink) bits shl 4 else bits
}
