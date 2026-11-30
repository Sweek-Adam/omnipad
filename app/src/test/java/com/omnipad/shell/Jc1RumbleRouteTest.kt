package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class Jc1RumbleRouteTest {
    private val kernelCalls = ArrayList<String>()
    private val btCalls = ArrayList<String>()

    /** Kernel without force feedback: a rumble fails, but a stop with nothing playing answers "OK". */
    private fun route(kernelHasFf: Boolean) = Jc1RumbleRoute(
        kernel = { k, s, w -> kernelCalls += "$k:$s"; kernelHasFf || (s <= 0 && w <= 0) },
        bluetooth = { k, s, w -> btCalls += "$k:$s"; true },
    )

    @Test
    fun stop_goesWhereTheRumbleWent() {
        // The test button on the S25: rumble 0.5 s then stop. The stop must reach Bluetooth too.
        val r = route(kernelHasFf = false)
        r.rumble("L:jc1:/dev/input/event5", 65535, 65535)
        r.rumble("L:jc1:/dev/input/event5", 0, 0)
        assertEquals(listOf("L:jc1:/dev/input/event5:65535", "L:jc1:/dev/input/event5:0"), btCalls)
    }

    @Test
    fun kernelWithForceFeedback_staysOnTheKernel() {
        val r = route(kernelHasFf = true)
        r.rumble("R:jc1:/dev/input/event6", 40000, 0)
        r.rumble("R:jc1:/dev/input/event6", 0, 0)
        assertEquals(emptyList<String>(), btCalls)
        assertEquals(2, kernelCalls.size)
    }
}
