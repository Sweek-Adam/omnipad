package com.omnipad.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.drawText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnipad.R
import com.omnipad.shell.Btn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.lifecycle.repeatOnLifecycle

/**
 * Live view of what each player's virtual pad sends (after merging), refreshed ~30 times per second.
 * [running] false shows a hint and makes no requests.
 */
@Composable
fun TestScreen(
    running: Boolean, players: List<PlayerRow>, onVibrate: (Int) -> Unit, onCalibrateSticks: () -> Unit, onBack: () -> Unit,
) {
    // While this screen is visible the virtual pads send nothing to Android (B is not "back", A does not click...).
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            com.omnipad.BridgeForegroundService.setTestMode(true)
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                com.omnipad.BridgeForegroundService.setTestMode(false)
            }
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackTopBar(stringResource(R.string.test_title), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!running) {
                Text(stringResource(R.string.test_start_hint), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            Text(
                stringResource(R.string.test_muted_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Hint(stringResource(R.string.test_latency_hint))
            val active = players.filter { it.sources.isNotEmpty() }.ifEmpty { listOf(PlayerRow(1, emptyList(), emptySet())) }
            for (p in active) PlayerTester(p, onVibrate, onCalibrateSticks)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerTester(p: PlayerRow, onVibrate: (Int) -> Unit, onCalibrateSticks: () -> Unit) {
    var state by remember { mutableStateOf(IntArray(13)) }
    // Latency (liveState 14..17) refreshed about 4 times per second only, so the figures stay readable.
    var latency by remember { mutableStateOf<IntArray?>(null) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(p.slot, lifecycle) {
        // Only while the screen is visible: no binder traffic once the user switches to a game.
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            var n = 0
            while (true) {
                withContext(Dispatchers.IO) { com.omnipad.BridgeForegroundService.liveState(p.slot) }?.let {
                    state = it
                    if (n % 8 == 0) latency = it.copyOfRange(minOf(14, it.size), minOf(18, it.size))
                }
                n++
                delay(33)
            }
        }
    }
    val color = p.color
    val context = LocalContext.current
    val clones = p.clones(context)
    val kind = controllerKind(p.sources, p.families, clones)
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ControllerIcon(kind, size = 36.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.test_player, p.slot), style = MaterialTheme.typography.titleMedium)
                if (p.sources.isNotEmpty()) {
                    Text(
                        p.sources.joinToString(" + ") { sourceLabel(context, it, p.families[it], it in clones) },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (p.emulated in com.omnipad.PROFILE_LABELS.indices) {
                    Text(
                        stringResource(R.string.test_emulated_as, com.omnipad.PROFILE_LABELS[p.emulated]),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (p.sources.isNotEmpty()) TypeChip(controllerType(p.sources, p.families, clones), gen2 = kind.gen2)
        }
        ControllerCanvas(state, color, shapeOf(p), isJoyCon2(p))
        if (state.size >= 13) GyroBars(state[10], state[11], state[12], color)
        LatencyLine(latency)
        if (p.drift.isNotEmpty()) DriftWarning(onCalibrateSticks)
        val batteries by com.omnipad.BridgeForegroundService.batteries.collectAsState()
        val levels = p.sources.mapNotNull { k -> batteries[k]?.let { sourceLabel(context, k, p.families[k], k in clones) + " " + it + " %" } }
        if (levels.isNotEmpty()) {
            Text(stringResource(R.string.test_battery, levels.joinToString(" · ")), style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { onVibrate(p.slot) }, modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.test_vibration)) }
    }
}



/** "OmniPad latency: x ms (avg.) / y ms (max)" from liveState [14..17] (average µs, max µs, p95 µs, samples). */
@Composable
private fun LatencyLine(l: IntArray?) {
    if (l == null || l.size < 4) return // older shell: no latency figures
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    fun ms(us: Int) = String.format(locale, "%.2f", us / 1000.0)
    Text(
        if (l[3] > 0 && l[0] >= 0) stringResource(R.string.test_latency, ms(l[0]), ms(l[1]))
        else stringResource(R.string.test_latency_idle),
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Which controller the test screen draws for a player. */
private enum class TestShape { FULL, PLAYSTATION, XBOX, LEFT, RIGHT, LEFT_SIDEWAYS, RIGHT_SIDEWAYS }

/** True when the player is a lone Joy-Con 2 (drawn black with a coloured rail, right one with a C button). */
private fun isJoyCon2(p: PlayerRow) = p.sources.singleOrNull()?.contains("jc2") == true

/** A lone Joy-Con (vertical or sideways) gets its own drawing; anything else is a full controller. */
private fun shapeOf(p: PlayerRow): TestShape {
    val key = p.sources.singleOrNull() ?: return TestShape.FULL
    val side = key in p.sideways
    return when {
        p.families[key] == "playstation" -> TestShape.PLAYSTATION
        p.families[key] == "xbox" -> TestShape.XBOX
        key.startsWith("L:") -> if (side) TestShape.LEFT_SIDEWAYS else TestShape.LEFT
        key.startsWith("R:") -> if (side) TestShape.RIGHT_SIDEWAYS else TestShape.RIGHT
        else -> TestShape.FULL
    }
}

/**
 * A controller drawn live from [state] = VirtualPad.liveState() (logical output: a sideways Joy-Con shows
 * its mini-controller buttons, SL/SR as L/R). Full controller: D-pad, A/B/X/Y (Nintendo positions), shoulders
 * and triggers filled with the analog value, −/+, Home, Capture, both sticks, SL/SR.
 */
@Composable
private fun ControllerCanvas(state: IntArray, color: Color, shape: TestShape, joyCon2: Boolean = false) {
    val idle = MaterialTheme.colorScheme.surfaceVariant
    val outline = MaterialTheme.colorScheme.outline
    val body = MaterialTheme.colorScheme.surface
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val b = state.getOrElse(0) { 0 }
    fun on(bit: Int) = b and bit != 0
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val w = size.width
        val h = size.height
        val u = minOf(w / 16f, h / 9.5f) // grid unit
        val ox = (w - 16 * u) / 2
        fun at(x: Float, y: Float) = Offset(ox + x * u, y * u)
        fun text(t: String, c: Offset, onColor: Boolean) {
            val r = measurer.measure(t, androidx.compose.ui.text.TextStyle(fontSize = (u * 0.42f).toSp(), color = if (onColor) Color(0xFF111318) else label))
            drawText(r, topLeft = Offset(c.x - r.size.width / 2f, c.y - r.size.height / 2f))
        }
        fun pill(x: Float, y: Float, pressed: Boolean, t: String, wide: Float = 1.8f, fill: Float = if (pressed) 1f else 0f) {
            val tl = at(x, y)
            val sz = androidx.compose.ui.geometry.Size(wide * u, 0.8f * u)
            val r = androidx.compose.ui.geometry.CornerRadius(u * 0.35f)
            drawRoundRect(idle, tl, sz, r)
            if (fill > 0f) drawRoundRect(color, tl, androidx.compose.ui.geometry.Size(sz.width * fill, sz.height), r)
            text(t, Offset(tl.x + sz.width / 2, tl.y + sz.height / 2), fill > 0.5f)
        }
        fun bodyRect(x: Float, y: Float, bw: Float, bh: Float, corner: Float) {
            val sz = androidx.compose.ui.geometry.Size(bw * u, bh * u)
            val r = androidx.compose.ui.geometry.CornerRadius(u * corner)
            drawRoundRect(body, at(x, y), sz, r)
            drawRoundRect(outline, at(x, y), sz, r, style = Stroke(width = u * 0.08f))
        }
        fun rail(x: Float, y: Float, rw: Float, rh: Float) =
            drawRect(outline.copy(alpha = 0.5f), at(x, y), androidx.compose.ui.geometry.Size(rw * u, rh * u))
        fun button(c: Offset, pressed: Boolean, t: String, r: Float = 0.55f) {
            drawCircle(if (pressed) color else idle, r * u, c)
            text(t, c, pressed)
        }
        // Face button with its own symbol colour (PlayStation shapes, Xbox letters).
        fun faceButton(c: Offset, pressed: Boolean, t: String, tint: Color, r: Float = 0.55f) {
            drawCircle(if (pressed) tint else idle, r * u, c)
            val m = measurer.measure(
                t, androidx.compose.ui.text.TextStyle(fontSize = (u * 0.5f).toSp(), color = if (pressed) Color(0xFF111318) else tint),
            )
            drawText(m, topLeft = Offset(c.x - m.size.width / 2f, c.y - m.size.height / 2f))
        }
        val phys = state.getOrElse(13) { b }
        fun pOn(bit: Int) = phys and bit != 0
        fun dpad(c: Offset, s: Float = 0.95f, r: Float = 0.55f) {
            button(Offset(c.x, c.y - s * u), on(Btn.UP), "↑", r)
            button(Offset(c.x, c.y + s * u), on(Btn.DOWN), "↓", r)
            button(Offset(c.x - s * u, c.y), on(Btn.LEFT), "←", r)
            button(Offset(c.x + s * u, c.y), on(Btn.RIGHT), "→", r)
        }
        // X top, A right, B bottom, Y left
        fun face(c: Offset, s: Float = 0.95f, r: Float = 0.55f) {
            button(Offset(c.x, c.y - s * u), on(Btn.X), "X", r)
            button(Offset(c.x + s * u, c.y), on(Btn.A), "A", r)
            button(Offset(c.x, c.y + s * u), on(Btn.B), "B", r)
            button(Offset(c.x - s * u, c.y), on(Btn.Y), "Y", r)
        }
        fun stick(c: Offset, x: Int, y: Int, clicked: Boolean, r: Float = 1.2f) {
            drawCircle(if (clicked) color.copy(alpha = 0.35f) else idle, r * u, c)
            drawCircle(outline, r * u, c, style = Stroke(width = u * 0.08f))
            drawCircle(color, 0.42f * u, Offset(c.x + x / 32767f * (r - 0.45f) * u, c.y + y / 32767f * (r - 0.45f) * u))
        }
        val lt = maxOf(if (on(Btn.ZL)) 1f else 0f, state.getOrElse(5) { 0 } / 255f)
        val rt = maxOf(if (on(Btn.ZR)) 1f else 0f, state.getOrElse(6) { 0 } / 255f)
        val lx = state.getOrElse(1) { 0 }; val ly = state.getOrElse(2) { 0 }
        val rx = state.getOrElse(3) { 0 }; val ry = state.getOrElse(4) { 0 }
        when (shape) {
            TestShape.FULL -> {
                pill(1.2f, 0f, on(Btn.ZL), "ZL", 3.4f, lt)
                pill(11.4f, 0f, on(Btn.ZR), "ZR", 3.4f, rt)
                pill(1.2f, 1.1f, on(Btn.L), "L", 3.4f)
                pill(11.4f, 1.1f, on(Btn.R), "R", 3.4f)
                bodyRect(0.4f, 2.2f, 15.2f, 7f, 2.5f)
                dpad(at(3.2f, 4.2f))
                face(at(12.8f, 4.2f))
                button(at(6.4f, 3.4f), on(Btn.MINUS), "−", 0.38f)
                button(at(9.6f, 3.4f), on(Btn.PLUS), "+", 0.38f)
                button(at(6.9f, 4.8f), on(Btn.CAPTURE), "◻", 0.38f)
                button(at(9.1f, 4.8f), on(Btn.HOME), "⌂", 0.38f)
                stick(at(5.6f, 7f), lx, ly, on(Btn.LS))
                stick(at(10.4f, 7f), rx, ry, on(Btn.RS))
                pill(1.6f, 7.2f, on(Btn.SL), "SL")
                pill(12.6f, 7.2f, on(Btn.SR), "SR")
            }
            // DualSense: L1/L2, R1/R2, Create / Options around the touchpad, symmetric sticks at the bottom.
            TestShape.PLAYSTATION -> {
                pill(1.2f, 0f, pOn(Btn.ZL), "L2", 3.4f, lt)
                pill(11.4f, 0f, pOn(Btn.ZR), "R2", 3.4f, rt)
                pill(1.2f, 1.1f, pOn(Btn.L), "L1", 3.4f)
                pill(11.4f, 1.1f, pOn(Btn.R), "R1", 3.4f)
                bodyRect(0.4f, 2.2f, 15.2f, 7f, 2.5f)
                val padTl = at(5.0f, 2.5f)
                drawRoundRect(
                    if (pOn(Btn.CAPTURE)) color else idle, padTl, androidx.compose.ui.geometry.Size(6f * u, 2.3f * u),
                    androidx.compose.ui.geometry.CornerRadius(0.5f * u),
                )
                pill(3.9f, 2.6f, pOn(Btn.MINUS), "", 0.8f)
                pill(11.3f, 2.6f, pOn(Btn.PLUS), "", 0.8f)
                dpad(at(3.0f, 4.7f), 0.9f, 0.5f)
                val f = at(13.0f, 4.7f)
                faceButton(Offset(f.x, f.y - 0.95f * u), pOn(Btn.X), "△", Color(0xFF26A69A))
                faceButton(Offset(f.x + 0.95f * u, f.y), pOn(Btn.A), "○", Color(0xFFE53935))
                faceButton(Offset(f.x, f.y + 0.95f * u), pOn(Btn.B), "✕", Color(0xFF42A5F5))
                faceButton(Offset(f.x - 0.95f * u, f.y), pOn(Btn.Y), "□", Color(0xFFEC407A))
                stick(at(5.6f, 7.2f), lx, ly, pOn(Btn.LS), 1.1f)
                stick(at(10.4f, 7.2f), rx, ry, pOn(Btn.RS), 1.1f)
                button(at(8f, 6.4f), pOn(Btn.HOME), "PS", 0.42f)
            }
            // Xbox: LB/LT, RB/RT, left stick up and D-pad down on the left, A/B/X/Y up and right stick down on the right.
            TestShape.XBOX -> {
                pill(1.2f, 0f, pOn(Btn.ZL), "LT", 3.4f, lt)
                pill(11.4f, 0f, pOn(Btn.ZR), "RT", 3.4f, rt)
                pill(1.2f, 1.1f, pOn(Btn.L), "LB", 3.4f)
                pill(11.4f, 1.1f, pOn(Btn.R), "RB", 3.4f)
                bodyRect(0.4f, 2.2f, 15.2f, 7f, 2.5f)
                stick(at(3.4f, 4.6f), lx, ly, pOn(Btn.LS), 1.1f)
                dpad(at(5.9f, 7.3f), 0.85f, 0.45f)
                stick(at(10.1f, 7.3f), rx, ry, pOn(Btn.RS), 1.1f)
                val f = at(12.6f, 4.6f)
                faceButton(Offset(f.x, f.y - 0.95f * u), pOn(Btn.X), "Y", Color(0xFFFBC02D))
                faceButton(Offset(f.x + 0.95f * u, f.y), pOn(Btn.A), "B", Color(0xFFE53935))
                faceButton(Offset(f.x, f.y + 0.95f * u), pOn(Btn.B), "A", Color(0xFF43A047))
                faceButton(Offset(f.x - 0.95f * u, f.y), pOn(Btn.Y), "X", Color(0xFF1E88E5))
                button(at(6.7f, 4.6f), pOn(Btn.MINUS), "⧉", 0.36f)
                button(at(9.3f, 4.6f), pOn(Btn.PLUS), "≡", 0.36f)
                button(at(8f, 5.6f), pOn(Btn.CAPTURE), "⇪", 0.3f)
                faceButton(at(8f, 3.3f), pOn(Btn.HOME), "X", Color(0xFF43A047), 0.55f)
            }
            TestShape.LEFT, TestShape.RIGHT, TestShape.LEFT_SIDEWAYS, TestShape.RIGHT_SIDEWAYS ->
                joyCon(shape, joyCon2, state, color, outline, measurer, ::at, ::pill, u)
        }
    }
}

/**
 * A lone Joy-Con, drawn from a photo of the real thing (about 3.3 times taller than wide, rounded outer side,
 * flat rail). Vertical layout in grid units, body x 6.55..9.45, y 0.2..9.3:
 * - left: − top near the rail, stick, arrows, square Capture lower near the rail;
 * - right: + top near the rail, X/A/B/Y, stick, round Home lower near the rail (+ C on a Joy-Con 2).
 * Sideways, the same layout turns a quarter (left Joy-Con anticlockwise, right one clockwise), rail on top.
 * Buttons light from the PHYSICAL buttons (liveState index 13), so L / ZL / R / ZR show even sideways.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.joyCon(
    shape: TestShape,
    joyCon2: Boolean,
    state: IntArray,
    color: Color,
    outline: Color,
    measurer: androidx.compose.ui.text.TextMeasurer,
    at: (Float, Float) -> Offset,
    pill: (Float, Float, Boolean, String, Float, Float) -> Unit,
    u: Float,
) {
    val left = shape == TestShape.LEFT || shape == TestShape.LEFT_SIDEWAYS
    val sideways = shape == TestShape.LEFT_SIDEWAYS || shape == TestShape.RIGHT_SIDEWAYS
    val phys = state.getOrElse(13) { state.getOrElse(0) { 0 } }
    fun on(bit: Int) = phys and bit != 0
    val neon = if (left) Color(0xFF0AB9E6) else Color(0xFFFF3C28)
    val shell = if (joyCon2) Color(0xFF2B2D31) else neon
    val keyIdle = Color(0xFF1E2124)

    // Vertical coordinates → screen. Body: x 6.55..9.45, y 0.2..9.3; sideways body: x 3.45..12.55, y 3.15..6.05.
    fun place(x: Float, y: Float): Offset = when {
        !sideways -> at(x, y)
        left -> at(3.45f + (y - 0.2f), 3.15f + (9.45f - x))
        else -> at(12.55f - (y - 0.2f), 3.15f + (x - 6.55f))
    }
    fun label(t: String, c: Offset, pressed: Boolean, size: Float = 0.4f) {
        val m = measurer.measure(
            t, androidx.compose.ui.text.TextStyle(fontSize = (u * size).toSp(), color = if (pressed) Color.Black else Color.White),
        )
        drawText(m, topLeft = Offset(c.x - m.size.width / 2f, c.y - m.size.height / 2f))
    }
    fun key(x: Float, y: Float, pressed: Boolean, t: String, r: Float) {
        val c = place(x, y)
        drawCircle(if (pressed) Color.White else keyIdle, r * u, c)
        label(t, c, pressed)
    }
    fun squareKey(x: Float, y: Float, pressed: Boolean, half: Float) {
        val c = place(x, y)
        drawRoundRect(
            if (pressed) Color.White else keyIdle, Offset(c.x - half * u, c.y - half * u),
            androidx.compose.ui.geometry.Size(2 * half * u, 2 * half * u), androidx.compose.ui.geometry.CornerRadius(half * 0.35f * u),
        )
    }
    // Four buttons around a centre; physical [bits] top, right, bottom, left (vertical); [labels] as seen on screen.
    fun cross(x: Float, y: Float, labels: List<String>, bits: List<Int>, sp: Float, r: Float) {
        val d = listOf(0f to -sp, sp to 0f, 0f to sp, -sp to 0f)
        for (i in 0..3) key(x + d[i].first, y + d[i].second, on(bits[i]), labels[i], r)
    }
    fun stick(x: Float, y: Float, sx: Int, sy: Int, clicked: Boolean) {
        val c = place(x, y)
        val r = 0.95f
        if (joyCon2) drawCircle(neon, (r + 0.12f) * u, c) // Joy-Con 2: coloured ring
        drawCircle(if (clicked) Color.White else keyIdle, r * u, c)
        drawCircle(Color(0xFF5F6368), (r - 0.28f) * u, c)
        drawCircle(if (clicked) color else Color(0xFF9AA0A6), 0.34f * u, Offset(c.x + sx / 32767f * 0.55f * u, c.y + sy / 32767f * 0.55f * u))
    }

    // Body
    val tl = if (sideways) at(3.45f, 3.15f) else at(6.55f, 0.2f)
    val bw = (if (sideways) 9.1f else 2.9f) * u
    val bh = (if (sideways) 2.9f else 9.1f) * u
    val big = androidx.compose.ui.geometry.CornerRadius(1.45f * u)
    val small = androidx.compose.ui.geometry.CornerRadius(0.2f * u)
    val railSide = when { sideways -> 'T'; left -> 'R'; else -> 'L' }
    val rect = androidx.compose.ui.geometry.RoundRect(
        tl.x, tl.y, tl.x + bw, tl.y + bh,
        topLeftCornerRadius = if (railSide == 'L' || railSide == 'T') small else big,
        topRightCornerRadius = if (railSide == 'R' || railSide == 'T') small else big,
        bottomRightCornerRadius = if (railSide == 'R') small else big,
        bottomLeftCornerRadius = if (railSide == 'L') small else big,
    )
    val path = androidx.compose.ui.graphics.Path().apply { addRoundRect(rect) }
    drawPath(path, shell)
    drawPath(path, outline, style = Stroke(width = u * 0.08f))
    val railColor = if (joyCon2) neon else Color(0xFF202124)
    val t = 0.3f * u
    when (railSide) {
        'R' -> drawRect(railColor, Offset(tl.x + bw - t, tl.y + 0.3f * u), androidx.compose.ui.geometry.Size(t, bh - 0.6f * u))
        'L' -> drawRect(railColor, Offset(tl.x, tl.y + 0.3f * u), androidx.compose.ui.geometry.Size(t, bh - 0.6f * u))
        else -> drawRect(railColor, Offset(tl.x + 0.3f * u, tl.y), androidx.compose.ui.geometry.Size(bw - 0.6f * u, t))
    }

    // Shoulders (outside the body) and rail buttons
    val lt = maxOf(if (on(Btn.ZL)) 1f else 0f, state.getOrElse(5) { 0 } / 255f)
    val rt = maxOf(if (on(Btn.ZR)) 1f else 0f, state.getOrElse(6) { 0 } / 255f)
    fun fill(b: Boolean) = if (b) 1f else 0f
    if (!sideways) {
        if (left) {
            pill(3.9f, 0.4f, on(Btn.ZL), "ZL", 2.4f, lt); pill(3.9f, 1.4f, on(Btn.L), "L", 2.4f, fill(on(Btn.L)))
            pill(9.75f, 1.8f, on(Btn.SL), "SL", 1.8f, fill(on(Btn.SL))); pill(9.75f, 6.8f, on(Btn.SR), "SR", 1.8f, fill(on(Btn.SR)))
        } else {
            pill(9.7f, 0.4f, on(Btn.ZR), "ZR", 2.4f, rt); pill(9.7f, 1.4f, on(Btn.R), "R", 2.4f, fill(on(Btn.R)))
            pill(4.45f, 1.8f, on(Btn.SR), "SR", 1.8f, fill(on(Btn.SR))); pill(4.45f, 6.8f, on(Btn.SL), "SL", 1.8f, fill(on(Btn.SL)))
        }
    } else {
        // Rail on top: SL on the left, SR on the right; L/ZL (left Joy-Con) or R/ZR (right one) at the far end.
        pill(4.0f, 2.1f, on(Btn.SL), "SL", 1.8f, fill(on(Btn.SL)))
        pill(10.2f, 2.1f, on(Btn.SR), "SR", 1.8f, fill(on(Btn.SR)))
        if (left) {
            pill(1.2f, 3.5f, on(Btn.L), "L", 2f, fill(on(Btn.L))); pill(1.2f, 4.6f, on(Btn.ZL), "ZL", 2f, lt)
        } else {
            pill(12.8f, 3.5f, on(Btn.R), "R", 2f, fill(on(Btn.R))); pill(12.8f, 4.6f, on(Btn.ZR), "ZR", 2f, rt)
        }
    }

    // Face of the controller
    val lx = state.getOrElse(1) { 0 }; val ly = state.getOrElse(2) { 0 }
    val rx = state.getOrElse(3) { 0 }; val ry = state.getOrElse(4) { 0 }
    if (left) {
        key(8.95f, 0.85f, on(Btn.MINUS), "−", 0.26f)
        // Sideways the pad reports the turned stick as its left stick; upright it is the left stick.
        stick(7.95f, 2.4f, lx, ly, on(Btn.LS))
        // Arrows always point outward on screen. Sideways, the physical → button sits on top, ↓ right, ← bottom, ↑ left.
        val arrows = listOf("↑", "→", "↓", "←")
        if (sideways) {
            val sp = 0.7f
            val d = listOf(0f to -sp, sp to 0f, 0f to sp, -sp to 0f)
            val bits = listOf(Btn.RIGHT, Btn.DOWN, Btn.LEFT, Btn.UP)
            for (i in 0..3) {
                val o = at(8.0f + d[i].first, 4.65f + d[i].second)
                drawCircle(if (on(bits[i])) Color.White else keyIdle, 0.33f * u, o)
                label(arrows[i], o, on(bits[i]))
            }
        } else {
            cross(7.95f, 4.75f, arrows, listOf(Btn.UP, Btn.RIGHT, Btn.DOWN, Btn.LEFT), 0.7f, 0.33f)
        }
        squareKey(8.55f, 6.45f, on(Btn.CAPTURE), 0.26f)
    } else {
        key(7.05f, 0.85f, on(Btn.PLUS), "+", 0.26f)
        if (sideways) {
            // On screen: top = Y, right = X, bottom = A, left = B.
            val sp = 0.7f
            val d = listOf(0f to -sp, sp to 0f, 0f to sp, -sp to 0f)
            val labels = listOf("Y", "X", "A", "B")
            val bits = listOf(Btn.Y, Btn.X, Btn.A, Btn.B)
            for (i in 0..3) {
                val o = at(10.2f + d[i].first, 4.65f + d[i].second)
                drawCircle(if (on(bits[i])) Color.White else keyIdle, 0.33f * u, o)
                label(labels[i], o, on(bits[i]))
            }
        } else {
            cross(8.05f, 2.55f, listOf("X", "A", "B", "Y"), listOf(Btn.X, Btn.A, Btn.B, Btn.Y), 0.7f, 0.33f)
        }
        stick(8.05f, 4.85f, if (sideways) lx else rx, if (sideways) ly else ry, on(Btn.RS))
        key(7.4f, 6.45f, on(Btn.HOME), "⌂", 0.28f)
        if (joyCon2) key(7.4f, 7.25f, on(Btn.C), "C", 0.24f)
    }
}

/** Three bars for the rotation speed (deg/s, hundredths) around X, Y, Z; ±360 deg/s fills a bar. */
@Composable
private fun GyroBars(gx: Int, gy: Int, gz: Int, color: Color) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.test_gyro), style = MaterialTheme.typography.bodySmall)
        for ((axis, v) in listOf("X" to gx, "Y" to gy, "Z" to gz)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(axis, Modifier.width(16.dp), style = MaterialTheme.typography.bodySmall)
                Canvas(Modifier.width(180.dp).height(10.dp)) {
                    drawRect(track)
                    val frac = (v / 36000f).coerceIn(-1f, 1f)
                    val mid = size.width / 2
                    val len = frac * mid
                    drawRect(color, Offset(if (len < 0) mid + len else mid, 0f), androidx.compose.ui.geometry.Size(kotlin.math.abs(len), size.height))
                }
            }
        }
    }
}
