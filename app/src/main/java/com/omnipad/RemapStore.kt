package com.omnipad

import android.content.Context

data class RemapProfile(val name: String, val text: String)

const val DEFAULT_PROFILE = "Par défaut"

/** One profile per line: "name<TAB>text". The default (identity) profile is always first. */
fun encodeProfiles(list: List<RemapProfile>): String =
    list.joinToString("\n") { it.name.replace(Regex("[\\t\\n\\r]"), " ") + "\t" + it.text.replace(Regex("[\\t\\n\\r]"), "") }

fun decodeProfiles(s: String): List<RemapProfile> {
    val parsed = s.lines().mapNotNull { line ->
        val i = line.indexOf('\t')
        if (i <= 0) null else RemapProfile(line.substring(0, i).trim(), line.substring(i + 1))
    }.filter { it.name.isNotEmpty() && it.name != DEFAULT_PROFILE }
    return listOf(RemapProfile(DEFAULT_PROFILE, "")) + parsed
}

/**
 * Name to store for a profile: trimmed, without tabs/newlines, never empty, never "Par défaut",
 * and unique among [existing] (except the profile's own [current] name), e.g. "Mario Kart (2)".
 */
fun profileName(desired: String, existing: List<String>, current: String?): String {
    val base = desired.replace(Regex("[\\t\\n\\r]"), " ").trim().ifEmpty { "Profil" }
    val taken = existing.filter { it != current }.toSet()
    if (base != DEFAULT_PROFILE && base !in taken) return base
    var n = 2
    while ("$base ($n)" in taken || "$base ($n)" == DEFAULT_PROFILE) n++
    return "$base ($n)"
}

/** The profile after [current] in [names], wrapping around (unknown current → first). */
fun nextProfile(names: List<String>, current: String): String {
    val i = names.indexOf(current)
    return if (i < 0 || names.isEmpty()) names.firstOrNull() ?: current else names[(i + 1) % names.size]
}

/** Remap profiles and the active one, in the app's preferences. */
object RemapStore {
    private const val PREFS = "settings"

    fun profiles(context: Context): List<RemapProfile> =
        decodeProfiles(prefString(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all, "remapProfiles", ""))

    fun saveProfiles(context: Context, list: List<RemapProfile>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("remapProfiles", encodeProfiles(list)).apply()
    }

    /** Active profile name; falls back to the default profile if the stored one no longer exists. */
    fun activeName(context: Context): String {
        val stored = prefString(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all, "remapActive", DEFAULT_PROFILE)
        return if (profiles(context).any { it.name == stored }) stored else DEFAULT_PROFILE
    }

    fun setActive(context: Context, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("remapActive", name).apply()
    }

    /** Name to show for a stored profile name: the default profile is shown translated. */
    fun displayName(context: Context, name: String): String =
        if (name == DEFAULT_PROFILE) context.getString(R.string.remap_default_profile) else name

    /** Text of the active profile ("" if none / missing). */
    fun activeText(context: Context): String = profiles(context).firstOrNull { it.name == activeName(context) }?.text ?: ""
}
