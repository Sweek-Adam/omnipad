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

/** Gyroscope card: gyro aim (rotation of the controller added to the right stick) and its sensitivity; applied live. */
@Composable
fun GyroAimRow() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var mode by remember { mutableIntStateOf(prefs.getInt(ConfigStore.GYRO_AIM_MODE, 0)) }
    var sensitivity by remember { mutableFloatStateOf(prefs.getInt(ConfigStore.GYRO_AIM_SENSITIVITY, 5).toFloat()) }
    val modeLabels = listOf(
        stringResource(R.string.gyro_aim_off),
        stringResource(R.string.gyro_aim_always),
        stringResource(R.string.gyro_aim_zl),
    )
    fun save() {
        prefs.edit().putInt(ConfigStore.GYRO_AIM_MODE, mode)
            .putInt(ConfigStore.GYRO_AIM_SENSITIVITY, sensitivity.toInt()).apply()
        BridgeForegroundService.update(context, ConfigStore.load(context))
    }
    Text(stringResource(R.string.gyro_aim_title), style = MaterialTheme.typography.bodyMedium)
    ChoiceChips(modeLabels.indices.toList(), mode, label = { modeLabels[it] }, onSelect = { mode = it; save() })
    Text(stringResource(R.string.gyro_aim_sensitivity, sensitivity.toInt()), style = MaterialTheme.typography.bodyMedium)
    Slider(
        value = sensitivity, onValueChange = { sensitivity = it.toInt().toFloat() }, onValueChangeFinished = { save() },
        valueRange = 1f..10f, steps = 8, enabled = mode != 0,
    )
    Text(
        stringResource(R.string.gyro_aim_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
