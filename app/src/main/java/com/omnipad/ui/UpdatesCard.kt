package com.omnipad.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.omnipad.BuildConfig
import com.omnipad.update.Installer
import com.omnipad.update.TokenStore
import com.omnipad.update.UpdateManager

private const val RELEASES_URL = "https://github.com/Sweek-Adam/omnipad/releases"

/** Content of the "Mises à jour" card; the state lives in [UpdateManager] so it survives folding / rotation. */
@Composable
fun UpdatesContent(context: Context) {
    var hasToken by remember { mutableStateOf(TokenStore.has(context)) }
    var tokenInput by remember { mutableStateOf("") }
    val status by UpdateManager.status.collectAsState()
    val available by UpdateManager.available.collectAsState()
    val progress by UpdateManager.progress.collectAsState()
    val rejected by UpdateManager.tokenRejected.collectAsState()
    val installMessage by Installer.message.collectAsState()

    Text("Version installée : ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
    if (!hasToken || rejected) {
        Text(
            if (rejected) "GitHub refuse ce jeton : collez-en un nouveau."
            else "Le dépôt GitHub est privé : collez un jeton GitHub (lecture seule, ce dépôt uniquement) pour " +
                "vérifier et installer les mises à jour depuis l'app. Voir le manuel, section « Mises à jour ».",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = tokenInput, onValueChange = { tokenInput = it.trim() }, singleLine = true,
            label = { Text(if (rejected) "Nouveau jeton GitHub" else "Jeton GitHub") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                runCatching { TokenStore.save(context, tokenInput) }
                tokenInput = ""
                hasToken = TokenStore.has(context)
                UpdateManager.check(context)
            }, enabled = tokenInput.length >= 20) { Text("Enregistrer") }
            OutlinedButton(onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Voir les releases") }
        }
    }
    if (hasToken) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { UpdateManager.check(context) }) { Text("Vérifier") }
            OutlinedButton(onClick = { UpdateManager.forgetToken(context); hasToken = false }) { Text("Supprimer le jeton") }
        }
    }
    status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (available?.asset != null && progress == null) {
        Button(onClick = { UpdateManager.downloadAndInstall(context) }) { Text("Installer ${available?.tag}") }
    }
    progress?.let {
        Text("Téléchargement : $it %", style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(progress = { it / 100f })
    }
    installMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}
