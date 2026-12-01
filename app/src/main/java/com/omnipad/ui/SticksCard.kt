package com.omnipad.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.omnipad.BridgeForegroundService
import com.omnipad.ConfigStore
import com.omnipad.R
import com.omnipad.shell.StickShapeSetting
import com.omnipad.shell.StickShapes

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
        ModelShapes(StickShapeSetting(deadzone.toInt(), curve), curveLabels)
    }
}

/**
 * "Setting for this model": the models of the connected controllers and those that already have a setting
 * (calibration types: per model, per device for other controllers); each can get its own dead zone and curve.
 */
@Composable
private fun ModelShapes(global: StickShapeSetting, curveLabels: List<String>) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var shapes by remember { mutableStateOf(StickShapes.parse(prefs.getString(ConfigStore.STICK_SHAPES, "") ?: "")) }
    val playersJson by com.omnipad.BridgeForegroundService.players.collectAsState()
    // Calibration type → the controller's own name, for the connected ones ("DualSense Wireless Controller").
    val connected = remember(playersJson) {
        parsePlayers(playersJson).flatMap { p -> p.types.map { (key, type) -> type to p.names[key] } }
            .groupBy({ it.first }, { it.second }).mapValues { (_, n) -> n.firstOrNull { !it.isNullOrBlank() } }
    }
    val models = (connected.keys + shapes.shapes.keys).distinct().sorted()
    var selected by remember { mutableStateOf<String?>(null) }
    val model = selected?.takeIf { it in models } ?: models.firstOrNull()
    fun save(next: StickShapes) {
        shapes = next
        prefs.edit().putString(ConfigStore.STICK_SHAPES, next.serialize()).apply()
        BridgeForegroundService.update(context, ConfigStore.load(context))
    }
    Text(stringResource(R.string.card_sticks_model_title), style = MaterialTheme.typography.titleSmall)
    Hint(stringResource(R.string.card_sticks_model_hint))
    if (model == null) {
        Hint(stringResource(R.string.card_sticks_model_none))
        return
    }
    ChoiceChips(models, model, label = { connected[it] ?: calibrationTypeLabel(context, it) }, onSelect = { selected = it })
    val own = shapes.shapes[model]
    ToggleRow(stringResource(R.string.card_sticks_model_own), own != null, true) { on ->
        // Keep its name, so the model is still recognisable once disconnected.
        if (on) connected[model]?.let { CalibrationPrefs.saveLabel(context, model, it) }
        save(shapes.with(model, if (on) global else null))
    }
    if (own != null) {
        var dz by remember(model, own) { mutableFloatStateOf(own.deadzonePct.toFloat()) }
        Text(stringResource(R.string.card_sticks_deadzone, dz.toInt()), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = dz, onValueChange = { dz = it.toInt().toFloat() },
            onValueChangeFinished = { save(shapes.with(model, own.copy(deadzonePct = dz.toInt()))) },
            valueRange = 0f..30f, steps = 29,
        )
        Text(stringResource(R.string.card_sticks_curve), style = MaterialTheme.typography.bodyMedium)
        ChoiceChips(curveLabels.indices.toList(), own.curve, label = { curveLabels[it] }, onSelect = {
            save(shapes.with(model, own.copy(curve = it)))
        })
    }
}
