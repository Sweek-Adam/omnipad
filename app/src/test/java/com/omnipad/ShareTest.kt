package com.omnipad

import com.omnipad.shell.decodeTouchLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareTest {
    private val layout = decodeTouchLayout("1|A:8500:7000|LS:2000:7000:1200")!!

    @Test fun remap_roundTrips_withQuotesAndUnicodeInTheName() {
        val s = SharedItem.RemapShare("Mario \"Kart\" été", "A=B;swap=1;invLY=0;invRY=0")
        val text = encodeShare(s)
        assertTrue(text.startsWith("{\"omnipad-share\":1,\"kind\":\"remap\""))
        assertEquals(s, decodeShare(text))
    }

    @Test fun touch_roundTrips() {
        val s = SharedItem.TouchShare("com.game.one", layout)
        assertEquals(s, decodeShare(encodeShare(s)))
    }

    @Test fun remapText_isReadByTheRealParser_unknownPartsDropped() {
        val text = """{"omnipad-share":1,"kind":"remap","name":"x","remap":"A=B;FOO=BAR;swap=1"}"""
        assertEquals(SharedItem.RemapShare("x", "A=B;swap=1;invLY=0;invRY=0"), decodeShare(text))
    }

    @Test fun name_isCleanedAndNeverEmpty() {
        val text = """{"omnipad-share":1,"kind":"remap","name":"  a\tb\nc  ","remap":""}"""
        assertEquals("a b c", (decodeShare(text) as SharedItem.RemapShare).name)
        val empty = """{"omnipad-share":1,"kind":"remap","name":"   ","remap":""}"""
        assertNull(decodeShare(empty))
    }

    @Test fun badFiles_areRefused() {
        for (t in listOf(
            "", "not json", "{}", "[1]",
            """{"omnipad-share":2,"kind":"remap","name":"x","remap":""}""",
            """{"omnipad-share":1,"kind":"other","name":"x"}""",
            """{"omnipad-share":1,"kind":"remap","name":"x"}""",
            """{"omnipad-share":1,"kind":"touch","package":"bad pkg","layout":"1|A:1:1"}""",
            """{"omnipad-share":1,"kind":"touch","package":"a.b","layout":"9|A:1:1"}""",
            """{"omnipad-share":1,"kind":"touch","package":"a.b","layout":"1"}""",
            """{"omnipad":1,"prefs":{}}""",
        )) assertNull(t, decodeShare(t))
    }

    @Test fun fileName_isSafe() {
        assertEquals("omnipad-remap-Mario_Kart.json", shareFileName("remap", "Mario Kart"))
        assertEquals("omnipad-touch-com.game.one.json", shareFileName("touch", "com.game.one"))
        assertEquals("omnipad-remap-.._.json", shareFileName("remap", "../"))
    }
}
