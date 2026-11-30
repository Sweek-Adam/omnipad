package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ShellTextTest {
    @Test fun everyLanguageSameKeys() {
        assertEquals(ShellText.keys("en"), ShellText.keys("fr"))
        assertEquals(ShellText.keys("en"), ShellText.keys("ar"))
    }

    @Test fun arabicIsItsOwnTable() {
        assertEquals("اللاعب 3: وحدة تحكم افتراضية جديدة", ShellText.tIn("ar", "player_new_pad", 3))
        for (k in ShellText.keys("en")) assertNotEquals("ar falls back to English for $k", ShellText.tIn("en", k), ShellText.tIn("ar", k))
    }

    /** An Arabic text starting with a Latin word or an argument would be laid out left to right: it starts with U+200F. */
    @Test fun arabicTextsStartRightToLeft() {
        val arabic = '\u0600'..'\u06FF'
        for (k in ShellText.keys("ar")) {
            val v = ShellText.tIn("ar", k)
            if (v.startsWith('\u200F') || v.none { it in arabic }) continue
            val first = v.first { it.isLetter() || it == '%' }
            assertEquals("$k starts left to right", true, first in arabic)
        }
    }

    @Test fun everyLanguageSameFormatArgs() {
        val arg = Regex("%\\d\\$[sd]")
        for (lang in listOf("fr", "ar")) for (k in ShellText.keys("en")) {
            assertEquals("format args differ for $lang:$k", arg.findAll(ShellText.tIn("en", k)).map { it.value }.toList().sorted(), arg.findAll(ShellText.tIn(lang, k)).map { it.value }.toList().sorted())
        }
    }

    @Test fun unknownLanguage_isEnglish() =
        assertEquals(ShellText.tIn("en", "pad_stopped"), ShellText.tIn("de", "pad_stopped"))

    @Test fun formatsArgs() {
        assertEquals("Player 3: new virtual controller", ShellText.tIn("en", "player_new_pad", 3))
        assertEquals("Joueur 3 : nouvelle manette virtuelle", ShellText.tIn("fr", "player_new_pad", 3))
    }

    @Test fun missingKey_returnsKey() = assertEquals("nope", ShellText.tIn("en", "nope"))

    @Test fun currentLanguage_withStringArg_keepsMessage() {
        ShellText.lang = "en"
        assertEquals("Virtual controller: active (Xbox)", ShellText.t("pad_active", "Xbox"))
        ShellText.lang = "fr"
        assertEquals("Manette virtuelle : active (Xbox)", ShellText.t("pad_active", "Xbox"))
        ShellText.lang = "en"
    }

    @Test fun playerLine_isTranslated() {
        assertEquals("P2 [L · Switch 2] A  stick 1,2", ShellText.tIn("en", "player_line", 2, "L · Switch 2", "A", 1, 2))
        assertEquals("J2 [G · Switch 2] A  stick 1,2", ShellText.tIn("fr", "player_line", 2, "G · Switch 2", "A", 1, 2))
    }
}
