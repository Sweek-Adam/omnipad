package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class TouchMappingTest {
    /** Natural portrait 1000 x 2000, shown in landscape (ROTATION_90): the display is 2000 x 1000. */
    private val g0 = TouchGeometry(1001, 2001, 0)
    private val g90 = TouchGeometry(1001, 2001, 1)

    private fun layout(vararg p: TouchPoint) = TouchLayout(1, p.toList())

    // --- rotation -----------------------------------------------------------------------------------

    @Test fun rotation0_isIdentity() {
        assertEquals(0 to 0, displayToNatural(0.0, 0.0, g0))
        assertEquals(1000 to 2000, displayToNatural(1000.0, 2000.0, g0))
        assertEquals(250 to 1500, displayToNatural(250.0, 1500.0, g0))
    }

    @Test fun rotation90_logicalTopLeftIsNaturalTopRight() {
        // Display 2001 x 1001 (landscape). Top-left of the display = natural top-right.
        assertEquals(1000 to 0, displayToNatural(0.0, 0.0, g90))
        // Display top-right = natural bottom-right.
        assertEquals(1000 to 2000, displayToNatural(2000.0, 0.0, g90))
        // Display bottom-left = natural top-left.
        assertEquals(0 to 0, displayToNatural(0.0, 1000.0, g90))
        assertEquals(800 to 500, displayToNatural(500.0, 200.0, g90))
    }

    @Test fun rotation180_flipsBothAxes() {
        val g = TouchGeometry(1001, 2001, 2)
        assertEquals(1000 to 2000, displayToNatural(0.0, 0.0, g))
        assertEquals(750 to 500, displayToNatural(250.0, 1500.0, g))
    }

    @Test fun rotation270_logicalTopLeftIsNaturalBottomLeft() {
        val g = TouchGeometry(1001, 2001, 3)
        assertEquals(0 to 2000, displayToNatural(0.0, 0.0, g))
        assertEquals(0 to 0, displayToNatural(2000.0, 0.0, g))
        assertEquals(200 to 1500, displayToNatural(500.0, 200.0, g))
    }

    @Test fun rotation_clampsOutside() {
        assertEquals(1000 to 0, displayToNatural(-50.0, -50.0, g90))
    }

    @Test fun geometry_displaySizeFollowsRotation() {
        assertEquals(2001, g90.displayW); assertEquals(1001, g90.displayH)
        assertEquals(1001, g0.displayW); assertEquals(2001, g0.displayH)
    }

    @Test fun orientation_matchesByParity() {
        assertTrue(orientationMatches(TouchLayout(1, emptyList()), 3))
        assertFalse(orientationMatches(TouchLayout(1, emptyList()), 0))
        assertTrue(orientationMatches(TouchLayout(2, emptyList()), 0))
    }

    // --- text ---------------------------------------------------------------------------------------

    @Test fun encodeDecode_roundTrip() {
        val l = TouchLayout(
            3,
            listOf(
                TouchPoint(TouchControl.A, 0.85f, 0.7f),
                TouchPoint(TouchControl.LEFT_STICK, 0.2f, 0.7f, 0.15f),
                TouchPoint(TouchControl.RIGHT_STICK, 0.6f, 0.4f, 0.3f),
                TouchPoint(TouchControl.MINUS, 0f, 1f),
            ),
        )
        val back = decodeTouchLayout(encodeTouchLayout(l))!!
        assertEquals(l, back)
        assertEquals("3|A:8500:7000|LS:2000:7000:1500|RS:6000:4000:3000|MINUS:0:10000", encodeTouchLayout(l))
    }

    @Test fun decode_garbage() {
        assertNull(decodeTouchLayout(""))
        assertNull(decodeTouchLayout("x|A:1:2"))
        assertNull(decodeTouchLayout("7|A:1:2"))
        val l = decodeTouchLayout("1|A:1:2|Q:5:5|B:x:5|X:20000:1|A:3:3|Y:1|LS:5000:5000|ZL:1:2:3:4|R:9:9")!!
        assertEquals(
            listOf(
                TouchPoint(TouchControl.A, 0.0001f, 0.0002f),
                TouchPoint(TouchControl.LEFT_STICK, 0.5f, 0.5f, DEFAULT_STICK_RADIUS),
                TouchPoint(TouchControl.R, 0.0009f, 0.0009f),
            ),
            l.points,
        )
    }

    @Test fun decode_keepsAtMostTenPoints() {
        val text = "0|" + TouchControl.entries.joinToString("|") { "${it.code}:5000:5000" }
        assertEquals(MAX_TOUCH_POINTS, decodeTouchLayout(text)!!.points.size)
    }

    @Test fun layoutsMap_roundTripAndGarbage() {
        val m = mapOf(
            "com.game.one" to TouchLayout(1, listOf(TouchPoint(TouchControl.B, 0.5f, 0.5f))),
            "org.two" to TouchLayout(0, emptyList()),
        )
        assertEquals(m, decodeTouchLayouts(encodeTouchLayouts(m)))
        val text = "garbage\n\tno.pkg\nbad pkg!\t1|A:1:1\ncom.ok\tnope\ncom.ok\t1|A:1:1\ncom.ok\t0|B:1:1\n"
        assertEquals(mapOf("com.ok" to TouchLayout(1, listOf(TouchPoint(TouchControl.A, 0.0001f, 0.0001f)))), decodeTouchLayouts(text))
        assertEquals(emptyMap<String, TouchLayout>(), decodeTouchLayouts(""))
    }

    // --- stick → finger -----------------------------------------------------------------------------

    @Test fun stickToFinger_staysWithinRadius() {
        assertEquals(100.0 to 100.0, stickToFinger(100.0, 100.0, 50.0, 0, 0))
        assertEquals(150.0 to 100.0, stickToFinger(100.0, 100.0, 50.0, 32767, 0))
        assertEquals(100.0 to 50.0, stickToFinger(100.0, 100.0, 50.0, 0, -32767)) // stick up = finger up
        val (x, y) = stickToFinger(100.0, 100.0, 50.0, 32767, 32767) // corner: clamped to the circle
        assertEquals(50.0, hypot(x - 100, y - 100), 1e-6)
    }

    @Test fun cameraStep_movesBySpeedAndLeavesArea() {
        val (pos, inside) = cameraStep(100.0 to 100.0, 100.0 to 100.0, 50.0, 32767, 0, 1000.0, 0.01)
        assertEquals(110.0, pos.first, 1e-6); assertTrue(inside)
        val (_, out) = cameraStep(145.0 to 100.0, 100.0 to 100.0, 50.0, 32767, 0, 1000.0, 0.01)
        assertFalse(out)
    }

    // --- mapper -------------------------------------------------------------------------------------

    @Test fun button_pressAndRelease_downUpInItsSlot() {
        val m = TouchMapper(layout(TouchPoint(TouchControl.A, 0.5f, 0.5f), TouchPoint(TouchControl.B, 0.25f, 0.5f)))
        val down = m.step(Btn.B, 0, 0, 0, 0, 0.008, g90)
        assertEquals(1, down.size)
        assertEquals(1, down[0].slot)
        assertEquals(TouchEvent.Kind.DOWN, down[0].kind)
        assertEquals(displayToNatural(0.25 * 2000, 0.5 * 1000, g90), down[0].x to down[0].y)
        assertTrue(m.touching)
        assertEquals(emptyList<TouchEvent>(), m.step(Btn.B, 0, 0, 0, 0, 0.008, g90)) // held: nothing new
        assertEquals(listOf(TouchEvent(1, TouchEvent.Kind.UP)), m.step(0, 0, 0, 0, 0, 0.008, g90))
        assertFalse(m.touching)
    }

    @Test fun twoControls_useTwoSlotsWithDistinctIds() {
        val m = TouchMapper(layout(TouchPoint(TouchControl.A, 0.5f, 0.5f), TouchPoint(TouchControl.ZR, 0.9f, 0.1f)))
        val ev = m.step(Btn.A or Btn.ZR, 0, 0, 0, 0, 0.008, g90)
        assertEquals(listOf(0, 1), ev.map { it.slot })
        assertTrue(ev.all { it.kind == TouchEvent.Kind.DOWN })
        assertNotEquals(ev[0].trackingId, ev[1].trackingId)
        val up = m.step(Btn.ZR, 0, 0, 0, 0, 0.008, g90)
        assertEquals(listOf(TouchEvent(0, TouchEvent.Kind.UP)), up)
    }

    @Test fun joystick_downAtCentre_movesWithinRadius_liftsWhenCentred() {
        val g = TouchGeometry(1001, 2001, 0) // display 1001 x 2001, shorter side 1001
        val m = TouchMapper(TouchLayout(0, listOf(TouchPoint(TouchControl.LEFT_STICK, 0.5f, 0.5f, 0.1f))))
        val centre = displayToNatural(500.0, 1000.0, g)
        assertEquals(emptyList<TouchEvent>(), m.step(0, 1000, 0, 0, 0, 0.008, g)) // inside the dead zone
        val first = m.step(0, 32767, 0, 0, 0, 0.008, g)
        assertEquals(TouchEvent.Kind.DOWN, first.single().kind)
        assertEquals(centre, first[0].x to first[0].y)
        val moved = m.step(0, 32767, 0, 0, 0, 0.008, g).single()
        assertEquals(TouchEvent.Kind.MOVE, moved.kind)
        assertEquals(centre.first + 100, moved.x) // radius 0.1 of the shorter side (1001 px)
        assertEquals(centre.second, moved.y)
        val diag = m.step(0, 32767, -32767, 0, 0, 0.008, g).single()
        assertTrue(hypot((diag.x - centre.first).toDouble(), (diag.y - centre.second).toDouble()) <= 101.0)
        assertTrue(diag.y < centre.second)
        assertEquals(listOf(TouchEvent(0, TouchEvent.Kind.UP)), m.step(0, 0, 0, 0, 0, 0.008, g))
    }

    @Test fun camera_dragsThenReplacesAtEdge() {
        val g = TouchGeometry(1001, 2001, 0)
        val m = TouchMapper(TouchLayout(0, listOf(TouchPoint(TouchControl.RIGHT_STICK, 0.5f, 0.5f, 0.05f))))
        val down = m.step(0, 0, 0, 32767, 0, 0.01, g).single()
        assertEquals(TouchEvent.Kind.DOWN, down.kind)
        val move = m.step(0, 0, 0, 32767, 0, 0.01, g).single()
        assertEquals(TouchEvent.Kind.MOVE, move.kind)
        assertTrue(move.x > down.x)
        // Keep pushing: the finger leaves its 50 px area, is lifted, then put back at the point with a new id.
        var lifted = false
        var replaced: TouchEvent? = null
        repeat(50) {
            for (e in m.step(0, 0, 0, 32767, 0, 0.01, g)) {
                if (e.kind == TouchEvent.Kind.UP) lifted = true
                if (lifted && e.kind == TouchEvent.Kind.DOWN && replaced == null) replaced = e
            }
        }
        assertTrue(lifted)
        assertEquals(down.x to down.y, replaced!!.x to replaced!!.y)
        assertNotEquals(down.trackingId, replaced!!.trackingId)
        assertEquals(TouchEvent.Kind.UP, m.step(0, 0, 0, 0, 0, 0.01, g).single().kind)
    }

    @Test fun releaseAll_liftsEveryFinger() {
        val m = TouchMapper(layout(TouchPoint(TouchControl.A, 0.5f, 0.5f), TouchPoint(TouchControl.UP, 0.1f, 0.1f)))
        m.step(Btn.A or Btn.UP, 0, 0, 0, 0, 0.008, g90)
        assertEquals(listOf(0, 1), m.releaseAll().map { it.slot })
        assertFalse(m.touching)
        assertEquals(emptyList<TouchEvent>(), m.releaseAll())
    }

    @Test fun evdev_frame() {
        val ev = touchEvdev(
            listOf(TouchEvent(2, TouchEvent.Kind.DOWN, 7, 10, 20), TouchEvent(0, TouchEvent.Kind.UP)),
            touchingBefore = true, touchingAfter = true,
        )
        assertEquals(
            listOf(
                Native.EV_ABS, Codes.ABS_MT_SLOT, 2, Native.EV_ABS, Codes.ABS_MT_TRACKING_ID, 7,
                Native.EV_ABS, Codes.ABS_MT_POSITION_X, 10, Native.EV_ABS, Codes.ABS_MT_POSITION_Y, 20,
                Native.EV_ABS, Codes.ABS_MT_SLOT, 0, Native.EV_ABS, Codes.ABS_MT_TRACKING_ID, -1,
            ),
            ev.toList(),
        )
        val first = touchEvdev(listOf(TouchEvent(0, TouchEvent.Kind.DOWN, 1, 1, 1)), false, true)
        assertEquals(listOf(Native.EV_KEY, Codes.BTN_TOUCH, 1), first.toList().takeLast(3))
        // Ten fingers down at once stay within one 63-event frame.
        val ten = touchEvdev((0 until 10).map { TouchEvent(it, TouchEvent.Kind.DOWN, it + 1, 0, 0) }, false, true)
        assertTrue(ten.size / 3 <= 63)
    }

    @Test fun editorRotation_knownRotationWins() {
        assertEquals(3, editorRotation(3, 1080, 2400))
        assertEquals(0, editorRotation(0, 2400, 1080))
    }

    @Test fun editorRotation_unknown_isInferredFromTheScreenshotAspect() {
        assertEquals(1, editorRotation(-1, 2400, 1080)) // landscape
        assertEquals(0, editorRotation(-1, 1080, 2400)) // portrait
        assertEquals(-1, editorRotation(-1, 0, 0)) // no screenshot
    }

    // --- gyro camera ----------------------------------------------------------------------------------

    @Test fun gyroCam_encodeDecode_withAndWithoutActivation() {
        val always = TouchPoint(TouchControl.GYRO_CAM, 0.5f, 0.5f, 0.2f)
        val onZl = TouchPoint(TouchControl.GYRO_CAM, 0.5f, 0.5f, 0.2f, activation = Btn.ZL)
        assertEquals("1|GC:5000:5000:2000", encodeTouchLayout(TouchLayout(1, listOf(always))))
        assertEquals("1|GC:5000:5000:2000:${Btn.ZL}", encodeTouchLayout(TouchLayout(1, listOf(onZl))))
        assertEquals(listOf(onZl), decodeTouchLayout(encodeTouchLayout(TouchLayout(1, listOf(onZl))))!!.points)
        assertEquals(listOf(always), decodeTouchLayout("1|GC:5000:5000:2000")!!.points)
        // A fifth field is only for the gyro camera, and only a known activation button.
        assertEquals(emptyList<TouchPoint>(), decodeTouchLayout("1|A:1:2:3:4|GC:5000:5000:2000:${Btn.A}")!!.points)
        assertEquals(DEFAULT_STICK_RADIUS, decodeTouchLayout("1|GC:5000:5000")!!.points.single().radius)
    }

    @Test fun gyroDrag_leftTurnMovesLeft_topUpMovesUp_deadZoneHolds() {
        val (left, _) = gyroDrag(500.0 to 500.0, 500.0 to 500.0, 400.0, 0f, 30f, 5, 1000.0, 0.1)
        assertTrue(left.first < 500.0)
        assertEquals(500.0, left.second, 1e-9)
        val (up, _) = gyroDrag(500.0 to 500.0, 500.0 to 500.0, 400.0, 30f, 0f, 5, 1000.0, 0.1)
        assertTrue(up.second < 500.0)
        val (still, inside) = gyroDrag(500.0 to 500.0, 500.0 to 500.0, 400.0, 1f, -1f, 5, 1000.0, 0.1)
        assertEquals(500.0 to 500.0, still)
        assertTrue(inside)
        // 90 degrees at sensitivity 5 = one shorter side; twice as far at 10.
        val (one, _) = gyroDrag(0.0 to 0.0, 0.0 to 0.0, 1e9, 0f, -90f, 5, 1000.0, 1.0)
        assertEquals(1000.0, one.first, 1e-6)
        val (two, _) = gyroDrag(0.0 to 0.0, 0.0 to 0.0, 1e9, 0f, -90f, 10, 1000.0, 1.0)
        assertEquals(2000.0, two.first, 1e-6)
        assertFalse(gyroDrag(0.0 to 0.0, 0.0 to 0.0, 10.0, 0f, -90f, 5, 1000.0, 1.0).second)
    }

    @Test fun gyroCam_followsTheActivationButton() {
        val g = TouchGeometry(1001, 2001, 0)
        val m = TouchMapper(TouchLayout(0, listOf(TouchPoint(TouchControl.GYRO_CAM, 0.5f, 0.5f, 0.3f, activation = Btn.ZL))))
        assertEquals(emptyList<TouchEvent>(), m.step(0, 0, 0, 0, 0, 0.01, g, gyroPitch = 0f, gyroYaw = 50f))
        val down = m.step(Btn.ZL, 0, 0, 0, 0, 0.01, g, gyroPitch = 0f, gyroYaw = 50f).single()
        assertEquals(TouchEvent.Kind.DOWN, down.kind)
        val move = m.step(Btn.ZL, 0, 0, 0, 0, 0.01, g, gyroPitch = 0f, gyroYaw = 50f).single()
        assertTrue(move.x < down.x) // left turn: finger to the left
        assertEquals(TouchEvent.Kind.UP, m.step(0, 0, 0, 0, 0, 0.01, g).single().kind)
    }

    @Test fun gyroCam_always_staysDownWhileStill_andIsPutBackAtTheEdge() {
        val g = TouchGeometry(1001, 2001, 0)
        val m = TouchMapper(TouchLayout(0, listOf(TouchPoint(TouchControl.GYRO_CAM, 0.5f, 0.5f, 0.05f))))
        val down = m.step(0, 0, 0, 0, 0, 0.01, g).single()
        assertEquals(emptyList<TouchEvent>(), m.step(0, 0, 0, 0, 0, 0.01, g))
        var lifted = false
        var replaced: TouchEvent? = null
        repeat(50) {
            for (e in m.step(0, 0, 0, 0, 0, 0.01, g, gyroPitch = 0f, gyroYaw = 200f)) {
                if (e.kind == TouchEvent.Kind.UP) lifted = true
                if (lifted && e.kind == TouchEvent.Kind.DOWN && replaced == null) replaced = e
            }
        }
        assertTrue(lifted)
        assertEquals(down.x to down.y, replaced!!.x to replaced!!.y)
    }
}
