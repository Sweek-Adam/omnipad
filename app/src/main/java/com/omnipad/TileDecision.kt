package com.omnipad

enum class TileAction { START, STOP, OPEN_GUIDE, OPEN_APP }

/** What touching the Quick Settings tile does. */
fun tileAction(running: Boolean, shizukuReady: Boolean, btPermissions: Boolean): TileAction = when {
    running -> TileAction.STOP
    !shizukuReady -> TileAction.OPEN_GUIDE
    !btPermissions -> TileAction.OPEN_APP
    else -> TileAction.START
}
