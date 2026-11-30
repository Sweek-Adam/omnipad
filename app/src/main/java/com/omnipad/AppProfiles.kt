package com.omnipad

/** Per-app profile: while [packageName] is in front, emulate [profileId] (shell.Profile) and use remap profile [remapName] (null = keep the current one). */
data class AppRule(val packageName: String, val profileId: Int, val remapName: String?)

/** Preference key (file "settings", so it is backed up) of the per-app rules, text of [encodeAppRules]. */
const val APP_RULES_KEY = "appRules"

/** Names of the emulated controller types, by shell.Profile id. */
val PROFILE_LABELS = listOf("Xbox", "PS5", "Switch Pro")

/** Emulated controller types a rule can choose (shell.Profile ids: Xbox, PS5, Switch Pro). */
private val RULE_PROFILES = 0..2
private val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*")

/** One rule per line: "package<TAB>profileId<TAB>remapName" (empty remap name = keep the current one). */
fun encodeAppRules(rules: List<AppRule>): String = rules.joinToString("\n") {
    it.packageName + "\t" + it.profileId + "\t" + (it.remapName?.replace(Regex("[\\t\\n\\r]"), " ") ?: "")
}

/** Rules read from [encodeAppRules] text; unreadable lines (and later duplicates of a package) are skipped. */
fun decodeAppRules(text: String): List<AppRule> {
    val seen = HashSet<String>()
    return text.lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size !in 2..3) return@mapNotNull null
        val pkg = parts[0]
        val profile = parts[1].toIntOrNull()
        if (!PACKAGE_NAME.matches(pkg) || profile == null || profile !in RULE_PROFILES || !seen.add(pkg)) return@mapNotNull null
        AppRule(pkg, profile, parts.getOrNull(2)?.takeIf { it.isNotEmpty() })
    }
}

/**
 * Configuration to run while [foreground] is in front: [base] with the matching rule's controller type and
 * remap profile text ([remapText] of its name; an unknown name keeps [base]'s remap), or [base] itself.
 */
fun configFor(base: BridgeConfig, rules: List<AppRule>, foreground: String?, remapText: (String) -> String?): BridgeConfig {
    val rule = rules.firstOrNull { it.packageName == foreground } ?: return base
    val remap = rule.remapName?.let(remapText) ?: base.remap
    return base.copy(profileId = rule.profileId, remap = remap)
}

/** What applying a per-app configuration takes. */
enum class ProfileSwitch {
    /** Already what runs. */
    NONE,
    /** Only the remap changes: a live update. */
    UPDATE,
    /** Another controller type: the virtual pads are recreated. */
    RESTART,
}

/** How to go from the [applied] configuration (null = nothing runs) to [target]; only the per-app fields count. */
fun profileSwitch(applied: BridgeConfig?, target: BridgeConfig): ProfileSwitch = when {
    applied == null -> ProfileSwitch.NONE
    applied.profileId != target.profileId -> ProfileSwitch.RESTART
    applied.remap != target.remap -> ProfileSwitch.UPDATE
    else -> ProfileSwitch.NONE
}
