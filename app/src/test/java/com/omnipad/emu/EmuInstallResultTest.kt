package com.omnipad.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmuInstallResultTest {
    private val asking = EmuInstaller.Progress.Asking("ppsspp")

    @Test fun success_clears() = assertNull(installResultProgress(asking, STATUS_SUCCESS, ""))
    @Test fun cancelledByUser_clears() = assertNull(installResultProgress(asking, STATUS_ABORTED, ""))
    @Test fun otherFailure_isShown() =
        assertEquals(EmuInstaller.Progress.Failed("ppsspp", signature = false, detail = "INSTALL_FAILED_NO_SPACE"), installResultProgress(asking, 7, "INSTALL_FAILED_NO_SPACE"))
    @Test fun failureWithoutEmulator_clears() = assertNull(installResultProgress(null, 7, "x"))
}
