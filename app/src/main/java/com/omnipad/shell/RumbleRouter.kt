package com.omnipad.shell

/** Something that can make one source controller (or the phone, key [RumbleRouter.PHONE]) vibrate. */
interface RumbleTarget {
    /** Returns false when the controller could not vibrate (no rumble support, write refused…). */
    fun rumble(sourceKey: String, strong: Int, weak: Int): Boolean
}

/**
 * Sends the rumble a game asks for to every real controller of the player.
 * - applies the user's on/off switch and intensity;
 * - only writes changes;
 * - Joy-Con 2 links (keys ending in ":jc2") get at most one write every [JC2_MIN_INTERVAL_MS]
 *   (limits value changes; the Joy-Con 2 stream itself resends a frame every 12 ms); the latest pending value is sent by [tick];
 * - with no controller able to vibrate (none connected, or every write failed), the phone gets it
 *   ([PHONE]); once a controller works again the phone is silenced;
 * - after [stopAll] nothing is written any more (OmniPad stopping).
 */
class RumbleRouter(private val target: RumbleTarget, private val clockMs: () -> Long) {
    private var sources: List<String> = emptyList()
    private var enabled = true
    private var intensity = 100
    private val lastSent = HashMap<String, Pair<Int, Int>>()
    private val lastWriteMs = HashMap<String, Long>()
    private val pending = HashMap<String, Pair<Int, Int>>()
    private val failed = HashSet<String>()
    private var stopped = false

    @Synchronized
    fun setSources(keys: Collection<String>) {
        sources = keys.toList()
        val keep = sources.toSet() + PHONE
        lastSent.keys.retainAll(keep)
        lastWriteMs.keys.retainAll(keep)
        pending.keys.retainAll(keep)
        failed.retainAll(keep)
    }

    @Synchronized
    fun setSettings(enabled: Boolean, intensity: Int) {
        this.enabled = enabled
        this.intensity = intensity.coerceIn(0, 100)
    }

    @Synchronized
    fun update(strong: Int, weak: Int) {
        if (stopped) return
        val s = if (enabled) strong * intensity / 100 else 0
        val w = if (enabled) weak * intensity / 100 else 0
        for (k in sources) send(k, s to w)
        val noWorkingSource = sources.isEmpty() || sources.all { it in failed }
        send(PHONE, if (noWorkingSource) s to w else ZERO)
    }

    /** Flushes throttled Joy-Con 2 values whose waiting time is over. */
    @Synchronized
    fun tick() {
        if (stopped) return
        for ((k, v) in pending.entries.toList()) {
            if (canWrite(k)) { pending.remove(k); write(k, v) }
        }
    }

    /** Silences every controller that is currently vibrating (OmniPad stopping). */
    @Synchronized
    fun stopAll() {
        pending.clear()
        for ((k, v) in lastSent.entries.toList()) if (v != ZERO) write(k, ZERO)
        stopped = true
    }

    private fun send(key: String, v: Pair<Int, Int>) {
        // A controller that failed is retried with every new value (it may have recovered).
        if (key !in failed && (pending[key] ?: lastSent[key] ?: ZERO) == v) return
        if (canWrite(key)) { pending.remove(key); write(key, v) } else pending[key] = v
    }

    private fun canWrite(key: String): Boolean {
        if (!key.endsWith(":jc2")) return true
        val last = lastWriteMs[key] ?: return true
        return clockMs() - last >= JC2_MIN_INTERVAL_MS
    }

    private fun write(key: String, v: Pair<Int, Int>) {
        if (key !in failed && (lastSent[key] ?: ZERO) == v) return
        lastSent[key] = v
        lastWriteMs[key] = clockMs()
        if (target.rumble(key, v.first, v.second)) failed.remove(key) else if (v != ZERO) failed.add(key)
    }

    companion object {
        const val PHONE = "phone"
        const val JC2_MIN_INTERVAL_MS = 50L
        private val ZERO = 0 to 0
    }
}
