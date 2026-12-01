package com.omnipad.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.omnipad.APP_RULES_KEY
import com.omnipad.AppRule
import com.omnipad.BridgeForegroundService
import com.omnipad.PROFILE_LABELS
import com.omnipad.R
import com.omnipad.decodeAppRules
import com.omnipad.encodeAppRules
import com.omnipad.shell.DEFAULT_STICK_RADIUS
import com.omnipad.shell.MAX_TOUCH_POINTS
import com.omnipad.shell.TouchControl
import com.omnipad.shell.TouchLayout
import com.omnipad.shell.TouchPoint
import com.omnipad.shell.editorRotation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Screenshot for the editor: a 5 s countdown (time to switch to the game), then the shell captures the screen.
 * Runs on its own thread, not in the composition: the activity is stopped while the game is in front.
 */
object TouchCapture {
    sealed class State {
        data object Idle : State()
        data class Counting(val seconds: Int) : State()
        data object Capturing : State()
        /** [version] changes with every capture, so the editor reloads the image. */
        data class Done(val pkg: String, val rotation: Int, val version: Long) : State()
        data object Failed : State()
        /** After the countdown another app than the game was in front: nothing captured. */
        data object WrongApp : State()
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    private val rotations = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Rotation of the last screenshot of [pkg] taken in this process, null if none. */
    fun rotationOf(pkg: String): Int? = rotations[pkg]
    val state: StateFlow<State> = _state

    fun start(context: Context, pkg: String) {
        val s = _state.value
        if (s is State.Counting || s is State.Capturing) return
        val app = context.applicationContext
        val file = TouchLayoutStore.screenshotFile(app, pkg)
        Thread {
            for (n in COUNTDOWN downTo 1) {
                _state.value = State.Counting(n)
                Thread.sleep(1000)
            }
            _state.value = State.Capturing
            // Not the game (still OmniPad, the launcher…): a screenshot of it would only mislead.
            val front = BridgeForegroundService.foregroundPackage()
            if (front != null && front != pkg) {
                _state.value = State.WrongApp
                return@Thread
            }
            val rotation = BridgeForegroundService.screenshot(file)
            if (rotation >= 0) rotations[pkg] = rotation
            _state.value = if (rotation >= 0) State.Done(pkg, rotation, System.nanoTime()) else State.Failed
            if (rotation >= 0) buzz(app)
        }.start()
    }

