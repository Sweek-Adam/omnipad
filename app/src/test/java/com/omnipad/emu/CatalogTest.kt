package com.omnipad.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    @Test fun catalogIdsAndPackagesAreUnique() {
        assertEquals(EMULATORS.size, EMULATORS.map { it.id }.toSet().size)
        val all = EMULATORS.flatMap { it.packages }
        assertEquals(all.size, all.toSet().size)
    }

    @Test fun installableEmulatorsPinASignature() =
        EMULATORS.filter { it.source !is ApkSource.PlayStore }.forEach {
            assertTrue(it.id, it.certSha256.isNotEmpty())
            it.certSha256.forEach { pin -> assertTrue(pin, Regex("[0-9a-f]{64}").matches(pin)) }
        }

    @Test fun paidEmulatorsGoToThePlayStore() =
        EMULATORS.filter { it.price == Price.PAID }.forEach { assertTrue(it.id, it.source is ApkSource.PlayStore) }

    @Test fun shellAllowListMatchesCatalog() =
        assertEquals(EMULATORS.flatMap { it.packages }.toSet(), com.omnipad.shell.EMULATOR_PACKAGES)

    @Test fun orderFollowsTheSpec() = assertEquals(
        listOf("retroarch", "dolphin", "flycast", "eden", "armsx2", "lemuroid", "mame4droid", "ppsspp", "azahar", "drastic", "myboy"),
        EMULATORS.map { it.id },
    )
}
