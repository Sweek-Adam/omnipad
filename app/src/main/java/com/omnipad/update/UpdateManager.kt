package com.omnipad.update

import android.content.Context
import com.omnipad.BuildConfig
import com.omnipad.R
import java.io.File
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status
    private val _available = MutableStateFlow<RemoteRelease?>(null)
    val available: StateFlow<RemoteRelease?> = _available
    private val _progress = MutableStateFlow<Int?>(null)
    val progress: StateFlow<Int?> = _progress
    /** True after GitHub refused the token: the card offers to replace it. */
    private val _tokenRejected = MutableStateFlow(false)
    val tokenRejected: StateFlow<Boolean> = _tokenRejected

    /** Checks if a token is saved and the last check is more than a day old. */
    fun checkIfDue(context: Context) {
        val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - prefs.getLong("lastCheck", 0) > 24 * 3600_000L) check(context)
    }

    fun check(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        job = scope.launch {
            val token = withContext(Dispatchers.IO) { TokenStore.load(app) } ?: return@launch
            _status.value = app.getString(R.string.updates_checking)
            UpdateChecker.latest(token).onSuccess { r ->
                app.getSharedPreferences("update", Context.MODE_PRIVATE).edit().putLong("lastCheck", System.currentTimeMillis()).apply()
                _tokenRejected.value = false
                if (isNewer(r.tag, BuildConfig.VERSION_NAME)) {
                    _available.value = r
                    _status.value = if (r.asset == null) app.getString(R.string.updates_published_no_apk, r.tag)
                    else app.getString(R.string.updates_available, r.tag)
                } else {
                    _available.value = null
                    _status.value = app.getString(R.string.updates_up_to_date, BuildConfig.VERSION_NAME)
                }
            }.onFailure { e ->
                _tokenRejected.value = e is UpdateError.TokenRejected
                _status.value = errorText(app, e)
            }
        }
    }

    fun downloadAndInstall(context: Context) {
        val asset = _available.value?.asset ?: return
        if (_progress.value != null) return
        val app = context.applicationContext
        _progress.value = 0
        scope.launch {
            val token = withContext(Dispatchers.IO) { TokenStore.load(app) }
            if (token == null) { _progress.value = null; return@launch }
            val dest = File(app.cacheDir, "omnipad-update.apk")
            UpdateChecker.download(token, asset, dest) { p -> _progress.value = p }
                .onSuccess { f ->
                    _progress.value = null
                    withContext(Dispatchers.IO) { Installer.install(app, f) }
                }
                .onFailure { e ->
                    dest.delete()
                    _progress.value = null
                    _tokenRejected.value = e is UpdateError.TokenRejected
                    _status.value = errorText(app, e)
                }
        }
    }

    private fun errorText(context: Context, e: Throwable): String =
        (e as? UpdateError)?.userMessage(context) ?: e.message ?: context.getString(R.string.error_unknown)

    fun forgetToken(context: Context) {
        TokenStore.clear(context)
        _status.value = null
        _available.value = null
        _tokenRejected.value = false
    }
}
