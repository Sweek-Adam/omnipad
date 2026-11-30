package com.omnipad.shell

enum class SourceKind { JOYCON_LEFT, JOYCON_RIGHT, FULL }

/** Result of a Switch-like gesture. */
sealed class GestureEvent {
    data class Split(val slot: Int) : GestureEvent()
    data class Paired(val slot: Int) : GestureEvent()
    data class Sideways(val slot: Int) : GestureEvent()
}

/** "L:…" left Joy-Con half, "R:…" right half, anything else ("F:…") a full controller. */
fun kindOf(key: String): SourceKind = when {
    key.startsWith("L:") -> SourceKind.JOYCON_LEFT
    key.startsWith("R:") -> SourceKind.JOYCON_RIGHT
    else -> SourceKind.FULL
}

/**
 * Decides which player (slot 1..[maxSlots]) each source controller belongs to.
 * - a full controller gets the first empty slot;
 * - a Joy-Con half joins a slot holding a lone opposite half (not sideways), else its previous slot,
 *   else the first empty slot: two halves connecting seconds apart form one player;
 * - a lone half is never turned sideways automatically ([setSideways] / [split] do it);
 * - slots are stable: emptying a slot never renumbers the others;
 * - [mergeAll] puts every source in slot 1 (v0.9 behaviour).
 */
/** Who was in which player, kept across a restart of the shell (see [PlayerManager.restoreLayout]). */
data class PlayerLayout(
    val slots: List<List<String>>,
    val sideways: Set<String>,
    val lastSlot: Map<String, Int>,
    val lastSideways: Set<String>,
)

class PlayerManager(private val maxSlots: Int = Int.MAX_VALUE) {
    var mergeAll = false
    private val slots = ArrayList<MutableList<String>>()
    private val sideways = HashSet<String>()
    private val lastSlot = HashMap<String, Int>()
    private val lastSideways = HashSet<String>()        // sideways choice survives a short disconnect
    private val raw = HashMap<String, Int>()           // raw Joy-Con buttons, before any remapping
    private val slSrSince = HashMap<String, Long>()     // SL+SR held since (paired half)
    private val shoulderSince = HashMap<String, Long>() // L (left) / R (right) held since (sideways half)

    /**
     * Feeds the raw buttons of a Joy-Con half; returns a gesture when one completes:
     * SL+SR held [SPLIT_HOLD_MS] on a paired half splits the pair; L on a sideways left half and
     * R on a sideways right half held together [PAIR_HOLD_MS] pair them.
     */
    /**
     * Gestures (SL+SR, L+R) only work while OmniPad is on screen: in a game, two players pressing L and R
     * together must not re-pair their Joy-Cons. Turning them off forgets any hold in progress.
     */
    @Volatile var gesturesEnabled = true
        set(value) {
            synchronized(this) {
                field = value
                if (!value) { slSrSince.clear(); shoulderSince.clear() }
            }
        }

    @Synchronized
    fun onButtons(key: String, rawButtons: Int, nowMs: Long): GestureEvent? {
        if (kindOf(key) == SourceKind.FULL) return null
        raw[key] = rawButtons
        if (!gesturesEnabled) return null
        val slSr = rawButtons and (Btn.SL or Btn.SR) == (Btn.SL or Btn.SR)
        if (slSr && key !in sideways) slSrSince.putIfAbsent(key, nowMs) else slSrSince.remove(key)
        val shoulder = if (kindOf(key) == SourceKind.JOYCON_LEFT) Btn.L else Btn.R
        if (rawButtons and shoulder != 0 && key in sideways) shoulderSince.putIfAbsent(key, nowMs)
        else shoulderSince.remove(key)
        return tick(nowMs)
    }

