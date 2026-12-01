package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickMenuLogicTest {
    @Test fun pausedApps_layoutsDropped() {
        val text = "com.a\tLAYOUT1\ncom.b\tLAYOUT2"
        assertEquals("com.b\tLAYOUT2", dropTouchLayouts(text, setOf("com.a")))
        assertEquals(text, dropTouchLayouts(text, emptySet()))
        assertEquals("", dropTouchLayouts("", setOf("com.a")))
    }

    @Test fun hasTouchLayout_forThePackageInFront() {
        val text = "com.a\tLAYOUT1\ncom.b\tLAYOUT2"
        assertEquals(true, hasTouchLayout(text, "com.b"))
        assertEquals(false, hasTouchLayout(text, "com.c"))
        assertEquals(false, hasTouchLayout(text, null))
    }

    @Test fun turboPaused_onlyInWhatTheShellGets() {
        val c = BridgeConfig(turboButtons = 3)
        assertEquals(0, shellConfig(c, turboPaused = true).turboButtons)
        assertEquals(c, shellConfig(c, turboPaused = false))
    }

    @Test fun quickMenuRows_moveAndWrap() {
        assertEquals(1, menuMove(0, 1, 4))
        assertEquals(3, menuMove(0, -1, 4))
        assertEquals(0, menuMove(3, 1, 4))
    }

    // C6: the Type row turns the type of the player who opened the menu when it has its own, else the global one.

    @Test fun quickMenuType_playerWithItsOwnType_turnsIt() {
        assertEquals(TypeChange(0, mapOf(2 to 2)), quickMenuTypeChange(0, mapOf(2 to 1), 2))
    }

    @Test fun quickMenuType_playerFollowingTheOthers_turnsTheGlobalType() {
        assertEquals(TypeChange(1, mapOf(2 to 1)), quickMenuTypeChange(0, mapOf(2 to 1), 1))
    }
}
