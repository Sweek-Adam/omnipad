package com.omnipad.shell

/** Something that can make one source controller (or the phone, key [RumbleRouter.PHONE]) vibrate. */
interface RumbleTarget {
    fun rumble(sourceKey: String, strong: Int, weak: Int)
}

/**
 * Sends the rumble a game asks for to every real controller of the player.
 * - applies the user's on/off switch and intensity;
 * - only writes changes;
 * - Joy-Con 2 links (keys ending in ":jc2") get at most one write every [JC2_MIN_INTERVAL_MS]
 *   (BLE cannot keep up with 60 updates/s); the latest pending value is sent by [tick];
 * - with no controller able to vibrate, the phone gets it ([PHONE]).
 */
class RumbleRouter(private val target: RumbleTarget, private val clockMs: () -> Long) {
    private var sources: List<String> = emptyList()
    private var enabled = true
    private var intensity = 100
    private val lastSent = HashMap<String, Pair<Int, Int>>()
    private val lastWriteMs = HashMap<String, Long>()
    private val pending = HashMap<String, Pair<Int, Int>>()

    @Synchronized
    fun setSources(keys: Collection<String>) {
        sources = keys.toList()
        val keep = sources.toSet() + PHONE
        lastSent.keys.retainAll(keep)
        lastWriteMs.keys.retainAll(keep)
        pending.keys.retainAll(keep)
    }

    @Synchronized
    fun setSettings(enabled: Boolean, intensity: Int) {
        this.enabled = enabled
        this.intensity = intensity.coerceIn(0, 100)
    }

    @Synchronized
    fun update(strong: Int, weak: Int) {
        val s = if (enabled) strong * intensity / 100 else 0
        val w = if (enabled) weak * intensity / 100 else 0
        val keys = sources.ifEmpty { listOf(PHONE) }
        for (k in keys) send(k, s to w)
    }

    /** Flushes throttled Joy-Con 2 values whose waiting time is over. */
    @Synchronized
    fun tick() {
        for ((k, v) in pending.entries.toList()) {
            if (canWrite(k)) { pending.remove(k); write(k, v) }
        }
    }

    /** Silences every controller that is currently vibrating (OmniPad stopping). */
    @Synchronized
    fun stopAll() {
        pending.clear()
        for ((k, v) in lastSent.entries.toList()) if (v != ZERO) write(k, ZERO)
    }

    private fun send(key: String, v: Pair<Int, Int>) {
        if ((pending[key] ?: lastSent[key] ?: ZERO) == v) return
        if (canWrite(key)) { pending.remove(key); write(key, v) } else pending[key] = v
    }

    private fun canWrite(key: String): Boolean {
        if (!key.endsWith(":jc2")) return true
        val last = lastWriteMs[key] ?: return true
        return clockMs() - last >= JC2_MIN_INTERVAL_MS
    }

    private fun write(key: String, v: Pair<Int, Int>) {
        if ((lastSent[key] ?: ZERO) == v) return
        lastSent[key] = v
        lastWriteMs[key] = clockMs()
        target.rumble(key, v.first, v.second)
    }

    companion object {
        const val PHONE = "phone"
        const val JC2_MIN_INTERVAL_MS = 50L
        private val ZERO = 0 to 0
    }
}
