package com.omnipad

import android.content.Context
import android.hardware.input.InputManager
import android.hardware.lights.LightState
import android.hardware.lights.LightsManager
import android.hardware.lights.LightsRequest
import android.os.Handler
import android.os.Looper

private val PLAYER_LED = Regex(":player-(\\d+)$")

/**
 * Which of a Joy-Con 1's lights to turn on for [player]: index in [lightNames] → on/off. The four
 * "…:player-1..4" LEDs follow the Switch 1 style ([com.omnipad.shell.playerLedBits]); the blue "player-5" Home ring of a
 * right Joy-Con follows [homeRing] (off by default: the driver may light it at connection; on a Switch it stays off).
 */
fun jc1LedStates(player: Int, lightNames: List<String>, homeRing: Boolean = false): Map<Int, Boolean> = buildMap {
    lightNames.forEachIndexed { i, name ->
        val n = PLAYER_LED.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEachIndexed
        if (n in 1..4) put(i, com.omnipad.shell.playerLedBits(player, cumulative = true) and (1 shl (n - 1)) != 0)
        else if (n == 5) put(i, homeRing)
    }
}

/**
 * Player LEDs of Joy-Con 1 (Bluetooth, hid-nintendo). The shell cannot write their sysfs files on some phones
 * (Samsung), but Android exposes them as input-device lights that an app may drive through [LightsManager].
 * Each Joy-Con is matched by its Android input device (or by side as a fallback); requests are re-applied when a
 * Joy-Con (re)appears.
 */
class JoyCon1Leds(context: Context) : InputManager.InputDeviceListener {
    private val input = context.getSystemService(InputManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val sessions = HashMap<Int, LightsManager.LightsSession>()
    private val byDevice = HashMap<Int, Int>() // Android input device id → player
    private val bySide = IntArray(2) // fallback when the device is unknown: side (0 = left, 1 = right) → player

    /** Blue ring around the Home button of a right Joy-Con 1 (setting "homeRing", off by default). */
    private var homeRing = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean(HOME_RING, false)

    init {
        input.registerInputDeviceListener(this, main)
    }

    /**
     * Shows [player] on the Joy-Con 1 whose Android input device is [deviceId] (found by the shell from its
     * Bluetooth address), or, when that is unknown (-1), on every left (side 0) / right (side 1) Joy-Con 1. Main thread.
     */
    fun set(side: Int, player: Int, deviceId: Int = -1) {
        if (deviceId >= 0) byDevice[deviceId] = player else if (side in 0..1) bySide[side] = player
        applyAll()
    }

    /** Lights or turns off the Home ring right away. Main thread. */
    fun setHomeRing(on: Boolean) {
        homeRing = on
        applyAll()
    }

    private fun applyAll() {
        for (id in input.inputDeviceIds) {
            val dev = input.getInputDevice(id) ?: continue
            val player = byDevice[id] ?: sideOf(dev.name)?.let { bySide[it] } ?: continue
            if (player > 0) applyTo(id, dev, player)
        }
    }

    /** Side of a Joy-Con 1 button node from its name, for devices the shell could not identify. */
    private fun sideOf(name: String): Int? = when {
        name.contains("IMU") -> null
        name.contains("Left Joy-Con") -> 0
        name.contains("Right Joy-Con") -> 1
        else -> null
    }

    private fun applyTo(id: Int, dev: android.view.InputDevice, player: Int) {
        runCatching {
            val manager = dev.lightsManager
            val lights = manager.lights
            val states = jc1LedStates(player, lights.map { it.name }, homeRing)
            if (states.isEmpty()) return@runCatching
            val request = LightsRequest.Builder()
            for ((i, lit) in states) {
                request.addLight(lights[i], LightState.Builder().setColor(if (lit) ON else OFF).build())
            }
            sessions.getOrPut(id) { manager.openSession() }.requestLights(request.build())
        }
    }

    override fun onInputDeviceAdded(deviceId: Int) = applyAll()
    override fun onInputDeviceChanged(deviceId: Int) {}
    override fun onInputDeviceRemoved(deviceId: Int) {
        sessions.remove(deviceId)?.let { runCatching { it.close() } }
        byDevice.remove(deviceId)
    }

    fun close() {
        input.unregisterInputDeviceListener(this)
        sessions.values.forEach { runCatching { it.close() } }
        sessions.clear()
    }

    companion object {
        const val HOME_RING = "homeRing"

        // Mono LEDs: Android writes the colour's alpha as the brightness (clamped to max_brightness = 1).
        private const val ON = 0xFF000000.toInt()
        private const val OFF = 0
    }
}
