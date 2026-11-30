package com.omnipad.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {
    @Test fun newerPatch() = assertTrue(isNewer("v1.0.1", "1.0.0"))
    @Test fun sameIsNotNewer() = assertFalse(isNewer("v1.0.0", "1.0.0"))
    @Test fun olderIsNotNewer() = assertFalse(isNewer("0.9.0", "1.0.0"))
    @Test fun prefixAndSuffix() {
        assertEquals(listOf(1, 2, 3), parseVersion("v1.2.3-beta"))
        assertTrue(isNewer("V1.1.0-rc1", "1.0.9"))
    }
    @Test fun shorterVersion() = assertTrue(isNewer("1.1", "1.0.9"))
}

class AssetTest {
    private fun asset(id: Long, name: String, size: Long) = ReleaseAsset(id, name, size, "https://example.com/$name")

    @Test fun pickApk_prefersOmniPad() {
        val a = listOf(asset(1, "notes.txt", 10), asset(2, "other.apk", 10), asset(3, "OmniPad-v1.0.0.apk", 10))
        assertEquals(3L, pickApk(a)!!.id)
    }
    @Test fun anyApk_ifNoOmniPad() = assertEquals(2L, pickApk(listOf(asset(2, "app-release.apk", 1)))!!.id)
    @Test fun pickApk_keepsDownloadUrl() =
        assertEquals("https://example.com/OmniPad.apk", pickApk(listOf(asset(1, "OmniPad.apk", 1)))!!.downloadUrl)
    @Test fun noApk_isNull() = assertNull(pickApk(listOf(asset(1, "source.zip", 10))))
}
