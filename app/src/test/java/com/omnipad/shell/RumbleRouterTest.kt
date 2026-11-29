package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RumbleRouterTest {
    private var now = 0L
    private val writes = mutableListOf<Triple<String, Int, Int>>()
    private val failing = HashSet<String>()
    private val router = RumbleRouter(
        object : RumbleTarget {
            override fun rumble(sourceKey: String, strong: Int, weak: Int): Boolean {
                writes += Triple(sourceKey, strong, weak)
                return sourceKey !in failing
            }
        },
        clockMs = { now },
    )

    private fun to(key: String) = writes.filter { it.first == key }

    @Test
    fun sendsToAllSources() {
        router.setSources(listOf("L:jc1:/dev/input/event5", "R:jc1:/dev/input/event6"))
        router.update(40000, 20000)
        assertEquals(listOf(40000 to 20000), to("L:jc1:/dev/input/event5").map { it.second to it.third })
        assertEquals(listOf(40000 to 20000), to("R:jc1:/dev/input/event6").map { it.second to it.third })
    }

    @Test
    fun intensity_scales() {
        router.setSources(listOf("F:pad:/dev/input/event9"))
        router.setSettings(enabled = true, intensity = 50)
        router.update(40000, 20000)
        assertEquals(Triple("F:pad:/dev/input/event9", 20000, 10000), writes.single())
    }

    @Test
    fun zeroIntensity_writesNothing() {
        router.setSources(listOf("F:pad:/dev/input/event9"))
        router.setSettings(enabled = true, intensity = 0)
        router.update(40000, 20000)
        assertTrue(writes.isEmpty())
    }

    @Test
    fun disabled_writesNothing() {
        router.setSources(listOf("F:pad:/dev/input/event9"))
        router.setSettings(enabled = false, intensity = 100)
        router.update(40000, 20000)
        assertTrue(writes.isEmpty())
    }

    @Test
    fun unchangedValue_isNotResent() {
        router.setSources(listOf("F:pad:/dev/input/event9"))
        router.update(40000, 20000)
        router.update(40000, 20000)
        assertEquals(1, writes.size)
    }

    @Test
    fun removedSource_receivesNothing() {
        router.setSources(listOf("L:jc1:/dev/input/event5", "R:jc1:/dev/input/event6"))
        router.update(40000, 20000)
        router.setSources(listOf("L:jc1:/dev/input/event5"))
        router.update(10000, 10000)
        assertEquals(1, to("R:jc1:/dev/input/event6").size)
    }

    @Test
    fun jc2Updates_areThrottled() {
        router.setSources(listOf("R:jc2"))
        for (i in 0..60) { // 61 updates in ~1 s
            now = i * 1000L / 60
            router.update(1000 + i, 0)
            router.tick()
        }
        now += 100
        router.tick()
        val sent = to("R:jc2")
        assertTrue("sent ${sent.size}", sent.size <= 21)
        assertEquals(1060, sent.last().second)
    }

    @Test
    fun noSource_goesToPhone() {
        router.setSources(emptyList())
        router.update(40000, 20000)
        assertEquals(listOf(Triple("phone", 40000, 20000)), writes)
    }

    @Test
    fun stopAll_sendsZeroToActive() {
        router.setSources(listOf("L:jc2", "F:pad:/dev/input/event9"))
        router.update(40000, 20000)
        now += 100
        router.stopAll()
        assertEquals(0 to 0, to("L:jc2").last().let { it.second to it.third })
        assertEquals(0 to 0, to("F:pad:/dev/input/event9").last().let { it.second to it.third })
    }

    @Test
    fun updateAfterStopAll_writesNothing() {
        router.setSources(listOf("F:pad:/dev/input/event9"))
        router.update(40000, 20000)
        router.stopAll()
        writes.clear()
        router.update(30000, 10000)
        router.tick()
        assertTrue(writes.isEmpty())
    }

    @Test
    fun failingSource_fallsBackToPhone() {
        failing += "F:pad:/dev/input/event9"
        router.setSources(listOf("F:pad:/dev/input/event9"))
        router.update(40000, 20000)
        router.update(30000, 10000)
        assertEquals(30000, to("phone").last().second)
    }

    @Test
    fun workingSource_silencesPhone() {
        router.setSources(emptyList())
        router.update(40000, 20000)
        router.setSources(listOf("F:pad:/dev/input/event9"))
        router.update(40000, 20000)
        assertEquals(0 to 0, to("phone").last().let { it.second to it.third })
    }
}
