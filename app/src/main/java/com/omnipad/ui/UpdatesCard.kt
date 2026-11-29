package com.omnipad.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.omnipad.BuildConfig
import com.omnipad.update.Installer
import com.omnipad.update.RemoteRelease
import com.omnipad.update.TokenStore
import com.omnipad.update.UpdateChecker
import com.omnipad.update.isNewer
import java.io.File
import kotlinx.coroutines.launch

private const val RELEASES_URL = "https://github.com/Sweek-Adam/omnipad/releases"

/** Content of the "Mises à jour" card. Checks automatically at most once a day when a token is saved. */
@Composable
fun UpdatesContent(context: Context) {
    val scope = rememberCoroutineScope()
    var hasToken by remember { mutableStateOf(TokenStore.has(context)) }
    var tokenInput by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var available by remember { mutableStateOf<RemoteRelease?>(null) }
    var progress by remember { mutableStateOf<Int?>(null) }
    val installMessage by Installer.message.collectAsState()
    val prefs = remember { context.getSharedPreferences("update", Context.MODE_PRIVATE) }

    fun check() {
        val token = TokenStore.load(context) ?: return
        status = "Vérification…"
        scope.launch {
            UpdateChecker.latest(token).onSuccess { r ->
                prefs.edit().putLong("lastCheck", System.currentTimeMillis()).apply()
                if (isNewer(r.tag, BuildConfig.VERSION_NAME)) {
                    available = r
                    status = if (r.asset == null) "Version ${r.tag} publiée, mais sans APK" else "Version ${r.tag} disponible"
                } else {
                    available = null
                    status = "À jour (${BuildConfig.VERSION_NAME})"
                }
            }.onFailure { status = it.message }
        }
    }

    LaunchedEffect(hasToken) {
        if (hasToken && System.currentTimeMillis() - prefs.getLong("lastCheck", 0) > 24 * 3600_000L) check()
    }

    Text("Version installée : ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
    if (!hasToken) {
        Text(
            "Le dépôt GitHub est privé : collez un jeton GitHub (lecture seule, ce dépôt uniquement) pour " +
                "vérifier et installer les mises à jour depuis l'app. Voir le manuel, section « Mises à jour ».",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = tokenInput, onValueChange = { tokenInput = it.trim() }, singleLine = true,
            label = { Text("Jeton GitHub") }, visualTransformation = PasswordVisualTransformation(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                TokenStore.save(context, tokenInput); tokenInput = ""; hasToken = true; check()
            }, enabled = tokenInput.length >= 20) { Text("Enregistrer") }
            OutlinedButton(onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Voir les releases") }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { check() }) { Text("Vérifier") }
            OutlinedButton(onClick = { TokenStore.clear(context); hasToken = false; status = null; available = null }) {
                Text("Supprimer le jeton")
            }
        }
    }
    status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    val asset = available?.asset
    if (asset != null && progress == null) {
        Button(onClick = {
            val token = TokenStore.load(context) ?: return@Button
            progress = 0
            scope.launch {
                val dest = File(context.cacheDir, "omnipad-update.apk")
                UpdateChecker.download(token, asset, dest) { progress = it }
                    .onSuccess { progress = null; Installer.install(context, it) }
                    .onFailure { progress = null; status = it.message }
            }
        }) { Text("Installer ${available?.tag}") }
    }
    progress?.let {
        Text("Téléchargement : $it %", style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(progress = { it / 100f })
    }
    installMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}
