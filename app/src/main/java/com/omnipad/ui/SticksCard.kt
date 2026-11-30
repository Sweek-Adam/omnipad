package com.omnipad.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.omnipad.BridgeForegroundService
import com.omnipad.ConfigStore
import com.omnipad.R

/** "Sticks" card: dead zone and response curve of the sticks sent to games (not the pointer); applied live. */
@Composable
fun SticksCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var deadzone by remember { mutableFloatStateOf(prefs.getInt(ConfigStore.STICK_DEADZONE, 8).toFloat()) }
    var curve by remember { mutableIntStateOf(prefs.getInt(ConfigStore.STICK_CURVE, 0)) }
    val curveLabels = listOf(
        stringResource(R.string.card_sticks_curve_linear),
        stringResource(R.string.card_sticks_curve_soft),
        stringResource(R.string.card_sticks_curve_strong),
    )
    fun save() {
        prefs.edit().putInt(ConfigStore.STICK_DEADZONE, deadzone.toInt()).putInt(ConfigStore.STICK_CURVE, curve).apply()
        BridgeForegroundService.update(context, ConfigStore.load(context))
    }
    CollapsibleCard(
        "card_sticks", stringResource(R.string.card_sticks_title),
        summary = stringResource(R.string.card_sticks_summary, deadzone.toInt(), curveLabels.getOrElse(curve) { curveLabels[0] }),
    ) {
        Text(stringResource(R.string.card_sticks_deadzone, deadzone.toInt()), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = deadzone, onValueChange = { deadzone = it.toInt().toFloat() }, onValueChangeFinished = { save() },
            valueRange = 0f..30f, steps = 29,
        )
        Text(stringResource(R.string.card_sticks_curve), style = MaterialTheme.typography.bodyMedium)
        ChoiceChips(curveLabels.indices.toList(), curve, label = { curveLabels[it] }, onSelect = { curve = it; save() })
        Text(
            stringResource(R.string.card_sticks_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
