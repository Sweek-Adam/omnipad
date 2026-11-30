package com.omnipad.ui

import android.content.Context
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.omnipad.BridgeForegroundService
import com.omnipad.ConfigStore
import com.omnipad.R
import com.omnipad.shell.AxisMap
import com.omnipad.shell.CalibrationResult
import com.omnipad.shell.Motion
import com.omnipad.shell.MotionAxes
import com.omnipad.shell.StickCal
import com.omnipad.shell.StickCals
import com.omnipad.shell.calibrateAxes
import androidx.lifecycle.Lifecycle
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class CalibrationMode { GYRO, STICKS }

/** Saved calibrations ("settings" preferences), applied live to a running bridge after each change. */
object CalibrationPrefs {
    const val MOTION_AXES = "motionAxes"
    const val STICK_CALS = "stickCals"

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun motionAxes(context: Context) = MotionAxes.parse(prefs(context).getString(MOTION_AXES, "") ?: "")
    fun stickCals(context: Context) = StickCals.parse(prefs(context).getString(STICK_CALS, "") ?: "")

    fun saveMotion(context: Context, type: String, map: AxisMap) {
        prefs(context).edit().putString(MOTION_AXES, MotionAxes(motionAxes(context).maps + (type to map)).serialize()).apply()
        applyLive(context)
    }

    fun saveSticks(context: Context, cals: Map<String, StickCal>) {
        prefs(context).edit().putString(STICK_CALS, StickCals(stickCals(context).cals + cals).serialize()).apply()
        applyLive(context)
    }

    fun reset(context: Context, key: String) {
        prefs(context).edit().remove(key).apply()
        applyLive(context)
    }

    private fun applyLive(context: Context) = BridgeForegroundService.update(context, ConfigStore.load(context))
}

/** Readable name of a controller type ("jc2R", "jc2L", "jc1R", "jc1L", "pad"). */
fun calibrationTypeLabel(context: Context, type: String): String = context.getString(
    when (type) {
        "jc2R" -> R.string.players_source_jc2_right
        "jc2L" -> R.string.players_source_jc2_left
        "jc1R" -> R.string.players_source_jc1_right
        "jc1L" -> R.string.players_source_jc1_left
        else -> R.string.calib_type_pad
    },
)

/** Mean of motion samples. */
internal fun meanMotion(s: List<Motion>): Motion = Motion(
    s.map { it.ax }.average().toFloat(), s.map { it.ay }.average().toFloat(), s.map { it.az }.average().toFloat(),
    s.map { it.gx }.average().toFloat(), s.map { it.gy }.average().toFloat(), s.map { it.gz }.average().toFloat(),
)

/** True when no accelerometer axis strays more than [tolerance] g from its mean. */
internal fun isSteady(s: List<Motion>, tolerance: Float = 0.1f): Boolean {
    if (s.isEmpty()) return false
    val m = meanMotion(s)
    return s.all { abs(it.ax - m.ax) < tolerance && abs(it.ay - m.ay) < tolerance && abs(it.az - m.az) < tolerance }
}

private class GyroStep(val text: Int, val hint: Int?, val still: Boolean)

private val GYRO_STEPS = listOf(
    GyroStep(R.string.calib_gyro_step_flat, null, still = true),
    GyroStep(R.string.calib_gyro_step_standing, null, still = true),
    GyroStep(R.string.calib_gyro_step_side, R.string.calib_gyro_step_side_hint, still = true),
    GyroStep(R.string.calib_gyro_step_turn, R.string.calib_gyro_step_turn_hint, still = false),
)

private const val STEP_SECONDS = 10
private const val STILL_WINDOW_MS = 6000L
private const val MIN_SAMPLES = 10

/** What the assistant shows; written by the calibration coroutine. */
private class CalibUi {
    var target by mutableStateOf<String?>(null)
    var stepIndex by mutableIntStateOf(0)
    var stepCount by mutableIntStateOf(0)
    var stepText by mutableStateOf<Int?>(null)
    var stepHint by mutableStateOf<Int?>(null)
    var countdown by mutableIntStateOf(0)
    var warning by mutableStateOf<Int?>(null)
    var outcome by mutableStateOf<Outcome?>(null)

    fun step(index: Int, count: Int, text: Int, hint: Int?) {
        stepIndex = index; stepCount = count; stepText = text; stepHint = hint
    }
}