    /** A short vibration: the screenshot is taken, the user can come back. */
    private fun buzz(context: Context) = runCatching {
        val v = context.getSystemService(android.os.Vibrator::class.java)
        v?.vibrate(android.os.VibrationEffect.createOneShot(80, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private const val COUNTDOWN = 5
}

/** Text of a control on its marker. */
private fun markerLabel(c: TouchControl): String = when (c) {
    TouchControl.UP -> "↑"
    TouchControl.DOWN -> "↓"
    TouchControl.LEFT -> "←"
    TouchControl.RIGHT -> "→"
    TouchControl.MINUS -> "−"
    TouchControl.PLUS -> "+"
    else -> c.code
}

@Composable
private fun controlName(c: TouchControl): String = when (c) {
    TouchControl.LEFT_STICK -> stringResource(R.string.touch_control_left_stick)
    TouchControl.RIGHT_STICK -> stringResource(R.string.touch_control_right_stick)
    TouchControl.GYRO_CAM -> stringResource(R.string.touch_control_gyro_cam)
    else -> markerLabel(c)
}

private fun loadBitmap(file: java.io.File): ImageBitmap? = runCatching {
    if (!file.exists() || file.length() == 0L) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    val opts = BitmapFactory.Options().apply { inSampleSize = if (longest > 2000) 2 else 1 }
    BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()
}.getOrNull()

/** Saving a layout turns touch on in the app's per-app rule (created with the current controller type if missing). */
private fun enableTouchRule(context: Context, pkg: String) {
    val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val rules = decodeAppRules(prefs.getString(APP_RULES_KEY, "") ?: "").toMutableList()
    val i = rules.indexOfFirst { it.packageName == pkg }
    if (i >= 0) rules[i] = rules[i].copy(touch = true)
    else rules += AppRule(pkg, prefs.getInt("profile", 0).coerceIn(PROFILE_LABELS.indices), null, touch = true)
    prefs.edit().putString(APP_RULES_KEY, encodeAppRules(rules)).apply()
    com.omnipad.Widgets.refreshGames(context)
}

/**
 * Touch layout editor: choose the game ([initialPkg] null = pick one first), take a screenshot of it, place the
 * controls on it (drag to move, tap to select; sticks have a circle size), save.
 */
@Composable
fun TouchLayoutScreen(initialPkg: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val connected by BridgeForegroundService.connected.collectAsState()
    val capture by TouchCapture.state.collectAsState()
    var pkg by remember { mutableStateOf(initialPkg) }
    val saved = remember(pkg) { pkg?.let { TouchLayoutStore.all(context)[it] } }
    val points = remember(pkg) { mutableStateListOf<TouchPoint>().apply { saved?.let { addAll(it.points) } } }
    var rotation by remember(pkg) { mutableIntStateOf(saved?.rotation ?: pkg?.let { TouchCapture.rotationOf(it) } ?: -1) }
    var selected by remember(pkg) { mutableStateOf<TouchControl?>(null) }
    var imageVersion by remember { mutableStateOf(0L) }

    // A capture finished for this app: take its rotation and reload the image.
    LaunchedEffect(capture, pkg) {
        val done = capture as? TouchCapture.State.Done ?: return@LaunchedEffect
        if (done.pkg == pkg && done.version != imageVersion) {
            imageVersion = done.version
            rotation = done.rotation
        }
    }
    val image by produceState<ImageBitmap?>(null, pkg, imageVersion) {
        val p = pkg
        value = if (p == null) null else withContext(Dispatchers.IO) { loadBitmap(TouchLayoutStore.screenshotFile(context, p)) }
    }

    if (pkg == null) {
        AppPickerDialog(exclude = emptySet(), onDismiss = onBack, onPick = { pkg = it })
        return
    }
    val app = pkg!!
    val label = remember(app) { appLabel(context, app) }
    // Rotation unknown (screenshot from an earlier session): the screenshot's aspect gives the orientation.
    val img = image
    val saveRotation = editorRotation(rotation, img?.width ?: 0, img?.height ?: 0)
    val dirty = points.toList() != saved?.points.orEmpty() || (saved != null && saved.rotation != saveRotation)
    var confirmLeave by remember { mutableStateOf(false) }
    val leave = { if (dirty) confirmLeave = true else onBack() }
    BackHandler(onBack = leave)
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.remap_leave_confirm)) },
            confirmButton = { TextButton(onClick = { confirmLeave = false; onBack() }) { Text(stringResource(R.string.common_leave)) } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    fun update(c: TouchControl, f: (TouchPoint) -> TouchPoint) {
        val i = points.indexOfFirst { it.control == c }
        if (i >= 0) points[i] = f(points[i])
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackTopBar(stringResource(R.string.touch_editor_title), leave) {
            TextButton(
                enabled = saveRotation >= 0,
                onClick = {
                    enableTouchRule(context, app)
                    TouchLayoutStore.save(context, app, TouchLayout(saveRotation, points.toList())) // also sends it to the shell
                    onBack()
                },
            ) { Text(stringResource(R.string.remap_save)) }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.touch_editor_shot_help), style = MaterialTheme.typography.bodyMedium)
            val busy = capture is TouchCapture.State.Counting || capture is TouchCapture.State.Capturing
            Button(onClick = { TouchCapture.start(context, app) }, enabled = connected && !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.touch_editor_shot))
            }
            val status = when (val s = capture) {
                is TouchCapture.State.Counting -> stringResource(R.string.touch_editor_countdown, s.seconds)
                is TouchCapture.State.Capturing -> stringResource(R.string.touch_editor_capturing)
                is TouchCapture.State.Done -> if (s.pkg == app) stringResource(R.string.touch_editor_shot_done) else null
                is TouchCapture.State.Failed -> stringResource(R.string.touch_editor_shot_failed)
                is TouchCapture.State.WrongApp -> stringResource(R.string.touch_editor_wrong_app)
                else -> null
            } ?: if (!connected) stringResource(R.string.touch_editor_need_running) else null
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }

            if (img == null && rotation < 0) {
                Text(stringResource(R.string.touch_editor_no_shot), style = MaterialTheme.typography.bodyMedium)
            } else {
                // Aspect of the screen the layout is made on: the screenshot, else the phone in the saved orientation.
                val aspect = if (img != null) img.width.toFloat() / img.height else {
                    val dm = context.resources.displayMetrics
                    val short = minOf(dm.widthPixels, dm.heightPixels).toFloat()
                    val long = maxOf(dm.widthPixels, dm.heightPixels).toFloat()
                    if (rotation and 1 == 1) long / short else short / long
                }
                LayoutCanvas(img, aspect, points, selected, onSelect = { selected = it }, onMove = { c, x, y ->
                    update(c) { it.copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f)) }
                })
            }

            selected?.let { c ->
                val p = points.firstOrNull { it.control == c }
                if (p != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.touch_editor_selected, controlName(c)),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        TextButton(onClick = { points.removeAll { it.control == c }; selected = null }) {
                            Text(stringResource(R.string.common_delete))
                        }
                    }
                    if (c == TouchControl.GYRO_CAM) {
                        Text(stringResource(R.string.touch_gyro_activation), style = MaterialTheme.typography.bodyMedium)
                        ChoiceChips(
                            com.omnipad.shell.GYRO_CAM_ACTIVATIONS, p.activation,
                            label = { if (it == 0) stringResource(R.string.touch_gyro_always) else com.omnipad.shell.Btn.describe(it) },
                            onSelect = { a -> update(c) { it.copy(activation = a) } },
                        )
                        Hint(stringResource(R.string.touch_gyro_hint))
                    }
                    if (c.hasArea) {
                        Text(
                            stringResource(R.string.touch_editor_radius, (p.radius * 100).roundToInt()),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = p.radius, onValueChange = { r -> update(c) { it.copy(radius = r) } },
                            valueRange = 0.03f..0.4f,
                        )
                    }
                }
            }

            if (rotation >= 0 || img != null) {
                Text(stringResource(R.string.touch_editor_add), style = MaterialTheme.typography.bodyMedium)
                val full = points.size >= MAX_TOUCH_POINTS
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in TouchControl.entries) {
                        if (points.any { it.control == c }) continue
                        AssistChip(
                            enabled = !full,
                            onClick = {
                                points += TouchPoint(c, 0.5f, 0.5f, if (c.hasArea) DEFAULT_STICK_RADIUS else 0f)
                                selected = c
                            },
                            label = { Text(controlName(c)) },
                        )
                    }
                }
                if (full) Text(stringResource(R.string.touch_editor_full), style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(R.string.touch_editor_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The screenshot (or a grey screen) with the markers; positions in 0..1 of the image. */
@Composable
private fun LayoutCanvas(
    image: ImageBitmap?, aspect: Float, points: List<TouchPoint>, selected: TouchControl?,
    onSelect: (TouchControl) -> Unit, onMove: (TouchControl, Float, Float) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    // The screenshot is the game's screen: markers sit at absolute x, never mirrored in right-to-left.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(aspect).background(Color.DarkGray)) {
            val density = LocalDensity.current
            val w = with(density) { maxWidth.toPx() }
            val h = with(density) { maxHeight.toPx() }
            val side = minOf(w, h)
            if (image != null) Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Canvas(Modifier.fillMaxSize()) {
                for (p in points) if (p.control.hasArea) {
                    val color = if (p.control == selected) accent else Color.White
                    drawCircle(color.copy(alpha = 0.25f), radius = p.radius * side, center = Offset(p.x * w, p.y * h))
                    drawCircle(color, radius = p.radius * side, center = Offset(p.x * w, p.y * h), style = Stroke(width = 3f))
                }
            }
            val marker = 36.dp
            val markerPx = with(density) { marker.toPx() }
            for (p in points) {
                val c = p.control
                val isSelected = c == selected
                Box(
                    Modifier
                        .offset { IntOffset((p.x * w - markerPx / 2).roundToInt(), (p.y * h - markerPx / 2).roundToInt()) }
                        .size(marker)
                        .background(if (isSelected) accent else Color.Black.copy(alpha = 0.6f), CircleShape)
                        .border(2.dp, Color.White, CircleShape)
                        // Keyed by control only: the callbacks read the current position from the list each time.
                        .pointerInput(c, w, h) {
                            detectDragGestures(onDragStart = { onSelect(c) }) { change, drag ->
                                change.consume()
                                val cur = points.firstOrNull { it.control == c } ?: return@detectDragGestures
                                onMove(c, cur.x + drag.x / w, cur.y + drag.y / h)
                            }
                        }
                        .pointerInput(c) { detectTapGestures { onSelect(c) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(markerLabel(c), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
