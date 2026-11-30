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
}
