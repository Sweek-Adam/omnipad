package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class Jc1RumbleTest {
    // Output report 0x10: id, counter (0..F), then 4 rumble bytes for the left motor and 4 for the right one.
    @Test
    fun silence_isTheNeutralPattern() =
        assertEquals("1003" + "00014040" + "00014040", jc1RumblePacket(3, 0, 0))

    @Test
    fun fullRumble_matchesWhatVibratedOnAdamsJoyCons() =
        // Sent by the 2026-11-30 test on the S25: both Joy-Con 1 vibrated.
        assertEquals("1005" + "74C83D72" + "74C83D72", jc1RumblePacket(5, 65535, 65535))

    @Test
    fun counter_wrapsAtSixteen() =
        assertEquals("1001", jc1RumblePacket(17, 0, 0).take(4))

    @Test
    fun strongOnly_usesTheLowBand() =
        assertEquals("1000" + "74003D72" + "74003D72", jc1RumblePacket(0, 65535, 0))

    @Test
    fun enableVibration_isSubcommand48() =
        assertEquals("0102" + "00014040" + "00014040" + "4801", jc1EnableVibrationPacket(2))
}
