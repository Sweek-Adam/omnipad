package com.omnipad.ui.emulators

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.omnipad.BridgeForegroundService
import com.omnipad.R
import com.omnipad.emu.ApkSource
import com.omnipad.emu.EMULATORS
import com.omnipad.emu.EmuInstaller
import com.omnipad.emu.EmuState
import com.omnipad.emu.Emulator
import com.omnipad.emu.Price
import com.omnipad.emu.PrepareResult
import com.omnipad.emu.Role
import com.omnipad.emu.WriteOptions
import com.omnipad.emu.installedCatalogPackages
import com.omnipad.emu.installedPackage
import com.omnipad.emu.prepare
import com.omnipad.emu.restore
import com.omnipad.ui.AppIcon
import com.omnipad.ui.GroupLabel
import com.omnipad.ui.Hint
import com.omnipad.ui.LineIcon
import com.omnipad.ui.LineIconView
import com.omnipad.ui.SurfaceCard
import com.omnipad.ui.TabHeader
import com.omnipad.ui.ToggleRow
import com.omnipad.ui.appIcon
import com.omnipad.ui.parsePlayers
import com.omnipad.update.ReleaseAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Émulateurs" tab: free and paid emulators, install, prepare each player's controller, restore. */
@Composable
fun EmulatorsScreen(scroll: ScrollState, padding: PaddingValues) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val running by BridgeForegroundService.running.collectAsState()
    val playersJson by BridgeForegroundService.players.collectAsState()
    val progress by EmuInstaller.progress.collectAsState()
    val state = remember { EmuState(context) }
    // Bumped on resume (an install finished, an emulator was opened) and after each action.
    var version by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) version++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val installed by produceState(emptySet<String>(), version) {
        value = withContext(Dispatchers.IO) { installedCatalogPackages(context) }
    }
    var confirmInstall by remember { mutableStateOf<Pair<Emulator, ReleaseAsset>?>(null) }
    // The emulator to close, and whether the confirmed action is a restore (else a prepare).
    var confirmClose by remember { mutableStateOf<Emulator?>(null) }
    var closeForRestore by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }

    fun doPrepare(e: Emulator, allowStop: Boolean) {
        val pkg = installedPackage(installed, e) ?: return
        val b = BridgeForegroundService.emulatorBridge()
        if (b == null) { toast(context, context.getString(R.string.emu_start_omnipad)); return }
        busy = e.id
        scope.launch {
            val r = withContext(Dispatchers.IO) { prepare(b, e, pkg, state, WriteOptions(state.wiiToo()), allowStop) }
            busy = null
            version++
            when (r) {
                is PrepareResult.Done -> Unit
                PrepareResult.EmulatorOpen -> { closeForRestore = false; confirmClose = e }
                PrepareResult.NeverLaunched -> toast(context, context.getString(R.string.emu_never_launched, e.name))
                PrepareResult.NotRunning -> toast(context, context.getString(R.string.emu_start_omnipad))
                PrepareResult.ReadFailed -> toast(context, context.getString(R.string.emu_read_failed, e.name))
                PrepareResult.WriteFailed, PrepareResult.Unsupported -> toast(context, context.getString(R.string.emu_write_failed, e.name))
            }
        }
    }

    fun doRestore(e: Emulator, allowStop: Boolean) {
        val pkg = installedPackage(installed, e) ?: return
        val b = BridgeForegroundService.emulatorBridge()
        if (b == null) { toast(context, context.getString(R.string.emu_start_omnipad)); return }
        scope.launch {
            // Never closes a running emulator without asking: a game in progress would be lost.
            val r = withContext(Dispatchers.IO) { restore(b, e, pkg, state, allowStop) }
            version++
            when (r) {
                is PrepareResult.Done -> toast(context, context.getString(R.string.emu_restored, e.name))
                PrepareResult.EmulatorOpen -> { closeForRestore = true; confirmClose = e }
                else -> toast(context, context.getString(R.string.emu_write_failed, e.name))
            }
        }
    }

    fun askInstall(e: Emulator) {
        busy = e.id
        scope.launch {
            val asset = EmuInstaller.resolve(e)
            busy = null
            asset.onSuccess { confirmInstall = e to it }
                .onFailure { toast(context, context.getString(R.string.emu_download_failed, it.message ?: "")) }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val players = remember(playersJson) { parsePlayers(playersJson) }
        TabHeader(
            stringResource(R.string.tab_emulators),
            if (!running || players.isEmpty()) stringResource(R.string.emu_start_omnipad)
            else players.joinToString(" · ") {
                context.getString(R.string.test_player, it.slot) + " " + com.omnipad.ui.playerTitle(context, it, it.clones(context))
            },
        )
        Hint(stringResource(R.string.emu_intro))
        for (price in Price.entries) {
            val list = EMULATORS.filter { it.price == price }.sortedBy { if (installedPackage(installed, it) != null) 0 else 1 }
            GroupLabel(stringResource(if (price == Price.FREE) R.string.emu_free else R.string.emu_paid))
            SurfaceCard {
                list.forEachIndexed { i, e ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    EmulatorCard(
                        e, installedPackage(installed, e), state, version, busy == e.id, progress,
                        onPrepare = { doPrepare(e, allowStop = false) },
                        onRestore = { doRestore(e, allowStop = false) },
                        onInstall = { askInstall(e) },
                        onWii = { state.setWiiToo(it); version++ },
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    confirmInstall?.let { (e, asset) ->
        val source = stringResource(if (e.source is ApkSource.ReleaseApi) R.string.emu_source_github else R.string.emu_source_site)
        val size = if (asset.size > 0) stringResource(R.string.emu_size_mb, (asset.size / 1_000_000).toInt().coerceAtLeast(1))
        else stringResource(R.string.emu_size_unknown)
        AlertDialog(
            onDismissRequest = { confirmInstall = null },
            title = { Text(stringResource(R.string.emu_install_title, e.name)) },
            text = { Text(stringResource(R.string.emu_install_text, source, size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmInstall = null
                    scope.launch { EmuInstaller.install(context, e, asset) }
                }) { Text(stringResource(R.string.emu_install)) }
            },
            dismissButton = { TextButton(onClick = { confirmInstall = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
    confirmClose?.let { e ->
        AlertDialog(
            onDismissRequest = { confirmClose = null },
            title = { Text(stringResource(if (closeForRestore) R.string.emu_close_restore_title else R.string.emu_close_title, e.name)) },
            text = { Text(stringResource(R.string.emu_close_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClose = null
                    if (closeForRestore) doRestore(e, allowStop = true) else doPrepare(e, allowStop = true)
                }) { Text(stringResource(if (closeForRestore) R.string.emu_close_restore_confirm else R.string.emu_close_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmClose = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@Composable
private fun EmulatorCard(
    e: Emulator,
    pkg: String?,
    state: EmuState,
    version: Int,
    busy: Boolean,
    progress: EmuInstaller.Progress?,
    onPrepare: () -> Unit,
    onRestore: () -> Unit,
    onInstall: () -> Unit,
    onWii: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, pkg) { value = pkg?.let { withContext(Dispatchers.IO) { appIcon(context, it) } } }
    @Suppress("UNUSED_VARIABLE") val v = version // read the state again after actions
    val prepared = e.id in state.prepared()
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) AppIcon(icon)
            else Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                LineIconView(LineIcon.CARTRIDGE, MaterialTheme.colorScheme.primary, size = 26.dp)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(e.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(e.consoles) + " · " +
                        if (e.maxPlayers == 1) stringResource(R.string.emu_one_player) else stringResource(R.string.emu_max_players, e.maxPlayers),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (pkg != null) {
            val players = state.players(e.id)
            Hint(
                when {
                    e.role == Role.AUTO -> stringResource(R.string.emu_status_auto)
                    e.role == Role.SINGLE -> stringResource(R.string.emu_status_single)
                    !e.enabled -> stringResource(R.string.emu_status_soon)
                    e.id in state.pending() -> stringResource(R.string.emu_status_pending)
                    prepared && players == 1 -> stringResource(R.string.emu_status_ready_one)
                    prepared -> stringResource(R.string.emu_status_ready, players)
                    else -> stringResource(R.string.emu_status_todo)
                },
            )
            if (e.role == Role.CONFIGURE && e.enabled) {
                if (e.id == "dolphin") ToggleRow(stringResource(R.string.emu_wii_too), state.wiiToo(), !busy) { onWii(it) }
                Button(onClick = onPrepare, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.emu_prepare))
                }
                if (prepared) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { launch(context, pkg) }) { Text(stringResource(R.string.emu_open)) }
                        TextButton(onClick = onRestore) { Text(stringResource(R.string.emu_restore)) }
                    }
                    if (e.id == "dolphin") Hint(stringResource(R.string.emu_game_settings_hint))
                } else TextButton(onClick = { launch(context, pkg) }) { Text(stringResource(R.string.emu_open)) }
            } else TextButton(onClick = { launch(context, pkg) }) { Text(stringResource(R.string.emu_open)) }
        } else {
            val mine = when (progress) {
                is EmuInstaller.Progress.Downloading -> progress.id == e.id
                is EmuInstaller.Progress.Asking -> progress.id == e.id
                is EmuInstaller.Progress.Failed -> progress.id == e.id
                null -> false
            }
            when {
                mine && progress is EmuInstaller.Progress.Downloading -> {
                    Hint(stringResource(R.string.emu_downloading, progress.percent))
                    LinearProgressIndicator(progress = { progress.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
                mine && progress is EmuInstaller.Progress.Asking -> Hint(stringResource(R.string.emu_asking))
                else -> {
                    if (mine && progress is EmuInstaller.Progress.Failed) {
                        Text(
                            if (progress.signature) stringResource(R.string.emu_signature_mismatch)
                            else stringResource(R.string.emu_download_failed, progress.detail),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (busy) Hint(stringResource(R.string.emu_checking))
                    val store = e.source as? ApkSource.PlayStore
                    OutlinedButton(
                        onClick = { if (store != null) openStore(context, store.pkg) else onInstall() },
                        enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(stringResource(if (store != null) R.string.emu_play_store else R.string.emu_install)) }
                }
            }
        }
    }
}

private fun launch(context: Context, pkg: String) {
    context.packageManager.getLaunchIntentForPackage(pkg)?.let { runCatching { context.startActivity(it) } }
}

private fun openStore(context: Context, pkg: String) {
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(market) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
