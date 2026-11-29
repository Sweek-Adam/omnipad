package com.omnipad

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/**
 * Starts OmniPad when a Bluetooth controller connects (option "Démarrer automatiquement").
 * If Android refuses to start a foreground service from the background, shows a notification instead.
 * Joy-Con 2 never trigger this: they only connect to OmniPad itself.
 */
class AutoStartReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        val config = ConfigStore.load(context)
        if (!config.autoStart || BridgeForegroundService.running.value) return
        val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val name = runCatching { device.name }.getOrNull()
        val cls = runCatching { device.bluetoothClass }.getOrNull()
        if (!isController(name, cls?.majorDeviceClass ?: 0, cls?.deviceClass ?: 0)) return
        val shizukuReady = runCatching {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!shizukuReady) return
        try {
            BridgeForegroundService.start(context, config)
        } catch (e: Exception) {
            notifyStart(context, config, name)
        }
    }

    private fun notifyStart(context: Context, config: BridgeConfig, name: String?) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Démarrage automatique", NotificationManager.IMPORTANCE_DEFAULT))
        val start = PendingIntent.getForegroundService(
            context, 2, BridgeForegroundService.startIntent(context, config),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_gamepad)
            .setContentTitle("Manette détectée")
            .setContentText("${name ?: "Une manette"} est connectée - Démarrer OmniPad")
            .setContentIntent(start)
            .setAutoCancel(true)
            .build()
        nm.notify(2, n)
    }

    private companion object {
        const val CHANNEL = "autostart"
    }
}
