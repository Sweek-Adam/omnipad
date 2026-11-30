package com.omnipad

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

/** Quick Settings tile: starts / stops OmniPad with the last configuration. */
class OmniPadTile : TileService() {
    private var scope: kotlinx.coroutines.CoroutineScope? = null

    /** Follows the service state while the shade is open (start/stop flip it a moment after the tap). */
    override fun onStartListening() {
        scope?.cancel()
        scope = kotlinx.coroutines.MainScope().also { s ->
            s.launch { BridgeForegroundService.running.collect { refresh() } }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    override fun onClick() {
        val shizukuReady = runCatching {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val bt = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            .all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        when (tileAction(BridgeForegroundService.running.value, shizukuReady, bt)) {
            TileAction.STOP -> BridgeForegroundService.stop(this)
            TileAction.START -> try {
                BridgeForegroundService.start(this, ConfigStore.load(this), StartOrigin.TILE)
            } catch (e: Exception) {
                openApp(guide = false) // Android refused the start: let the user start from the app
            }
            TileAction.OPEN_GUIDE -> openApp(guide = true)
            TileAction.OPEN_APP -> openApp(guide = false)
        }
        refresh()
    }

    private fun openApp(guide: Boolean) {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_OPEN_GUIDE, guide)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, if (guide) 11 else 10, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(intent)
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = BridgeForegroundService.running.value
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = getString(if (on) R.string.tile_active else R.string.tile_stopped)
        tile.updateTile()
    }
}
