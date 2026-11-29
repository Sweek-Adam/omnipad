package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class RemapCycleTest {
    private val names = listOf("Par défaut", "Mario Kart", "Zelda")
    @Test fun goesToNext() = assertEquals("Mario Kart", nextProfile(names, "Par défaut"))
    @Test fun wrapsToFirst() = assertEquals("Par défaut", nextProfile(names, "Zelda"))
    @Test fun unknownCurrent_goesToFirst() = assertEquals("Par défaut", nextProfile(names, "Gone"))
}
