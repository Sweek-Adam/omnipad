package com.omnipad

import com.omnipad.ui.PlayerRow
import com.omnipad.ui.pairCandidates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairCandidatesTest {
    @Test fun twoUprightLoneHalves_canPair() =
        assertEquals(1 to 2, pairCandidates(listOf(PlayerRow(1, listOf("L:jc2"), emptySet()), PlayerRow(2, listOf("R:jc2"), emptySet()))))

    @Test fun twoSidewaysHalves_canPair() =
        assertEquals(1 to 2, pairCandidates(listOf(PlayerRow(1, listOf("L:jc2"), setOf("L:jc2")), PlayerRow(2, listOf("R:jc2"), setOf("R:jc2")))))

    @Test fun sameSide_cannotPair() =
        assertNull(pairCandidates(listOf(PlayerRow(1, listOf("L:jc2"), emptySet()), PlayerRow(2, listOf("L:jc1:/dev/input/event5"), emptySet()))))

    @Test fun pairedSlot_isNotCandidate() =
        assertNull(pairCandidates(listOf(PlayerRow(1, listOf("L:jc2", "R:jc2"), emptySet()), PlayerRow(2, listOf("F:pad:/dev/input/event9"), emptySet()))))
}
