package com.omnipad.ui

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.omnipad.R

/** One line: which controller types have a saved gyroscope / stick calibration. */
fun calibrationSummary(context: Context): String {
    fun labels(types: Collection<String>) =
        types.distinct().sorted().joinToString(", ") { calibrationTypeLabel(context, it) }
            .ifEmpty { context.getString(R.string.card_calib_none) }
    val gyro = CalibrationPrefs.motionAxes(context).maps.keys
    val sticks = CalibrationPrefs.stickCals(context).cals.keys.map { it.substringBefore('.') }
    return context.getString(R.string.card_calib_summary, labels(gyro), labels(sticks))
}

/** "Calibrations" card: opens the assistants (bridge running only) and resets the saved calibrations. */
@Composable
fun CalibrationsCard(running: Boolean, onCalibrate: (CalibrationMode) -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val summary = remember(version) { calibrationSummary(context) }
    CollapsibleCard("card_calibration", stringResource(R.string.card_calib_title), summary = summary) {
        Text(summary, style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { onCalibrate(CalibrationMode.GYRO) }, enabled = running, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.card_calib_gyro))
        }
        Button(onClick = { onCalibrate(CalibrationMode.STICKS) }, enabled = running, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.card_calib_sticks))
        }
        Text(
            stringResource(if (running) R.string.card_calib_hint else R.string.card_calib_need_running),
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = { CalibrationPrefs.reset(context, CalibrationPrefs.MOTION_AXES); version++ }) {
            Text(stringResource(R.string.card_calib_reset_gyro))
        }
        TextButton(onClick = { CalibrationPrefs.reset(context, CalibrationPrefs.STICK_CALS); version++ }) {
            Text(stringResource(R.string.card_calib_reset_sticks))
        }
    }
}
