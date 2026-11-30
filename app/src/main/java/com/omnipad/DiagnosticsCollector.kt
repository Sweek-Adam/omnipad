package com.omnipad

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.omnipad.ui.TouchLayoutStore
import com.omnipad.ui.parsePlayers
import rikka.shizuku.Shizuku

/** Reads what [buildDiagnostics] needs (Settings > About and the service's dumpsys). */
object DiagnosticsCollector {
    fun report(context: Context): String {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        return buildDiagnostics(
            DiagnosticsInput(
                appVersion = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                androidRelease = Build.VERSION.RELEASE,
                sdkInt = Build.VERSION.SDK_INT,
                device = "${Build.MANUFACTURER} ${Build.MODEL}",
                shizuku = shizukuState(),
                running = BridgeForegroundService.running.value,
                connected = BridgeForegroundService.connected.value,
                savedType = prefs.getInt("profile", 0),
                runningType = BridgeForegroundService.runningType(),
                appRuleApplied = BridgeForegroundService.appRuleApplied(),
                players = parsePlayers(BridgeForegroundService.players.value),
                batteries = BridgeForegroundService.batteries.value,
                config = ConfigStore.load(context),
                remapName = RemapStore.activeName(context),
                appRuleCount = decodeAppRules(prefs.getString(APP_RULES_KEY, "") ?: "").size,
                touchLayoutCount = runCatching { TouchLayoutStore.all(context).size }.getOrDefault(0),
                status = BridgeForegroundService.status.value,
            ),
        )
    }

    private fun shizukuState(): String = runCatching {
        if (!Shizuku.pingBinder()) return@runCatching "not running"
        val granted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        "running v${Shizuku.getVersion()} permission=${if (granted) "granted" else "denied"}"
    }.getOrDefault("unavailable")
}
