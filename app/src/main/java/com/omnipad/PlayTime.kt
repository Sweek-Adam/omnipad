package com.omnipad

/** One play-time bucket: [day] (epoch day, local time), [pkg] (the game), [type] (emulated type, shell.Profile id). */
data class PlayKey(val day: Long, val pkg: String, val type: Int)

/** A game's play time over the week: [total] seconds, and the seconds by emulated type (Xbox, PS5, Switch Pro). */
data class PlayTotal(val pkg: String, val total: Long, val byType: List<Long>)

/**
 * Play time counted while OmniPad runs: seconds by [PlayKey], and when each game was last in front ([lastPlayed],
 * epoch ms; sorts the "My games" library). Local data only (preferences file [PLAY_STATS_PREFS], not backed up).
 */
data class PlayLog(val seconds: Map<PlayKey, Long> = emptyMap(), val lastPlayed: Map<String, Long> = emptyMap()) {
    /** [secs] more for [pkg] on [day] with emulated [type], played last at [nowMs]. */
    fun add(day: Long, pkg: String, type: Int, secs: Long, nowMs: Long): PlayLog {
        val key = PlayKey(day, pkg, type)
        return PlayLog(seconds + (key to (seconds[key] ?: 0L) + secs), lastPlayed + (pkg to nowMs))
    }

    /** Without the days before the last [keepDays] (today included); the last-played times stay. */
    fun prune(today: Long, keepDays: Int = PLAY_KEEP_DAYS): PlayLog =
        copy(seconds = seconds.filterKeys { it.day > today - keepDays })

    /** The [n] games played most over the last 7 days (today included), most played first. */
    fun topWeek(today: Long, n: Int = 5): List<PlayTotal> =
        seconds.entries.filter { it.key.day in today - 6..today }.groupBy { it.key.pkg }.map { (pkg, entries) ->
            val byType = PLAY_TYPES.map { t -> entries.filter { it.key.type == t }.sumOf { it.value } }
            PlayTotal(pkg, byType.sum(), byType)
        }.filter { it.total > 0 }.sortedWith(compareByDescending<PlayTotal> { it.total }.thenBy { it.pkg }).take(n)
}

/** Preferences file of the play time and the last battery levels: kept out of backups (an import clears "settings"). */
const val PLAY_STATS_PREFS = "stats"
const val PLAY_LOG_KEY = "playLog"
/** Days of play time kept. */
const val PLAY_KEEP_DAYS = 35
private val PLAY_TYPES = 0..2
private val PLAY_PACKAGE = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*")

/** One line per bucket "d<TAB>day<TAB>package<TAB>type<TAB>seconds", then "l<TAB>package<TAB>epochMs". */
fun encodePlayLog(log: PlayLog): String = (
    log.seconds.map { (k, v) -> "d\t${k.day}\t${k.pkg}\t${k.type}\t$v" } +
        log.lastPlayed.map { (pkg, ms) -> "l\t$pkg\t$ms" }
    ).joinToString("\n")

/** [encodePlayLog] text read back; unreadable lines are skipped. */
fun decodePlayLog(text: String): PlayLog {
    val seconds = LinkedHashMap<PlayKey, Long>()
    val last = LinkedHashMap<String, Long>()
    for (line in text.lines()) {
        val f = line.split('\t')
        when {
            f.size == 5 && f[0] == "d" -> {
                val day = f[1].toLongOrNull() ?: continue
                val type = f[3].toIntOrNull()?.takeIf { it in PLAY_TYPES } ?: continue
                val secs = f[4].toLongOrNull()?.takeIf { it >= 0 } ?: continue
                if (!PLAY_PACKAGE.matches(f[2])) continue
                seconds[PlayKey(day, f[2], type)] = secs
            }
            f.size == 3 && f[0] == "l" -> {
                val ms = f[2].toLongOrNull() ?: continue
                if (PLAY_PACKAGE.matches(f[1])) last[f[1]] = ms
            }
        }
    }
    return PlayLog(seconds, last)
}

/**
 * Time to count between two polls at [prevMs] and [nowMs] (elapsedRealtime): none at the first poll or if the clock
 * went back, at most [capMs] (the phone slept, or the poll was late: only one poll's worth counts).
 */
fun playDelta(prevMs: Long?, nowMs: Long, capMs: Long): Long =
    if (prevMs == null || nowMs < prevMs) 0L else minOf(nowMs - prevMs, capMs)

/** A duration shown as hours and minutes. */
data class PlayDuration(val hours: Int, val minutes: Int)

/** [seconds] rounded to the nearest minute, as hours and minutes. */
fun playDuration(seconds: Long): PlayDuration {
    val minutes = ((seconds + 30) / 60).toInt()
    return PlayDuration(minutes / 60, minutes % 60)
}
