package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MotionSelectorTest {
    private val left = Motion(1f, 0f, 0f, 0f, 0f, 0f)
    private val right = Motion(2f, 0f, 0f, 0f, 0f, 0f)
    private val pad = Motion(3f, 0f, 0f, 0f, 0f, 0f)

    @Test
    fun prefersRightJoycon() {
        val s = MotionSelector()
        s.update("L:jc2", left); s.update("F:pad:/dev/input/event9", pad); s.update("R:jc2", right)
        assertEquals(right, s.current())
    }

    @Test
    fun fullControllerBeatsLeftJoycon() {
        val s = MotionSelector()
        s.update("L:jc1:/dev/input/event5", left); s.update("F:pad:/dev/input/event9", pad)
        assertEquals(pad, s.current())
    }

    @Test
    fun fallsBackToLeft() {
        val s = MotionSelector()
        s.update("L:jc2", left); s.update("R:jc2", right)
        s.remove("R:jc2")
        assertEquals(left, s.current())
        s.update("R:jc2", right)
        assertEquals(right, s.current())
    }

    @Test
    fun noSource_isNull() = assertNull(MotionSelector().current())

    @Test
    fun dualSense_isIdentity() {
        val m = Motion(0.1f, 0.2f, 0.3f, 4f, 5f, 6f)
        assertEquals(m, orient(m, MotionFrame.DUALSENSE))
    }

    @Test
    fun staleSource_isIgnored() {
        var now = 0L
        val s = MotionSelector { now }
        s.update("R:jc2", right)
        now = 100; s.update("L:jc2", left)
        now = 450 // right silent for 450 ms, left for 350 ms
        assertNull(s.current())
        s.update("L:jc2", left)
        assertEquals(left, s.current())
    }
}