private class Outcome(val success: Boolean, val message: String, val detail: String? = null)

/**
 * Calibration assistant: the user clicks a stick to pick the controller, then follows timed steps.
 * GYRO: three still poses and one left turn → axis mapping. STICKS: rest then circles → centre and range.
 */
@Composable
fun CalibrationScreen(mode: CalibrationMode, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    val running by BridgeForegroundService.running.collectAsState()
    val ui = remember { CalibUi() }
    var attempt by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            // Binder call off the main thread; the composition's scopes are already cancelled here.
            kotlin.concurrent.thread { BridgeForegroundService.stopCalibration() }
        }
    }
    LaunchedEffect(attempt) {
        ui.outcome = null
        ui.warning = null
        val target = ui.target ?: waitForTarget(lifecycle).also { ui.target = it }
        val outcome = when (mode) {
            CalibrationMode.GYRO -> runGyro(context, target, ui)
            CalibrationMode.STICKS -> runSticks(context, target, ui)
        }
        withContext(Dispatchers.IO) { BridgeForegroundService.stopCalibration() }
        vibrate(context, long = true)
        ui.outcome = outcome
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackTopBar(stringResource(R.string.calib_title), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(if (mode == CalibrationMode.GYRO) R.string.calib_gyro_heading else R.string.calib_sticks_heading),
                style = MaterialTheme.typography.titleLarge,
            )
            val target = ui.target
            val outcome = ui.outcome
            when {
                !running -> BigText(stringResource(R.string.calib_need_running))
                target == null -> BigText(stringResource(R.string.calib_click_stick))
                else -> {
                    TargetInfo(target)
                    if (outcome != null) OutcomeView(outcome, onRetry = { attempt++ }, onBack = onBack)
                    else StepView(ui)
                }
            }
        }
    }
}

@Composable
private fun BigText(text: String) {
    Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
}

@Composable
private fun TargetInfo(key: String) {
    val context = LocalContext.current
    TintedBlock(color = if (key.startsWith("L:") || key.startsWith("R:")) FamilyColors.JoyCon else FamilyColors.Other) {
        Text(stringResource(R.string.calib_target, sourceLabel(context, key)), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.calib_target_type, calibrationTypeLabel(context, MotionAxes.typeOf(key))),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun StepView(ui: CalibUi) {
    val text = ui.stepText ?: return
    Text(
        stringResource(R.string.calib_step_count, ui.stepIndex + 1, ui.stepCount),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    BigText(stringResource(text))
    ui.stepHint?.let {
        Text(stringResource(it), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
    Text(ui.countdown.toString(), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold)
    ui.warning?.let {
        Text(
            stringResource(it), style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun OutcomeView(outcome: Outcome, onRetry: () -> Unit, onBack: () -> Unit) {
    Text(
        outcome.message,
        Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.headlineSmall,
        color = if (outcome.success) FamilyColors.Xbox else MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
    )
    outcome.detail?.let { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyLarge) }
    if (outcome.success) {
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.calib_done)) }
        OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.calib_retry)) }
    } else {
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.calib_retry)) }
    }
}

/** Enters the stick-click selection mode and waits for a controller to be picked (no polling in background). */
private suspend fun waitForTarget(lifecycle: Lifecycle): String {
    withContext(Dispatchers.IO) { BridgeForegroundService.startCalibration() }
    while (true) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            withContext(Dispatchers.IO) { BridgeForegroundService.calibrationTarget() }?.let { return it }
        }
        delay(200)
    }
}

/** True when [read] returns data within about one second. */
private suspend fun hasData(read: () -> Any?): Boolean {
    repeat(20) {
        if (withContext(Dispatchers.IO) { read() } != null) return true
        delay(50)
    }
    return false
}

/** Reads [read] every 50 ms for [seconds] while counting down; returns (elapsed ms, value) pairs. */
private suspend fun <T> sampleFor(seconds: Int, ui: CalibUi, read: () -> T?): List<Pair<Long, T>> {
    val out = ArrayList<Pair<Long, T>>()
    val total = seconds * 1000L
    val start = SystemClock.elapsedRealtime()
    while (true) {
        val t = SystemClock.elapsedRealtime() - start
        if (t >= total) break
        ui.countdown = ((total - t + 999) / 1000).toInt()
        withContext(Dispatchers.IO) { read() }?.let { out += t to it }
        delay(50)
    }
    ui.countdown = 0
    return out
}

