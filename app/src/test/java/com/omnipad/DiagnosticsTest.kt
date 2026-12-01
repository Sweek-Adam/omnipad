package com.omnipad

import com.omnipad.ui.PlayerRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {
    @Test fun redact_colonAddress() = assertEquals("pad XX:XX:XX:XX:XX:XX ok", redactMacs("pad 98:B6:E9:01:2a:fF ok"))
    @Test fun redact_dashAddress() = assertEquals("XX:XX:XX:XX:XX:XX", redactMacs("98-b6-e9-01-2a-ff"))
    @Test fun redact_keepsTimesAndPaths() =
        assertEquals("12:34:56 /dev/input/event12", redactMacs("12:34:56 /dev/input/event12"))
    @Test fun redact_mixedSeparatorsAreNotAnAddress() = assertEquals("98:b6-e9:01:2a:ff", redactMacs("98:b6-e9:01:2a:ff"))
    @Test fun redact_longerHexRunIsNotAnAddress() = assertEquals("198:b6:e9:01:2a:ff", redactMacs("198:b6:e9:01:2a:ff"))

    private fun input(status: String = "ok") = DiagnosticsInput(
        appVersion = "1.0.5", versionCode = 7, androidRelease = "16", sdkInt = 36, device = "Acme X1",
        shizuku = "running", running = true, connected = true, savedType = 0, runningType = 1, appRuleApplied = true,
        players = listOf(
            PlayerRow(
                1, listOf("L:jc1:/dev/input/event5", "R:jc1:/dev/input/event6"), setOf("R:jc1:/dev/input/event6"),
                addresses = mapOf("L:jc1:/dev/input/event5" to "98:B6:E9:01:02:03"),
            ),
            PlayerRow(2, listOf("F:pad:/dev/input/event9"), emptySet(), families = mapOf("F:pad:/dev/input/event9" to "playstation")),
            PlayerRow(3, emptyList(), emptySet()),
        ),
        batteries = mapOf("R:jc2" to 75, "L:jc2" to 80),
        config = BridgeConfig(motionAxes = "jc2R=1,2,3", stickCals = "jc1L.l=1", stickDeadzone = 12, turboButtons = 4, remap = "A=B"),
        remapName = "Racing", appRuleCount = 2, touchLayoutCount = 1, status = status,
    )

    @Test fun report_containsTheMainFacts() {
        val r = buildDiagnostics(input())
        for (part in listOf(
            "app=1.0.5 (7)", "android=16 (sdk 36)", "device=Acme X1", "shizuku=running", "running=true connected=true",
            "type.saved=Xbox type.running=PS5 appRuleApplied=true",
            "P1: L:jc1:/dev/input/event5, R:jc1:/dev/input/event6[sideways]", "P2: F:pad:/dev/input/event9(playstation)",
            "L:jc2=80, R:jc2=75", "motionAxes=jc2R=1,2,3", "stickCals=jc1L.l=1", "stickDeadzone=12", "turboButtons=4",
            "remap=Racing appRules=2 touchLayouts=1",
        )) assertTrue("missing $part in\n$r", r.contains(part))
        assertFalse(r.contains("P3:"))
    }

    @Test fun report_neverShowsAddresses() {
        val r = buildDiagnostics(input(status = "JC1 R 98:B6:E9:AA:BB:CC connected"))
        assertFalse(r.contains("98:B6"))
        assertTrue(r.contains("JC1 R XX:XX:XX:XX:XX:XX connected"))
    }

    @Test fun report_doesNotPrintTheRemapText() = assertFalse(buildDiagnostics(input()).contains("A=B"))

    @Test fun report_showsThePerPlayerTypes() {
        val d = input().let {
            it.copy(
                config = it.config.copy(playerTypes = "2:2"),
                players = listOf(PlayerRow(2, listOf("F:pad:/dev/input/event9"), emptySet(), emulated = 2)),
            )
        }
        val r = buildDiagnostics(d)
        assertTrue(r, r.contains("type.players=2:Switch Pro"))
        assertTrue(r, r.contains("P2 [Switch Pro]: F:pad:/dev/input/event9"))
        assertTrue(buildDiagnostics(input()).contains("type.players=-"))
    }
}
