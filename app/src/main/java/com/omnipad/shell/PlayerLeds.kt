package com.omnipad.shell

/** Switch patterns for players 5..8 (bit 0 = LED 1): LED1+4, LED1+3, LED1+2+4, LED2+3. */
private val SWITCH_5_TO_8 = intArrayOf(0x09, 0x05, 0x0B, 0x06)

/**
 * The four player LEDs of a Joy-Con for [player] (bit 0 = LED 1). Players 1..4: one LED (Joy-Con 2 style) or LEDs
 * 1 to N when [cumulative] (Switch 1 style); 5..8: the Switch patterns; beyond (there is no player limit): the
 * number in binary, wrapping after 15.
 */
fun playerLedBits(player: Int, cumulative: Boolean): Int = when {
    player <= 4 -> {
        val p = player.coerceAtLeast(1)
        if (cumulative) (1 shl p) - 1 else 1 shl (p - 1)
    }
    player <= 8 -> SWITCH_5_TO_8[player - 5]
    else -> (player - 1) % 15 + 1
}
