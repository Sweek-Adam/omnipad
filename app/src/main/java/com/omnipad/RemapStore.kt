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

/** Remap profiles and the active one, in the app's preferences. */
object RemapStore {
    private const val PREFS = "settings"

    fun profiles(context: Context): List<RemapProfile> =
        decodeProfiles(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("remapProfiles", "") ?: "")

    fun saveProfiles(context: Context, list: List<RemapProfile>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("remapProfiles", encodeProfiles(list)).apply()
    }

    fun activeName(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("remapActive", DEFAULT_PROFILE) ?: DEFAULT_PROFILE

    fun setActive(context: Context, name: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("remapActive", name).apply()
    }

    /** Text of the active profile ("" if none / missing). */
    fun activeText(context: Context): String = profiles(context).firstOrNull { it.name == activeName(context) }?.text ?: ""
}
