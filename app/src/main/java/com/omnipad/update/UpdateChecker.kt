package com.omnipad.update

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import android.content.Context
import androidx.annotation.StringRes
import com.omnipad.R

data class RemoteRelease(val tag: String, val asset: ReleaseAsset?)

/**
 * Update failure. [message] is a technical (English) text for logs; the UI shows [userMessage],
 * translated through string resources. [causeRes] (0 = none) translates the network [cause], with [code] as argument.
 */
sealed class UpdateError(message: String) : Exception(message) {
    class RateLimited : UpdateError("GitHub rate limit reached")
    class NotFound : UpdateError("releases not found (404)")
    class Network(val detail: String, @StringRes val causeRes: Int = 0, val code: Int = 0) : UpdateError("no connection to GitHub ($detail)")
    class NoRelease : UpdateError("no published release")

    fun userMessage(context: Context): String = when (this) {
        is RateLimited -> context.getString(R.string.error_rate_limited)
        is NotFound -> context.getString(R.string.error_not_found)
        is NoRelease -> context.getString(R.string.error_no_release)
        is Network -> context.getString(
            R.string.error_network,
            if (causeRes != 0) context.getString(causeRes, code) else detail,
        )
    }
}

/** HTTP status → error. [rateLimited] = GitHub answered `X-RateLimit-Remaining: 0`. */
fun httpError(code: Int, rateLimited: Boolean): UpdateError? = when {
    code in 200..299 -> null
    code == 429 || (code == 403 && rateLimited) -> UpdateError.RateLimited()
    code == 404 -> UpdateError.NotFound()
    code == 403 -> UpdateError.Network("access denied ($code)", R.string.error_cause_access_denied, code)
    else -> UpdateError.Network("HTTP $code")
}

/** GitHub releases of the public repository, read anonymously (no account, no token). */
object UpdateChecker {
    private const val API = "https://api.github.com/repos/Sweek-Adam/omnipad"

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }

    private fun openApi(url: String): HttpURLConnection = open(url).apply {
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
    }

    private fun HttpURLConnection.rateLimited() = getHeaderField("X-RateLimit-Remaining") == "0"

    private fun HttpURLConnection.throwIfError() { httpError(responseCode, rateLimited())?.let { throw it } }

    /** Runs [block], turning I/O and JSON failures into [UpdateError.Network] (never a null message). */
    private inline fun <T> guarded(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: UpdateError) {
        Result.failure(e)
    } catch (e: IOException) {
        Result.failure(if (e.message != null) UpdateError.Network(e.message!!) else UpdateError.Network("connection failed", R.string.error_cause_no_connection))
    } catch (e: org.json.JSONException) {
        Result.failure(UpdateError.Network("unreadable GitHub response", R.string.error_cause_unreadable))
    }

    private fun parseAsset(o: JSONObject) =
        ReleaseAsset(o.getLong("id"), o.getString("name"), o.optLong("size"), o.getString("browser_download_url"))

    /** Latest non-draft release (pre-releases included: /releases/latest would skip them). */
    suspend fun latest(): Result<RemoteRelease> = withContext(Dispatchers.IO) {
        guarded {
            val c = openApi("$API/releases?per_page=10")
            c.throwIfError()
            val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            val rel = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { !it.optBoolean("draft") }
                ?: throw UpdateError.NoRelease()
            val assets = rel.getJSONArray("assets").let { a -> (0 until a.length()).map { parseAsset(a.getJSONObject(it)) } }
            RemoteRelease(rel.getString("tag_name"), pickApk(assets))
        }
    }

    /** Downloads an asset from its public URL (GitHub redirects to its file host, followed normally). */
    suspend fun download(asset: ReleaseAsset, dest: File, progress: (Int) -> Unit): Result<File> =
        withContext(Dispatchers.IO) {
            guarded {
                val c = open(asset.downloadUrl)
                c.throwIfError()
                val total = if (c.contentLengthLong > 0) c.contentLengthLong else asset.size
                c.inputStream.use { input -> dest.outputStream().use { out -> copy(input, out, total, progress) } }
                dest
            }
        }

    private fun copy(input: java.io.InputStream, out: java.io.OutputStream, total: Long, progress: (Int) -> Unit) {
        val buf = ByteArray(64 * 1024)
        var done = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            if (total > 0) progress((done * 100 / total).toInt())
        }
    }
}
