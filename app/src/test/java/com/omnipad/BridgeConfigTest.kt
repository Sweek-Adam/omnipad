package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class BridgeConfigTest {
    @Test
    fun roundTrip() {
        val c = BridgeConfig(
            profileId = 1, nintendoLayout = true, switch1 = false, switch2 = true, gamepads = true,
            cursorMode = 1, speed = 2300, sensitivity = 7,
            rumbleEnabled = false, rumbleIntensity = 40, phoneRumbleFallback = true, motionEnabled = false, mergeAll = true, autoStart = true, remap = "A=B;swap=1", dsu = true, lang = "fr",
            homeRing = true, autoStopMinutes = 5,
            stickDeadzone = 12, stickCurve = 2, turboButtons = 0x82, turboRate = 15,
            gyroAimMode = 2, gyroAimSensitivity = 8,
            stickShapes = "jc2R=4:1", holdButtons = 0x41, oneHand = 3,
            macros = "M1|32|1|Combo|0:1,100:0",
            captureButton = true, quickMenu = true, androidNav = true, sleepMinutes = 15, padLights = false,
            playerTypes = "2:1,3:2",
        )
        assertEquals(c, BridgeConfig.fromMap(c.toMap()))
    }

    @Test
    fun missingKeys_useDefaults() {
        val c = BridgeConfig.fromMap(emptyMap())
        assertEquals(100, c.rumbleIntensity)
        assertEquals(true, c.rumbleEnabled)
        assertEquals(false, c.phoneRumbleFallback)
        assertEquals(1500, c.speed)
        assertEquals(true, c.motionEnabled)
        assertEquals(false, c.mergeAll)
        assertEquals(false, c.autoStart)
        assertEquals("", c.remap)
        assertEquals(false, c.dsu)
        assertEquals("en", c.lang)
        assertEquals(false, c.homeRing) // the Home ring stays off unless the user turns it on
        assertEquals(0, c.autoStopMinutes) // never stops by itself unless asked
        assertEquals(8, c.stickDeadzone) // the former fixed dead zone
        assertEquals(0, c.stickCurve) // linear
        assertEquals(0, c.turboButtons) // no turbo
        assertEquals("", c.playerTypes) // every player follows the global type
        assertEquals(10, c.turboRate)
        assertEquals(0, c.gyroAimMode) // no gyro aim
        assertEquals(5, c.gyroAimSensitivity)
        assertEquals("", c.stickShapes) // the global stick setting for every model
        assertEquals(0, c.holdButtons) // no auto-hold
        assertEquals(0, c.oneHand) // no one-hand mode
        assertEquals("", c.macros) // no macro
        assertEquals(false, c.captureButton)
        assertEquals(false, c.quickMenu)
        assertEquals(false, c.androidNav)
        assertEquals(0, c.sleepMinutes)
        assertEquals(true, c.padLights) // cosmetic: on by default
    }
}
