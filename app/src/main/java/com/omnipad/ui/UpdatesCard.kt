package com.omnipad.ui

import android.content.Context
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.omnipad.BuildConfig
import com.omnipad.R
import com.omnipad.update.Installer
import com.omnipad.update.UpdateManager

/** Content of the "Updates" card; the state lives in [UpdateManager] so it survives folding / rotation. */
@Composable
fun UpdatesContent(context: Context) {
    val status by UpdateManager.status.collectAsState()
    val available by UpdateManager.available.collectAsState()
    val progress by UpdateManager.progress.collectAsState()
    val installMessage by Installer.message.collectAsState()

    Text(stringResource(R.string.updates_installed_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
    Button(onClick = { UpdateManager.check(context) }) { Text(stringResource(R.string.updates_check)) }
    status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (available?.asset != null && progress == null) {
        Button(onClick = { UpdateManager.downloadAndInstall(context) }) { Text(stringResource(R.string.updates_install, available?.tag ?: "")) }
    }
    progress?.let {
        Text(stringResource(R.string.updates_downloading, it), style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(progress = { it / 100f })
    }
    installMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}
