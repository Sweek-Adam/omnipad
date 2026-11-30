package com.omnipad.ui.setup

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import rikka.shizuku.Shizuku

const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

/** Number of steps of the Shizuku setup. */
const val SETUP_STEP_COUNT = 8

/** What can be detected automatically about the Shizuku setup. `null` = cannot be detected. */
data class SetupState(
    val shizukuInstalled: Boolean,
    val developerOptions: Boolean,
    val wifi: Boolean,
    val wirelessDebugging: Boolean?,
    val shizukuRunning: Boolean,
    val permission: Boolean,
    /** Shizuku exempt from battery restrictions ("Unrestricted"), so the phone does not freeze it in the background. */
    val shizukuUnrestricted: Boolean = true,
) {
    val ready get() = shizukuRunning && permission

    companion object {
        fun read(context: Context): SetupState {
            val cr = context.contentResolver
            val installed = try {
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
            val dev = Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
            val wifi = context.getSystemService(ConnectivityManager::class.java).let { cm ->
                cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            val adbWifi = try {
                Settings.Global.getInt(cr, "adb_wifi_enabled") == 1
            } catch (_: Exception) {
                null
            }
            val running = Shizuku.pingBinder()
            val granted = running && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            val unrestricted = installed &&
                context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(SHIZUKU_PACKAGE)
            return SetupState(installed, dev, wifi, adbWifi, running, granted, unrestricted)
        }
    }
}

/**
 * Done flag of each of the 8 steps: install, developer options, Wi-Fi, wireless debugging, pair, start, allow,
 * battery. Once Shizuku runs, steps 1 to 6 are done whatever Wi-Fi or wireless debugging say now (Shizuku keeps
 * running until the phone restarts), so a ready setup never points back at "connect to Wi-Fi".
 */
fun setupStepsDone(s: SetupState): List<Boolean> {
    val r = s.shizukuRunning
    return listOf(
        s.shizukuInstalled || r,
        s.developerOptions || r,
        s.wifi || r,
        (s.wirelessDebugging ?: false) || r,
        r,
        r,
        s.permission,
        s.shizukuUnrestricted,
    )
}

enum class ShizukuLevel { READY, TODO, STOPPED }

/** Home chip / banner state: [current] = index of the first step left (8 when all are done). */
data class ShizukuStatus(val level: ShizukuLevel, val remaining: Int, val current: Int)

/** Ready (green) when Shizuku runs and OmniPad is allowed; stopped (red) when installed but not running; else steps left. */
fun shizukuStatus(s: SetupState): ShizukuStatus {
    val done = setupStepsDone(s)
    val level = when {
        s.ready -> ShizukuLevel.READY
        s.shizukuInstalled && !s.shizukuRunning -> ShizukuLevel.STOPPED
        else -> ShizukuLevel.TODO
    }
    val current = done.indexOfFirst { !it }.let { if (it < 0) done.size else it }
    return ShizukuStatus(level, done.count { !it }, current)
}
