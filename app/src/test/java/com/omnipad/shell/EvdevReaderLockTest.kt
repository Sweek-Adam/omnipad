package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The hub and the pads ask [EvdevReader.calibrationType] under their own lock, while the reader thread may hold its
 * device list and call into them (a controller going away): calibrationType must never wait for that list.
 */
class EvdevReaderLockTest {
    private val router = object : InputRouter {
        override fun update(key: String, input: PadInput?) {}
        override fun updateMotion(key: String, m: Motion?) {}
    }

    @Test(timeout = 5000)
    fun calibrationType_neverWaitsForTheDeviceList() {
        val reader = EvdevReader(router, readJoyCons = true, readGamepads = true, log = {})
        val devices = EvdevReader::class.java.getDeclaredField("devices").apply { isAccessible = true }.get(reader)
        val held = CountDownLatch(1)
        val done = CountDownLatch(1)
        val locker = Thread {
            synchronized(devices) { held.countDown(); done.await() }
        }.apply { isDaemon = true; start() }
        held.await()
        val pool = Executors.newSingleThreadExecutor { r -> Thread(r).apply { isDaemon = true } }
        try {
            val f = pool.submit<List<String>> {
                listOf(reader.calibrationType("L:jc1:/dev/input/event5"), reader.calibrationType("F:pad:/dev/input/event9"))
            }
            assertEquals(listOf("jc1L", "pad"), f.get(2, TimeUnit.SECONDS))
        } finally {
            done.countDown(); locker.join(1000); pool.shutdownNow()
        }
    }
}
