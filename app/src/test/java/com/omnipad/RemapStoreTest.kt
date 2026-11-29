package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class RemapStoreTest {
    @Test fun roundTrip() {
        val list = listOf(RemapProfile("Par défaut", ""), RemapProfile("Mario Kart", "A=B;swap=0;invLY=0;invRY=0"))
        assertEquals(list, decodeProfiles(encodeProfiles(list)))
    }

    @Test fun emptyOrGarbage_givesDefaultOnly() {
        assertEquals(listOf(RemapProfile("Par défaut", "")), decodeProfiles(""))
        assertEquals("Par défaut", decodeProfiles("\u0000\u0000garbage").first().name)
    }

    @Test fun defaultProfile_isAlwaysFirst() {
        val decoded = decodeProfiles(encodeProfiles(listOf(RemapProfile("Jeu", "A=B"))))
        assertEquals("Par défaut", decoded.first().name)
        assertEquals("Jeu", decoded[1].name)
    }

    @Test fun separatorsInName_areRemoved() {
        val decoded = decodeProfiles(encodeProfiles(listOf(RemapProfile("Par défaut", ""), RemapProfile("a\tb\nc", "A=B"))))
        assertEquals("a b c", decoded[1].name)
    }

    @Test fun profileName_isTrimmedAndUnique() {
        val existing = listOf("Par défaut", "Mario Kart")
        assertEquals("Zelda", profileName("  Zelda \t", existing, current = null))
        assertEquals("Mario Kart (2)", profileName("Mario Kart ", existing, current = null))
        assertEquals("Mario Kart", profileName("Mario Kart", existing, current = "Mario Kart")) // renaming to itself
        assertEquals("Par défaut (2)", profileName("Par défaut", existing, current = null))
        assertEquals("Profil", profileName("   ", existing, current = null))
    }
}