    /** Completes gestures held long enough (call periodically). */
    @Synchronized
    fun tick(nowMs: Long): GestureEvent? {
        for ((key, since) in slSrSince.entries.toList()) {
            if (nowMs - since < SPLIT_HOLD_MS) continue
            slSrSince.remove(key)
            val slot = slotOf(key) ?: continue
            if (slots[slot - 1].count { kindOf(it) != SourceKind.FULL } < 2) {
                // Lone Joy-Con: SL+SR turns it sideways (spec 10.1).
                setSideways(key, true)
                return if (isSideways(key)) GestureEvent.Sideways(slotOf(key) ?: slot) else null
            }
            return if (split(slot)) GestureEvent.Split(slot) else null
        }
        val left = shoulderSince.entries.firstOrNull { kindOf(it.key) == SourceKind.JOYCON_LEFT }
        val right = shoulderSince.entries.firstOrNull { kindOf(it.key) == SourceKind.JOYCON_RIGHT }
        if (left != null && right != null && nowMs - maxOf(left.value, right.value) >= PAIR_HOLD_MS) {
            shoulderSince.remove(left.key); shoulderSince.remove(right.key)
            pair(left.key, right.key)
            return slotOf(left.key)?.let { GestureEvent.Paired(it) }
        }
        return null
    }

    @Synchronized
    fun connect(key: String): Int? {
        slotOf(key)?.let { return it }
        val back = restored.remove(key)?.minus(1)?.takeIf { !mergeAll && canRejoin(it, key) }
        val index = when {
            mergeAll -> 0.also { ensureSlot(0) }
            back != null -> back
            kindOf(key) == SourceKind.FULL -> firstEmptyOrNew()
            else -> halfSlot(key)
        } ?: return null
        slots[index] += key
        if (lastSideways.remove(key) && lastSlot[key] == index + 1) sideways += key
        return index + 1
    }

    @Synchronized
    fun disconnect(key: String) {
        val s = slotOf(key) ?: return
        slots[s - 1].remove(key)
        lastSlot[key] = s
        if (sideways.remove(key)) lastSideways += key else lastSideways.remove(key)
        raw.remove(key); slSrSince.remove(key); shoulderSince.remove(key)
    }

    @Synchronized
    fun slotOf(key: String): Int? = slots.indexOfFirst { key in it }.takeIf { it >= 0 }?.plus(1)

    @Synchronized
    fun isSideways(key: String) = key in sideways

    /** Turns a half sideways (own slot) or back to a regular half. */
    @Synchronized
    fun setSideways(key: String, on: Boolean) {
        if (kindOf(key) == SourceKind.FULL) return
        if (!on) { sideways.remove(key); return }
        val s = slotOf(key) ?: return
        if (slots[s - 1].size > 1) {
            val target = firstEmptyOrNew() ?: return // no free player: change nothing
            slots[s - 1].remove(key)
            slots[target] += key
        }
        sideways += key
    }

    /** Puts [b] in [a]'s slot as one player (both no longer sideways). */
    @Synchronized
    fun pair(a: String, b: String) {
        val sa = slotOf(a) ?: return
        val sb = slotOf(b) ?: return
        if (sa != sb) { slots[sb - 1].remove(b); slots[sa - 1] += b }
        sideways.remove(a); sideways.remove(b)
    }

    /** Splits the Joy-Con pair of [slot] into two sideways players. */
    @Synchronized
    fun split(slot: Int): Boolean {
        val halves = slots.getOrNull(slot - 1)?.filter { kindOf(it) != SourceKind.FULL } ?: return false
        if (halves.size < 2) return false
        val target = firstEmptyOrNew() ?: return false // all 4 players taken: change nothing
        sideways += halves
        val moving = halves[1]
        slots[slot - 1].remove(moving)
        slots[target] += moving
        return true
    }

    /** Swaps the controllers of [slot] with the neighbouring slot ([delta] = -1 up, +1 down). */
    @Synchronized
    fun move(slot: Int, delta: Int) {
        val i = slot - 1
        val j = i + delta
        if (i !in slots.indices || j !in slots.indices) return
        val tmp = slots[i]; slots[i] = slots[j]; slots[j] = tmp
    }

