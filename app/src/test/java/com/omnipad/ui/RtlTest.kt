package com.omnipad.ui

import androidx.compose.ui.unit.LayoutDirection
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Right-to-left (Arabic): the app declares RTL support and direction glyphs follow the reading direction. */
class RtlTest {
    @Test fun manifestSupportsRtl() =
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("android:supportsRtl=\"true\""))

    @Test fun directionDrawingsMirrorOnlyInRtl() {
        assertEquals(1f, directionScale(LayoutDirection.Ltr))
        assertEquals(-1f, directionScale(LayoutDirection.Rtl))
    }

    @Test fun closedChevronPointsToTheEndSide() {
        assertEquals(-90f, closedChevronAngle(LayoutDirection.Ltr))
        assertEquals(90f, closedChevronAngle(LayoutDirection.Rtl))
    }

    @Test fun remapArrowPointsFromTheNameToTheTarget() {
        assertEquals("→ B", remapTarget("B", LayoutDirection.Ltr))
        assertEquals("‏← B", remapTarget("B", LayoutDirection.Rtl))
    }

    /** Widgets are laid out from the locale: no absolute left/right attributes in their layouts. */
    @Test fun widgetLayoutsUseStartEnd() {
        val absolute = Regex("""(layout_)?(margin|padding|gravity|toLeftOf|toRightOf|alignParent|drawable)(Left|Right)|gravity="[^"]*\b(left|right)\b""")
        val offenders = File("src/main/res/layout").listFiles()!!.filter { it.name.startsWith("widget_") }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (absolute.containsMatchIn(l)) "${f.name}:${i + 1}" else null } }
        assertEquals(emptyList<String>(), offenders)
    }
}
