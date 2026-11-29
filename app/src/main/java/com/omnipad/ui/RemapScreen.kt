package com.omnipad.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnipad.R
import com.omnipad.RemapProfile
import com.omnipad.shell.Btn
import com.omnipad.shell.Remap

private val labels = mapOf(
    "A" to "A", "B" to "B", "X" to "X", "Y" to "Y", "L" to "L", "R" to "R", "ZL" to "ZL", "ZR" to "ZR",
    "MINUS" to "−", "PLUS" to "+", "HOME" to "Home", "CAPTURE" to "Capture",
    "UP" to "↑", "DOWN" to "↓", "LEFT" to "←", "RIGHT" to "→", "SL" to "SL", "SR" to "SR", "C" to "C",
)

@Composable
private fun label(bit: Int): String = if (bit == 0) stringResource(R.string.remap_none) else when (val n = Remap.NAMES[bit]) {
    "LS" -> stringResource(R.string.remap_btn_ls)
    "RS" -> stringResource(R.string.remap_btn_rs)
    else -> labels[n] ?: "?"
}

/** Edits one remap profile: target of each button, stick swap and Y inversions, name. */
@Composable
fun RemapScreen(profile: RemapProfile, onSave: (RemapProfile) -> Unit, onBack: () -> Unit) {
    val initial = remember(profile) { Remap.parse(profile.text) }
    var name by remember(profile) { mutableStateOf(profile.name) }
    val map = remember(profile) { mutableStateMapOf<Int, Int>().apply { putAll(initial.map) } }
    var swap by remember(profile) { mutableStateOf(initial.swapSticks) }
    var invL by remember(profile) { mutableStateOf(initial.invertLeftY) }
    var invR by remember(profile) { mutableStateOf(initial.invertRightY) }
    var picking by remember { mutableStateOf<Int?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    val dirty = name != profile.name || Remap(map.toMap(), swap, invL, invR).serialize() != initial.serialize()
    val back = { if (dirty) confirmLeave = true else onBack() }
    androidx.activity.compose.BackHandler(onBack = back)

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Surface(Modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 6.dp) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = back) {
                    Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("  " + stringResource(R.string.remap_back), style = MaterialTheme.typography.titleSmall)
                }
                Text(stringResource(R.string.remap_title), Modifier.padding(start = 16.dp).weight(1f), style = MaterialTheme.typography.titleLarge)
                Button(onClick = {
                    onSave(RemapProfile(name.ifBlank { profile.name }, Remap(map.toMap(), swap, invL, invR).serialize()))
                }) { Text(stringResource(R.string.remap_save)) }
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.remap_profile_name)) }, singleLine = true)
            Text(stringResource(R.string.remap_hint), style = MaterialTheme.typography.bodySmall)
            for (bit in Remap.NAMES.keys) {
                val target = map[bit] ?: bit
                Row(
                    Modifier.fillMaxWidth().clickable { picking = bit }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label(bit), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (target == bit) stringResource(R.string.remap_unchanged) else "→ ${label(target)}",
                        color = if (target == bit) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.remap_swap_sticks), Modifier.weight(1f)); Switch(swap, { swap = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.remap_invert_left), Modifier.weight(1f)); Switch(invL, { invL = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.remap_invert_right), Modifier.weight(1f)); Switch(invR, { invR = it })
            }
            OutlinedButton(onClick = { map.clear(); swap = false; invL = false; invR = false }) { Text(stringResource(R.string.remap_reset)) }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(androidx.compose.ui.res.stringResource(com.omnipad.R.string.remap_leave_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; onBack() }) {
                    Text(androidx.compose.ui.res.stringResource(com.omnipad.R.string.common_leave))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) {
                    Text(androidx.compose.ui.res.stringResource(com.omnipad.R.string.common_cancel))
                }
            },
        )
    }

    picking?.let { from ->
        AlertDialog(
            onDismissRequest = { picking = null },
            confirmButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.remap_close)) } },
            title = { Text(stringResource(R.string.remap_sends, label(from))) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val choices = listOf(from) + listOf(0) + Remap.NAMES.keys.filter { it != from }
                    for (to in choices) {
                        Text(
                            if (to == from) stringResource(R.string.remap_unchanged_choice, label(from)) else label(to),
                            Modifier.fillMaxWidth().clickable {
                                if (to == from) map.remove(from) else map[from] = to
                                picking = null
                            }.padding(vertical = 10.dp),
                        )
                    }
                }
            },
        )
    }
}