    /**
     * Who is in which player now, for [restoreLayout] in the manager of the next start: the shell is restarted with
     * another controller type (per-app profile, Type action) and the players must not be reshuffled.
     */
    @Synchronized
    fun layout(): PlayerLayout {
        val last = HashMap(lastSlot)
        last.putAll(restored) // not back yet since the previous restore: still expected there
        return PlayerLayout(slots.map { it.toList() }, sideways.toSet(), last, lastSideways.toSet())
    }

    /**
     * Expects the sources of [l] back in the same players (call on a fresh manager, before any source connects):
     * whatever order they reconnect in, each goes back to its player while it can join it (empty, or the
     * opposite half of a pair), sideways halves stay sideways and the player numbers keep their gaps.
     */
    @Synchronized
    fun restoreLayout(l: PlayerLayout) {
        if (l.slots.isNotEmpty()) ensureSlot(l.slots.size - 1)
        lastSlot.putAll(l.lastSlot)
        lastSideways.addAll(l.lastSideways)
        for ((key, slot) in l.lastSlot) if (slot in 1..slots.size) restored[key] = slot
        l.slots.forEachIndexed { i, keys ->
            for (k in keys) {
                lastSlot[k] = i + 1
                restored[k] = i + 1
                if (k in l.sideways) lastSideways += k else lastSideways.remove(k)
            }
        }
    }

    /** Player each source of a restored layout goes back to (removed once it reconnected). */
    private val restored = HashMap<String, Int>()

    /** True when [key] may go back to player [index] + 1 of a restored layout. */
    private fun canRejoin(index: Int, key: String): Boolean {
        val s = slots.getOrNull(index) ?: return false
        if (s.isEmpty()) return true
        if (kindOf(key) == SourceKind.FULL || key in lastSideways) return false
        return s.none { kindOf(it) == kindOf(key) || kindOf(it) == SourceKind.FULL || it in sideways }
    }

    /** Copy of the slots; index 0 = player 1. */
    @Synchronized
    fun slots(): List<List<String>> = slots.map { it.toList() }

    private fun halfSlot(key: String): Int? {
        val opposite = if (kindOf(key) == SourceKind.JOYCON_LEFT) SourceKind.JOYCON_RIGHT else SourceKind.JOYCON_LEFT
        fun waiting(s: List<String>) = s.size == 1 && kindOf(s[0]) == opposite && s[0] !in sideways
        // A lone opposite half of the same generation (Joy-Con 1 with Joy-Con 1, 2 with 2) first, then any.
        slots.indexOfFirst { s -> waiting(s) && generationOf(s[0]) == generationOf(key) }
            .takeIf { it >= 0 }?.let { return it }
        slots.indexOfFirst { s -> waiting(s) }.takeIf { it >= 0 }?.let { return it }
        lastSlot[key]?.let { prev ->
            val s = slots.getOrNull(prev - 1)
            if (s != null && s.none { kindOf(it) == kindOf(key) || kindOf(it) == SourceKind.FULL || it in sideways }) {
                return prev - 1
            }
        }
        return firstEmptyOrNew()
    }

    /** "jc1" / "jc2" from a source key ("L:jc2", "R:jc1:/dev/input/event5"). */
    private fun generationOf(key: String) = key.split(':').getOrNull(1)

    private fun firstEmptyOrNew(): Int? {
        slots.indexOfFirst { it.isEmpty() }.takeIf { it >= 0 }?.let { return it }
        if (slots.size >= maxSlots) return null
        slots += mutableListOf<String>()
        return slots.size - 1
    }

    companion object {
        // Short holds: gestures only work while OmniPad is on screen, so no accidental trigger in a game.
        const val SPLIT_HOLD_MS = 800L
        const val PAIR_HOLD_MS = 500L
    }

    private fun ensureSlot(i: Int) {
        while (slots.size <= i) slots += mutableListOf<String>()
    }
}
