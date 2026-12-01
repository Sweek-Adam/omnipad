package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualPadTest {
    private var nowNs = 1_000_000_000L
    private val sink = FakeSink()

    private fun pad(phys: String = "omnipad/p1") = VirtualPad(
        Profile.forId(Profile.XBOX), nintendoLayout = false, cursorMode = VirtualPad.CURSOR_MOUSE,
        phys = phys, sink = sink, clockNs = { nowNs }, ticker = false,
    ).also { it.open() }

    @Test
    fun joyconHalves_merge() {
        val p = pad()
        p.update("L:jc2", PadInput(true, Btn.B))
        p.update("R:jc2", PadInput(true, 0, rx = 20000))
        val h = sink.handleNamed("Xbox Wireless Controller")
        assertEquals(listOf(1), sink.emitted(h, Native.EV_KEY, 304))
        assertTrue(sink.emitted(h, Native.EV_ABS, Codes.ABS_RX).last() > 0)
    }

    @Test
    fun mouseModifier_movesCursor_notStick() {
        val p = pad()
        p.update("L:jc2", PadInput(true, Btn.SL, lx = 32767))
        nowNs += 100_000_000L
        p.tick()
        val padH = sink.handleNamed("Xbox Wireless Controller")
        val mouseH = sink.handleNamed("OmniPad Mouse")
        assertTrue(sink.emitted(padH, Native.EV_ABS, Codes.ABS_X).all { it == 0 })
        assertTrue(sink.emitted(mouseH, Native.EV_REL, Codes.REL_X).any { it > 0 })
    }

    private fun sent(h: Int, type: Int, code: Int) =
        sink.events[h].orEmpty().filter { it[0] == type && it[1] == code }.map { it[2] }

    @Test
    fun muted_sendsNothingButLiveStateUpdates() {
        // Test screen open: B must not act as "back" in Android, but the screen still shows it.
        val p = pad()
        p.setMuted(true)
        p.update("L:jc2", PadInput(true, Btn.B))
        val h = sink.handleNamed("Xbox Wireless Controller")
        assertTrue(sent(h, Native.EV_KEY, 304).none { it == 1 })
        assertTrue(p.liveState()[0] and Btn.B != 0)
    }

    @Test
    fun muting_releasesHeldButton() {
        val p = pad()
        p.update("L:jc2", PadInput(true, Btn.B))
        p.setMuted(true)
        val h = sink.handleNamed("Xbox Wireless Controller")
        assertEquals(0, sent(h, Native.EV_KEY, 304).last())
    }

    @Test
    fun muted_mouseDoesNotMove() {
        val p = pad()
        p.setMuted(true)
        p.update("L:jc2", PadInput(true, Btn.SL, lx = 32767))
        nowNs += 100_000_000L
        p.tick()
        val mouseH = sink.handleNamed("OmniPad Mouse")
        assertTrue(sent(mouseH, Native.EV_REL, Codes.REL_X).none { it != 0 })
    }

    @Test
    fun unmuting_resendsCurrentState() {
        val p = pad()
        p.setMuted(true)
        p.update("L:jc2", PadInput(true, Btn.B))
        p.setMuted(false)
        val h = sink.handleNamed("Xbox Wireless Controller")
        assertEquals(1, sent(h, Native.EV_KEY, 304).last())
    }

    @Test
    fun playerPhys_isUsed() {
        pad(phys = "omnipad/p2")
        assertEquals("omnipad/p2", sink.specs.getValue(sink.handleNamed("Xbox Wireless Controller")).phys)
        assertEquals("omnipad/mouse", sink.specs.getValue(sink.handleNamed("OmniPad Mouse")).phys)
    }

    @Test
    fun rumbleStep_feedsMixer_andReportsMagnitudes() {
        val p = pad()
        val got = mutableListOf<Pair<Int, Int>>()
        p.onRumble = { s, w -> got += s to w }
        val h = sink.handleNamed("Xbox Wireless Controller")
        sink.ffQueue += intArrayOf(Native.FF_UPLOAD, 0, 40000, 20000, 0)
        sink.ffQueue += intArrayOf(Native.FF_PLAY, 0, 1, 0, 0)
        p.rumbleStep(h)
        sink.ffQueue += intArrayOf(Native.FF_PLAY, 0, 0, 0, 0)
        p.rumbleStep(h)
        assertEquals(listOf(40000 to 20000, 0 to 0), got)
    }

    @Test
    fun testRumble_holdsAgainstThePollsThenStops() {
        // Test screen button: the 10 ms polls (no game rumble) must not cut it before its 500 ms.
        val p = pad()
        val got = mutableListOf<Pair<Int, Int>>()
        p.onRumble = { s, w -> got += s to w }
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.testRumble(500)
        p.rumbleStep(h)
        nowNs += 400_000_000L
        p.rumbleStep(h)
        nowNs += 200_000_000L
        p.rumbleStep(h)
        assertEquals(listOf(65535 to 65535, 65535 to 65535, 65535 to 65535, 0 to 0), got)
    }

    @Test
    fun endTestRumble_stopsEvenWithoutPolls() {
        // Safety net (Joy-Con 1 over Bluetooth keeps vibrating until told to stop): explicit end of the test.
        val p = pad()
        val got = mutableListOf<Pair<Int, Int>>()
        p.onRumble = { s, w -> got += s to w }
        p.testRumble(500)
        p.endTestRumble()
        assertEquals(listOf(65535 to 65535, 0 to 0), got)
    }

    @Test
    fun closedPad_reportsNoRumble() {
        val p = pad()
        val got = mutableListOf<Pair<Int, Int>>()
        p.onRumble = { s, w -> got += s to w }
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.close()
        sink.ffQueue += intArrayOf(Native.FF_UPLOAD, 0, 40000, 20000, 0)
        sink.ffQueue += intArrayOf(Native.FF_PLAY, 0, 1, 0, 0)
        p.rumbleStep(h)
        assertTrue(got.isEmpty())
    }

    private fun psPad(phys: String = "omnipad/p1") = VirtualPad(
        Profile.forId(Profile.DUALSENSE), nintendoLayout = false, cursorMode = VirtualPad.CURSOR_MOUSE,
        phys = phys, sink = sink, clockNs = { nowNs }, ticker = false, motion = true,
    ).also { it.open() }

    private val dsName = "Sony Interactive Entertainment DualSense Wireless Controller"

    @Test
    fun motionNode_sharesPadIdentity() {
        psPad(phys = "omnipad/p2")
        val padSpec = sink.specs.getValue(sink.handleNamed(dsName))
        val m = sink.specs.getValue(sink.handleNamed("$dsName Motion Sensors"))
        assertEquals(padSpec.vendor, m.vendor)
        assertEquals(padSpec.product, m.product)
        assertEquals(padSpec.version, m.version)
        assertEquals(padSpec.bus, m.bus)
        assertEquals("omnipad/p2", padSpec.phys)
        assertEquals("omnipad/p2", m.phys)
        assertTrue(m.props.contains(Codes.INPUT_PROP_ACCELEROMETER))
        assertTrue(m.msc.contains(Codes.MSC_TIMESTAMP))
    }

    @Test
    fun xboxProfile_hasNoMotionNode() {
        VirtualPad(
            Profile.forId(Profile.XBOX), false, VirtualPad.CURSOR_MOUSE, sink = sink, clockNs = { nowNs },
            ticker = false, motion = true,
        ).open()
        assertTrue(sink.specs.values.none { it.name.endsWith("Motion Sensors") })
    }

    @Test
    fun motionUpdate_emitsEncodedValues() {
        val p = psPad()
        p.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 0f)) // Joy-Con 2 flat: raw Z = DualSense Y (up)
        val h = sink.handleNamed("$dsName Motion Sensors")
        assertEquals(listOf(8192), sink.emitted(h, Native.EV_ABS, Codes.ABS_Y))
        assertEquals(1, sink.emitted(h, Codes.EV_MSC, Codes.MSC_TIMESTAMP).size)
    }

    @Test
    fun motionFromLeft_ignoredWhileRightPresent() {
        val p = psPad()
        p.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 0f))
        p.updateMotion("L:jc2", Motion(0f, 0f, 0.5f, 0f, 0f, 0f))
        val h = sink.handleNamed("$dsName Motion Sensors")
        assertEquals(listOf(8192), sink.emitted(h, Native.EV_ABS, Codes.ABS_Y))
    }

    @Test
    fun lostSource_emitsZeroGyroOnce() {
        val p = psPad()
        p.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 90f))
        nowNs += 1_000_000_000L // 1 s without samples
        p.tick(); p.tick()
        val h = sink.handleNamed("$dsName Motion Sensors")
        assertEquals(listOf(92160, 0), sink.emitted(h, Native.EV_ABS, Codes.ABS_RY)) // raw gz = DualSense yaw
    }

    @Test
    fun rightRemoved_leftDrivesNode() {
        val p = psPad()
        p.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 0f))
        p.updateMotion("R:jc2", null)
        p.updateMotion("L:jc2", Motion(0f, 0f, 0.5f, 0f, 0f, 0f))
        val h = sink.handleNamed("$dsName Motion Sensors")
        // right sample, then "rotation stopped" (same accel) when it leaves, then the left Joy-Con
        assertEquals(listOf(8192, 8192, 4096), sink.emitted(h, Native.EV_ABS, Codes.ABS_Y))
    }

    @Test
    fun gyroBias_isPerSource() {
        val p = psPad()
        p.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 2f))
        p.recenterGyro()
        repeat(100) { p.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 2f)) }
        p.updateMotion("R:jc2", null)
        p.updateMotion("L:jc2", Motion(0f, 0f, 1f, 0f, 0f, 2f)) // left has no bias: 2 deg/s stays
        val h = sink.handleNamed("$dsName Motion Sensors")
        assertEquals(2048, sink.emitted(h, Native.EV_ABS, Codes.ABS_RY).last())
    }

    @Test
    fun liveState_reflectsMergedInput() {
        val p = pad()
        p.update("L:jc2", PadInput(true, Btn.B))
        p.update("R:jc2", PadInput(true, 0, rx = 20000))
        val st = p.liveState()
        assertTrue(st[0] and Btn.B != 0)
        assertTrue(st[3] > 0)
    }

    @Test
    fun motionWithoutNode_isKeptForDsu() {
        val p = VirtualPad(
            Profile.forId(Profile.XBOX), false, VirtualPad.CURSOR_MOUSE, sink = sink, clockNs = { nowNs },
            ticker = false, motion = true,
        ).also { it.open() }
        p.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 10f))
        assertEquals(10f, p.lastMotion()!!.gy, 1e-4f) // raw gz → DualSense yaw
    }

    @Test
    fun liveState_includesMotion() {
        val p = psPad()
        p.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 90f))
        val st = p.liveState()
        assertEquals(13, st.size)
        assertEquals(100, st[8])   // Joy-Con 2 raw az → DualSense ay, hundredths of g
        assertEquals(9000, st[11]) // raw gz → DualSense gy (yaw), hundredths of deg/s
    }

    @Test
    fun stickShape_appliesToGameSticks() {
        val p = pad()
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0, rx = 2000))
        assertEquals(0, sent(h, Native.EV_ABS, Codes.ABS_RX).lastOrNull() ?: 0) // default 8 % dead zone
        p.setStickShape(0, 1.0)
        p.update("R:jc2", PadInput(true, 0, rx = 2001))
        assertEquals(2001, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
    }

    @Test
    fun stickShape_perModel_usesTheSettingOfTheSourceThatGivesTheStick() {
        val p = pad()
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.setStickShapes(StickShapes(mapOf("jc2R" to StickShapeSetting(0, 0))))
        p.update("R:jc2", PadInput(true, 0, rx = 2001))
        assertEquals(2001, sent(h, Native.EV_ABS, Codes.ABS_RX).last()) // jc2R: no dead zone
        p.update("L:jc2", PadInput(true, 0, lx = 2001))
        assertEquals(0, sent(h, Native.EV_ABS, Codes.ABS_X).lastOrNull() ?: 0) // jc2L: global 8 %
    }

    @Test
    fun stickShape_perModel_sidewaysJoyConUsesItsOwnType() {
        val p = pad()
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.setStickShapes(StickShapes(mapOf("jc2R" to StickShapeSetting(0, 0))))
        p.update("F:side:R:jc2", PadInput(true, 0, lx = 2001))
        assertEquals(2001, sent(h, Native.EV_ABS, Codes.ABS_X).last())
    }

    @Test
    fun stickShape_leavesThePointerAlone() {
        // A huge game dead zone must not stop the cursor: the pointer keeps its own 8 % dead zone.
        val p = pad()
        p.setStickShape(30, 2.0)
        p.update("L:jc2", PadInput(true, Btn.SL, lx = 8000))
        nowNs += 100_000_000L
        p.tick()
        assertTrue(sent(sink.handleNamed("OmniPad Mouse"), Native.EV_REL, Codes.REL_X).any { it > 0 })
    }

    private val south = 304 // Xbox A (positional: Btn.B)
    private val east = 305 // Xbox B (Btn.A)

    /** Values sent for [code] after the initial all-released state (setTurbo flushes it right away). */
    private fun keyValues(h: Int, code: Int) = sent(h, Native.EV_KEY, code).dropWhile { it == 0 }

    @Test
    fun turbo_heldButtonTogglesAcrossTicks() {
        val p = pad()
        p.setTurbo(Btn.B, 10)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("L:jc2", PadInput(true, Btn.B))
        assertEquals(1, sent(h, Native.EV_KEY, south).last())
        nowNs += 60_000_000L; p.tick()
        assertEquals(0, sent(h, Native.EV_KEY, south).last())
        nowNs += 50_000_000L; p.tick()
        assertEquals(1, sent(h, Native.EV_KEY, south).last())
        nowNs += 50_000_000L; p.tick()
        assertEquals(listOf(1, 0, 1, 0), keyValues(h, south))
    }

    @Test
    fun turbo_releasedDuringOffPhase_staysReleased() {
        val p = pad()
        p.setTurbo(Btn.B, 10)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("L:jc2", PadInput(true, Btn.B))
        nowNs += 60_000_000L; p.tick()
        p.update("L:jc2", PadInput(true, 0))
        repeat(5) { nowNs += 20_000_000L; p.tick() }
        assertEquals(listOf(1, 0), keyValues(h, south))
    }

    @Test
    fun turbo_releasedDuringOnPhase_isReleasedAtOnce() {
        val p = pad()
        p.setTurbo(Btn.B, 10)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("L:jc2", PadInput(true, Btn.B))
        nowNs += 10_000_000L
        p.update("L:jc2", PadInput(true, 0))
        assertEquals(listOf(1, 0), keyValues(h, south))
    }

    @Test
    fun turbo_leavesOtherButtonsAlone() {
        val p = pad()
        p.setTurbo(Btn.B, 10)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, Btn.A))
        repeat(10) { nowNs += 20_000_000L; p.tick() }
        assertEquals(listOf(1), keyValues(h, east))
    }

    @Test
    fun turbo_pulsesAnalogTrigger() {
        // Xbox triggers are axes only: a turbo ZR must pulse the trigger axis.
        val p = pad()
        p.setTurbo(Btn.ZR, 10)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, Btn.ZR))
        nowNs += 60_000_000L; p.tick()
        nowNs += 50_000_000L; p.tick()
        assertEquals(listOf(255, 0, 255), sent(h, Native.EV_ABS, Codes.ABS_RZ).dropWhile { it == 0 })
    }

    @Test
    fun hold_latchesUntilTheNextPress() {
        val p = pad()
        p.setHold(Btn.B)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("L:jc2", PadInput(true, Btn.B))
        p.update("L:jc2", PadInput(true, 0))
        assertEquals(1, sent(h, Native.EV_KEY, south).last())
        p.update("L:jc2", PadInput(true, Btn.B))
        assertEquals(0, sent(h, Native.EV_KEY, south).last())
    }

    @Test
    fun hold_keepsTheAnalogTriggerFullyPressed() {
        val p = pad()
        p.setHold(Btn.ZR)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, Btn.ZR))
        p.update("R:jc2", PadInput(true, 0))
        assertEquals(255, sent(h, Native.EV_ABS, Codes.ABS_RZ).last())
    }

    @Test
    fun hold_turboWinsOnTheSameButton() {
        val p = pad()
        p.setTurbo(Btn.B, 10)
        p.setHold(Btn.B)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("L:jc2", PadInput(true, Btn.B))
        p.update("L:jc2", PadInput(true, 0))
        assertEquals(0, sent(h, Native.EV_KEY, south).last())
    }

    @Test
    fun hold_releasedWhenTheLastSourceGoes() {
        val p = pad()
        p.setHold(Btn.B)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("L:jc2", PadInput(true, Btn.B))
        p.update("L:jc2", null)
        assertEquals(0, sent(h, Native.EV_KEY, south).last())
    }

    @Test
    fun macro_playsOnTheTicker_andItsTriggerNeverReachesTheGame() {
        val p = pad()
        p.setMacros(listOf(Macro("m", Btn.R, 1, listOf(MacroStep(0, Btn.B), MacroStep(50, 0)))))
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, Btn.R))
        assertEquals(1, sent(h, Native.EV_KEY, south).last())
        assertTrue(sent(h, Native.EV_KEY, 311).all { it == 0 }) // R (RB) hidden
        nowNs += 60_000_000L; p.tick()
        assertEquals(0, sent(h, Native.EV_KEY, south).last())
    }

    @Test
    fun macro_onAnotherButton_leavesAnalogTriggersAnalog_onlyItsOwnTriggerPressesAreFull() {
        val p = pad()
        p.setMacros(listOf(Macro("m", Btn.R, 1, listOf(MacroStep(0, Btn.ZR), MacroStep(50, 0)))))
        val h = sink.handleNamed("Xbox Wireless Controller")
        val lt = Profile.forId(Profile.XBOX).leftTrigger
        val rt = Profile.forId(Profile.XBOX).rightTrigger
        p.update("F:pad:/dev/input/event9", PadInput(true, 0, lt = 200, rt = 0))
        assertEquals(200, sent(h, Native.EV_ABS, lt).last())
        p.update("F:pad:/dev/input/event9", PadInput(true, Btn.R, lt = 200, rt = 0))
        assertEquals(255, sent(h, Native.EV_ABS, rt).last()) // played by the macro: fully pressed
        assertEquals(200, sent(h, Native.EV_ABS, lt).last())
    }

    @Test
    fun macro_recording_givesThePressedButtons() {
        val p = pad()
        p.startRecording()
        p.update("R:jc2", PadInput(true, Btn.A))
        nowNs += 120_000_000L
        p.update("R:jc2", PadInput(true, 0))
        assertEquals("0:1,120:0", p.stopRecording())
        assertEquals("", p.stopRecording())
    }

    // Gyro aim. Joy-Con 2 right: raw gx = DualSense pitch, raw gz = DualSense yaw (AxisMap.JOYCON2).
    private fun jc2Gyro(pitch: Float, yaw: Float) = Motion(0f, 0f, 1f, pitch, 0f, yaw)

    @Test
    fun gyroAim_offByDefault_rightStickUntouched() {
        val p = pad()
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0))
        p.updateMotion("R:jc2", jc2Gyro(0f, 60f))
        assertTrue(sent(h, Native.EV_ABS, Codes.ABS_RX).all { it == 0 })
    }

    @Test
    fun gyroAim_always_leftTurnMovesRightStickLeft_evenWithoutMotionNode() {
        val p = pad() // Xbox profile: no motion node, gyro aim still works
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 5)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0))
        p.updateMotion("R:jc2", jc2Gyro(0f, 50f))
        assertTrue(sent(h, Native.EV_ABS, Codes.ABS_RX).last() < -10000)
        p.updateMotion("R:jc2", jc2Gyro(50f, 0f)) // top up → aim up
        assertTrue(sent(h, Native.EV_ABS, Codes.ABS_RY).last() < -10000)
        assertEquals(0, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
    }

    @Test
    fun gyroAim_slowAim_isNotSwallowedByTheStickDeadZone() {
        // 5 deg/s at sensitivity 5 is ~5 % of the range: below the default 8 % stick dead zone, it must still aim.
        val p = pad()
        p.setStickShape(8, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 5)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0))
        p.updateMotion("R:jc2", jc2Gyro(0f, 5f))
        assertTrue(sent(h, Native.EV_ABS, Codes.ABS_RX).last() < 0)
    }

    @Test
    fun gyroAim_addsToTheRealStick_andClamps() {
        val p = pad()
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 10)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0, rx = -30000))
        p.updateMotion("R:jc2", jc2Gyro(0f, 200f))
        assertEquals(-32767, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
    }

    @Test
    fun gyroAim_whileZl_onlyWhenZlHeld_andZlStillReachesTheGame() {
        val p = pad()
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ZL, 5)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0))
        p.updateMotion("R:jc2", jc2Gyro(0f, 50f))
        assertTrue(sent(h, Native.EV_ABS, Codes.ABS_RX).all { it == 0 })
        p.update("L:jc2", PadInput(true, Btn.ZL))
        assertTrue(sent(h, Native.EV_ABS, Codes.ABS_RX).last() < -10000)
        assertEquals(255, sent(h, Native.EV_ABS, Codes.ABS_Z).last()) // Xbox left trigger
        p.update("L:jc2", PadInput(true, 0))
        assertEquals(0, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
    }

    @Test
    fun gyroAim_staleSample_stopsAimingOnTheNextTick() {
        // The source stalls (no new sample, no button change): the aim must not stay deflected.
        val p = pad()
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 5)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0))
        p.updateMotion("R:jc2", jc2Gyro(0f, 50f))
        assertTrue(sent(h, Native.EV_ABS, Codes.ABS_RX).last() < -10000)
        nowNs += 200_000_000L
        p.tick()
        assertEquals(0, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
    }

    @Test
    fun gyroAim_staleSample_isNotAddedOnAnInputUpdate() {
        val p = pad()
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 5)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0))
        p.updateMotion("R:jc2", jc2Gyro(0f, 50f))
        nowNs += 200_000_000L
        p.update("R:jc2", PadInput(true, Btn.A))
        assertEquals(0, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
    }

    @Test
    fun gyroAim_withoutMotion_rightStickUnchanged() {
        // A controller without gyroscope: no motion sample ever, the right stick is the real one.
        val p = pad()
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 10)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("F:pad:/dev/input/event9", PadInput(true, 0, rx = 12345, ry = -2345))
        assertEquals(12345, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
        assertEquals(-2345, sent(h, Native.EV_ABS, Codes.ABS_RY).last())
    }

    @Test
    fun gyroAim_motionLost_recentresTheStick() {
        val p = pad()
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 5)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0))
        p.updateMotion("R:jc2", jc2Gyro(0f, 50f))
        p.updateMotion("R:jc2", null)
        assertEquals(0, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
    }

    @Test
    fun gyroAim_turnedOff_recentresTheStick() {
        val p = pad()
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 5)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("R:jc2", PadInput(true, 0))
        p.updateMotion("R:jc2", jc2Gyro(0f, 50f))
        p.setGyroAim(VirtualPad.GYRO_AIM_OFF, 5)
        assertEquals(0, sent(h, Native.EV_ABS, Codes.ABS_RX).last())
    }

    @Test
    fun gyroAim_ignoredWhilePointerModifierHeld() {
        val p = pad()
        p.setStickShape(0, 1.0)
        p.setGyroAim(VirtualPad.GYRO_AIM_ALWAYS, 5)
        val h = sink.handleNamed("Xbox Wireless Controller")
        p.update("L:jc2", PadInput(true, Btn.SL))
        p.updateMotion("R:jc2", jc2Gyro(0f, 50f))
        assertTrue(sent(h, Native.EV_ABS, Codes.ABS_RX).all { it == 0 })
    }

    @Test
    fun touchMode_selectAndSlStayPlainButtons_sticksKept() {
        val p = pad()
        p.setMuted(true)
        p.update("F:pad:/dev/input/event9", PadInput(true, Btn.MINUS, lx = 20000))
        assertEquals(0, p.liveState()[0] and Btn.MINUS) // pointer modifier: Select is swallowed, the stick too
        assertEquals(0, p.liveState()[1])
        p.setTouchMode(true)
        p.update("F:pad:/dev/input/event9", PadInput(true, Btn.MINUS, lx = 20000))
        assertEquals(Btn.MINUS, p.liveState()[0] and Btn.MINUS)
        assertTrue(p.liveState()[1] > 0)
        p.update("L:jc2", PadInput(true, Btn.SL, lx = 20000))
        assertEquals(Btn.SL, p.liveState()[0] and Btn.SL)
    }
}
