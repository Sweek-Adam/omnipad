package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecialButtonsHubTest {
    private var nowNs = 1_000_000_000L
    private val sink = FakeSink()
    private val noRumble = object : RumbleTarget {
        override fun rumble(sourceKey: String, strong: Int, weak: Int) = true
    }
    private val actions = mutableListOf<HubAction>()

    private fun hub() = PlayerHub(
        Profile.forId(Profile.XBOX), nintendoLayout = false, cursorMode = VirtualPad.CURSOR_MOUSE, motion = false,
        sink = sink, clockNs = { nowNs }, ticker = false, rumbleTarget = noRumble,
    ).also { it.start(); it.onAction = { a -> actions += a } }

    private fun pad() = sink.handleNamed("Xbox Wireless Controller")
    private fun advance(ms: Long) { nowNs += ms * 1_000_000 }
    private val home = Codes.BTN_MODE

    @Test fun captureOn_shortScreenshot_longRecording_neverSentToTheGame() {
        val h = hub()
        h.setSpecials(capture = true, quickMenu = false, nav = false, sleepMinutes = 0)
        h.update("L:jc2", PadInput(true, Btn.CAPTURE))
        advance(100)
        h.update("L:jc2", PadInput(true, 0))
        assertEquals(listOf<HubAction>(HubAction.Screenshot), actions)
        h.update("R:jc2", PadInput(true, Btn.C))
        advance(700)
        h.tick()
        assertEquals(HubAction.RecordToggle, actions.last())
        assertTrue(sink.emitted(pad(), Native.EV_KEY, Profile.forId(Profile.XBOX).capture).none { it == 1 })
    }

    @Test fun captureOn_playstationCreate_isTheCaptureButton() {
        val h = hub()
        h.familyOf = { if (it.startsWith("F:")) "playstation" else null }
        h.setSpecials(capture = true, quickMenu = false, nav = false, sleepMinutes = 0)
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.MINUS))
        advance(100)
        h.update("F:pad:/dev/input/event9", PadInput(true, 0))
        assertEquals(listOf<HubAction>(HubAction.Screenshot), actions)
    }

    @Test fun captureOff_buttonGoesToTheGame() {
        val h = hub()
        h.update("L:jc2", PadInput(true, Btn.CAPTURE))
        h.update("L:jc2", PadInput(true, 0))
        assertTrue(actions.isEmpty())
    }

    @Test fun quickMenu_shortHomeStillReachesTheGame_longOpensTheMenu() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = true, nav = false, sleepMinutes = 0)
        h.update("R:jc2", PadInput(true, Btn.HOME))
        assertTrue(sink.emitted(pad(), Native.EV_KEY, home).none { it == 1 })
        advance(100)
        h.update("R:jc2", PadInput(true, 0))
        assertEquals(1, sink.emitted(pad(), Native.EV_KEY, home).last())
        advance(150)
        h.tick()
        assertEquals(0, sink.emitted(pad(), Native.EV_KEY, home).last())
        h.update("R:jc2", PadInput(true, Btn.HOME))
        advance(900)
        h.tick()
        assertEquals(HubAction.QuickMenu(1), actions.last())
    }

    @Test fun menuOpen_padMuted_dpadAndButtonsGoToTheMenu_homeCloses() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = true, nav = false, sleepMinutes = 0)
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.setQuickMenuSlot(1)
        h.update("F:pad:/dev/input/event9", PadInput(true)) // Home released after the long press
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.DOWN))
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.B))
        assertEquals(listOf<HubAction>(HubAction.MenuKey(MENU_DOWN), HubAction.MenuKey(MENU_CONFIRM)), actions)
        assertTrue(sink.emitted(pad(), Native.EV_KEY, Profile.forId(Profile.XBOX).south).none { it == 1 })
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.HOME))
        advance(50)
        h.update("F:pad:/dev/input/event9", PadInput(true, 0))
        assertEquals(HubAction.MenuKey(MENU_BACK), actions.last())
    }

    @Test fun menuClosedWithAButtonHeld_staysMutedUntilReleased() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = true, nav = false, sleepMinutes = 0)
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.setQuickMenuSlot(1)
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.A))
        h.setQuickMenuSlot(0)
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.A))
        assertTrue(sink.emitted(pad(), Native.EV_KEY, Profile.forId(Profile.XBOX).east).none { it == 1 })
        h.update("F:pad:/dev/input/event9", PadInput(true, 0))
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.A))
        assertEquals(1, sink.emitted(pad(), Native.EV_KEY, Profile.forId(Profile.XBOX).east).last())
    }

    @Test fun testScreen_nothingHijacked() {
        val h = hub()
        h.setSpecials(capture = true, quickMenu = true, nav = false, sleepMinutes = 0)
        h.setMuted(true)
        h.update("R:jc2", PadInput(true, Btn.HOME or Btn.C))
        advance(900)
        h.tick()
        assertTrue(actions.isEmpty())
        assertTrue(h.liveState(1)!![0] and Btn.HOME != 0)
    }

    @Test fun nav_homeGoesToAndroid_onlyOnTheHomeScreen() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = false, nav = true, sleepMinutes = 0)
        h.navContext = true
        h.update("R:jc2", PadInput(true, Btn.HOME))
        h.update("R:jc2", PadInput(true, 0))
        assertEquals(listOf<HubAction>(HubAction.NavHome), actions)
        h.navContext = false
        h.update("R:jc2", PadInput(true, Btn.HOME))
        assertEquals(1, sink.emitted(pad(), Native.EV_KEY, home).last())
    }

    @Test fun nav_rightStickScrolls_rateLimited() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = false, nav = true, sleepMinutes = 0)
        h.navContext = true
        h.update("F:pad:/dev/input/event9", PadInput(true, ry = 32767))
        advance(500); h.tick()
        advance(100); h.tick()
        assertEquals(1, actions.count { it is HubAction.NavScroll })
        advance(400); h.tick()
        assertEquals(2, actions.count { it is HubAction.NavScroll })
    }

    @Test fun sleep_wholePlayerIdle_onlyThen() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = false, nav = false, sleepMinutes = 5)
        h.update("L:jc2", PadInput(true))
        h.update("R:jc2", PadInput(true))
        advance(4 * 60_000L)
        h.update("R:jc2", PadInput(true, Btn.A))
        h.update("R:jc2", PadInput(true, 0))
        advance(60_000L + 1000); h.tick()
        assertTrue(actions.none { it is HubAction.Sleep })
        advance(4 * 60_000L); h.tick()
        assertEquals(HubAction.Sleep(listOf("L:jc2", "R:jc2")), actions.single { it is HubAction.Sleep })
    }

    @Test fun sleep_turnedOn_countsFromNow() {
        val h = hub()
        h.update("L:jc2", PadInput(true))
        advance(60 * 60_000L)
        h.setSpecials(capture = false, quickMenu = false, nav = false, sleepMinutes = 5)
        advance(1000); h.tick()
        assertTrue(actions.isEmpty())
    }

    @Test fun menuOpenOnANewHub_heldConfirmIsNotAFreshPress() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = true, nav = false, sleepMinutes = 0)
        h.setQuickMenuSlot(1) // restart of the shell while the menu is open: no pad yet
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.B))
        assertTrue(actions.isEmpty())
        h.update("F:pad:/dev/input/event9", PadInput(true, 0))
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.B))
        assertEquals(listOf<HubAction>(HubAction.MenuKey(MENU_CONFIRM)), actions)
    }

    @Test fun menuOpenOnPlayer1_touchLayoutSeesNothing() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = true, nav = false, sleepMinutes = 0)
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.setQuickMenuSlot(1)
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.B, lx = 30000))
        val st = h.touchState()!!
        assertEquals(0, st[0]); assertEquals(0, st[1])
        h.setQuickMenuSlot(0)
        h.update("F:pad:/dev/input/event9", PadInput(true, 0, lx = 30000))
        assertTrue(h.touchState()!![1] > 25000)
    }

    @Test fun sleep_heldButtonKeepsThePlayerAwake() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = false, nav = false, sleepMinutes = 5)
        h.update("F:pad:/dev/input/event9", PadInput(true, Btn.ZR))
        repeat(12) { advance(60_000L); h.tick() }
        assertTrue(actions.none { it is HubAction.Sleep })
    }

    @Test fun disconnect_reported() {
        val h = hub()
        val gone = mutableListOf<String>()
        h.onDisconnect = { gone += it }
        h.update("F:pad:/dev/input/event9", PadInput(true))
        h.update("F:pad:/dev/input/event9", null)
        assertEquals(listOf("F:pad:/dev/input/event9"), gone)
    }

    private val padKey = "F:pad:/dev/input/event9"

    private fun menuOpenOn1(h: PlayerHub) {
        h.setSpecials(capture = false, quickMenu = true, nav = false, sleepMinutes = 0)
        h.update(padKey, PadInput(true))
        h.setQuickMenuSlot(1)
        h.update(padKey, PadInput(true))
    }

    private fun press(h: PlayerHub, buttons: Int) { h.update(padKey, PadInput(true, buttons)); advance(20) }

    @Test fun menu_autoHoldButton_everyPressConfirms_andClosingLeavesNothingLatched() {
        val h = hub()
        h.setHold(Btn.B)
        menuOpenOn1(h)
        press(h, Btn.B); press(h, 0); press(h, Btn.B)
        assertEquals(listOf<HubAction>(HubAction.MenuKey(MENU_CONFIRM), HubAction.MenuKey(MENU_CONFIRM)), actions)
        h.setQuickMenuSlot(0) // closed by that press, still held
        press(h, 0)
        assertEquals(0, h.liveState(1)!![0] and Btn.B)
        press(h, Btn.A)
        assertEquals(1, sink.emitted(pad(), Native.EV_KEY, Profile.forId(Profile.XBOX).east).last())
    }

    @Test fun menu_turboButtonHeld_confirmsOnce() {
        val h = hub()
        h.setTurbo(Btn.B, 10)
        menuOpenOn1(h)
        repeat(20) { press(h, Btn.B) }
        assertEquals(listOf<HubAction>(HubAction.MenuKey(MENU_CONFIRM)), actions)
    }

    @Test fun menu_macroTriggerStillConfirms_andTheMacroNeitherPlaysNorDrivesTheMenu() {
        val h = hub()
        h.setMacros(listOf(Macro("m", Btn.B, 1, listOf(MacroStep(0, Btn.DOWN), MacroStep(200, 0)))))
        menuOpenOn1(h)
        press(h, Btn.B)
        assertEquals(listOf<HubAction>(HubAction.MenuKey(MENU_CONFIRM)), actions)
        h.setQuickMenuSlot(0)
        press(h, Btn.B) // still held after closing: not a fresh press of the trigger
        press(h, 0)
        assertEquals(0, h.liveState(1)!![0] and Btn.DOWN)
    }

    @Test fun menuOpenOnPlayer1_touchLayoutGyroCameraStops() {
        val h = hub()
        h.setSpecials(capture = false, quickMenu = true, nav = false, sleepMinutes = 0)
        h.update(padKey, PadInput(true))
        h.updateMotion(padKey, Motion(0f, 0f, 1f, 60f, 60f, 60f))
        assertTrue((10..12).any { h.touchState()!![it] != 0 })
        h.setQuickMenuSlot(1)
        h.updateMotion(padKey, Motion(0f, 0f, 1f, 60f, 60f, 60f))
        val st = h.touchState()!!
        assertEquals(listOf(0, 0, 0, 0, 0, 0), (7..12).map { st[it] })
    }
}
