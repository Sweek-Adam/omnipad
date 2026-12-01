package com.omnipad.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmulatorFilesTest {
    @Test fun allowsFilesInsideAnEmulatorFolder() {
        assertTrue(emulatorPathAllowed("/sdcard/Android/data/org.dolphinemu.dolphinemu/files/Config/GCPadNew.ini", setOf("org.dolphinemu.dolphinemu")))
        assertTrue(emulatorPathAllowed("/storage/emulated/0/Android/data/com.retroarch/files/retroarch.cfg", setOf("com.retroarch")))
    }

    @Test fun refusesTraversalOtherAppsAndPrivateData() {
        val p = setOf("com.retroarch")
        assertFalse(emulatorPathAllowed("/sdcard/Android/data/com.retroarch/../com.whatsapp/x", p))
        assertFalse(emulatorPathAllowed("/sdcard/Android/data/com.whatsapp/files/a", p))
        assertFalse(emulatorPathAllowed("/data/data/com.retroarch/shared_prefs/a.xml", p))
        assertFalse(emulatorPathAllowed("/sdcard/Android/data/com.retroarch", p))
        assertFalse(emulatorPathAllowed("/sdcard/Android/data/com.retroarch/", p))
        assertFalse(emulatorPathAllowed("sdcard/Android/data/com.retroarch/files/a", p))
        assertFalse(emulatorPathAllowed("/sdcard/Android/data/com.retroarch.evil/files/a", p))
    }

    @Test fun shellAllowListHoldsOnlyPackageNames() =
        EMULATOR_PACKAGES.forEach { assertTrue(it, Regex("[a-zA-Z0-9_.]+").matches(it)) }
}
