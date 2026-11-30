package com.omnipad.shell

/** Latencies of the recent samples ([LatencyStats.summary]). */
data class LatencySummary(val averageNs: Long, val maxNs: Long, val p95Ns: Long, val count: Int)

/**
 * OmniPad's own processing latency of one virtual pad: a ring buffer of the last [capacity] samples (each with the
 * time it was taken), of which only those newer than [windowNs] count, so an idle controller shows nothing rather
 * than an old figure. Not thread-safe: the owner calls it under its own lock.
 */
class LatencyStats(private val capacity: Int = 64, private val windowNs: Long = 2_000_000_000L) {
    private val at = LongArray(capacity)
    private val value = LongArray(capacity)
    private var next = 0
    private var size = 0

    /** A sample taken at [atNs] (same clock as [summary]'s now); a negative latency counts as 0. */
    fun add(atNs: Long, latencyNs: Long) {
        at[next] = atNs
        value[next] = latencyNs.coerceAtLeast(0)
        next = (next + 1) % capacity
        if (size < capacity) size++
    }

    private fun recent(nowNs: Long): LongArray {
        val out = ArrayList<Long>(size)
        for (i in 0 until size) if (nowNs - at[i] <= windowNs) out += value[i]
        return out.toLongArray()
    }

    /** [p] percentile (0..100, nearest rank) of the recent samples, or -1 when there is none. */
    fun percentile(nowNs: Long, p: Double): Long = percentileOf(recent(nowNs).apply { sort() }, p)

    private fun percentileOf(sorted: LongArray, p: Double): Long {
        if (sorted.isEmpty()) return -1
        val rank = kotlin.math.ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    /** Average, max and 95th percentile of the recent samples; null when there is none. */
    fun summary(nowNs: Long): LatencySummary? {
        val r = recent(nowNs)
        if (r.isEmpty()) return null
        r.sort()
        return LatencySummary(r.sum() / r.size, r.last(), percentileOf(r, 95.0), r.size)
    }
}

/**
 * App → shell hop of a Joy-Con 2 input: [nowNs] - [sentNs] (both SystemClock.elapsedRealtimeNanos, which is
 * shared by every process). 0 when unknown ([sentNs] 0), negative or above a second (not a real hop).
 */
fun remoteHopNs(sentNs: Long, nowNs: Long): Long {
    if (sentNs <= 0) return 0
    val hop = nowNs - sentNs
    return if (hop in 0..1_000_000_000L) hop else 0
}
