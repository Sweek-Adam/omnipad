package com.omnipad

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import rikka.shizuku.Shizuku

/** Quick Settings tile: starts / stops OmniPad with the last configuration. */
class OmniPadTile : TileService() {

    override fun onStartListening() {
        refresh()
    }

    override fun onClick() {
        val shizukuReady = runCatching {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val bt = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            .all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        when (tileAction(BridgeForegroundService.running.value, shizukuReady, bt)) {
            TileAction.STOP -> BridgeForegroundService.stop(this)
            TileAction.START -> BridgeForegroundService.start(this, ConfigStore.load(this))
            TileAction.OPEN_GUIDE -> openApp(guide = true)
            TileAction.OPEN_APP -> openApp(guide = false)
        }
        refresh()
    }

    private fun openApp(guide: Boolean) {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_OPEN_GUIDE, guide)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(intent)
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = BridgeForegroundService.running.value
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (on) "Actif" else "Arrêté"
        tile.updateTile()
    }
}
