package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class TileDecisionTest {
    @Test fun running_stops() = assertEquals(TileAction.STOP, tileAction(running = true, shizukuReady = true, btPermissions = true))
    @Test fun ready_starts() = assertEquals(TileAction.START, tileAction(running = false, shizukuReady = true, btPermissions = true))
    @Test fun shizukuNotReady_opensGuide() = assertEquals(TileAction.OPEN_GUIDE, tileAction(running = false, shizukuReady = false, btPermissions = true))
    @Test fun noBtPermission_opensApp() = assertEquals(TileAction.OPEN_APP, tileAction(running = false, shizukuReady = true, btPermissions = false))
}
