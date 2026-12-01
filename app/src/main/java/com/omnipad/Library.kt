package com.omnipad

/** A game of the "My games" library: package and name. */
data class LibraryApp(val pkg: String, val label: String)

/**
 * Packages of the library: the launchable apps ([launchable], MAIN / LAUNCHER, in any order) that are games
 * ([isGame]: category Game) or have a per-app rule ([rulePackages]), OmniPad ([own]) left out, each once.
 */
fun libraryPackages(launchable: List<String>, isGame: (String) -> Boolean, rulePackages: Set<String>, own: String): List<String> =
    launchable.distinct().filter { it != own && (it in rulePackages || isGame(it)) }

/** Library order: the games played (with OmniPad) most recently first, then the others by name. */
fun librarySort(apps: List<LibraryApp>, lastPlayed: Map<String, Long>): List<LibraryApp> {
    val (played, never) = apps.partition { it.pkg in lastPlayed }
    return played.sortedByDescending { lastPlayed.getValue(it.pkg) } +
        never.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
}
