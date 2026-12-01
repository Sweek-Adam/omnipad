package com.omnipad.shell

import kotlin.math.abs
import kotlin.math.hypot

enum class Press { SHORT, LONG }

/**
 * Short or long press of one button: [Press.LONG] once as soon as it is held [longMs] (or at a release seen later),
 * [Press.SHORT] at a release before that, nothing at the release of a long press.
 */
class PressWatch(private val longMs: Long) {
    private var downAt = -1L
    private var longSent = false

    fun feed(nowMs: Long, down: Boolean): Press? {
        if (down) {
            if (downAt < 0) { downAt = nowMs; longSent = false }
            return check(nowMs)
        }
        if (downAt < 0) return null
        val held = nowMs - downAt
        downAt = -1
        return when {
            longSent -> null
            held >= longMs -> Press.LONG
            else -> Press.SHORT
        }
    }

    fun tick(nowMs: Long): Press? = if (downAt >= 0) check(nowMs) else null

    fun reset() { downAt = -1; longSent = false }

    private fun check(nowMs: Long): Press? {
        if (longSent || nowMs - downAt < longMs) return null
        longSent = true
        return Press.LONG
    }
}

const val MENU_UP = 0
const val MENU_DOWN = 1
const val MENU_LEFT = 2
const val MENU_RIGHT = 3
const val MENU_CONFIRM = 4
const val MENU_BACK = 5

/**
 * Quick menu keys pressed between [prev] and [now] (logical buttons): the D-pad, then confirm / back. Confirm is the
 * bottom button (Btn.B, Xbox A / Cross), like Android itself with the virtual pad, unless the Nintendo layout is on.
 */
fun menuKeys(prev: Int, now: Int, nintendo: Boolean): List<Int> {
    val down = now and prev.inv()
    val confirm = if (nintendo) Btn.A else Btn.B
    val back = if (nintendo) Btn.B else Btn.A
    return listOf(Btn.UP to MENU_UP, Btn.DOWN to MENU_DOWN, Btn.LEFT to MENU_LEFT, Btn.RIGHT to MENU_RIGHT,
        confirm to MENU_CONFIRM, back to MENU_BACK).filter { down and it.first != 0 }.map { it.second }
}

/**
 * Last activity per source: a button change or a stick moved more than [STICK_STEP] since the last activity, or
 * anything held (button, trigger, stick pushed past [STICK_STEP]); stick noise and motion never count. [idle] gives each source idle for the limit once, until it is used again.
 */
class IdleWatch {
    private class Ref(var at: Long, var buttons: Int, var sticks: IntArray, var reported: Boolean = false)
    private val refs = HashMap<String, Ref>()

    fun feed(key: String, nowMs: Long, input: PadInput) {
        val sticks = intArrayOf(input.lx, input.ly, input.rx, input.ry)
        val r = refs[key] ?: Ref(nowMs, input.buttons, sticks).also { refs[key] = it; return }
        val moved = sticks.indices.any { abs(sticks[it] - r.sticks[it]) > STICK_STEP }
        // Held (a button, a trigger, a stick pushed far): in use, even without any change.
        val held = input.buttons != 0 || input.lt > 51 || input.rt > 51 || sticks.any { abs(it) > STICK_STEP }
        if (input.buttons != r.buttons || moved || held) {
            r.at = nowMs; r.buttons = input.buttons; r.sticks = sticks; r.reported = false
        }
    }

    fun forget(key: String) { refs.remove(key) }

    /** Every source counts as used now (the delay was just changed). */
    fun restart(nowMs: Long) = refs.values.forEach { it.at = nowMs; it.reported = false }

    fun lastActivity(key: String): Long? = refs[key]?.at

    fun idle(nowMs: Long, limitMs: Long): Set<String> =
        refs.filter { (_, r) -> !r.reported && nowMs - r.at >= limitMs }.onEach { it.value.reported = true }.keys.toSet()

    /** Marks [key] as not reported again until it is used (its player is not idle as a whole yet). */
    fun unreport(key: String) { refs[key]?.reported = false }

    companion object {
        const val STICK_STEP = 6553 // 20 % of the stick range
    }
}

/** Package of `cmd package resolve-activity --brief` output ("pkg/.Activity" on the last line), null when none. */
fun parseHomePackage(output: String): String? =
    output.lines().map { it.trim() }.lastOrNull { it.contains('/') && !it.contains(' ') }?.substringBefore('/')
        ?.takeIf { it.isNotEmpty() }

/**
 * Swipe [x1, y1, x2, y2] from the centre of a [w] x [h] screen scrolling the way the right stick points (stick down =
 * content goes down = finger moves up), on its main axis; null under 60 % deflection.
 */
fun navSwipe(rx: Int, ry: Int, w: Int, h: Int): IntArray? {
    if (hypot(rx.toDouble(), ry.toDouble()) < 0.6 * 32767) return null
    val cx = w / 2; val cy = h / 2
    return if (abs(ry) >= abs(rx)) {
        val d = (h * 0.2).toInt() * if (ry > 0) 1 else -1
        intArrayOf(cx, cy + d, cx, cy - d)
    } else {
        val d = (w * 0.25).toInt() * if (rx > 0) 1 else -1
        intArrayOf(cx + d, cy, cx - d, cy)
    }
}

const val RECORDINGS_DIR = "/sdcard/Movies/OmniPad"

/** Path of part [part] (1, 2…) of the recording started at [stamp] (yyyyMMdd_HHmmss). */
fun recordingFile(stamp: String, part: Int) = "$RECORDINGS_DIR/OmniPad_${stamp}_$part.mp4"
