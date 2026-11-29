package com.omnipad.shell

/**
 * One Joy-Con held horizontally (rail and SL/SR on top) becomes a small full controller.
 * - left Joy-Con: quarter turn to the left, the ← arrow becomes the bottom button;
 * - right Joy-Con: quarter turn to the right, A becomes the bottom button.
 * The stick turns with the controller and is reported as the left stick. SL/SR are the shoulders,
 * − / + is Start, Capture / Home is Home. No mouse modifier in this mode.
 */
fun sideways(input: PadInput, left: Boolean): PadInput {
    val b = input.buttons
    var out = 0
    fun map(from: Int, to: Int) { if (b and from != 0) out = out or to }
    if (left) {
        map(Btn.LEFT, Btn.B); map(Btn.DOWN, Btn.A); map(Btn.RIGHT, Btn.X); map(Btn.UP, Btn.Y)
        map(Btn.MINUS, Btn.PLUS); map(Btn.CAPTURE, Btn.HOME); map(Btn.LS, Btn.LS)
        map(Btn.ZL, Btn.ZL) // the top shoulder (L) is unused sideways: kept for the pairing gesture
    } else {
        map(Btn.A, Btn.B); map(Btn.X, Btn.A); map(Btn.Y, Btn.X); map(Btn.B, Btn.Y)
        map(Btn.PLUS, Btn.PLUS); map(Btn.HOME, Btn.HOME); map(Btn.RS, Btn.LS)
        map(Btn.ZR, Btn.ZR); map(Btn.C, Btn.C) // R unused sideways (pairing gesture)
    }
    map(Btn.SL, Btn.L); map(Btn.SR, Btn.R)
    // Screen coordinates (y down): left turns (x, y) → (y, -x), right turns (x, y) → (-y, x).
    val (x, y) = if (left) input.lx to input.ly else input.rx to input.ry
    val (nx, ny) = if (left) y to -x else -y to x
    return PadInput(input.connected, out, lx = nx, ly = ny, touchDx = input.touchDx, touchDy = input.touchDy)
}
