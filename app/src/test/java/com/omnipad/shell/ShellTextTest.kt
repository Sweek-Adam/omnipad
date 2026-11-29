package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class ShellTextTest {
    @Test fun bothLanguagesSameKeys() = assertEquals(ShellText.keys("en"), ShellText.keys("fr"))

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
