package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LatencyStatsTest {
    private val s = 1_000_000_000L

    @Test fun empty_hasNoSummary() {
        assertNull(LatencyStats().summary(10 * s))
    }

    @Test fun averageMaxAndCount() {
        val l = LatencyStats()
        l.add(s, 100_000)
        l.add(s, 300_000)
        l.add(s, 200_000)
        val sum = l.summary(s)!!
        assertEquals(200_000, sum.averageNs)
        assertEquals(300_000, sum.maxNs)
        assertEquals(3, sum.count)
    }

    @Test fun percentile_nearestRank() {
        val l = LatencyStats()
        for (v in 1..20) l.add(s, v * 1000L)
        assertEquals(19_000, l.summary(s)!!.p95Ns)
        assertEquals(10_000, l.percentile(s, 50.0))
        assertEquals(20_000, l.percentile(s, 100.0))
        assertEquals(1_000, l.percentile(s, 0.0))
    }

    @Test fun keepsOnlyTheLastSamples() {
        val l = LatencyStats(capacity = 64)
        l.add(s, 9_000_000) // overwritten once 64 more samples came
        repeat(64) { l.add(s, 1000) }
        val sum = l.summary(s)!!
        assertEquals(64, sum.count)
        assertEquals(1000, sum.maxNs)
    }

    @Test fun oldSamplesExpire() {
        val l = LatencyStats(windowNs = 2 * s)
        l.add(s, 5_000_000)
        l.add(2 * s, 1000)
        assertEquals(1000, l.summary(3 * s + 1)!!.maxNs) // the first sample is older than 2 s
        assertNull(l.summary(10 * s))
    }

    @Test fun negativeLatency_countsAsZero() {
        val l = LatencyStats()
        l.add(s, -50)
        assertEquals(0, l.summary(s)!!.maxNs)
    }

    @Test fun remoteHop() {
        assertEquals(1_500_000, remoteHopNs(sentNs = 10 * s, nowNs = 10 * s + 1_500_000))
        assertEquals(0, remoteHopNs(sentNs = 0, nowNs = 10 * s)) // unknown
        assertEquals(0, remoteHopNs(sentNs = 10 * s, nowNs = 9 * s)) // clock went back: not counted
        assertEquals(0, remoteHopNs(sentNs = 1 * s, nowNs = 10 * s)) // implausible (stale packet): not counted
    }
}
