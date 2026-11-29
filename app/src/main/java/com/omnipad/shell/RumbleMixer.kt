package com.omnipad.shell

/**
 * Tracks the force-feedback effects a game uploaded to a virtual pad and tells, at any time,
 * how strongly the real controllers should vibrate (strong / weak motor, 0..65535).
 */
class RumbleMixer {
    private class Effect(var strong: Int, var weak: Int, var lengthMs: Int) {
        var startMs = 0L
        var count = 0 // 0 = not playing
    }

    private val effects = HashMap<Int, Effect>()
    private var gain = 0xFFFF

    fun upload(id: Int, strong: Int, weak: Int, lengthMs: Int) {
        val e = effects[id]
        if (e == null) effects[id] = Effect(strong, weak, lengthMs)
        else { e.strong = strong; e.weak = weak; e.lengthMs = lengthMs }
    }

    fun erase(id: Int) {
        effects.remove(id)
    }

    /** count = number of repetitions; 0 stops the effect. */
    fun play(id: Int, count: Int, nowMs: Long) {
        val e = effects[id] ?: return
        e.count = count
        e.startMs = nowMs
    }

    fun setGain(gain: Int) {
        this.gain = gain.coerceIn(0, 0xFFFF)
    }

    fun stopAll() {
        effects.values.forEach { it.count = 0 }
    }

    fun current(nowMs: Long): Pair<Int, Int> {
        var strong = 0
        var weak = 0
        for (e in effects.values) {
            if (e.count <= 0) continue
            if (e.lengthMs > 0 && nowMs - e.startMs >= e.lengthMs.toLong() * e.count) continue
            strong = maxOf(strong, e.strong)
            weak = maxOf(weak, e.weak)
        }
        return (strong.toLong() * gain / 0xFFFF).toInt() to (weak.toLong() * gain / 0xFFFF).toInt()
    }
}
