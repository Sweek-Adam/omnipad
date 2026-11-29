package com.omnipad.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Installs a downloaded APK through PackageInstaller (Android asks the user to confirm). */
object Installer {
    private val _message = MutableStateFlow<String?>(null)
    /** Last install result for the UI (null = nothing to show). */
    val message: StateFlow<String?> = _message

    /** Copies the APK into an install session (call off the main thread). Failures are reported, never thrown. */
    fun install(context: Context, apk: File) {
        val pi = context.packageManager.packageInstaller
        var id = -1
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            id = pi.createSession(params)
            pi.openSession(id).use { session ->
                session.openWrite("omnipad.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val intent = Intent(context, InstallResultReceiver::class.java)
                val sender = PendingIntent.getBroadcast(
                    context, id, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ).intentSender
                session.commit(sender)
            }
            _message.value = "Installation en cours…"
        } catch (e: Exception) {
            if (id >= 0) runCatching { pi.abandonSession(id) }
            _message.value = "Installation impossible : ${e.message ?: e.javaClass.simpleName}"
        } finally {
            apk.delete()
        }
    }

    internal fun report(text: String) { _message.value = text }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Installer.report("Mise à jour installée")
            PackageInstaller.STATUS_FAILURE_CONFLICT -> Installer.report(
                "Installation refusée : la version installée est probablement signée avec une autre clé. " +
                    "Désinstallez OmniPad une fois puis installez la nouvelle version. (" +
                    (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "") + ")",
            )
            PackageInstaller.STATUS_FAILURE_ABORTED -> Installer.report("Installation annulée")
            else -> Installer.report(
                "Installation échouée ($status) : " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""),
            )
        }
    }
}
