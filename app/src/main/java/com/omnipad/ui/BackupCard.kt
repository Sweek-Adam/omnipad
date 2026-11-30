package com.omnipad.ui

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omnipad.BACKUP_PREFS
import com.omnipad.BridgeForegroundService
import com.omnipad.ConfigStore
import com.omnipad.R
import com.omnipad.backupFromJson
import com.omnipad.backupImportError
import com.omnipad.backupToJson

/** "Backup" card: every setting to / from a JSON file chosen with Android's file picker. [onImported] refreshes the UI. */
@Composable
fun BackupCard(onImported: () -> Unit) {
    val context = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) toast(context, exportSettings(context, uri))
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // File read and preferences commit on a worker thread; the UI refresh and the toast back on the main
            // thread. Not a composition scope: leaving the page mid-import must not skip the refresh after a commit.
            val main = Handler(Looper.getMainLooper())
            Thread {
                val error = importSettings(context, uri)
                main.post {
                    if (error == null) onImported()
                    toast(context, error ?: context.getString(R.string.backup_imported))
                }
            }.start()
        }
    }
    CollapsibleCard("card_backup", stringResource(R.string.card_backup_title), summary = stringResource(R.string.card_backup_summary)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { export.launch(context.getString(R.string.backup_file_name)) }) {
                Text(stringResource(R.string.card_backup_export))
            }
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) {
                Text(stringResource(R.string.card_backup_import))
            }
        }
        Text(
            stringResource(R.string.card_backup_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun toast(context: Context, message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

/** Writes the backup to [uri]; returns the message to show. */
private fun exportSettings(context: Context, uri: Uri): String = runCatching {
    val prefs = BACKUP_PREFS.associateWith { context.getSharedPreferences(it, Context.MODE_PRIVATE).all }
    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(backupToJson(prefs).toByteArray()) }
}.fold(
    { context.getString(R.string.backup_exported) },
    { context.getString(R.string.backup_export_failed, it.message ?: it.javaClass.simpleName) },
)

/**
 * Reads the backup at [uri] and, only if it is entirely valid, replaces the saved preferences with it and applies
 * them to a running bridge (settings and touch layouts). Returns the error to show, null on success. Worker thread.
 */
private fun importSettings(context: Context, uri: Uri): String? {
    val text = runCatching {
        context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
    }.getOrElse { return context.getString(R.string.backup_read_failed, it.message ?: it.javaClass.simpleName) }
    val current = BACKUP_PREFS.associateWith { context.getSharedPreferences(it, Context.MODE_PRIVATE).all }
    val prefs = backupFromJson(text).getOrNull()?.filterKeys { it in BACKUP_PREFS }
        ?: return context.getString(R.string.backup_import_invalid)
    backupImportError(prefs, current)?.let { refusal ->
        return refusal.key?.let { context.getString(R.string.backup_import_bad_value, it) }
            ?: context.getString(R.string.backup_import_invalid)
    }
    for ((file, values) in prefs) {
        val edit = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit().clear()
        for ((k, v) in values) when (v) {
            is Int -> edit.putInt(k, v)
            is Long -> edit.putLong(k, v)
            is Float -> edit.putFloat(k, v)
            is Boolean -> edit.putBoolean(k, v)
            is String -> edit.putString(k, v)
        }
        if (!edit.commit()) return context.getString(R.string.backup_write_failed)
    }
    BridgeForegroundService.update(context, ConfigStore.load(context))
    // The imported rules and layouts decide which touch layouts the running shell applies.
    BridgeForegroundService.pushTouchLayouts(context)
    return null
}
