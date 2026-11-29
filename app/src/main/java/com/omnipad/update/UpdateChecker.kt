package com.omnipad.update

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class RemoteRelease(val tag: String, val asset: ReleaseAsset?)

sealed class UpdateError(message: String) : Exception(message) {
    class TokenRejected : UpdateError("Jeton refusé par GitHub : vérifiez-le ou remplacez-le")
    class Network(cause: String) : UpdateError("Pas de connexion à GitHub ($cause)")
    class NoRelease : UpdateError("Aucune version publiée")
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

    /** Latest non-draft release (pre-releases included: /releases/latest would skip them). */
    suspend fun latest(token: String): Result<RemoteRelease> = withContext(Dispatchers.IO) {
        runCatching {
            val c = open("$API/releases?per_page=10", token, "application/vnd.github+json")
            val code = try { c.responseCode } catch (e: IOException) { throw UpdateError.Network(e.message ?: "erreur") }
            if (code == 401 || code == 403 || code == 404) throw UpdateError.TokenRejected()
            if (code !in 200..299) throw UpdateError.Network("HTTP $code")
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
            runCatching {
                var c = open("$API/releases/assets/${asset.id}", token, "application/octet-stream")
                var code = c.responseCode
                if (code in 300..399) {
                    val location = c.getHeaderField("Location") ?: throw UpdateError.Network("redirection vide")
                    c.disconnect()
                    c = open(location, null, "application/octet-stream")
                    code = c.responseCode
                }
                if (code == 401 || code == 403 || code == 404) throw UpdateError.TokenRejected()
                if (code !in 200..299) throw UpdateError.Network("HTTP $code")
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
