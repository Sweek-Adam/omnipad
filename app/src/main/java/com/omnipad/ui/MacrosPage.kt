package com.omnipad.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omnipad.BridgeForegroundService
import com.omnipad.ConfigStore
import com.omnipad.R
import com.omnipad.shell.Btn
import com.omnipad.shell.MACRO_MAX_MS
import com.omnipad.shell.MAX_MACROS
import com.omnipad.shell.Macro
import com.omnipad.shell.MacroStep
import com.omnipad.shell.cleanMacroName
import com.omnipad.shell.decodeMacroSteps
import com.omnipad.shell.decodeMacros
import com.omnipad.shell.encodeMacros
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Buttons a macro can be started with. */
private val MACRO_TRIGGERS = listOf(
    Btn.A, Btn.B, Btn.X, Btn.Y, Btn.L, Btn.R, Btn.ZL, Btn.ZR, Btn.LS, Btn.RS, Btn.MINUS, Btn.PLUS,
)

/** Saved macros ("settings" preferences), pushed to a running bridge after each change. */
private fun loadMacros(context: Context): List<Macro> =
    decodeMacros(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(ConfigStore.MACROS, "") ?: "")

private fun saveMacros(context: Context, list: List<Macro>) {
    context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString(ConfigStore.MACROS, encodeMacros(list)).apply()
    BridgeForegroundService.update(context, ConfigStore.load(context))
}

/** "1.2 s" in the user's language. */
@Composable
private fun seconds(ms: Long): String =
    stringResource(R.string.macro_seconds, String.format(LocalContext.current.resources.configuration.locales[0], "%.1f", ms / 1000.0))

/** Macros page: the saved macros and the recorder for a new one. */
@Composable
fun MacrosPage() {
    val context = LocalContext.current
    var macros by remember { mutableStateOf(loadMacros(context)) }
    var editing by remember { mutableStateOf(false) }
    SurfaceCard {
        Hint(stringResource(R.string.macro_hint))
        if (macros.isEmpty()) Text(stringResource(R.string.macro_none), style = MaterialTheme.typography.bodyMedium)
        for ((i, m) in macros.withIndex()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = MaterialTheme.typography.titleSmall)
                    Hint(stringResource(R.string.macro_line, m.player, Btn.describe(m.trigger), seconds(m.durationMs)))
                }
                TextButton(onClick = {
                    macros = macros.filterIndexed { j, _ -> j != i }
                    saveMacros(context, macros)
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.macro_delete)) }
            }
        }
        if (!editing) {
            if (macros.size < MAX_MACROS) {
                FilledTonalButton(onClick = { editing = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.macro_new))
                }
            } else {
                Hint(stringResource(R.string.macro_full, MAX_MACROS))
            }
        }
    }
    if (editing) {
        MacroEditor(macros, onCancel = { editing = false }) { m ->
            macros = macros + m
            saveMacros(context, macros)
            editing = false
        }
    }
}

/** A new macro: name, player, trigger, then the recording (the pads send nothing to Android meanwhile). */
@Composable
private fun MacroEditor(existing: List<Macro>, onCancel: () -> Unit, onSave: (Macro) -> Unit) {
    val running by BridgeForegroundService.running.collectAsState()
    val scope = rememberCoroutineScope()
    val defaultName = stringResource(R.string.macro_default_name, existing.size + 1)
    var name by remember { mutableStateOf(defaultName) }
    var player by remember { mutableIntStateOf(1) }
    var trigger by remember { mutableIntStateOf(Btn.R) }
    var recording by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableStateOf(0L) }
    var steps by remember { mutableStateOf<List<MacroStep>?>(null) }
    var failed by remember { mutableStateOf(false) }

    var stopping by remember { mutableStateOf(false) }
    // Not in the timer's coroutine: that one ends as soon as recording turns false.
    fun stop() {
        if (!recording || stopping) return
        stopping = true
        scope.launch {
            val text = withContext(Dispatchers.IO) { BridgeForegroundService.stopMacroRecording() }
            BridgeForegroundService.setTestMode(false)
            steps = decodeMacroSteps(text) ?: emptyList()
            recording = false
            stopping = false
        }
    }
    // Leaving the page while recording: the recording is dropped and the pads speak to Android again.
    DisposableEffect(Unit) {
        onDispose {
            if (recording) {
                Thread { BridgeForegroundService.stopMacroRecording() }.start()
                BridgeForegroundService.setTestMode(false)
            }
        }
    }
    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        val start = System.currentTimeMillis()
        while (recording) {
            elapsedMs = System.currentTimeMillis() - start
            if (elapsedMs >= MACRO_MAX_MS) stop()
            delay(100)
        }
    }
    val clash = existing.any { it.player == player && it.trigger == trigger }
    SurfaceCard {
        Text(stringResource(R.string.macro_new), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, singleLine = true,
            label = { Text(stringResource(R.string.macro_name)) },
        )
        Text(stringResource(R.string.macro_player), style = MaterialTheme.typography.bodyMedium)
        ChoiceChips((1..4).toList(), player, label = { stringResource(R.string.test_player, it) }, onSelect = { player = it })
        Text(stringResource(R.string.macro_trigger), style = MaterialTheme.typography.bodyMedium)
        ChoiceChips(MACRO_TRIGGERS, trigger, label = { Btn.describe(it) }, onSelect = { trigger = it })
        if (clash) Hint(stringResource(R.string.macro_trigger_used))
        if (!running) Hint(stringResource(R.string.macro_need_running))
        if (failed) Hint(stringResource(R.string.macro_no_player))
        if (recording) {
            Text(
                stringResource(R.string.macro_recording, seconds((MACRO_MAX_MS - elapsedMs).coerceAtLeast(0))),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            )
            Button(onClick = { stop() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.macro_stop))
            }
        } else {
            steps?.let { s ->
                Text(
                    if (s.isEmpty()) stringResource(R.string.macro_empty)
                    else stringResource(R.string.macro_recorded, s.size, seconds(s.last().t)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    failed = false
                    steps = null
                    scope.launch {
                        BridgeForegroundService.setTestMode(true)
                        val ok = withContext(Dispatchers.IO) { BridgeForegroundService.startMacroRecording(player) }
                        if (ok) { elapsedMs = 0; recording = true } else { failed = true; BridgeForegroundService.setTestMode(false) }
                    }
                }, enabled = running, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.macro_record))
                }
                Button(
                    onClick = { onSave(Macro(cleanMacroName(name).ifBlank { defaultName }, trigger, player, steps.orEmpty())) },
                    enabled = !steps.isNullOrEmpty() && !clash,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.macro_save)) }
                TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.macro_cancel)) }
            }
        }
    }
}
