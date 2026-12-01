package com.omnipad.shell

import kotlin.math.hypot

/** One-hand mode settings (BridgeConfig.oneHand bits). */
const val ONE_HAND_LEFT = 1
const val ONE_HAND_RIGHT = 2

/**
 * One-hand mode for a Joy-Con held upright on its own: its trigger (ZL left, ZR right) is a shift. While
 * [shiftHeld], the stick becomes the other stick, the four buttons the other group (cross ↔ A B X Y, same positions),
 * L / R the other shoulder, the stick click, − / + and Capture / Home the other side's. The trigger itself is never
 * sent here (see [OneHandShift] for the short tap).
 */
fun oneHand(input: PadInput, left: Boolean, shiftHeld: Boolean): PadInput {
    val trigger = if (left) Btn.ZL else Btn.ZR
    val b = input.buttons and trigger.inv()
    if (!shiftHeld) return input.copy(buttons = b)
    val swaps = if (left) LEFT_SWAPS else RIGHT_SWAPS
    var out = b
    for ((from, to) in swaps) if (b and from != 0) out = (out and from.inv()) or to
    return if (left) input.copy(buttons = out, lx = 0, ly = 0, rx = input.lx, ry = input.ly)
    else input.copy(buttons = out, lx = input.rx, ly = input.ry, rx = 0, ry = 0)
}

private val LEFT_SWAPS = listOf(
    Btn.UP to Btn.X, Btn.RIGHT to Btn.A, Btn.DOWN to Btn.B, Btn.LEFT to Btn.Y,
    Btn.L to Btn.R, Btn.LS to Btn.RS, Btn.MINUS to Btn.PLUS, Btn.CAPTURE to Btn.HOME,
)
private val RIGHT_SWAPS = listOf(
    Btn.X to Btn.UP, Btn.A to Btn.RIGHT, Btn.B to Btn.DOWN, Btn.Y to Btn.LEFT,
    Btn.R to Btn.L, Btn.RS to Btn.LS, Btn.PLUS to Btn.MINUS, Btn.HOME to Btn.CAPTURE,
)

/**
 * The shift of one Joy-Con in one-hand mode, over time: a short press of the trigger alone (no other button, stick
 * left alone, under [TAP_MS]) sends the trigger for [PULSE_MS] once released. [pending] asks for a later feed
 * (from a ticker) so the pulse ends.
 */
class OneHandShift(private val left: Boolean) {
    private val trigger = if (left) Btn.ZL else Btn.ZR
    private var downAt = -1L
    private var used = false
    private var pulseUntil = 0L

    /** True while a pulse is on: feed again once it is over. */
    val pending: Boolean get() = pulseUntil != 0L

    fun feed(nowMs: Long, input: PadInput): PadInput {
        val held = input.buttons and trigger != 0
        if (held && downAt < 0) { downAt = nowMs; used = false; pulseUntil = 0L }
        if (held) {
            val (sx, sy) = if (left) input.lx to input.ly else input.rx to input.ry
            if (input.buttons and trigger.inv() != 0 || hypot(sx.toDouble(), sy.toDouble()) > STICK_USED) used = true
        } else if (downAt >= 0) {
            if (!used && nowMs - downAt <= TAP_MS) pulseUntil = nowMs + PULSE_MS
            downAt = -1
        }
        var out = oneHand(input, left, held)
        if (pulseUntil != 0L) {
            if (nowMs < pulseUntil) out = out.copy(buttons = out.buttons or trigger) else pulseUntil = 0L
        }
        return out
    }

    companion object {
        const val TAP_MS = 300L
        const val PULSE_MS = 100L
        private const val STICK_USED = 32767 * 0.2
    }
}
