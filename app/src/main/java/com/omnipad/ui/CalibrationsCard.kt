package com.omnipad.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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

/**
 * False when every connected controller lacks motion sensors (Xbox controllers…): the gyroscope assistant is greyed.
 * With no controller connected nothing is known yet, so it stays offered.
 */
fun gyroCalibrationAvailable(players: List<PlayerRow>): Boolean {
    val sources = players.flatMap { it.sources }
    return sources.isEmpty() || players.any { p -> p.sources.any { it in p.motion } }
}

/**
 * Calibrations section of the Controllers tab: one tile per assistant (the bridge must be running with a controller
 * connected), what is saved, and the resets.
 */
@Composable
fun CalibrationsSection(running: Boolean, onCalibrate: (CalibrationMode) -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val summary = remember(version) { calibrationSummary(context) }
    val playersJson by com.omnipad.BridgeForegroundService.players.collectAsState()
    val gyroAvailable = remember(playersJson) { gyroCalibrationAvailable(parsePlayers(playersJson)) }
    SectionTitle(stringResource(R.string.card_calib_title))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CalibrationTile(LineIcon.GYRO, stringResource(R.string.calib_tile_gyro), running && gyroAvailable, Modifier.weight(1f)) {
            onCalibrate(CalibrationMode.GYRO)
        }
        CalibrationTile(LineIcon.STICK, stringResource(R.string.calib_tile_sticks), running, Modifier.weight(1f)) {
            onCalibrate(CalibrationMode.STICKS)
        }
    }
    Text(summary, style = MaterialTheme.typography.bodyMedium)
    Hint(stringResource(if (running) R.string.card_calib_hint else R.string.card_calib_need_running))
    if (running && !gyroAvailable) Hint(stringResource(R.string.card_calib_no_gyro))
    TextButton(onClick = { CalibrationPrefs.reset(context, CalibrationPrefs.MOTION_AXES); version++ }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.card_calib_reset_gyro))
    }
    TextButton(onClick = { CalibrationPrefs.reset(context, CalibrationPrefs.STICK_CALS); version++ }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.card_calib_reset_sticks))
    }
}

@Composable
private fun CalibrationTile(icon: LineIcon, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val alpha = if (enabled) 1f else 0.45f
    Column(
        modifier.height(88.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        LineIconView(icon, MaterialTheme.colorScheme.primary.copy(alpha = alpha))
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
    }
}
