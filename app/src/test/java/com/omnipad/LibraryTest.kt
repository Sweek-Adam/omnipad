package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryTest {
    private fun app(pkg: String, label: String) = LibraryApp(pkg, label)

    @Test fun sort_recentlyPlayedFirst_thenByName() {
        val apps = listOf(app("z", "zelda"), app("b", "Asphalt"), app("c", "Call"), app("d", "doom"), app("e", "Echo"))
        val sorted = librarySort(apps, mapOf("c" to 10L, "d" to 30L, "gone" to 99L))
        assertEquals(listOf("d", "c", "b", "e", "z"), sorted.map { it.pkg })
    }

    @Test fun games_areTheGameCategoryAndTheAppsWithARule_withoutOmniPad() {
        val pkgs = libraryPackages(
            launchable = listOf("game.one", "mail", "remote.play", "com.omnipad", "game.one"),
            isGame = { it.startsWith("game") || it == "com.omnipad" },
            rulePackages = setOf("remote.play", "not.installed"),
            own = "com.omnipad",
        )
        assertEquals(listOf("game.one", "remote.play"), pkgs)
    }
}
