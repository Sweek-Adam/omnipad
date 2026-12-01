package com.omnipad

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Starts OmniPad when a Bluetooth controller connects (option "Start automatically").
 * If Android refuses to start a foreground service from the background, shows a notification instead.
 * Joy-Con 2 never trigger this: they only connect to OmniPad itself.
 */
class AutoStartReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        val config = ConfigStore.load(context)
        if (BridgeForegroundService.running.value) return
        val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val name = runCatching { device.name }.getOrNull()
        val cls = runCatching { device.bluetoothClass }.getOrNull()
        if (!shouldAutoStart(config, name, cls?.majorDeviceClass ?: 0, cls?.deviceClass ?: 0)) return
        // No Shizuku check here: in a freshly started process its binder arrives a moment later;
        // the service waits for it.
        try {
            BridgeForegroundService.start(context, config, StartOrigin.AUTO, name)
        } catch (e: Exception) {
            notifyStart(
                context, config, StartOrigin.AUTO, name, context.getString(R.string.notif_autostart_title),
                context.getString(R.string.notif_autostart_text, name ?: context.getString(R.string.notif_autostart_unknown_pad)),
            )
        }
    }

    companion object {
        private const val CHANNEL = "autostart"

        /** OmniPad cannot start yet (a permission is missing): a notification whose tap opens the app. */
        fun notifyOpenApp(context: Context, title: String, text: String) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.notif_channel_autostart), NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                context, 3, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = android.app.Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_gamepad)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            nm.notify(2, n)
        }

        /** Android refused to start OmniPad from the background: a notification whose tap starts it. */
        fun notifyStart(context: Context, config: BridgeConfig, origin: StartOrigin, detail: String?, title: String, text: String) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.notif_channel_autostart), NotificationManager.IMPORTANCE_DEFAULT))
            val start = PendingIntent.getForegroundService(
                context, 2, BridgeForegroundService.startIntent(context, config, origin, detail),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = android.app.Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_gamepad)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(start)
                .setAutoCancel(true)
                .build()
            nm.notify(2, n)
        }
    }
}
