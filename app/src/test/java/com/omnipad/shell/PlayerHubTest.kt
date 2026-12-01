package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerHubTest {
    private var nowNs = 1_000_000_000L
    private val sink = FakeSink()
    private val creates = mutableListOf<DeviceSpec>()
    private val countingSink = object : InputSink by sink {
        override fun create(spec: DeviceSpec): Int { creates += spec; return sink.create(spec) }
    }
    private val noRumble = object : RumbleTarget {
        override fun rumble(sourceKey: String, strong: Int, weak: Int) = true
    }
    private val xbox = "Xbox Wireless Controller"

    private val logs = mutableListOf<String>()

    private fun hub(types: Map<Int, Int> = emptyMap()) = PlayerHub(
        Profile.forId(Profile.XBOX), nintendoLayout = false, cursorMode = VirtualPad.CURSOR_MOUSE, motion = false,
        sink = countingSink, clockNs = { nowNs }, ticker = false, rumbleTarget = noRumble, log = { logs += it },
        playerTypes = types,
    ).also { it.start() }

    private fun padSpecs() = creates.filter { it.name == xbox }

    @Test
    fun soloPair_singlePad() {
        val h = hub()
        h.update("L:jc2", PadInput(true))
        nowNs += 5_000_000_000L
        h.update("R:jc2", PadInput(true))
        assertEquals(1, padSpecs().size)
    }

    @Test
    fun twoPlayers_twoPadsWithOwnPhys() {
        val h = hub()
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
        assertEquals(listOf("omnipad/p1", "omnipad/p2"), padSpecs().map { it.phys })
        assertEquals(1, creates.count { it.name == "OmniPad Mouse" })
    }

    @Test
    fun sidewaysInput_isTransformed() {
        val h = hub()
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
        h.playerAction("split", 1, 0)
        h.update("L:jc2", PadInput(true, Btn.LEFT))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        assertEquals(1, sink.emitted(pad1, Native.EV_KEY, 304).last())
    }

    @Test
    fun slotsAreNeverRecreated() {
        val h = hub()
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.update("F:pad:/dev/input/event10", PadInput(true))
        h.update("F:pad:/dev/input/event10", null)
        h.update("F:pad:/dev/input/event10", PadInput(true))
        assertEquals(2, padSpecs().size)
    }

    @Test
    fun player2Modifier_doesNotHijackSticks() {
        val h = hub()
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.update("L:jc2", PadInput(true, Btn.SL, lx = 32767))
        val pad2 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p2" }.key
        assertEquals(true, sink.emitted(pad2, Native.EV_ABS, Codes.ABS_X).any { it > 0 })
    }

    @Test
    fun imuMotion_followsItsJoycon() {
        val h = PlayerHub(
            Profile.forId(Profile.DUALSENSE), false, VirtualPad.CURSOR_MOUSE, motion = true,
            sink = countingSink, clockNs = { nowNs }, ticker = false, rumbleTarget = noRumble,
        ).also { it.start() }
        h.update("L:jc1:/dev/input/event5", PadInput(true))
        h.update("R:jc1:/dev/input/event6", PadInput(true))
        h.updateMotion("R:jc1:/dev/input/event7", Motion(0f, 0f, 1f, 0f, 0f, 0f)) // IMU node of the right Joy-Con
        val node = sink.specs.entries.first { it.value.name.endsWith("Motion Sensors") }.key
        // Joy-Con 1 default orientation "-y,+z,-x": raw +Z (lying flat) is the DualSense +Y.
        assertEquals(listOf(8192), sink.emitted(node, Native.EV_ABS, Codes.ABS_Y))
    }

    @Test
    fun ledsFollowSlots() {
        val h = hub()
        val leds = mutableMapOf<String, Int>()
        h.onPlayer = { key, slot -> leds[key] = slot }
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
        assertEquals(mapOf("L:jc2" to 1, "R:jc2" to 1), leds)
        h.playerAction("split", 1, 0)
        assertEquals(mapOf("L:jc2" to 1, "R:jc2" to 2), leds)
        h.playerAction("pair", 1, 2)
        assertEquals(mapOf("L:jc2" to 1, "R:jc2" to 1), leds)
    }

    @Test
    fun fifthController_isPlayer5() {
        // No player limit: five controllers, five players, no "no free player" message.
        val h = hub()
        for (i in 1..5) h.update("F:pad:/dev/input/event$i", PadInput(true))
        assertEquals(5, h.players.slotOf("F:pad:/dev/input/event5"))
        assertEquals(0, logs.count { it == ShellText.t("max_players") })
    }

    @Test
    fun remap_isApplied() {
        val h = hub()
        h.setRemap(Remap(mapOf(Btn.B to Btn.A), false, false, false))
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.B))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        // Joy-Con A (east) → Xbox B (305) in positional layout; B itself (304) is not pressed
        assertEquals(listOf(1), sink.emitted(pad1, Native.EV_KEY, 305))
        assertEquals(listOf(0), sink.emitted(pad1, Native.EV_KEY, 304))
    }

    @Test
    fun gestures_useRawButtons() {
        val h = hub()
        h.setRemap(Remap(mapOf(Btn.SL to 0, Btn.SR to 0), false, false, false))
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true, Btn.SL or Btn.SR))
        nowNs += 1_600_000_000L
        h.tick()
        assertEquals(2, h.snapshot().count { it.sources.isNotEmpty() })
    }

    @Test
    fun sidewaysJoycon_ignoresStickSwap() {
        val h = hub()
        h.setRemap(Remap(emptyMap(), swapSticks = true, invertLeftY = false, invertRightY = false))
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
        h.playerAction("split", 1, 0)
        h.update("L:jc2", PadInput(true, 0, ly = -32767)) // stick up = left when sideways
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        assertEquals(true, sink.emitted(pad1, Native.EV_ABS, Codes.ABS_X).any { it < 0 })
    }

    @Test
    fun remappedModifier_noLongerMovesMouse() {
        val h = hub()
        h.setRemap(Remap(mapOf(Btn.SL to 0), false, false, false))
        h.update("L:jc2", PadInput(true, Btn.SL, lx = 32767))
        nowNs += 100_000_000L
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        val mouse = sink.handleNamed("OmniPad Mouse")
        assertEquals(true, sink.emitted(pad1, Native.EV_ABS, Codes.ABS_X).any { it > 0 })
        assertEquals(true, sink.emitted(mouse, Native.EV_REL, Codes.REL_X).isEmpty())
    }

    @Test
    fun uprightAction() {
        val h = hub()
        h.update("L:jc2", PadInput(true)); h.update("R:jc2", PadInput(true))
        h.playerAction("split", 1, 0)
        h.playerAction("upright", 2, 0)
        assertEquals(emptyList<String>(), h.snapshot().first { it.slot == 2 }.sideways)
    }

    @Test
    fun sameRemap_doesNotReroute() {
        val h = hub()
        var calls = 0
        h.onPlayer = { _, _ -> calls++ }
        h.update("F:pad:/dev/input/event9", PadInput(true))
        val r = Remap(mapOf(Btn.A to Btn.B), false, false, false)
        h.setRemap(r)
        val after = calls
        h.setRemap(Remap.parse(r.serialize()))
        assertEquals(after, calls)
    }

    @Test
    fun stickClick_selectsSource() {
        val h = hub()
        h.update("L:jc2", PadInput(true)); h.update("R:jc2", PadInput(true))
        h.startCalibration()
        h.update("R:jc2", PadInput(true, Btn.RS))
        assertEquals("R:jc2", h.calibrationTarget())
    }

    @Test
    fun testRumble_reachesThePlayersControllers() {
        // The test screen's "Vibration" button for player 3 must vibrate player 3's real controllers.
        val calls = ArrayList<String>()
        val h = PlayerHub(
            Profile.forId(Profile.XBOX), false, VirtualPad.CURSOR_MOUSE, motion = false, sink = countingSink,
            clockNs = { nowNs }, ticker = false,
            rumbleTarget = object : RumbleTarget {
                override fun rumble(sourceKey: String, strong: Int, weak: Int): Boolean { calls += "$sourceKey:$strong"; return true }
            },
        ).also { it.start() }
        h.update("F:pad:/dev/input/event1", PadInput(true))
        h.update("F:pad:/dev/input/event2", PadInput(true))
        h.update("F:pad:/dev/input/event3", PadInput(true))
        assertTrue(h.testRumble(3))
        assertTrue(calls.any { it.startsWith("F:pad:/dev/input/event3:") && !it.endsWith(":0") })
        assertTrue(calls.none { it.startsWith("F:pad:/dev/input/event1:") })
    }

    @Test
    fun firstGameRumble_isLoggedOncePerPlayer() {
        // Tells whether a game (or a browser) really asks the virtual pad to vibrate.
        val h = hub()
        h.update("F:pad:/dev/input/event1", PadInput(true))
        h.testRumble(1)
        h.testRumble(1)
        assertEquals(1, logs.count { it == ShellText.t("rumble_requested", 1) })
    }

    @Test
    fun testRumble_unknownPlayer_isFalse() {
        assertEquals(false, hub().testRumble(4))
    }

    @Test
    fun testMode_mutesPadsCreatedAfterwards() {
        val h = hub()
        h.setMuted(true)
        h.update("L:jc2", PadInput(true, Btn.B))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        assertTrue(sink.events[pad1].orEmpty().none { it[0] == Native.EV_KEY && it[2] == 1 })
    }

    @Test
    fun liveState_appendsPhysicalButtons() {
        // A sideways left Joy-Con: L has no mini-controller equivalent, but the test screen must still show it.
        val h = hub()
        h.update("L:jc2", PadInput(true))
        h.players.setSideways("L:jc2", true)
        h.update("L:jc2", PadInput(true, Btn.L or Btn.SL))
        val st = h.liveState(h.players.slotOf("L:jc2")!!)!!
        assertEquals(Btn.L or Btn.SL, st[13])
    }

    /** A hub whose uinput writes take [emitNs] each (the fake clock moves on every emit). */
    private fun slowHub(emitNs: Long): PlayerHub {
        val slow = object : InputSink by sink {
            override fun emit(handle: Int, events: IntArray) { nowNs += emitNs; sink.emit(handle, events) }
        }
        return PlayerHub(
            Profile.forId(Profile.XBOX), nintendoLayout = false, cursorMode = VirtualPad.CURSOR_MOUSE, motion = false,
            sink = slow, clockNs = { nowNs }, ticker = false, rumbleTarget = noRumble,
        ).also { it.start() }
    }

    @Test
    fun liveState_latencyAfterPhysicalButtons() {
        val h = slowHub(emitNs = 400_000)
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.A))
        h.update("F:pad:/dev/input/event9", PadInput(true))
        val st = h.liveState(1)!!
        assertEquals(18, st.size)
        assertEquals(400, st[15]) // max in microseconds: read to uinput write
        assertTrue(st[14] in 1..400) // average
        assertTrue(st[17] >= 2) // samples
    }

    @Test
    fun liveState_noInput_noLatency() {
        val h = hub()
        val st = h.liveState(1)!!
        assertEquals(listOf(-1, -1, -1, 0), st.drop(14))
    }

    @Test
    fun latency_includesTheRemoteHop() {
        val h = slowHub(emitNs = 0)
        h.update("R:jc2", PadInput(true, Btn.A), hopNs = 2_000_000)
        assertEquals(2000, h.liveState(1)!![15])
    }

    @Test
    fun latency_recordedWhileMuted_andExpires() {
        val h = slowHub(emitNs = 100_000)
        h.setMuted(true) // test screen: nothing is written, the time up to the write still counts
        h.update("R:jc2", PadInput(true, Btn.A), hopNs = 300_000)
        assertEquals(300, h.liveState(1)!![15])
        nowNs += 3_000_000_000L
        assertEquals(0, h.liveState(1)!![17])
    }

    @Test
    fun latency_notTakenByReroutes() {
        val h = slowHub(emitNs = 0)
        h.update("R:jc2", PadInput(true, Btn.A), hopNs = 1_000_000)
        nowNs += 3_000_000_000L // that sample expires
        h.setRemap(Remap.parse("A=B")) // reroute: not an input
        h.tick()
        assertEquals(0, h.liveState(1)!![17])
    }

    @Test
    fun startCalibration_repeated_keepsTarget() {
        val h = hub()
        h.update("R:jc2", PadInput(true))
        h.startCalibration()
        h.update("R:jc2", PadInput(true, Btn.RS))
        h.startCalibration() // the app re-asserts selection mode on every poll
        assertEquals("R:jc2", h.calibrationTarget())
    }

    @Test
    fun rawMotion_isBeforeOrientation() {
        val h = PlayerHub(
            Profile.forId(Profile.DUALSENSE), false, VirtualPad.CURSOR_MOUSE, motion = true,
            sink = countingSink, clockNs = { nowNs }, ticker = false, rumbleTarget = noRumble,
        ).also { it.start() }
        h.update("R:jc2", PadInput(true))
        h.updateMotion("R:jc2", Motion(0f, 0f, 1f, 0f, 0f, 0f))
        assertEquals(listOf(0f, 0f, 1f, 0f, 0f, 0f), h.rawMotion("R:jc2")!!.toList())
    }

    @Test
    fun stickCalibration_isApplied() {
        val h = hub()
        h.setStickCals(StickCals(mapOf("pad.L" to StickCal(2000, 0, -30000, 12000, -32767, 32767))))
        h.update("F:pad:/dev/input/event9", PadInput(true, 0, lx = 12000))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        assertEquals(true, sink.emitted(pad1, Native.EV_ABS, Codes.ABS_X).last() > 32000)
    }

    @Test
    fun layout_survivesAHubRestart() {
        val h = hub()
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
        h.playerAction("split", 1, 0)
        val layout = h.layout()
        h.stop()
        val h2 = hub()
        h2.restoreLayout(layout)
        h2.update("R:jc2", PadInput(true))
        h2.update("L:jc2", PadInput(true))
        assertEquals(
            listOf(SlotInfo(1, listOf("L:jc2"), listOf("L:jc2")), SlotInfo(2, listOf("R:jc2"), listOf("R:jc2"))),
            h2.snapshot(),
        )
    }

    @Test
    fun gyroRecentre_survivesAHubRestart() {
        fun dsHub() = PlayerHub(
            Profile.forId(Profile.DUALSENSE), false, VirtualPad.CURSOR_MOUSE, motion = true,
            sink = countingSink, clockNs = { nowNs }, ticker = false, rumbleTarget = noRumble,
        ).also { it.start() }
        val drift = Motion(0f, 0f, 1f, 2f, 0f, 0f)
        val h = dsHub()
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.updateMotion("F:pad:/dev/input/event9", drift)
        h.recenterGyro()
        repeat(GyroBias.SAMPLES) { h.updateMotion("F:pad:/dev/input/event9", drift) }
        assertEquals(0f, h.dsuSlot(0, 0).motion!!.gx, 0.01f)
        val layout = h.layout()
        h.stop()
        val h2 = dsHub()
        h2.restoreLayout(layout)
        h2.update("F:pad:/dev/input/event9", PadInput(true))
        h2.updateMotion("F:pad:/dev/input/event9", drift)
        assertEquals(0f, h2.dsuSlot(0, 0).motion!!.gx, 0.01f)
    }

    @Test
    fun touchActivation_sendsNothingButReleasesToThePad() {
        // Select held (mouse shift) and a stick deflected: turning touch on must not leak one frame of the
        // touch-mode state (Select as a plain button, the real stick) to the game before the pad is muted.
        val h = hub()
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.MINUS, lx = 30000))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        val before = sink.events.getValue(pad1).size
        h.setTouchMuted(true)
        val after = sink.events.getValue(pad1).drop(before)
        assertTrue(after.map { it.toList() }.toString(), after.all { it[2] == 0 })
    }

    @Test
    fun motionSources_onlyControllersSendingMotion() {
        val h = hub()
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.update("F:pad:/dev/input/event11", PadInput(true))
        h.updateMotion("F:pad:/dev/input/event11", Motion(0f, 0f, 1f, 0f, 0f, 0f))
        assertEquals(setOf("F:pad:/dev/input/event11"), h.motionSources())
        h.updateMotion("F:pad:/dev/input/event11", null)
        assertEquals(emptySet<String>(), h.motionSources())
    }

    @Test
    fun stickCalibration_followsTheControllerModel() {
        val h = hub()
        h.calibrationType = { k -> if (k == "F:pad:/dev/input/event9") "xbox-045e-0b13" else MotionAxes.typeOf(k) }
        h.setStickCals(StickCals(mapOf(
            "xbox-045e-0b13.L" to StickCal(2000, 0, -30000, 12000, -32767, 32767),
            "pad.L" to StickCal(12000, 0, -32767, 32767, -32767, 32767), // old shared type: would centre the stick
        )))
        h.update("F:pad:/dev/input/event9", PadInput(true, 0, lx = 12000))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        assertEquals(true, sink.emitted(pad1, Native.EV_ABS, Codes.ABS_X).last() > 32000)
    }

    @Test
    fun oneHand_loneJoyCon_triggerShiftsToTheOtherSide() {
        val h = hub()
        h.setOneHand(ONE_HAND_LEFT)
        h.update("L:jc2", PadInput(true, Btn.ZL or Btn.RIGHT))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        assertEquals(listOf(1), sink.emitted(pad1, Native.EV_KEY, 305)) // A (east, positional) from →
        assertTrue(sink.emitted(pad1, Native.EV_ABS, Codes.ABS_Z).all { it == 0 }) // ZL itself not sent
    }

    @Test
    fun oneHand_shortTap_pulsesTheTriggerAndTheTickEndsIt() {
        val h = hub()
        h.setOneHand(ONE_HAND_LEFT)
        h.update("L:jc2", PadInput(true, Btn.ZL))
        nowNs += 100_000_000L
        h.update("L:jc2", PadInput(true, 0))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        assertEquals(255, sink.emitted(pad1, Native.EV_ABS, Codes.ABS_Z).last())
        nowNs += 200_000_000L
        h.tick()
        assertEquals(0, sink.emitted(pad1, Native.EV_ABS, Codes.ABS_Z).last())
    }

    @Test
    fun oneHand_pairedJoyCons_unchanged() {
        val h = hub()
        h.setOneHand(ONE_HAND_LEFT or ONE_HAND_RIGHT)
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
        h.update("L:jc2", PadInput(true, Btn.ZL))
        val pad1 = sink.specs.entries.first { it.value.name == xbox && it.value.phys == "omnipad/p1" }.key
        assertEquals(255, sink.emitted(pad1, Native.EV_ABS, Codes.ABS_Z).last())
    }

    @Test
    fun drift_flaggedFromTheTicker_whileTheStickSendsNothingNew() {
        val h = hub()
        h.update("F:pad:/dev/input/event9", PadInput(true, 0, lx = 4000))
        assertEquals(emptySet<String>(), h.drifting())
        nowNs += 2_100_000_000L
        h.tick()
        assertEquals(setOf("F:pad:/dev/input/event9"), h.drifting())
        h.update("F:pad:/dev/input/event9", null)
        assertEquals(emptySet<String>(), h.drifting())
    }

    // ---- C6: one emulated type per player ----

    private val switchPro = "Nintendo Switch Pro Controller"

    /** Player 1 = a full controller, player 2 = a pair of Joy-Con 2. */
    private fun twoPlayers(h: PlayerHub) {
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
    }

    private fun livePad(phys: String) = sink.specs.entries.first { it.value.phys == phys && !it.value.name.startsWith("OmniPad") }

    @Test
    fun playerTypes_atStart_giveEachPadItsType() {
        val h = hub(mapOf(2 to Profile.SWITCH_PRO))
        twoPlayers(h)
        assertEquals(xbox, livePad("omnipad/p1").value.name)
        assertEquals(switchPro, livePad("omnipad/p2").value.name)
        assertEquals(Profile.SWITCH_PRO, h.typeOf(2))
        assertEquals(Profile.XBOX, h.typeOf(1))
    }

    @Test
    fun player2ChangesType_player1sPadIsUntouched() {
        val h = hub()
        twoPlayers(h)
        val p1 = livePad("omnipad/p1").key
        h.setPlayerTypes(mapOf(2 to Profile.SWITCH_PRO), VirtualPad.CURSOR_MOUSE)
        assertEquals(p1, livePad("omnipad/p1").key)
        assertEquals(switchPro, livePad("omnipad/p2").value.name)
        assertEquals(1, sink.specs.values.count { it.phys == "omnipad/p2" && !it.name.startsWith("OmniPad") })
    }

    @Test
    fun player1ChangesType_laterPadsAreRecreatedAfterIt_inOrder() {
        val h = hub()
        twoPlayers(h)
        creates.clear()
        h.setPlayerTypes(mapOf(1 to Profile.SWITCH_PRO), VirtualPad.CURSOR_MOUSE)
        val pads = creates.filter { !it.name.startsWith("OmniPad") && !it.name.endsWith("Motion Sensors") }
        assertEquals(listOf("omnipad/p1" to switchPro, "omnipad/p2" to xbox), pads.map { it.phys to it.name })
    }

    @Test
    fun overrideEqualToTheGlobalType_recreatesNothing() {
        val h = hub()
        twoPlayers(h)
        creates.clear()
        h.setPlayerTypes(mapOf(2 to Profile.XBOX), VirtualPad.CURSOR_MOUSE)
        assertEquals(emptyList<DeviceSpec>(), creates)
    }

    @Test
    fun recreatedPad_stillGetsItsPlayersInput() {
        val h = hub()
        twoPlayers(h)
        h.setPlayerTypes(mapOf(2 to Profile.SWITCH_PRO), VirtualPad.CURSOR_MOUSE)
        h.update("R:jc2", PadInput(true, Btn.A))
        val pad2 = livePad("omnipad/p2").key
        assertEquals(1, sink.emitted(pad2, Native.EV_KEY, 0x131).last()) // Switch Pro east = A
    }
}
