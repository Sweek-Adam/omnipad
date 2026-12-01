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
import com.omnipad.shell.CalibrationLabels
import com.omnipad.shell.CalibrationResult
import com.omnipad.shell.Motion
import com.omnipad.shell.MotionAxes
import com.omnipad.shell.StickCal
import com.omnipad.shell.StickCals
import com.omnipad.shell.calibrateAxes
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class CalibrationMode { GYRO, STICKS }

/** Saved calibrations ("settings" preferences), applied live to a running bridge after each change. */
object CalibrationPrefs {
    const val MOTION_AXES = "motionAxes"
    const val STICK_CALS = "stickCals"
    const val CALIB_LABELS = "calibLabels"
    /** Former type shared by every non-Joy-Con controller: no longer applied, so no longer listed. */
    private const val LEGACY_PAD = "pad"

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun motionAxes(context: Context) =
        MotionAxes(MotionAxes.parse(prefs(context).getString(MOTION_AXES, "") ?: "").maps - LEGACY_PAD)
    fun stickCals(context: Context) = StickCals(
        StickCals.parse(prefs(context).getString(STICK_CALS, "") ?: "").cals.filterKeys { it.substringBefore('.') != LEGACY_PAD },
    )
    fun labels(context: Context) = CalibrationLabels.parse(prefs(context).getString(CALIB_LABELS, "") ?: "")

    fun saveMotion(context: Context, type: String, map: AxisMap, label: String? = null) {
        prefs(context).edit().putString(MOTION_AXES, MotionAxes(motionAxes(context).maps + (type to map)).serialize()).apply()
        label?.let { saveLabel(context, type, it) }
        applyLive(context)
    }

    fun saveSticks(context: Context, cals: Map<String, StickCal>, type: String? = null, label: String? = null) {
        prefs(context).edit().putString(STICK_CALS, StickCals(stickCals(context).cals + cals).serialize()).apply()
        if (type != null && label != null) saveLabel(context, type, label)
        applyLive(context)
    }

    /** Saves the readable name of a calibration type (also used by the per-model stick settings). */
    fun saveLabel(context: Context, type: String, label: String) {
        prefs(context).edit().putString(CALIB_LABELS, CalibrationLabels(labels(context).labels + (type to label)).serialize()).apply()
    }

    fun reset(context: Context, key: String) {
        prefs(context).edit().remove(key).apply()
        applyLive(context)
    }

    private fun applyLive(context: Context) = BridgeForegroundService.update(context, ConfigStore.load(context))
}

/**
 * Readable name of a calibration type: a Joy-Con ("jc2R"…), or the controller's own saved name for a model
 * ("playstation-054c-0ce6") or a single "other" device, else its family.
 */
fun calibrationTypeLabel(context: Context, type: String): String = when (type) {
    "jc2R" -> context.getString(R.string.players_source_jc2_right)
    "jc2L" -> context.getString(R.string.players_source_jc2_left)
    "jc1R" -> context.getString(R.string.players_source_jc1_right)
    "jc1L" -> context.getString(R.string.players_source_jc1_left)
    else -> CalibrationPrefs.labels(context).labels[type]?.takeIf { it.isNotBlank() }
        ?: sourceLabel(context, "F:pad", type.substringBefore('-'))
}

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

private class GyroStep(val text: Int, val hint: Int?, val pose: Pose, val caption: Int, val still: Boolean)

private val GYRO_STEPS = listOf(
    GyroStep(R.string.calib_gyro_step_flat, null, Pose.FLAT, R.string.calib_pic_flat, still = true),
    GyroStep(R.string.calib_gyro_step_standing, null, Pose.STANDING, R.string.calib_pic_standing, still = true),
    GyroStep(R.string.calib_gyro_step_side, R.string.calib_gyro_step_side_hint, Pose.SIDE, R.string.calib_pic_side, still = true),
    GyroStep(R.string.calib_gyro_step_turn, R.string.calib_gyro_step_turn_hint, Pose.TURN, R.string.calib_pic_turn, still = false),
)

private const val STEP_SECONDS = 7
/** Still poses are averaged over the end of the step; the first seconds are for putting the controller in place. */
private const val STILL_WINDOW_MS = 4000L

/** The step-3 hint matching the detected side. */
private fun sideHint(left: Boolean?): Int = when (left) {
    true -> R.string.calib_gyro_step_side_hint_left
    false -> R.string.calib_gyro_step_side_hint_right
    null -> R.string.calib_gyro_step_side_hint
}

private const val MIN_SAMPLES = 10
/** A still pose that moved this many times in a row ends the assistant with an explanation. */
private const val MAX_TRIES = 3

/** What the assistant shows; written by the calibration coroutine. */
private class CalibUi {
    var target by mutableStateOf<String?>(null)
    var stepIndex by mutableIntStateOf(0)
    var stepCount by mutableIntStateOf(0)
    var stepText by mutableStateOf<Int?>(null)
    var stepHint by mutableStateOf<Int?>(null)
    var stepPose by mutableStateOf<Pose?>(null)
    var stepCaption by mutableStateOf<Int?>(null)
    /** Detected side of a Joy-Con (true = left), null for other controllers: picks the drawing and the step-3 hint. */
    var left by mutableStateOf<Boolean?>(null)
    /** Calibration type of the picked controller and its own name (saved with the result). */
    var type = ""
    var name: String? = null
    var countdown by mutableIntStateOf(0)
    var warning by mutableStateOf<Int?>(null)
    var outcome by mutableStateOf<Outcome?>(null)

    fun step(index: Int, count: Int, text: Int, hint: Int?, pose: Pose? = null, caption: Int? = null) {
        stepIndex = index; stepCount = count; stepText = text; stepHint = hint; stepPose = pose; stepCaption = caption
    }

