package com.omnipad.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class ShellTextTest {
    @Test fun bothLanguagesSameKeys() = assertEquals(ShellText.keys("en"), ShellText.keys("fr"))

    @Test fun unknownLanguage_isEnglish() =
        assertEquals(ShellText.t("en", "pad_stopped"), ShellText.t("de", "pad_stopped"))

    @Test fun formatsArgs() {
        assertEquals("Player 3: new virtual controller", ShellText.t("en", "player_new_pad", 3))
        assertEquals("Joueur 3 : nouvelle manette virtuelle", ShellText.t("fr", "player_new_pad", 3))
    }

    @Test fun missingKey_returnsKey() = assertEquals("nope", ShellText.t("en", "nope"))
}
