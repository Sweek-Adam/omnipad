package com.omnipad.ui.setup

import org.junit.Assert.assertEquals
import org.junit.Test

class ShizukuStatusTest {
    private val nothing = SetupState(false, false, false, false, false, false, false)

    @Test fun nothingDone_isTodoWithEightSteps() =
        assertEquals(ShizukuStatus(ShizukuLevel.TODO, 8, 0), shizukuStatus(nothing))

    @Test fun installedButNotRunning_isStopped() {
        val s = nothing.copy(shizukuInstalled = true, developerOptions = true, wifi = true, wirelessDebugging = true)
        assertEquals(ShizukuStatus(ShizukuLevel.STOPPED, 4, 4), shizukuStatus(s))
    }

    @Test fun runningWithoutPermission_pointsAtAllowStep() {
        val s = nothing.copy(shizukuInstalled = true, shizukuRunning = true, shizukuUnrestricted = true)
        assertEquals(ShizukuStatus(ShizukuLevel.TODO, 1, 6), shizukuStatus(s))
    }

    @Test fun ready_evenWithWifiOff_firstSixStepsDone() {
        val s = nothing.copy(shizukuInstalled = true, shizukuRunning = true, permission = true, wifi = false)
        assertEquals(ShizukuStatus(ShizukuLevel.READY, 1, 7), shizukuStatus(s))
    }

    @Test fun unknownWirelessDebugging_isNotDoneUntilRunning() {
        val s = nothing.copy(shizukuInstalled = true, developerOptions = true, wifi = true, wirelessDebugging = null)
        assertEquals(3, shizukuStatus(s).current)
    }
}
