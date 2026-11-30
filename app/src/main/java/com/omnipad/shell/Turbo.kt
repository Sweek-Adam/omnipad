package com.omnipad.shell

/** Turbo speeds offered, in presses per second. */
val TURBO_RATES = listOf(5, 10, 15)

/** Buttons that can be set to turbo (Btn bits). */
val TURBO_BUTTONS = listOf(Btn.A, Btn.B, Btn.X, Btn.Y, Btn.L, Btn.R, Btn.ZL, Btn.ZR)

/**
 * Whether a turbo button held for [heldMs] is sent pressed: pressed during the first half of each period of
 * 1000 / [ratePerSecond] ms, released during the second half. A rate of 0 or less keeps it pressed.
 */
fun turboPressed(heldMs: Long, ratePerSecond: Int): Boolean =
    ratePerSecond <= 0 || heldMs < 0 || (heldMs * ratePerSecond) % 1000 < 500
