package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchInjectorTest {
    private val sink = FakeSink()
    private var now = 1_000_000_000L
    private var fg = "com.game"
    private var buttons = 0
    private val active = mutableListOf<Boolean>()
    private val calls = mutableListOf<String>() // order of finger events vs. unmute
    private val layout = TouchLayout(1, listOf(TouchPoint(TouchControl.A, 0.5f, 0.5f)))

    private val injector = TouchInjector(
        state = { intArrayOf(buttons, 0, 0, 0, 0, 0, 0) },
        onActive = { active += it; calls += "active=$it" },
        foreground = { fg },
        geometry = { TouchGeometry(1080, 2400, 1) },
        sink = object : InputSink by sink {
            override fun emit(handle: Int, events: IntArray) { calls += "emit"; sink.emit(handle, events) }
        },
        clockNs = { now },
        ticker = false,
    )

    private fun advance(ms: Long) { now += ms * 1_000_000; injector.tick() }

    @Test fun inertWithoutLayouts() {
        injector.tick()
        assertTrue(sink.specs.isEmpty())
        assertTrue(active.isEmpty())
    }

    @Test fun gameInFront_createsTouchscreen_mutesPad_andPressesA() {
        injector.setLayouts(mapOf("com.game" to layout))
        injector.tick()
        val h = sink.handleNamed(TouchInjector.DEVICE_NAME)
        val spec = sink.specs.getValue(h)
        assertEquals(TouchInjector.PHYS, spec.phys)
        assertTrue(isOwnDevice(spec.phys))
        assertEquals(listOf(Codes.INPUT_PROP_DIRECT), spec.props.toList())
        // POSITION_X range = natural width.
        val ax = spec.axes.toList().chunked(6).first { it[0] == Codes.ABS_MT_POSITION_X }
        assertEquals(1079, ax[2])
        assertTrue(active.isEmpty()) // still settling
        advance(200)
        assertEquals(listOf(true), active)
        buttons = Btn.A
        advance(8)
        assertEquals(listOf(1), sink.emitted(h, Native.EV_KEY, Codes.BTN_TOUCH))
        assertEquals(1, sink.emitted(h, Native.EV_ABS, Codes.ABS_MT_TRACKING_ID).size)
    }

    @Test fun leavingTheGame_liftsBeforeUnmuting() {
        injector.setLayouts(mapOf("com.game" to layout))
        injector.tick(); advance(200)
        buttons = Btn.A
        advance(8)
        val h = sink.handleNamed(TouchInjector.DEVICE_NAME)
        calls.clear()
        fg = "com.launcher"
        advance(600) // next foreground poll
        assertEquals(listOf("emit", "active=false"), calls)
        assertEquals(listOf(1, 0), sink.emitted(h, Native.EV_KEY, Codes.BTN_TOUCH))
        assertEquals(-1, sink.emitted(h, Native.EV_ABS, Codes.ABS_MT_TRACKING_ID).last())
    }

    @Test fun otherOrientation_staysInactive() {
        injector.setLayouts(mapOf("com.game" to TouchLayout(0, layout.points)))
        injector.tick(); advance(200)
        assertTrue(active.isEmpty())
        assertTrue(sink.specs.isEmpty())
    }

    @Test fun clearingLayouts_destroysTheTouchscreen() {
        injector.setLayouts(mapOf("com.game" to layout))
        injector.tick(); advance(200)
        injector.setLayouts(emptyMap())
        assertTrue(sink.specs.isEmpty())
        assertEquals(listOf(true, false), active)
        assertFalse(active.last())
    }

    @Test fun noTouchAppInFront_ticksOnlyAtThePollPeriod() {
        injector.setLayouts(mapOf("com.game" to layout))
        fg = "com.launcher"
        assertEquals(500L, injector.tick())
        now += 500_000_000L
        assertEquals(500L, injector.tick())
    }

    @Test fun touchAppInFront_ticksFast_includingWhileSettling() {
        injector.setLayouts(mapOf("com.game" to layout))
        assertEquals(8L, injector.tick()) // touchscreen just created, settling
        now += 200_000_000L
        assertEquals(8L, injector.tick())
        assertEquals(listOf(true), active)
        fg = "com.launcher"
        now += 600_000_000L
        assertEquals(500L, injector.tick())
    }
}