    val shape: PadShape get() = when (left) {
        true -> PadShape.JOYCON_LEFT
        false -> PadShape.JOYCON_RIGHT
        null -> PadShape.PAD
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
    val running by BridgeForegroundService.connected.collectAsState()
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
        // Runs only while the app is visible: leaving it stops the steps (and the vibrations); coming back restarts them.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (ui.outcome != null) return@repeatOnLifecycle
            ui.warning = null
            runAssistant(context, mode, lifecycle, ui)
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        // The countdown sits in the top bar so it stays visible whatever the screen height.
        val counting = ui.target != null && ui.outcome == null && ui.stepText != null && ui.countdown > 0
        BackTopBar(stringResource(R.string.calib_title), onBack) {
            if (counting) {
                Text(
                    ui.countdown.toString(), Modifier.padding(end = 12.dp),
                    style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(if (mode == CalibrationMode.GYRO) R.string.calib_gyro_heading else R.string.calib_sticks_heading),
                style = MaterialTheme.typography.titleMedium,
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
    val joyCon = key.startsWith("L:") || key.startsWith("R:")
    // The family (PlayStation, Xbox…) comes from the players list, so the name is "PlayStation controller", not "Controller".
    val playersJson by BridgeForegroundService.players.collectAsState()
    val player = remember(playersJson, key) { parsePlayers(playersJson).firstOrNull { key in it.sources } }
    val families = player?.families.orEmpty()
    val clones = player?.clones(context).orEmpty()
    SurfaceCard(color = MaterialTheme.colorScheme.surfaceContainer) {
        ControllerIcon(controllerKind(listOf(key), families, clones), size = 40.dp)
        Text(sourceLabel(context, key, families[key], key in clones), style = MaterialTheme.typography.titleSmall)
        // A Joy-Con's name already gives its type; other controllers share the "Controllers" settings.
        if (!joyCon) {
            val type = player?.types?.get(key).orEmpty()
            Text(
                stringResource(if (type.startsWith("other-")) R.string.calib_target_device else R.string.calib_target_model),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun StepView(ui: CalibUi) {
    val text = ui.stepText ?: return
    Text(
        stringResource(R.string.calib_step_count, ui.stepIndex + 1, ui.stepCount),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        stringResource(text), Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
    )
    ui.stepPose?.let { PoseImage(it, ui.shape) }
    ui.stepCaption?.let {
        Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
    }
    ui.stepHint?.let {
        Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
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

/** Picks the controller (stick click), runs the steps, then shows the outcome. */
private suspend fun runAssistant(context: Context, mode: CalibrationMode, lifecycle: Lifecycle, ui: CalibUi) {
    val target = ui.target ?: waitForTarget(lifecycle).also { ui.target = it }
    val player = parsePlayers(BridgeForegroundService.players.value).firstOrNull { target in it.sources }
    ui.type = player?.types?.get(target) ?: MotionAxes.typeOf(target)
    ui.name = player?.names?.get(target)
    ui.left = when {
        target.startsWith("L:") -> true
        target.startsWith("R:") -> false
        else -> null
    }
    val outcome = when (mode) {
        CalibrationMode.GYRO -> runGyro(context, target, ui)
        CalibrationMode.STICKS -> runSticks(context, target, ui)
    }
    withContext(Dispatchers.IO) { BridgeForegroundService.stopCalibration() }
    vibrate(context, long = true)
    ui.outcome = outcome
}

/** Enters the stick-click selection mode and waits for a controller to be picked (no polling in background). */
private suspend fun waitForTarget(lifecycle: Lifecycle): String {
    while (true) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            // Re-asserted on every poll: the bridge may have (re)started after the screen opened.
            val target = withContext(Dispatchers.IO) {
                BridgeForegroundService.startCalibration()
                BridgeForegroundService.calibrationTarget()
            }
            target?.let { return it }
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
        val hint = if (step.pose == Pose.SIDE) sideHint(ui.left) else step.hint
        ui.step(i, GYRO_STEPS.size, step.text, hint, step.pose, step.caption)
        var tries = 0
        while (true) {
            if (++tries > MAX_TRIES) return failure(context, R.string.calib_err_unsteady)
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
            val type = ui.type
            CalibrationPrefs.saveMotion(context, type, r.map, ui.name)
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
    ui.step(0, 2, R.string.calib_sticks_step_rest, null, Pose.STICK_REST)
    vibrate(context, long = false)
    // The first second is skipped: the stick may still be moving after the click that picked the controller.
    val rest = sampleFor(3, ui) { BridgeForegroundService.rawSticks(target) }.filter { it.first >= 1000 }.map { it.second }
    ui.step(1, 2, R.string.calib_sticks_step_circle, null, Pose.STICK_CIRCLE)
    vibrate(context, long = false)
    val circle = sampleFor(STEP_SECONDS, ui) { BridgeForegroundService.rawSticks(target) }.map { it.second }
    if (rest.isEmpty() || circle.isEmpty()) return failure(context, R.string.calib_err_no_sticks)
    val type = ui.type
    val left = StickCal.fromSamples(rest.map { it[0] to it[1] }, circle.map { it[0] to it[1] })
    val right = StickCal.fromSamples(rest.map { it[2] to it[3] }, circle.map { it[2] to it[3] })
    val cals = buildMap {
        left?.let { put("$type.L", it) }
        right?.let { put("$type.R", it) }
    }
    if (cals.isEmpty()) return failure(context, R.string.calib_err_sticks_not_moved)
    CalibrationPrefs.saveSticks(context, cals, type, ui.name)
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
