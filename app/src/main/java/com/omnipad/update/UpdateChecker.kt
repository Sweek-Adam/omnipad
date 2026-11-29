package com.omnipad.update

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import android.content.Context
import androidx.annotation.StringRes
import com.omnipad.R

data class RemoteRelease(val tag: String, val asset: ReleaseAsset?)

/**
 * Update failure. [message] is a technical (English) text for logs; the UI shows [userMessage],
 * translated through string resources. [causeRes] (0 = none) translates the network [cause], with [code] as argument.
 */
sealed class UpdateError(message: String) : Exception(message) {
    class TokenRejected : UpdateError("token rejected by GitHub")
    class Network(val detail: String, @StringRes val causeRes: Int = 0, val code: Int = 0) : UpdateError("no connection to GitHub ($detail)")
    class NoRelease : UpdateError("no published release")

    fun userMessage(context: Context): String = when (this) {
        is TokenRejected -> context.getString(R.string.error_token_rejected)
        is NoRelease -> context.getString(R.string.error_no_release)
        is Network -> context.getString(
            R.string.error_network,
            if (causeRes != 0) context.getString(causeRes, code) else detail,
        )
    }
}

/**
 * HTTP status → error. Only a 401/403/404 from api.github.com (not rate-limited) means the token is refused;
 * a rate limit, a 429 or an error from the download host is a network problem.
 */
fun httpError(code: Int, fromApi: Boolean, rateLimited: Boolean): UpdateError? = when {
    code in 200..299 -> null
    fromApi && !rateLimited && (code == 401 || code == 403 || code == 404) -> UpdateError.TokenRejected()
    code == 403 || code == 429 -> if (rateLimited || code == 429) UpdateError.Network("rate limited", R.string.error_cause_rate_limited)
    else UpdateError.Network("access denied ($code)", R.string.error_cause_access_denied, code)
    else -> UpdateError.Network("HTTP $code")
}

/** GitHub releases of the private repository, read with the user's fine-grained token. */
object UpdateChecker {
    private const val API = "https://api.github.com/repos/Sweek-Adam/omnipad"

    private fun open(url: String, token: String?, accept: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }

    private fun HttpURLConnection.rateLimited() = getHeaderField("X-RateLimit-Remaining") == "0"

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

    /** Latest non-draft release (pre-releases included: /releases/latest would skip them). */
    suspend fun latest(token: String): Result<RemoteRelease> = withContext(Dispatchers.IO) {
        guarded {
            val c = open("$API/releases?per_page=10", token, "application/vnd.github+json")
            httpError(c.responseCode, fromApi = true, rateLimited = c.rateLimited())?.let { throw it }
            val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            val rel = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { !it.optBoolean("draft") }
                ?: throw UpdateError.NoRelease()
            val assets = rel.getJSONArray("assets").let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }
                    .map { ReleaseAsset(it.getLong("id"), it.getString("name"), it.optLong("size")) }
            }
            RemoteRelease(rel.getString("tag_name"), pickApk(assets))
        }
    }

    /**
     * Downloads an asset. GitHub answers with a redirect to a pre-signed URL, which is followed
     * without the Authorization header (the token is only ever sent to api.github.com).
     */
    suspend fun download(token: String, asset: ReleaseAsset, dest: File, progress: (Int) -> Unit): Result<File> =
        withContext(Dispatchers.IO) {
            guarded {
                var c = open("$API/releases/assets/${asset.id}", token, "application/octet-stream")
                var code = c.responseCode
                var fromApi = true
                if (code in 300..399) {
                    val location = c.getHeaderField("Location") ?: throw UpdateError.Network("empty redirect", R.string.error_cause_empty_redirect)
                    c.disconnect()
                    c = open(location, null, "application/octet-stream")
                    code = c.responseCode
                    fromApi = false
                }
                httpError(code, fromApi, c.rateLimited())?.let { throw it }
                val total = if (c.contentLengthLong > 0) c.contentLengthLong else asset.size
                c.inputStream.use { input ->
                    dest.outputStream().use { out ->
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
                dest
            }
        }
}
