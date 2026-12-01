package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val settings: Map<String, Any?> = mapOf(
        "profile" to 2,
        "layout" to true,
        "remapActive" to "Mario Kart",
        "big" to 12_345_678_901L,
        "ratio" to 0.75f,
        "negative" to -32767,
    )

    @Test
    fun roundTrip_keepsEveryType() {
        val text = backupToJson(mapOf("settings" to settings))
        assertEquals(mapOf("settings" to settings), backupFromJson(text).getOrThrow())
    }

    @Test
    fun roundTrip_stringsWithQuotesBackslashesControlCharsAndUnicode() {
        val tricky = mapOf<String, Any?>(
            "remapProfiles" to "Par défaut\t\nMario \"Kart\"\tA=B;C:\\path\r\u0001",
            "emoji" to "manette \uD83C\uDFAE é ñ 日本",
            "key \"quoted\"" to "v",
        )
        val text = backupToJson(mapOf("settings" to tricky))
        assertEquals(mapOf("settings" to tricky), backupFromJson(text).getOrThrow())
    }

    @Test
    fun format_isVersionedWithTypedValues() {
        val text = backupToJson(mapOf("settings" to mapOf("profile" to 3)))
        assertTrue(text, text.contains("\"omnipad\":1"))
        assertTrue(text, text.contains("\"profile\":{\"t\":\"i\",\"v\":3}"))
    }

    @Test
    fun unsupportedValues_areSkipped() {
        val text = backupToJson(mapOf("settings" to mapOf("set" to setOf("a"), "none" to null, "ok" to 1)))
        assertEquals(mapOf("settings" to mapOf<String, Any?>("ok" to 1)), backupFromJson(text).getOrThrow())
    }

    @Test
    fun invalidText_isRejected() {
        for (bad in listOf("", "hello", "{", "[1,2]", "{\"omnipad\":1,\"prefs\":{}", "{\"omnipad\":1} trailing")) {
            assertTrue("accepted: $bad", backupFromJson(bad).isFailure)
        }
    }

    @Test
    fun missingOrOtherVersion_isRejected() {
        assertTrue(backupFromJson("{\"prefs\":{}}").isFailure)
        assertTrue(backupFromJson("{\"omnipad\":2,\"prefs\":{}}").isFailure)
        assertTrue(backupFromJson("{\"omnipad\":\"1\",\"prefs\":{}}").isFailure)
    }

    @Test
    fun wrongShapes_areRejected() {
        val cases = listOf(
            "{\"omnipad\":1}",
            "{\"omnipad\":1,\"prefs\":3}",
            "{\"omnipad\":1,\"prefs\":{\"settings\":true}}",
            "{\"omnipad\":1,\"prefs\":{\"settings\":{\"a\":3}}}",
            "{\"omnipad\":1,\"prefs\":{\"settings\":{\"a\":{\"t\":\"x\",\"v\":3}}}}",
            "{\"omnipad\":1,\"prefs\":{\"settings\":{\"a\":{\"t\":\"i\",\"v\":\"3\"}}}}",
            "{\"omnipad\":1,\"prefs\":{\"settings\":{\"a\":{\"t\":\"i\",\"v\":3.5}}}}",
            "{\"omnipad\":1,\"prefs\":{\"settings\":{\"a\":{\"t\":\"i\",\"v\":99999999999}}}}",
            "{\"omnipad\":1,\"prefs\":{\"settings\":{\"a\":{\"t\":\"b\",\"v\":1}}}}",
            "{\"omnipad\":1,\"prefs\":{\"settings\":{\"a\":{\"t\":\"s\"}}}}",
        )
        for (c in cases) assertTrue("accepted: $c", backupFromJson(c).isFailure)
    }

    @Test
    fun parser_acceptsWhitespaceAndEscapes() {
        val text = """
            { "omnipad" : 1 ,
              "prefs" : { "settings" : { "name" : { "t" : "s", "v" : "a\u00e9\/\b\f" },
                                         "f" : { "t" : "f", "v" : -1.5e2 } } } }
        """.trimIndent()
        assertEquals(
            mapOf("settings" to mapOf<String, Any?>("name" to "a\u00e9/\b\u000c", "f" to -150f)),
            backupFromJson(text).getOrThrow(),
        )
    }

    @Test
    fun importCheck_needsTheSettingsSection() {
        assertTrue(backupImportError(emptyMap(), emptyMap()) != null)
        assertTrue(backupImportError(mapOf("other" to mapOf("a" to 1)), emptyMap()) != null)
        assertEquals(null, backupImportError(mapOf("settings" to mapOf("a" to 1)), emptyMap()))
    }

    @Test
    fun importCheck_rejectsAKnownKeyWithAnotherType() {
        // "profile" read with getInt would crash if the file stored it as a String.
        val current = mapOf("settings" to mapOf<String, Any?>("profile" to 1))
        assertTrue(backupImportError(mapOf("settings" to mapOf("profile" to "1")), current) != null)
        assertEquals(null, backupImportError(mapOf("settings" to mapOf("profile" to 2, "new" to true)), current))
    }

    // Known keys are checked against SETTINGS_SPEC even when they do not exist yet on this phone.

    private fun refused(key: String, value: Any): String? =
        backupImportError(mapOf("settings" to mapOf(key to value)), emptyMap())?.key

    @Test
    fun importCheck_refusesAKnownKeyOfAnotherType_evenWhenItDoesNotExistYet() {
        assertEquals("profile", refused("profile", "1"))
        assertEquals("layout", refused("layout", 1))
        assertEquals("remapProfiles", refused("remapProfiles", 3))
        assertEquals("speed", refused("speed", 1500L))
        assertEquals("batteryReminder", refused("batteryReminder", "1"))
        assertEquals("playerTypes", refused("playerTypes", 2))
    }

    @Test
    fun importCheck_refusesOutOfRangeValues() {
        val bad = listOf(
            "profile" to 3, "profile" to -1, "cursor" to 5, "stickCurve" to 3, "gyroAimMode" to 3,
            "sens" to 0, "sens" to 11, "stickDeadzone" to 31, "autoStopMinutes" to 3, "turboRate" to 7, "oneHand" to 4,
            "gyroAimSensitivity" to 0, "rumbleIntensity" to 101, "speed" to 99999, "sleepMinutes" to 7,
        )
        for ((k, v) in bad) assertEquals("$k=$v", k, refused(k, v))
    }

    @Test
    fun importCheck_acceptsEveryValueTheAppCanWrite() {
        val ok = mutableListOf<Pair<String, Any>>()
        (0..2).forEach { ok += "profile" to it; ok += "stickCurve" to it; ok += "gyroAimMode" to it }
        (0..1).forEach { ok += "cursor" to it }
        (0..3).forEach { ok += "oneHand" to it }
        (1..10).forEach { ok += "sens" to it; ok += "gyroAimSensitivity" to it }
        (0..30).forEach { ok += "stickDeadzone" to it }
        (0..100 step 10).forEach { ok += "rumbleIntensity" to it }
        (300..4000 step 100).forEach { ok += "speed" to it }
        AUTO_STOP_CHOICES.forEach { ok += "autoStopMinutes" to it }
        SLEEP_CHOICES.forEach { ok += "sleepMinutes" to it }
        com.omnipad.shell.TURBO_RATES.forEach { ok += "turboRate" to it }
        ok += "turboButtons" to (com.omnipad.shell.Btn.A or com.omnipad.shell.Btn.ZR)
        ok += "holdButtons" to (com.omnipad.shell.Btn.ZL or com.omnipad.shell.Btn.RS)
        listOf("layout", "s1", "s2", "pads", "rumble", "phoneRumble", "motion", "mergeAll", "autoStart", "dsu", "homeRing", "batteryReminder",
            "captureButton", "quickMenu", "androidNav", "padLights")
            .forEach { ok += it to true }
        listOf("remapProfiles", "remapActive", "motionAxes", "stickCals", "appRules", "touchLayouts", "stickShapes", "macros")
            .forEach { ok += it to "x" }
        for ((k, v) in ok) assertEquals("$k=$v", null, refused(k, v))
    }

    @Test
    fun importCheck_unknownKeysAreKeptAsTheyAre() {
        assertEquals(null, refused("someFutureKey", "anything"))
    }

    @Test
    fun configFromPrefs_wrongTypesAndOutOfRangeValuesReadAsDefaults() {
        val c = configFromPrefs(
            mapOf("profile" to "1", "layout" to 3, "speed" to 2000L, "stickCurve" to 9, "sens" to 0, "motionAxes" to 4),
            remap = "", lang = "en",
        )
        val d = BridgeConfig()
        assertEquals(d.profileId, c.profileId)
        assertEquals(d.nintendoLayout, c.nintendoLayout)
        assertEquals(d.speed, c.speed)
        assertEquals(d.stickCurve, c.stickCurve)
        assertEquals(d.sensitivity, c.sensitivity)
        assertEquals(d.motionAxes, c.motionAxes)
    }

    @Test
    fun configFromPrefs_cursorOutOfRange_isMouse() {
        assertEquals(0, configFromPrefs(mapOf("profile" to 1, "cursor" to 5), "", "en").cursorMode)
        assertEquals(1, configFromPrefs(mapOf("profile" to 1, "cursor" to 1), "", "en").cursorMode)
    }

    @Test
    fun configFromPrefs_playerTypes_andTouchpadFromPlayer1sType() {
        val c = configFromPrefs(mapOf("profile" to 0, "cursor" to 1, "playerTypes" to "1:1,2:2"), "", "en")
        assertEquals("1:1,2:2", c.playerTypes)
        // Only player 1 has the pointer: its PS5 type gives the touchpad even with Xbox as the global type.
        assertEquals(1, c.cursorMode)
        assertEquals(0, configFromPrefs(mapOf("profile" to 1, "cursor" to 1, "playerTypes" to "1:0"), "", "en").cursorMode)
    }
}
