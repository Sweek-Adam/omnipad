package com.omnipad

private val PAD_PLAYER_LED = Regex(":player-(\\d+)$")

/** Light bar colour of [player] as on a PS5: blue, red, green, pink, then again (ARGB). */
fun dualSenseColor(player: Int): Int = when ((player.coerceAtLeast(1) - 1) % 4) {
    0 -> 0xFF0040FF.toInt()
    1 -> 0xFFFF0000.toInt()
    2 -> 0xFF00FF00.toInt()
    else -> 0xFFFF00C0.toInt()
}

/** The five player LEDs of a DualSense for [player], bit 0 = LED 1 (as hid-playstation and a PS5). */
private fun dualSensePlayerBits(player: Int): Int = when (player) {
    1 -> 0b00100
    2 -> 0b01010
    3 -> 0b10101
    4 -> 0b11011
    else -> 0b11111
}

/**
 * Colour for each light of a PlayStation controller (index in [names] → ARGB): the RGB light ([rgb]) gets the player
 * colour, the "…:player-1..5" LEDs show the player number (mono LED: alpha = brightness). Other lights are left out.
 */
fun dualSenseLightStates(player: Int, names: List<String>, rgb: List<Boolean>): Map<Int, Int> = buildMap {
    names.forEachIndexed { i, name ->
        val n = PAD_PLAYER_LED.find(name)?.groupValues?.get(1)?.toIntOrNull()
        when {
            n != null && n in 1..5 -> put(i, if (dualSensePlayerBits(player) and (1 shl (n - 1)) != 0) 0xFF000000.toInt() else 0)
            rgb.getOrElse(i) { false } -> put(i, dualSenseColor(player))
        }
    }
}

/**
 * Light bar and player LEDs of PlayStation controllers, driven through Android's [android.hardware.lights.LightsManager]
 * (the shell may not write their sysfs files on Samsung). The shell gives each controller's Android input device and
 * player; turned off ([enabled] false), the sessions are closed and the driver shows its own lights again. Main thread.
 */
class DualSenseLights(context: android.content.Context, enabled: Boolean) : android.hardware.input.InputManager.InputDeviceListener {
    private val input = context.getSystemService(android.hardware.input.InputManager::class.java)
    private val sessions = HashMap<Int, android.hardware.lights.LightsManager.LightsSession>()
    private val players = HashMap<Int, Int>() // Android input device id → player

    var enabled = enabled
        set(value) {
            if (field == value) return
            field = value
            if (value) players.forEach { (id, p) -> apply(id, p) } else closeSessions()
        }

    init {
        input.registerInputDeviceListener(this, android.os.Handler(android.os.Looper.getMainLooper()))
    }

    fun set(deviceId: Int, player: Int) {
        players[deviceId] = player
        if (enabled) apply(deviceId, player)
    }

    private fun apply(id: Int, player: Int) {
        runCatching {
            val manager = input.getInputDevice(id)?.lightsManager ?: return
            val lights = manager.lights
            val states = dualSenseLightStates(player, lights.map { it.name }, lights.map { it.hasRgbControl() })
            if (states.isEmpty()) return
            val request = android.hardware.lights.LightsRequest.Builder()
            for ((i, color) in states) request.addLight(lights[i], android.hardware.lights.LightState.Builder().setColor(color).build())
            sessions.getOrPut(id) { manager.openSession() }.requestLights(request.build())
        }
    }

    override fun onInputDeviceAdded(deviceId: Int) {}
    override fun onInputDeviceChanged(deviceId: Int) {}
    override fun onInputDeviceRemoved(deviceId: Int) {
        sessions.remove(deviceId)?.let { runCatching { it.close() } }
        players.remove(deviceId)
    }

    private fun closeSessions() {
        sessions.values.forEach { runCatching { it.close() } }
        sessions.clear()
    }

    fun close() {
        input.unregisterInputDeviceListener(this)
        closeSessions()
    }
}
