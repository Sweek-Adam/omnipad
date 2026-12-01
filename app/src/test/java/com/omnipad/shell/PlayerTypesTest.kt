package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTypesTest {
    @Test
    fun parse_readsSlotTypePairs() {
        assertEquals(mapOf(2 to 1, 3 to 2), parsePlayerTypes("2:1,3:2"))
    }

    @Test
    fun parse_emptyTextMeansEveryoneFollows() {
        assertEquals(emptyMap<Int, Int>(), parsePlayerTypes(""))
    }

    @Test
    fun parse_skipsBrokenEntries() {
        // Slot out of 1..4, type out of 0..2, junk, missing parts: ignored, never a crash.
        assertEquals(mapOf(1 to 0, 4 to 2), parsePlayerTypes("1:0,5:1,2:3,x,3:,:1,4:2,2:a"))
    }

    @Test
    fun parse_laterDuplicateOfASlotIsIgnored() {
        assertEquals(mapOf(2 to 1), parsePlayerTypes("2:1,2:2"))
    }

    @Test
    fun encode_sortsBySlot_andRoundTrips() {
        val m = mapOf(3 to 2, 1 to 1)
        assertEquals("1:1,3:2", encodePlayerTypes(m))
        assertEquals(m, parsePlayerTypes(encodePlayerTypes(m)))
        assertEquals("", encodePlayerTypes(emptyMap()))
    }

    @Test
    fun effectiveType_overrideElseGlobal() {
        val m = mapOf(2 to Profile.DUALSENSE)
        assertEquals(Profile.DUALSENSE, effectiveType(Profile.XBOX, m, 2))
        assertEquals(Profile.XBOX, effectiveType(Profile.XBOX, m, 1))
    }

    @Test
    fun withPlayerType_setsAndClears() {
        val m = withPlayerType(emptyMap(), 2, Profile.SWITCH_PRO)
        assertEquals(mapOf(2 to Profile.SWITCH_PRO), m)
        assertEquals(emptyMap<Int, Int>(), withPlayerType(m, 2, null))
    }

    @Test
    fun recreate_onlyTheChangedPlayer_whenItIsTheLast() {
        assertEquals(listOf(2), padsToRecreate(setOf(1, 2), 0, emptyMap(), mapOf(2 to 1), cursorChanged = false))
    }

    @Test
    fun recreate_changedPlayerAndEveryLaterOne_inOrder() {
        // Player 1 changes: 1, 2 and 3 are recreated in that order so Android keeps their order.
        assertEquals(listOf(1, 2, 3), padsToRecreate(setOf(3, 1, 2), 0, emptyMap(), mapOf(1 to 1), cursorChanged = false))
    }

    @Test
    fun recreate_nothing_whenTheOverrideEqualsTheGlobalType() {
        assertEquals(emptyList<Int>(), padsToRecreate(setOf(1, 2), 1, emptyMap(), mapOf(2 to 1), cursorChanged = false))
    }

    @Test
    fun recreate_nothing_forAPlayerWithoutPadYet() {
        assertEquals(emptyList<Int>(), padsToRecreate(setOf(1), 0, emptyMap(), mapOf(3 to 2), cursorChanged = false))
    }

    @Test
    fun recreate_fromPlayer1_whenTheCursorChanges() {
        assertEquals(listOf(1, 2), padsToRecreate(setOf(1, 2), 1, emptyMap(), emptyMap(), cursorChanged = true))
    }
}