private suspend fun runGyro(context: Context, target: String, ui: CalibUi): Outcome {
    if (!hasData { BridgeForegroundService.rawMotion(target) }) return failure(context, R.string.calib_err_no_motion)
    val poses = ArrayList<Motion>()
    for ((i, step) in GYRO_STEPS.withIndex()) {
        ui.step(i, GYRO_STEPS.size, step.text, step.hint)
        while (true) {
            vibrate(context, long = false)
            val samples = sampleFor(STEP_SECONDS, ui) { BridgeForegroundService.rawMotion(target) }
                .map { (t, v) -> t to Motion(v[0], v[1], v[2], v[3], v[4], v[5]) }
            if (samples.size < MIN_SAMPLES) return failure(context, R.string.calib_err_no_motion)
            if (!step.still) {
                val m = meanMotion(samples.map { it.second })
                poses += Motion(0f, 0f, 0f, m.gx, m.gy, m.gz)
                break
            }
            val window = samples.filter { it.first >= STEP_SECONDS * 1000L - STILL_WINDOW_MS }.map { it.second }
            if (window.size >= MIN_SAMPLES && isSteady(window)) {
                ui.warning = null
                poses += meanMotion(window)
                break
            }
            ui.warning = R.string.calib_keep_still
        }
    }
    return when (val r = calibrateAxes(poses[0], poses[1], poses[2], poses[3])) {
        is CalibrationResult.Ok -> {
            val type = MotionAxes.typeOf(target)
            CalibrationPrefs.saveMotion(context, type, r.map)
            Outcome(
                true,
                context.getString(R.string.calib_gyro_ok, calibrationTypeLabel(context, type)),
                context.getString(R.string.calib_gyro_ok_detail, r.map.serialize()),
            )
        }
        CalibrationResult.SameAxis -> failure(context, R.string.calib_err_same_axis)
        CalibrationResult.Mirror -> failure(context, R.string.calib_err_mirror)
        CalibrationResult.Unclear -> failure(context, R.string.calib_err_unclear)
        CalibrationResult.NoRotation -> failure(context, R.string.calib_err_no_rotation)
    }
}

private suspend fun runSticks(context: Context, target: String, ui: CalibUi): Outcome {
    if (!hasData { BridgeForegroundService.rawSticks(target) }) return failure(context, R.string.calib_err_no_sticks)
    ui.step(0, 2, R.string.calib_sticks_step_rest, null)
    vibrate(context, long = false)
    // The first second is skipped: the stick may still be moving after the click that picked the controller.
    val rest = sampleFor(3, ui) { BridgeForegroundService.rawSticks(target) }.filter { it.first >= 1000 }.map { it.second }
    ui.step(1, 2, R.string.calib_sticks_step_circle, null)
    vibrate(context, long = false)
    val circle = sampleFor(STEP_SECONDS, ui) { BridgeForegroundService.rawSticks(target) }.map { it.second }
    if (rest.isEmpty() || circle.isEmpty()) return failure(context, R.string.calib_err_no_sticks)
    val type = MotionAxes.typeOf(target)
    val left = StickCal.fromSamples(rest.map { it[0] to it[1] }, circle.map { it[0] to it[1] })
    val right = StickCal.fromSamples(rest.map { it[2] to it[3] }, circle.map { it[2] to it[3] })
    val cals = buildMap {
        left?.let { put("$type.L", it) }
        right?.let { put("$type.R", it) }
    }
    if (cals.isEmpty()) return failure(context, R.string.calib_err_sticks_not_moved)
    CalibrationPrefs.saveSticks(context, cals)
    val names = listOfNotNull(
        context.getString(R.string.calib_stick_left).takeIf { left != null },
        context.getString(R.string.calib_stick_right).takeIf { right != null },
    ).joinToString(" + ")
    return Outcome(true, context.getString(R.string.calib_sticks_ok, names, calibrationTypeLabel(context, type)))
}

private fun failure(context: Context, message: Int) = Outcome(false, context.getString(message))

/** Short double pulse at each step start, one long buzz at the end. */
private fun vibrate(context: Context, long: Boolean) {
    val v = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
    if (!v.hasVibrator()) return
    v.vibrate(
        if (long) VibrationEffect.createOneShot(700, VibrationEffect.DEFAULT_AMPLITUDE)
        else VibrationEffect.createWaveform(longArrayOf(0, 150, 120, 150), -1),
    )
}
