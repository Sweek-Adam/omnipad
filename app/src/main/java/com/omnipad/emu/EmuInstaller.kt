package com.omnipad.emu

import android.content.Context
import android.content.pm.PackageManager
import com.omnipad.update.Installer
import com.omnipad.update.ReleaseAsset
import com.omnipad.update.UpdateChecker
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** SHA-256 of a DER certificate, lowercase hex (the form `apksigner --print-certs` shows). */
fun certSha256(der: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(der).joinToString("") { "%02x".format(it) }

/** Every signer of the APK must be one of the official ones (an APK with an extra unknown signer is refused). */
fun signerMatches(certs: List<ByteArray>, pins: Set<String>): Boolean =
    certs.isNotEmpty() && pins.isNotEmpty() && certs.all { certSha256(it) in pins }

/** First release asset whose whole name matches [pattern]. */
fun pickReleaseAsset(names: List<String>, pattern: Regex): String? = names.firstOrNull { pattern.matches(it) }

/** PackageInstaller.STATUS_SUCCESS and STATUS_FAILURE_ABORTED (the user cancelled). */
const val STATUS_SUCCESS = 0
const val STATUS_ABORTED = 3

/** What the card shows after Android's installer answers: nothing on success or cancel, the reason otherwise. */
fun installResultProgress(current: EmuInstaller.Progress?, status: Int, message: String): EmuInstaller.Progress? {
    val id = when (current) {
        is EmuInstaller.Progress.Asking -> current.id
        is EmuInstaller.Progress.Downloading -> current.id
        is EmuInstaller.Progress.Failed -> current.id
        null -> return null
    }
    return if (status == STATUS_SUCCESS || status == STATUS_ABORTED) null else EmuInstaller.Progress.Failed(id, signature = false, detail = message)
}

enum class InstallState { NOT_INSTALLED, INSTALLED }

fun installState(installed: Set<String>, e: Emulator): InstallState =
    if (installedPackage(installed, e) != null) InstallState.INSTALLED else InstallState.NOT_INSTALLED

/** Downloads a free emulator's official APK, checks its signature, then hands it to Android's installer. */
object EmuInstaller {
    sealed interface Progress {
        data class Downloading(val id: String, val percent: Int) : Progress
        data class Asking(val id: String) : Progress
        data class Failed(val id: String, val signature: Boolean, val detail: String = "") : Progress
    }

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress
    fun clear() { _progress.value = null }

    /** Android's installer answered for an emulator. */
    fun onResult(status: Int, message: String) { _progress.value = installResultProgress(_progress.value, status, message) }

    /** Name, size (0 = unknown) and URL of the APK to download. Network: call off the main thread. */
    suspend fun resolve(e: Emulator): Result<ReleaseAsset> = withContext(Dispatchers.IO) {
        runCatching {
            when (val s = e.source) {
                is ApkSource.Fixed -> {
                    val c = (URL(s.url).openConnection() as HttpURLConnection).apply { requestMethod = "HEAD"; instanceFollowRedirects = true }
                    val size = runCatching { c.contentLengthLong }.getOrDefault(-1L).coerceAtLeast(0L)
                    c.disconnect()
                    ReleaseAsset(0, s.url.substringAfterLast('/'), size, s.url)
                }
                is ApkSource.ReleaseApi -> {
                    val c = (URL(s.api).openConnection() as HttpURLConnection).apply { setRequestProperty("Accept", "application/json") }
                    val json = org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    val arr = json.getJSONArray("assets")
                    val assets = (0 until arr.length()).map { arr.getJSONObject(it) }
                    val name = pickReleaseAsset(assets.map { it.getString("name") }, s.asset) ?: error("no APK in the latest release")
                    val a = assets.first { it.getString("name") == name }
                    ReleaseAsset(a.optLong("id"), name, a.optLong("size"), a.getString("browser_download_url"))
                }
                is ApkSource.PlayStore -> error("Play Store only")
            }
        }
    }

    /** Signers of a downloaded APK (empty when unreadable) and its package name. */
    private fun archive(context: Context, apk: File): Pair<String?, List<ByteArray>> {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
        val signers = info?.signingInfo?.apkContentsSigners?.map { it.toByteArray() } ?: emptyList()
        return info?.packageName to signers
    }

    suspend fun install(context: Context, e: Emulator, asset: ReleaseAsset) {
        val app = context.applicationContext
        _progress.value = Progress.Downloading(e.id, 0)
        val dest = File(app.cacheDir, "emu-${e.id}.apk")
        val file = UpdateChecker.download(asset, dest) { p -> _progress.value = Progress.Downloading(e.id, p) }.getOrElse {
            dest.delete()
            _progress.value = Progress.Failed(e.id, signature = false, detail = it.message ?: "")
            return
        }
        val ok = withContext(Dispatchers.IO) {
            val (pkg, signers) = archive(app, file)
            pkg != null && pkg in e.packages && signerMatches(signers, e.certSha256)
        }
        if (!ok) {
            file.delete()
            _progress.value = Progress.Failed(e.id, signature = true)
            return
        }
        _progress.value = Progress.Asking(e.id)
        withContext(Dispatchers.IO) { Installer.install(app, file, packageName = archive(app, file).first ?: e.packages.first(), emulator = true) }
    }
}
