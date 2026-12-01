package com.omnipad

import com.omnipad.shell.decodeTouchLayouts
import com.omnipad.shell.encodeTouchLayouts

/**
 * Per-app profile: while [packageName] is in front, emulate [profileId] (shell.Profile) and use remap profile
 * [remapName] (null = keep the current one). [touch]: the app's touch layout (TOUCH_LAYOUTS_KEY) turns player 1's
 * controller into touches on the screen.
 */
data class AppRule(val packageName: String, val profileId: Int, val remapName: String?, val touch: Boolean = false)

/** Preference key (file "settings", so it is backed up) of the touch layouts by package, text of shell.encodeTouchLayouts. */
const val TOUCH_LAYOUTS_KEY = "touchLayouts"

/** Preference key (file "settings", so it is backed up) of the per-app rules, text of [encodeAppRules]. */
const val APP_RULES_KEY = "appRules"

/** Names of the emulated controller types, by shell.Profile id. */
val PROFILE_LABELS = listOf("Xbox", "PS5", "Switch Pro")

/** The emulated type after [current] (Xbox → PS5 → Switch Pro → Xbox); an unknown id goes back to Xbox. */
fun nextControllerType(current: Int): Int = if (current !in PROFILE_LABELS.indices) 0 else (current + 1) % PROFILE_LABELS.size

/** Games shown by the "My games" widget: the packages of the rules, in their order, installed ones only, at most [max]. */
fun widgetGames(rules: List<AppRule>, isInstalled: (String) -> Boolean, max: Int = 8): List<String> =
    rules.asSequence().map { it.packageName }.distinct().filter(isInstalled).take(max).toList()

/** Emulated controller types a rule can choose (shell.Profile ids: Xbox, PS5, Switch Pro). */
private val RULE_PROFILES = 0..2
private val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*")

/**
 * One rule per line: "package<TAB>profileId<TAB>remapName[<TAB>touch]" (empty remap name = keep the current one;
 * a 4th field "1" only when touch is on, so older rules read the same).
 */
fun encodeAppRules(rules: List<AppRule>): String = rules.joinToString("\n") {
    it.packageName + "\t" + it.profileId + "\t" + (it.remapName?.replace(Regex("[\\t\\n\\r]"), " ") ?: "") +
        (if (it.touch) "\t1" else "")
}

/** Rules read from [encodeAppRules] text; unreadable lines (and later duplicates of a package) are skipped. */
fun decodeAppRules(text: String): List<AppRule> {
    val seen = HashSet<String>()
    return text.lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size !in 2..4) return@mapNotNull null
        val pkg = parts[0]
        val profile = parts[1].toIntOrNull()
        if (!PACKAGE_NAME.matches(pkg) || profile == null || profile !in RULE_PROFILES || !seen.add(pkg)) return@mapNotNull null
        AppRule(pkg, profile, parts.getOrNull(2)?.takeIf { it.isNotEmpty() }, parts.getOrNull(3) == "1")
    }
}

/**
 * Configuration to run while [foreground] is in front: [base] with the matching rule's controller type and
 * remap profile text ([remapText] of its name; an unknown name keeps [base]'s remap), or [base] itself.
 */
fun configFor(base: BridgeConfig, rules: List<AppRule>, foreground: String?, remapText: (String) -> String?): BridgeConfig {
    val rule = rules.firstOrNull { it.packageName == foreground } ?: return base
    val remap = rule.remapName?.let(remapText) ?: base.remap
    // A rule imposes its type on every player (the per-player types come back when the game is left).
    return base.copy(profileId = rule.profileId, remap = remap, playerTypes = "")
}

/**
 * Configuration to run after a live update ([incoming], built from the saved settings) while [current] runs.
 * A live update never changes the controller type: [current]'s is kept (started, chosen from the notification or a
 * widget, or by a per-app rule), and the touchpad cursor ([savedCursor]) only exists when player 1 is a PS5. The
 * per-player types are [incoming]'s, none under a rule.
 * [rulePackage]: the app whose rule chose what runs (null = none).
 */
fun liveUpdate(
    current: BridgeConfig?, incoming: BridgeConfig, rules: List<AppRule>, rulePackage: String?,
    savedCursor: Int, remapText: (String) -> String?,
): BridgeConfig {
    if (current == null) return incoming
    // Under a rule, the rule's remap (or the new base one when it keeps the current remap) like the poll computes.
    val withRule = if (rulePackage != null) configFor(incoming, rules, rulePackage, remapText) else incoming
    return withRule.copy(profileId = current.profileId, cursorMode = cursorFor(current.profileId, withRule.playerTypes, savedCursor))
}

/**
 * Configuration to send after the notification's "next remap profile" made [newRemap] the active one: the running
 * configuration ([current], else the [saved] one) with that remap, through [liveUpdate] so a per-app rule with its
 * own remap keeps it (the poll would otherwise switch back) and the running controller type stays.
 */
fun remapCycle(
    current: BridgeConfig?, saved: BridgeConfig, newRemap: String, rules: List<AppRule>, rulePackage: String?,
    savedCursor: Int, remapText: (String) -> String?,
): BridgeConfig = liveUpdate(current, (current ?: saved).copy(remap = newRemap), rules, rulePackage, savedCursor, remapText)

/**
 * App in front to act on for a per-app profile, given the [previous] and [current] polls: only one seen twice in a
 * row, so passing through the launcher or a system screen for one poll switches nothing. Unknown (null) never is.
 */
fun stablePackage(previous: String?, current: String?): String? = current?.takeIf { it == previous }

/** What applying a per-app configuration takes. */
enum class ProfileSwitch {
    /** Already what runs. */
    NONE,
    /** Only the remap or the per-player types change: a live update. */
    UPDATE,
    /** Another controller type: the virtual pads are recreated. */
    RESTART,
}

/** How to go from the [applied] configuration (null = nothing runs) to [target]; only the per-app fields count. */
fun profileSwitch(applied: BridgeConfig?, target: BridgeConfig): ProfileSwitch = when {
    applied == null -> ProfileSwitch.NONE
    applied.profileId != target.profileId -> ProfileSwitch.RESTART
    applied.remap != target.remap || applied.playerTypes != target.playerTypes -> ProfileSwitch.UPDATE
    else -> ProfileSwitch.NONE
}

/**
 * What the shell gets (IBridge.setTouchLayouts): the saved layouts ([layoutsText], TOUCH_LAYOUTS_KEY) of the apps
 * whose rule has touch on; "" when there are none (the feature is then inert).
 */
fun activeTouchLayouts(rules: List<AppRule>, layoutsText: String): String {
    val on = rules.filter { it.touch }.map { it.packageName }.toSet()
    if (on.isEmpty()) return ""
    return encodeTouchLayouts(decodeTouchLayouts(layoutsText).filter { (pkg, l) -> pkg in on && l.points.isNotEmpty() })
}
