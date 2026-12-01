package com.omnipad

import java.time.ZonedDateTime

/**
 * "Controller charged": true once when a source reaches 100 % after being at [ARM] % or less. A first reading of
 * 100 % never notifies, and levels flapping between High (85) and Full (100) notify only once: it re-arms only
 * when the level goes back to [ARM] % or less.
 */
class ChargeWatch {
    private val armed = HashSet<String>()

    @Synchronized
    fun check(key: String, percent: Int): Boolean {
        if (percent <= ARM) { armed.add(key); return false }
        return percent >= 100 && armed.remove(key)
    }

    companion object {
        const val ARM = 80
    }
}

/**
 * Remaining battery time of each source from its drop over time. Readings are coarse (Joy-Con 2 in 5 % steps,
 * other controllers in a few levels), so only the moments a level changes (the step edges) are kept: the first
 * reading falls anywhere inside its step and is not one. An estimate needs two edges at least [MIN_SPAN_MS] apart
 * with a real drop; a rise (charging) starts over. Times are elapsedRealtime ms.
 */
class BatteryEstimator {
    private class Track(var last: Int, val edges: ArrayDeque<Pair<Long, Int>> = ArrayDeque())

    private val tracks = HashMap<String, Track>()

    @Synchronized
    fun add(key: String, tMs: Long, percent: Int) {
        val track = tracks[key]
        when {
            track == null || percent > track.last -> tracks[key] = Track(percent)
            percent < track.last -> {
                track.last = percent
                track.edges.addLast(tMs to percent)
                while (track.edges.size > 2 && tMs - track.edges[1].first >= WINDOW_MS) track.edges.removeFirst()
            }
        }
    }

    /** Forgets the sources not in [keys] (disconnected: their next readings start over). */
    @Synchronized
    fun retain(keys: Set<String>) {
        tracks.keys.retainAll(keys)
    }

    /** Estimated time left for [key] at [nowMs], null while not known. */
    @Synchronized
    fun remainingMs(key: String, nowMs: Long): Long? {
        val edges = tracks[key]?.edges ?: return null
        if (edges.size < 2) return null
        val (t0, p0) = edges.first()
        val (t1, p1) = edges.last()
        val span = t1 - t0
        if (span < MIN_SPAN_MS || p1 >= p0) return null
        val atEdge = p1.toLong() * span / (p0 - p1)
        return (atEdge - (nowMs - t1)).coerceAtLeast(0)
    }

    companion object {
        const val MIN_SPAN_MS = 20 * 60_000L
        /** Edges older than this are dropped (the rate follows the recent use). */
        const val WINDOW_MS = 3 * 3_600_000L
    }
}

/** A rough duration: [value] hours when [hours], else minutes. */
data class RoughTime(val value: Int, val hours: Boolean)

/** "About …": under 50 min in tens of minutes (10 at least), else in whole hours. */
fun roughRemaining(ms: Long): RoughTime {
    val minutes = ms / 60_000.0
    return if (minutes < 50) RoughTime(maxOf(10, (Math.round(minutes / 10) * 10).toInt()), false)
    else RoughTime(maxOf(1, Math.round(minutes / 60).toInt()), true)
}

/** Hour of the evening battery reminder. */
const val REMINDER_HOUR = 21
/** The reminder is about controllers under this percentage. */
const val REMINDER_LEVEL = 30
/** Saved levels older than this are too old for the reminder. */
private const val LEVELS_MAX_AGE_MS = 36 * 3_600_000L

/** Next reminder time (today's or tomorrow's [hour]:00), strictly after [now]. */
fun nextReminderAt(now: ZonedDateTime, hour: Int = REMINDER_HOUR): ZonedDateTime {
    val today = now.toLocalDate().atTime(hour, 0).atZone(now.zone)
    return if (today.isAfter(now)) today else today.plusDays(1)
}

/** A battery level seen at [atMs] (epoch ms). */
data class SavedLevel(val percent: Int, val atMs: Long)

/**
 * Last known levels after a reading of [current] at [nowMs]: each source keeps its own last level and time, so a
 * controller that left (often the one that ran out) stays known; entries too old for a reminder are dropped.
 */
fun mergeLevels(saved: Map<String, SavedLevel>, current: Map<String, Int>, nowMs: Long): Map<String, SavedLevel> =
    (saved + current.mapValues { SavedLevel(it.value, nowMs) }).filterValues { nowMs - it.atMs <= LEVELS_MAX_AGE_MS }

/** Sources of the last known [levels] under [REMINDER_LEVEL] %, lowest first, each only if seen recently enough. */
fun lowForReminder(levels: Map<String, SavedLevel>, nowMs: Long): List<String> =
    levels.filter { it.value.percent < REMINDER_LEVEL && nowMs - it.value.atMs <= LEVELS_MAX_AGE_MS }
        .entries.sortedBy { it.value.percent }.map { it.key }

/** Last known battery levels: "source<TAB>percent<TAB>epochMs" per line. */
fun encodeLevels(levels: Map<String, SavedLevel>): String =
    levels.entries.joinToString("\n") { "${it.key}\t${it.value.percent}\t${it.value.atMs}" }

fun decodeLevels(text: String): Map<String, SavedLevel> = text.lines().mapNotNull { line ->
    val f = line.split('\t')
    val pct = f.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..100 }
    val at = f.getOrNull(2)?.toLongOrNull()
    if (f.size != 3 || f[0].isEmpty() || pct == null || at == null) null else f[0] to SavedLevel(pct, at)
}.toMap()
