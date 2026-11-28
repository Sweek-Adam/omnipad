package com.omnipad

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.omnipad.ble.Switch2JoyCons
import com.omnipad.shell.BridgeService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku

/**
 * Foreground service that keeps the bridge alive while a game is in front:
 * binds the Shizuku user service (virtual pad + Switch 1 reader) and runs the Switch 2 BLE client.
 */
class BridgeForegroundService : Service() {

    data class Config(
        val profileId: Int, val nintendoLayout: Boolean,
        val switch1: Boolean, val switch2: Boolean, val gamepads: Boolean,
        val cursorMode: Int, val speed: Int, val sensitivity: Int,
    )

    companion object {
        private val _status = MutableStateFlow("")
        val status: StateFlow<String> = _status
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running

        private const val EXTRA_PROFILE = "profile"
        private const val EXTRA_LAYOUT = "layout"
        private const val EXTRA_S1 = "s1"
        private const val EXTRA_S2 = "s2"
        private const val EXTRA_PADS = "pads"
        private const val EXTRA_CURSOR = "cursor"
        private const val EXTRA_SPEED = "speed"
        private const val EXTRA_SENS = "sens"
        private const val ACTION_POINTER = "pointer"
        private const val CHANNEL = "bridge"
        private const val ACTION_STOP = "stop"

        fun start(context: Context, c: Config) {
            val i = Intent(context, BridgeForegroundService::class.java)
                .putExtra(EXTRA_PROFILE, c.profileId).putExtra(EXTRA_LAYOUT, c.nintendoLayout)
                .putExtra(EXTRA_S1, c.switch1).putExtra(EXTRA_S2, c.switch2).putExtra(EXTRA_PADS, c.gamepads)
                .putExtra(EXTRA_CURSOR, c.cursorMode).putExtra(EXTRA_SPEED, c.speed).putExtra(EXTRA_SENS, c.sensitivity)
            context.startForegroundService(i)
        }

        /** Applies new pointer speed / sensitivity to a running bridge. */
        fun updatePointer(context: Context, speed: Int, sensitivity: Int) {
            if (!running.value) return
            context.startService(
                Intent(context, BridgeForegroundService::class.java).setAction(ACTION_POINTER)
                    .putExtra(EXTRA_SPEED, speed).putExtra(EXTRA_SENS, sensitivity),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, BridgeForegroundService::class.java).setAction(ACTION_STOP))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var bridge: IBridge? = null
    private var config: Config? = null
    private var switch2: Switch2JoyCons? = null
    private val appLog = ArrayDeque<String>()

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, BridgeService::class.java.name))
            .daemon(false)
            .processNameSuffix("bridge")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val b = IBridge.Stub.asInterface(binder ?: return)
            bridge = b
            config?.let { startPad(b, it) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            bridge = null
            log("Service Shizuku arrêté")
        }
    }

    private fun startPad(b: IBridge, c: Config) = Thread {
        val result = runCatching { b.start(c.profileId, c.nintendoLayout, c.switch1, c.gamepads, c.cursorMode, c.speed, c.sensitivity) }
            .getOrElse { "Erreur: ${it.message}" }
        log(if (result == "OK") "Manette virtuelle prête" else result)
    }.start()

    private val poll = object : Runnable {
        override fun run() {
            refreshStatus()
            main.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_POINTER) {
            val speed = intent.getIntExtra(EXTRA_SPEED, 1500)
            val sens = intent.getIntExtra(EXTRA_SENS, 5)
            config = config?.copy(speed = speed, sensitivity = sens)
            bridge?.let { b -> runCatching { b.setPointer(speed, sens) } }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        val c = Config(
            intent?.getIntExtra(EXTRA_PROFILE, 0) ?: 0,
            intent?.getBooleanExtra(EXTRA_LAYOUT, false) ?: false,
            intent?.getBooleanExtra(EXTRA_S1, true) ?: true,
            intent?.getBooleanExtra(EXTRA_S2, true) ?: true,
            intent?.getBooleanExtra(EXTRA_PADS, false) ?: false,
            intent?.getIntExtra(EXTRA_CURSOR, 0) ?: 0,
            intent?.getIntExtra(EXTRA_SPEED, 1500) ?: 1500,
            intent?.getIntExtra(EXTRA_SENS, 5) ?: 5,
        )
        switch2?.stop()
        switch2 = null
        config = c
        _running.value = true

        val b = bridge
        if (b != null) {
            startPad(b, c)
        } else if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            log("Shizuku n'est pas lancé ou pas autorisé")
        } else {
            Shizuku.bindUserService(userServiceArgs, connection)
        }
        if (c.switch2) {
            switch2 = Switch2JoyCons(this, { side, buttons, x, y, connected, dx, dy ->
                runCatching { bridge?.updateRemote(side, buttons, x, y, connected, dx, dy) }
            }, ::log).also { it.start() }
            log("Recherche des Joy-Con 2 : maintenez le bouton SYNC")
        }
        main.removeCallbacks(poll)
        main.post(poll)
        return START_NOT_STICKY
    }

    private fun shutdown() {
        switch2?.stop()
        switch2 = null
        bridge?.let { b -> Thread { runCatching { b.stop() } }.start() }
        if (bridge != null || config != null) {
            runCatching { Shizuku.unbindUserService(userServiceArgs, connection, true) }
        }
        bridge = null
        config = null
        _running.value = false
        main.removeCallbacks(poll)
    }

    override fun onDestroy() {
        shutdown()
        refreshStatus()
        super.onDestroy()
    }

    private fun log(msg: String) {
        main.post {
            appLog.addLast(msg)
            while (appLog.size > 8) appLog.removeFirst()
            refreshStatus()
        }
    }

    private fun refreshStatus() {
        val shell = bridge?.let { b -> runCatching { b.status() }.getOrNull() } ?: "Manette virtuelle : non connectée au service Shizuku\n"
        val ble = switch2?.describe()?.joinToString("\n")?.takeIf { it.isNotEmpty() }
        _status.value = buildString {
            append(shell.trimEnd())
            if (ble != null) append("\n").append(ble)
            if (appLog.isNotEmpty()) append("\n-\n").append(appLog.joinToString("\n"))
        }
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "OmniPad", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BridgeForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_gamepad)
            .setContentTitle("OmniPad actif")
            .setContentText("Vos manettes sont exposées comme une seule manette virtuelle")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Arrêter", stop).build())
            .setOngoing(true)
            .build()
    }
}
