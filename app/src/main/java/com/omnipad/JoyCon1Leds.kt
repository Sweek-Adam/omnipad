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
 * "…:player-1..4" LEDs follow the Switch 1 style (player N lights LEDs 1 to N); the blue "player-5" Home ring of a
 * right Joy-Con follows [homeRing] (off by default: the driver may light it at connection; on a Switch it stays off).
 */
fun jc1LedStates(player: Int, lightNames: List<String>, homeRing: Boolean = false): Map<Int, Boolean> = buildMap {
    lightNames.forEachIndexed { i, name ->
        val n = PLAYER_LED.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEachIndexed
        if (n in 1..4) put(i, n <= player) else if (n == 5) put(i, homeRing)
    }
}

/**
 * Player LEDs of Joy-Con 1 (Bluetooth, hid-nintendo). The shell cannot write their sysfs files on some phones
 * (Samsung), but Android exposes them as input-device lights that an app may drive through [LightsManager].
 * Joy-Con are matched by side from their name; the request is re-applied when a Joy-Con (re)appears.
 */
class JoyCon1Leds(context: Context) : InputManager.InputDeviceListener {
    private val input = context.getSystemService(InputManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val sessions = HashMap<Int, LightsManager.LightsSession>()
    private val wanted = IntArray(2) // side (0 = left, 1 = right) → player, 0 = unknown

    /** Blue ring around the Home button of a right Joy-Con 1 (setting "homeRing", off by default). */
    private var homeRing = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean(HOME_RING, false)

    init {
        input.registerInputDeviceListener(this, main)
    }

    /** Shows [player] (1..4) on the left (side 0) or right (side 1) Joy-Con 1. Main thread. */
    fun set(side: Int, player: Int) {
        if (side !in 0..1) return
        wanted[side] = player
        apply(side)
    }

    /** Lights or turns off the Home ring right away. Main thread. */
    fun setHomeRing(on: Boolean) {
        homeRing = on
        apply(1)
    }

    private fun apply(side: Int) {
        val player = wanted[side]
        if (player <= 0) return
        val marker = if (side == 0) "Left Joy-Con" else "Right Joy-Con"
        for (id in input.inputDeviceIds) {
            val dev = input.getInputDevice(id) ?: continue
            if (!dev.name.contains(marker) || dev.name.contains("IMU")) continue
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
    }

    override fun onInputDeviceAdded(deviceId: Int) { apply(0); apply(1) }
    override fun onInputDeviceChanged(deviceId: Int) {}
    override fun onInputDeviceRemoved(deviceId: Int) {
        sessions.remove(deviceId)?.let { runCatching { it.close() } }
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
