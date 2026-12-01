package com.omnipad.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import com.omnipad.R
import com.omnipad.RemapStore
import com.omnipad.SharedItem
import com.omnipad.decodeShare
import com.omnipad.encodeShare
import com.omnipad.profileName
import com.omnipad.shareFileName

/** Writes [item] to a file in the cache and opens Android's share sheet with it. */
fun shareItem(context: Context, item: SharedItem) {
    runCatching {
        val (kind, name) = when (item) {
            is SharedItem.RemapShare -> "remap" to item.name
            is SharedItem.TouchShare -> "touch" to item.pkg
        }
        val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
        val file = java.io.File(dir, shareFileName(kind, name))
        file.writeText(encodeShare(item))
        val uri = FileProvider.getUriForFile(context, context.packageName + ".share", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_chooser)))
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.share_failed, it.message ?: it.javaClass.simpleName), Toast.LENGTH_LONG).show()
    }
}

/** Largest shared file read (a profile or a layout is well under 1 KB). */
private const val MAX_SHARE_BYTES = 64 * 1024

/**
 * Imports the shared file at [uri] (a button profile or a touch layout, whichever it is): read on a worker thread,
 * saved and announced on the main thread; [onDone] then refreshes the page.
 */
fun importShared(context: Context, uri: Uri, onDone: () -> Unit) {
    val main = Handler(Looper.getMainLooper())
    Thread {
        val item = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                val bytes = input.readNBytes(MAX_SHARE_BYTES + 1)
                if (bytes.size > MAX_SHARE_BYTES) null else decodeShare(bytes.toString(Charsets.UTF_8))
            }
        }.getOrNull()
        main.post {
            val message = when (item) {
                null -> context.getString(R.string.share_import_invalid)
                is SharedItem.RemapShare -> {
                    val list = RemapStore.profiles(context)
                    val name = profileName(item.name, list.map { it.name }, current = null)
                    RemapStore.saveProfiles(context, list + com.omnipad.RemapProfile(name, item.text))
                    context.getString(R.string.share_imported_remap, name)
                }
                is SharedItem.TouchShare -> {
                    TouchLayoutStore.save(context, item.pkg, item.layout)
                    context.getString(R.string.share_imported_touch, appLabel(context, item.pkg))
                }
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            onDone()
        }
    }.start()
}

/** File types offered by the Import picker (shared files may come back with a generic type). */
val SHARE_MIME_TYPES = arrayOf("application/json", "text/*", "application/octet-stream")
