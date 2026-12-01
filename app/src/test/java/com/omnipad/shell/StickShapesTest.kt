package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class StickShapesTest {
    @Test
    fun forType_fallsBackToGlobal() {
        val s = StickShapes.parse("jc2R=12:1")
        assertEquals(StickShapeSetting(12, 1), s.forType("jc2R", StickShapeSetting(8, 0)))
        assertEquals(StickShapeSetting(8, 0), s.forType("jc2L", StickShapeSetting(8, 0)))
    }

    @Test
    fun roundTrip_sortedByType() {
        val s = StickShapes(mapOf("playstation-054c-0ce6" to StickShapeSetting(5, 2), "jc1L" to StickShapeSetting(0, 0)))
        assertEquals("jc1L=0:0;playstation-054c-0ce6=5:2", s.serialize())
        assertEquals(s.shapes, StickShapes.parse(s.serialize()).shapes)
    }

    @Test
    fun parse_skipsUnreadableOrOutOfRange() {
        val s = StickShapes.parse("a=31:0;b=5:3;c=x:1;=4:1;d=4;e=10:2;;")
        assertEquals(mapOf("e" to StickShapeSetting(10, 2)), s.shapes)
        assertEquals(emptyMap<String, StickShapeSetting>(), StickShapes.parse("").shapes)
    }

    @Test
    fun withType_setsOrRemoves() {
        val s = StickShapes(emptyMap()).with("jc2R", StickShapeSetting(3, 1))
        assertEquals(StickShapeSetting(3, 1), s.shapes["jc2R"])
        assertEquals(emptyMap<String, StickShapeSetting>(), s.with("jc2R", null).shapes)
    }
}
