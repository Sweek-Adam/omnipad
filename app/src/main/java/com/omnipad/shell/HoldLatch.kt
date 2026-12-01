package com.omnipad.shell

/** Buttons that can be set to auto-hold (Btn bits). */
val HOLD_BUTTONS = listOf(Btn.A, Btn.B, Btn.X, Btn.Y, Btn.L, Btn.R, Btn.ZL, Btn.ZR, Btn.LS, Btn.RS)

/**
 * Auto-hold: a press on a button of [mask] locks it pressed, the next press releases it. Edge-based, so feeding the
 * same buttons again changes nothing. Buttons outside [mask] pass through.
 */
class HoldLatch {
    var mask = 0
        set(value) {
            field = value
            latched = latched and value // a button taken out of the mask is released
        }
    private var latched = 0
    private var previous = 0

    fun feed(buttons: Int): Int {
        val rising = buttons and previous.inv() and mask
        previous = buttons
        latched = latched xor rising
        return (buttons and mask.inv()) or latched
    }

    /** Notes what is down without toggling anything (the buttons are used elsewhere); returns the latched ones. */
    fun track(buttons: Int): Int {
        previous = buttons
        return latched
    }

    /** Releases every latched button; a button still down needs a new press. */
    fun reset() {
        latched = 0
    }
}
