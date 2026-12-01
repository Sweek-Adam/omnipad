package com.omnipad.shell

/** At most this many macros are kept. */
const val MAX_MACROS = 8
/** A macro lasts at most this long (ms). */
const val MACRO_MAX_MS = 10_000L
private const val MAX_STEPS = 1000
private const val MAX_NAME = 40

/** From [t] ms after the start, [buttons] (Btn bits) are pressed. */
data class MacroStep(val t: Long, val buttons: Int)

/**
 * A recorded sequence of buttons played on player [player] (1..4) when [trigger] (Btn bits) is pressed. The last
 * step (all released) marks its end.
 */
data class Macro(val name: String, val trigger: Int, val player: Int, val steps: List<MacroStep>) {
    val durationMs: Long get() = steps.lastOrNull()?.t ?: 0L

    /** Buttons pressed [ms] after the start; none before the start or once it is over. */
    fun at(ms: Long): Int {
        if (ms < 0 || ms >= durationMs) return 0
        return steps.lastOrNull { it.t <= ms }?.buttons ?: 0
    }
}

/** The name as saved: no separator or line break, at most [MAX_NAME] characters. */
fun cleanMacroName(name: String): String =
    name.map { if (it == '|' || it == '\n' || it == '\r' || it == '\t') ' ' else it }.joinToString("").trim().take(MAX_NAME)

/** "t:buttons,t:buttons…". */
fun encodeMacroSteps(steps: List<MacroStep>): String = steps.joinToString(",") { "${it.t}:${it.buttons}" }

/** Steps from [encodeMacroSteps] text; null when unreadable, out of order or longer than [MACRO_MAX_MS]. */
fun decodeMacroSteps(text: String): List<MacroStep>? {
    if (text.isBlank()) return null
    val steps = text.split(',').map { part ->
        val f = part.split(':')
        if (f.size != 2) return null
        MacroStep(f[0].trim().toLongOrNull() ?: return null, f[1].trim().toIntOrNull() ?: return null)
    }
    if (steps.size > MAX_STEPS) return null
    if (steps.zipWithNext().any { (a, b) -> b.t < a.t }) return null
    if (steps.any { it.t < 0 || it.t > MACRO_MAX_MS }) return null
    return steps
}

/** One macro per line: "M1|trigger|player|name|steps" (version 1). */
fun encodeMacros(macros: List<Macro>): String = macros.take(MAX_MACROS).joinToString("\n") {
    "M1|${it.trigger}|${it.player}|${cleanMacroName(it.name)}|${encodeMacroSteps(it.steps)}"
}

/** Macros from [encodeMacros] text; unreadable lines (or another version) are skipped, at most [MAX_MACROS]. */
fun decodeMacros(text: String): List<Macro> = text.lines().mapNotNull { line ->
    val f = line.split('|')
    if (f.size != 5 || f[0] != "M1") return@mapNotNull null
    val trigger = f[1].toIntOrNull()?.takeIf { it != 0 } ?: return@mapNotNull null
    val player = f[2].toIntOrNull()?.takeIf { it in 1..4 } ?: return@mapNotNull null
    val steps = decodeMacroSteps(f[4]) ?: return@mapNotNull null
    Macro(f[3], trigger, player, steps)
}.take(MAX_MACROS)

/**
 * Records button changes: the macro starts at the first press, each change is a step, nothing after
 * [MACRO_MAX_MS]; [finish] closes it with everything released.
 */
class MacroRecorder {
    private var start = -1L
    private var last = 0
    private val steps = ArrayList<MacroStep>()

    fun feed(tMs: Long, buttons: Int) {
        if (start < 0) {
            if (buttons == 0) return
            start = tMs
        }
        val t = tMs - start
        if (t > MACRO_MAX_MS || (steps.isNotEmpty() && buttons == last)) return
        steps += MacroStep(t, buttons)
        last = buttons
    }

    fun finish(tMs: Long): List<MacroStep> {
        if (start < 0) return emptyList()
        if (last != 0) steps += MacroStep((tMs - start).coerceIn(steps.last().t, MACRO_MAX_MS), 0)
        return steps.toList()
    }
}

/**
 * Plays macros on one virtual pad: a press of a trigger starts its macro (another press while one plays is
 * ignored); the macro's buttons are added to the real ones. Trigger buttons are never sent to the game.
 */
class MacroRunner {
    var macros: List<Macro> = emptyList()
        set(value) {
            field = value
            triggers = value.fold(0) { acc, m -> acc or m.trigger }
            active = null
        }
    /** Every trigger button (hidden from the game). */
    var triggers = 0
        private set
    private var active: Macro? = null
    private var startMs = 0L
    private var previous = 0

    val playing: Boolean get() = active != null
    /** Buttons the playing macro added at the last [feed] (0 when none plays). */
    var played = 0
        private set

    /** Notes what is down without starting anything (the buttons are used elsewhere); stops the playing macro. */
    fun track(buttons: Int) {
        previous = buttons
        active = null
        played = 0
    }

    fun feed(nowMs: Long, buttons: Int): Int {
        val rising = buttons and previous.inv() and triggers
        previous = buttons
        if (active == null && rising != 0) {
            active = macros.firstOrNull { it.trigger and rising != 0 }
            startMs = nowMs
        }
        val out = buttons and triggers.inv()
        val m = active
        played = 0
        if (m != null) {
            val elapsed = nowMs - startMs
            if (elapsed >= m.durationMs) active = null else played = m.at(elapsed)
        }
        return out or played
    }
}
