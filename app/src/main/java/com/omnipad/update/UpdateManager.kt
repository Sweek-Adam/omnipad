package com.omnipad.update

import android.content.Context
import com.omnipad.BuildConfig
import com.omnipad.R
import java.io.File
import java.security.KeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Update state that outlives the screen: daily check at app launch, result kept while the app lives,
 * download not cancelled by folding the card or rotating.
 */
object UpdateManager {
    private const val PREFS = "update"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status
    private val _available = MutableStateFlow<RemoteRelease?>(null)
    val available: StateFlow<RemoteRelease?> = _available
    private val _progress = MutableStateFlow<Int?>(null)
    val progress: StateFlow<Int?> = _progress

    /** At app launch: removes any old GitHub token, then checks if the last check is more than a day old. */
    fun checkIfDue(context: Context) {
        val app = context.applicationContext
        scope.launch(Dispatchers.IO) { forgetLegacyToken(app) }
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("lastCheck", 0) > 24 * 3600_000L) check(app)
    }

    /**
     * One-shot: older versions stored a GitHub token (prefs keys "iv" / "token", Keystore alias
     * "omnipad_github_token"). Deletes both so no secret stays on the device.
     */
    private fun forgetLegacyToken(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("legacyTokenCleared", false)) return
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias("omnipad_github_token")) ks.deleteEntry("omnipad_github_token")
        }
        prefs.edit().remove("iv").remove("token").putBoolean("legacyTokenCleared", true).apply()
    }

    fun check(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        job = scope.launch {
            _status.value = app.getString(R.string.updates_checking)
            UpdateChecker.latest()
                .onSuccess { r -> onChecked(app, r) }
                .onFailure { e -> _status.value = errorText(app, e) }
        }
    }

    private fun onChecked(app: Context, r: RemoteRelease) {
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("lastCheck", System.currentTimeMillis()).apply()
        if (isNewer(r.tag, BuildConfig.VERSION_NAME)) {
            _available.value = r
            _status.value = if (r.asset == null) app.getString(R.string.updates_published_no_apk, r.tag)
            else app.getString(R.string.updates_available, r.tag)
        } else {
            _available.value = null
            _status.value = app.getString(R.string.updates_up_to_date, BuildConfig.VERSION_NAME)
        }
    }

    fun downloadAndInstall(context: Context) {
        val asset = _available.value?.asset ?: return
        if (_progress.value != null) return
        val app = context.applicationContext
        _progress.value = 0
        scope.launch {
            val dest = File(app.cacheDir, "omnipad-update.apk")
            UpdateChecker.download(asset, dest) { p -> _progress.value = p }
                .onSuccess { f ->
                    _progress.value = null
                    withContext(Dispatchers.IO) { Installer.install(app, f) }
                }
                .onFailure { e ->
                    dest.delete()
                    _progress.value = null
                    _status.value = errorText(app, e)
                }
        }
    }

    private fun errorText(context: Context, e: Throwable): String =
        (e as? UpdateError)?.userMessage(context) ?: e.message ?: context.getString(R.string.error_unknown)
}
