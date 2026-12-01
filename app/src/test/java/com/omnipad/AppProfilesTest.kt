package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AppProfilesTest {
    private val base = BridgeConfig(profileId = 0, remap = "A=B")
    private val remaps = mapOf("Mario Kart" to "swap=1", DEFAULT_PROFILE to "")
    private fun configFor(rules: List<AppRule>, fg: String?) = configFor(base, rules, fg) { remaps[it] }

    @Test
    fun encode_decode_roundTrip() {
        val rules = listOf(
            AppRule("com.nintendo.zelda", 2, "Mario Kart"),
            AppRule("org.ppsspp.ppsspp", 1, null),
            AppRule("com.example.game_2", 0, DEFAULT_PROFILE),
        )
        assertEquals(rules, decodeAppRules(encodeAppRules(rules)))
    }

    @Test
    fun decode_skipsGarbage() {
        val text = "nonsense\n\tcom.x\t1\ncom.ok.app\t1\t\ncom.bad.profile\t7\t\ncom.bad.int\tabc\t\n" +
            "not a package!\t0\t\ncom.ok.app\t2\tdup\n\ncom.two.fields\t2"
        assertEquals(
            listOf(AppRule("com.ok.app", 1, null), AppRule("com.two.fields", 2, null)),
            decodeAppRules(text),
        )
        assertEquals(emptyList<AppRule>(), decodeAppRules(""))
    }

    @Test
    fun encode_dropsTabsAndNewlinesFromRemapName() {
        val back = decodeAppRules(encodeAppRules(listOf(AppRule("com.a", 1, "x\ty\nz"))))
        assertEquals(listOf(AppRule("com.a", 1, "x y z")), back)
    }

    @Test
    fun matchingRule_setsProfileAndRemap() {
        val c = configFor(listOf(AppRule("com.game", 1, "Mario Kart")), "com.game")
        assertEquals(base.copy(profileId = 1, remap = "swap=1"), c)
    }

    @Test
    fun matchingRule_withoutRemap_keepsBaseRemap() {
        assertEquals(base.copy(profileId = 2), configFor(listOf(AppRule("com.game", 2, null)), "com.game"))
    }

    @Test
    fun matchingRule_defaultRemapProfile_clearsRemap() {
        assertEquals(base.copy(profileId = 2, remap = ""), configFor(listOf(AppRule("com.game", 2, DEFAULT_PROFILE)), "com.game"))
    }

    @Test
    fun unknownRemapName_keepsBaseRemap() {
        assertEquals(base.copy(profileId = 1), configFor(listOf(AppRule("com.game", 1, "Deleted")), "com.game"))
    }

    @Test
    fun noMatch_givesBase() {
        assertSame(base, configFor(listOf(AppRule("com.game", 1, null)), "com.other"))
        assertSame(base, configFor(listOf(AppRule("com.game", 1, null)), null))
        assertSame(base, configFor(emptyList(), "com.game"))
    }

    @Test
    fun switchDecision() {
        val running = BridgeConfig(profileId = 0, remap = "A=B", speed = 1500)
        // Unchanged (other settings may differ: they are live settings, not the per-app ones) → nothing.
        assertEquals(ProfileSwitch.NONE, profileSwitch(running, running.copy(speed = 3000)))
        assertEquals(ProfileSwitch.UPDATE, profileSwitch(running, running.copy(remap = "swap=1")))
        assertEquals(ProfileSwitch.RESTART, profileSwitch(running, running.copy(profileId = 1)))
        assertEquals(ProfileSwitch.RESTART, profileSwitch(running, running.copy(profileId = 1, remap = "")))
        assertEquals(ProfileSwitch.NONE, profileSwitch(null, running))
    }

    @Test
    fun backToAppWithoutRule_restoresOnce() {
        val rules = listOf(AppRule("com.game", 1, "Mario Kart"))
        var applied = base
        var restarts = 0
        for (fg in listOf("com.game", "com.game", "com.launcher", "com.launcher", "com.other")) {
            val target = configFor(rules, fg)
            if (profileSwitch(applied, target) == ProfileSwitch.RESTART) restarts++
            if (profileSwitch(applied, target) != ProfileSwitch.NONE) applied = target
        }
        assertEquals(2, restarts) // into the game, then back to normal once
        assertEquals(base, applied)
    }

    @Test
    fun touchFlag_roundTrip_andOldLinesStayOff() {
        val rules = listOf(AppRule("com.game.touch", 0, null, touch = true), AppRule("com.game.pad", 1, "Mario Kart"))
        assertEquals(rules, decodeAppRules(encodeAppRules(rules)))
        assertEquals("com.game.pad\t1\tMario Kart", encodeAppRules(rules.drop(1))) // unchanged format without touch
        assertEquals(listOf(AppRule("com.a", 1, null, false)), decodeAppRules("com.a\t1\t\t0"))
    }

    @Test
    fun activeTouchLayouts_onlyRulesWithTouchAndALayout() {
        val layouts = "com.on\t1|A:5000:5000\ncom.off\t1|B:5000:5000\ncom.empty\t1"
        val rules = listOf(
            AppRule("com.on", 0, null, touch = true),
            AppRule("com.off", 0, null, touch = false),
            AppRule("com.empty", 0, null, touch = true),
            AppRule("com.nolayout", 0, null, touch = true),
        )
        assertEquals("com.on\t1|A:5000:5000", activeTouchLayouts(rules, layouts))
        assertEquals("", activeTouchLayouts(rules.drop(1).take(1), layouts))
        assertEquals("", activeTouchLayouts(emptyList(), layouts))
    }

    @Test fun nextType_cycles() {
        org.junit.Assert.assertEquals(1, nextControllerType(0))
        org.junit.Assert.assertEquals(2, nextControllerType(1))
        org.junit.Assert.assertEquals(0, nextControllerType(2))
    }

    @Test fun nextType_unknown_isXbox() = org.junit.Assert.assertEquals(0, nextControllerType(7))

    @Test fun widgetGames_skipsUninstalled_keepsOrder() {
        val rules = listOf(AppRule("a.b", 0, null), AppRule("gone.app", 1, null), AppRule("c.d", 2, null))
        assertEquals(listOf("a.b", "c.d"), widgetGames(rules, { it != "gone.app" }))
    }

    @Test fun widgetGames_atMostMax() {
        val rules = (1..10).map { AppRule("p.a$it", 0, null) }
        assertEquals((1..8).map { "p.a$it" }, widgetGames(rules, { true }))
    }

    @Test fun widgetGames_none() = assertEquals(emptyList<String>(), widgetGames(emptyList(), { true }))

    // Live update (a setting changed in the app) while a per-app rule applies.
    private val zelda = AppRule("com.nintendo.zelda", 2, "Mario Kart")
    private val noRemapRule = AppRule("com.game", 1, null)

    @Test fun liveUpdate_underARule_keepsTheRulesRemapAndType() {
        val running = BridgeConfig(profileId = 2, remap = "swap=1")
        val incoming = base.copy(speed = 2000) // base remap "A=B"
        val out = liveUpdate(running, incoming, listOf(zelda), "com.nintendo.zelda", 0) { remaps[it] }
        assertEquals("swap=1", out.remap)
        assertEquals(2, out.profileId)
        assertEquals(2000, out.speed)
    }

    @Test fun liveUpdate_underARuleWithoutRemap_followsTheBaseRemap() {
        val running = BridgeConfig(profileId = 1, remap = "A=B")
        val out = liveUpdate(running, base.copy(remap = "X=Y"), listOf(noRemapRule), "com.game", 1) { remaps[it] }
        assertEquals("X=Y", out.remap)
        assertEquals(1, out.profileId)
        assertEquals(1, out.cursorMode) // PS5 by the rule: the saved touchpad cursor
    }

    @Test fun liveUpdate_withoutRule_keepsTheRunningType() {
        val running = BridgeConfig(profileId = 1)
        val out = liveUpdate(running, base.copy(remap = "X=Y", cursorMode = 0), listOf(zelda), null, 1) { remaps[it] }
        assertEquals(1, out.profileId)
        assertEquals("X=Y", out.remap)
        assertEquals(1, out.cursorMode)
        assertEquals(0, liveUpdate(BridgeConfig(profileId = 0), base, emptyList(), null, 1) { null }.cursorMode)
    }

    @Test fun liveUpdate_notRunning_isTheIncomingConfig() {
        assertSame(base, liveUpdate(null, base, listOf(zelda), null, 1) { remaps[it] })
    }

    @Test fun remapCycle_underARuleWithRemap_keepsTheRulesRemap() {
        // The notification's "next remap profile" while a per-app rule with its own remap applies.
        val running = BridgeConfig(profileId = 2, remap = "swap=1")
        val out = remapCycle(running, base, "X=Y", listOf(zelda), "com.nintendo.zelda", 0) { remaps[it] }
        assertEquals("swap=1", out.remap)
        assertEquals(2, out.profileId)
    }

    @Test fun remapCycle_underARuleWithoutRemap_takesTheNewRemap() {
        val running = BridgeConfig(profileId = 1, remap = "A=B")
        val out = remapCycle(running, base, "X=Y", listOf(noRemapRule), "com.game", 1) { remaps[it] }
        assertEquals("X=Y", out.remap)
        assertEquals(1, out.profileId)
        assertEquals(1, out.cursorMode)
    }

    @Test fun remapCycle_withoutRule_takesTheNewRemapAndKeepsTheType() {
        val running = BridgeConfig(profileId = 2, remap = "A=B", speed = 900)
        val out = remapCycle(running, base, "X=Y", listOf(zelda), null, 1) { remaps[it] }
        assertEquals("X=Y", out.remap)
        assertEquals(2, out.profileId)
        assertEquals(900, out.speed)
    }

    @Test fun remapCycle_notRunning_isTheSavedConfigWithTheNewRemap() {
        assertEquals(base.copy(remap = "X=Y"), remapCycle(null, base, "X=Y", listOf(zelda), null, 0) { remaps[it] })
    }

    @Test fun stablePackage_needsTwoIdenticalPolls() {
        assertEquals(null, stablePackage(null, "com.game"))
        assertEquals(null, stablePackage("com.launcher", "com.game"))
        assertEquals("com.game", stablePackage("com.game", "com.game"))
    }

    @Test fun stablePackage_unknownIsNeverStable() {
        assertEquals(null, stablePackage(null, null))
        assertEquals(null, stablePackage("com.game", null))
    }

    // C6: per-player types. A per-app rule imposes its type on every player; a change of the overrides is live.

    @Test fun configFor_aRuleImposesItsTypeOnEveryPlayer() {
        val out = configFor(base.copy(playerTypes = "2:1"), listOf(zelda), "com.nintendo.zelda") { remaps[it] }
        assertEquals("", out.playerTypes)
        assertEquals("2:1", configFor(base.copy(playerTypes = "2:1"), listOf(zelda), "com.other") { remaps[it] }.playerTypes)
    }

    @Test fun profileSwitch_otherPlayerTypesOnly_isALiveUpdate() {
        assertEquals(ProfileSwitch.UPDATE, profileSwitch(base, base.copy(playerTypes = "2:1")))
        assertEquals(ProfileSwitch.RESTART, profileSwitch(base, base.copy(profileId = 1, playerTypes = "2:1")))
    }

    @Test fun liveUpdate_withoutRule_takesTheNewPlayerTypes_andPlayer1sTouchpad() {
        val running = BridgeConfig(profileId = 0)
        val out = liveUpdate(running, base.copy(playerTypes = "1:1"), emptyList(), null, 1) { null }
        assertEquals("1:1", out.playerTypes)
        assertEquals(1, out.cursorMode) // player 1 is a PS5 now: the saved touchpad cursor
    }

    @Test fun liveUpdate_underARule_dropsThePlayerTypes() {
        val running = BridgeConfig(profileId = 2, remap = "swap=1")
        val out = liveUpdate(running, base.copy(playerTypes = "1:1"), listOf(zelda), "com.nintendo.zelda", 1) { remaps[it] }
        assertEquals("", out.playerTypes)
        assertEquals(0, out.cursorMode) // Switch Pro for everyone under the rule
    }
}
