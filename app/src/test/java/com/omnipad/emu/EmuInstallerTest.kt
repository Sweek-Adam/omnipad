package com.omnipad.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmuInstallerTest {
    @Test fun certSha256_knownValue() =
        assertEquals("039058c6f2c0cb492c533b0a4d14ef77cc0f78abccced5287d84a1a2011cfb81", certSha256(byteArrayOf(1, 2, 3)))

    private val pin = certSha256(byteArrayOf(1, 2, 3))

    @Test fun signerMatches_allPinned() = assertTrue(signerMatches(listOf(byteArrayOf(1, 2, 3)), setOf(pin)))
    @Test fun signerMatches_otherSigner_refused() = assertFalse(signerMatches(listOf(byteArrayOf(9)), setOf(pin)))
    @Test fun signerMatches_unknownExtraSigner_refused() =
        assertFalse(signerMatches(listOf(byteArrayOf(1, 2, 3), byteArrayOf(4)), setOf(pin)))
    @Test fun signerMatches_noSigner_refused() = assertFalse(signerMatches(emptyList(), setOf(pin)))
    @Test fun signerMatches_noPin_refused() = assertFalse(signerMatches(listOf(byteArrayOf(1, 2, 3)), emptySet()))

    @Test fun pickAsset_firstMatchInListOrder() = assertEquals(
        "ARMSX2-3.0-a15-armv8.2-sdk35.apk",
        pickReleaseAsset(listOf("ARMSX2-3.0-a11-armv8.2-sdk30.apk", "ARMSX2-3.0-a15-armv8.2-sdk35.apk"), Regex("""ARMSX2-.*-a15-.*\.apk""")),
    )
    @Test fun pickAsset_noneMatches_null() = assertNull(pickReleaseAsset(listOf("notes.txt"), Regex(""".*\.apk""")))

    @Test fun installState_anyKnownPackage_installed() {
        val ra = EMULATORS.first { it.id == "retroarch" }
        assertEquals(InstallState.INSTALLED, installState(setOf("com.retroarch"), ra))
        assertEquals(InstallState.NOT_INSTALLED, installState(setOf("com.whatsapp"), ra))
        assertEquals("com.retroarch", installedPackage(setOf("com.retroarch", "x"), ra))
    }
}
