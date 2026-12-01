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
