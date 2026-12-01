package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroTest {
    private val combo = Macro(
        "Combo", Btn.R, 1,
        listOf(MacroStep(0, Btn.DOWN), MacroStep(100, Btn.DOWN or Btn.RIGHT), MacroStep(200, Btn.A), MacroStep(300, 0)),
    )

    @Test
    fun at_followsTheSteps() {
        assertEquals(Btn.DOWN, combo.at(0))
        assertEquals(Btn.DOWN, combo.at(99))
        assertEquals(Btn.DOWN or Btn.RIGHT, combo.at(100))
        assertEquals(Btn.A, combo.at(250))
        assertEquals(0, combo.at(300))
        assertEquals(0, combo.at(-1))
        assertEquals(300L, combo.durationMs)
    }

    @Test
    fun codec_roundTrip() {
        val other = Macro("Saut | double\nligne", Btn.ZL, 3, listOf(MacroStep(0, Btn.B), MacroStep(40, 0)))
        val decoded = decodeMacros(encodeMacros(listOf(combo, other)))
        assertEquals(combo, decoded[0])
        assertEquals("Saut   double ligne", decoded[1].name)
        assertEquals(other.steps, decoded[1].steps)
        assertTrue(encodeMacros(listOf(combo)).startsWith("M1|"))
    }

    @Test
    fun decode_skipsUnreadableLines_andKeepsAtMostEight() {
        val good = encodeMacros(listOf(combo))
        val text = listOf(
            "M2|16|1|future|0:1", "M1|0|1|no trigger|0:1,10:0", "M1|32|5|bad player|0:1,10:0",
            "M1|32|1|bad steps|x", "M1|32|1|backwards|50:1,10:0", "M1|32|1|too long|0:1,10001:0", "garbage",
        ).joinToString("\n") + "\n" + List(10) { good }.joinToString("\n")
        val d = decodeMacros(text)
        assertEquals(MAX_MACROS, d.size)
        assertTrue(d.all { it == combo })
        assertEquals(emptyList<Macro>(), decodeMacros(""))
    }

    @Test
    fun recorder_startsAtTheFirstPress_andClosesWithARelease() {
        val r = MacroRecorder()
        r.feed(1000, 0)
        r.feed(1500, Btn.A)
        r.feed(1600, Btn.A) // unchanged: no step
        r.feed(1700, Btn.A or Btn.B)
        val steps = r.finish(2000)
        assertEquals(listOf(MacroStep(0, Btn.A), MacroStep(200, Btn.A or Btn.B), MacroStep(500, 0)), steps)
    }

    @Test
    fun recorder_nothingPressed_isEmpty_andStopsAtTenSeconds() {
        assertEquals(emptyList<MacroStep>(), MacroRecorder().also { it.feed(0, 0) }.finish(500))
        val r = MacroRecorder()
        r.feed(0, Btn.A)
        r.feed(5000, 0)
        r.feed(12000, Btn.B) // after the limit: ignored
        assertEquals(listOf(MacroStep(0, Btn.A), MacroStep(5000, 0)), r.finish(15000))
        val held = MacroRecorder()
        held.feed(0, Btn.A)
        assertEquals(listOf(MacroStep(0, Btn.A), MacroStep(MACRO_MAX_MS, 0)), held.finish(20000))
    }

    @Test
    fun runner_triggerPlaysTheMacro_andIsNeverSent() {
        val r = MacroRunner()
        r.macros = listOf(combo)
        assertEquals(Btn.DOWN, r.feed(1000, Btn.R))
        assertTrue(r.playing)
        assertEquals(Btn.DOWN or Btn.RIGHT or Btn.Y, r.feed(1100, Btn.Y)) // real buttons merged
        assertEquals(Btn.A, r.feed(1250, Btn.R)) // pressed again while playing: ignored, still hidden
        assertEquals(0, r.feed(1300, Btn.R)) // over, trigger still held: still hidden
        assertFalse(r.playing)
        assertEquals(0, r.feed(1400, 0))
        assertEquals(Btn.DOWN, r.feed(1500, Btn.R)) // a new press plays it again
    }

    @Test
    fun runner_withoutMacros_isTransparent() {
        val r = MacroRunner()
        assertEquals(Btn.R or Btn.A, r.feed(0, Btn.R or Btn.A))
    }
}
