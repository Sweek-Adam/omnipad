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
import androidx.compose.material3.Surface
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
fun TestScreen(running: Boolean, players: List<PlayerRow>, onVibrate: (Int) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Surface(Modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 6.dp) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BackButton(stringResource(R.string.test_back), onBack)
                Text(stringResource(R.string.test_title), Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleLarge)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!running) {
                Text(stringResource(R.string.test_start_hint), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            val active = players.filter { it.sources.isNotEmpty() }.ifEmpty { listOf(PlayerRow(1, emptyList(), emptySet())) }
            for (p in active) PlayerTester(p, onVibrate)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerTester(p: PlayerRow, onVibrate: (Int) -> Unit) {
    var state by remember { mutableStateOf(IntArray(13)) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(p.slot, lifecycle) {
        // Only while the screen is visible: no binder traffic once the user switches to a game.
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                withContext(Dispatchers.IO) { com.omnipad.BridgeForegroundService.liveState(p.slot) }?.let { state = it }
                delay(33)
            }
        }
    }
    val isJoycon = p.sources.isNotEmpty() && p.sources.all { it.startsWith("L:") || it.startsWith("R:") }
    val color = if (isJoycon) FamilyColors.JoyCon else FamilyColors.Other
    val context = LocalContext.current
    TintedBlock(color = color) {
        Text(
            stringResource(R.string.test_player, p.slot) +
                if (p.sources.isNotEmpty()) " - " + p.sources.joinToString(" + ") { sourceLabel(context, it) } else "",
            style = MaterialTheme.typography.titleMedium,
        )
        ControllerCanvas(state, color, shapeOf(p), isJoyCon2(p))
        if (state.size >= 13) GyroBars(state[10], state[11], state[12], color)
        val batteries by com.omnipad.BridgeForegroundService.batteries.collectAsState()
        val levels = p.sources.mapNotNull { k -> batteries[k]?.let { sourceLabel(context, k) + " " + it + " %" } }
        if (levels.isNotEmpty()) {
            Text(stringResource(R.string.test_battery, levels.joinToString(" · ")), style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { onVibrate(p.slot) }) { Text(stringResource(R.string.test_vibration)) }
    }
}



/** Which controller the test screen draws for a player. */
private enum class TestShape { FULL, LEFT, RIGHT, LEFT_SIDEWAYS, RIGHT_SIDEWAYS }

/** True when the player is a lone Joy-Con 2 (drawn black with a coloured rail, right one with a C button). */
private fun isJoyCon2(p: PlayerRow) = p.sources.singleOrNull()?.contains("jc2") == true

/** A lone Joy-Con (vertical or sideways) gets its own drawing; anything else is a full controller. */
private fun shapeOf(p: PlayerRow): TestShape {
    val key = p.sources.singleOrNull() ?: return TestShape.FULL
    val side = key in p.sideways
    return when {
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
            val r = measurer.measure(t, androidx.compose.ui.text.TextStyle(fontSize = (u * 0.42f).toSp(), color = if (onColor) Color.White else label))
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
            TestShape.LEFT, TestShape.RIGHT, TestShape.LEFT_SIDEWAYS, TestShape.RIGHT_SIDEWAYS -> {
                val left = shape == TestShape.LEFT || shape == TestShape.LEFT_SIDEWAYS
                val sideways = shape == TestShape.LEFT_SIDEWAYS || shape == TestShape.RIGHT_SIDEWAYS
                val neon = if (left) Color(0xFF0AB9E6) else Color(0xFFFF3C28)
                val shell = if (joyCon2) Color(0xFF2B2D31) else neon
                val keyIdle = Color(0xFF1E2124)
                val keyOn = Color.White
                fun key(c: Offset, pressed: Boolean, t: String, r: Float) {
                    drawCircle(if (pressed) keyOn else keyIdle, r * u, c)
                    val m = measurer.measure(
                        t, androidx.compose.ui.text.TextStyle(fontSize = (u * 0.4f).toSp(), color = if (pressed) Color.Black else Color.White),
                    )
                    drawText(m, topLeft = Offset(c.x - m.size.width / 2f, c.y - m.size.height / 2f))
                }
                fun jcStick(c: Offset, x: Int, y: Int, clicked: Boolean, r: Float) {
                    if (joyCon2) drawCircle(neon, (r + 0.12f) * u, c) // Joy-Con 2: coloured ring around the stick
                    drawCircle(if (clicked) keyOn else keyIdle, r * u, c)
                    drawCircle(Color(0xFF5F6368), (r - 0.3f) * u, c)
                    drawCircle(if (clicked) color else Color(0xFF9AA0A6), 0.38f * u,
                        Offset(c.x + x / 32767f * (r - 0.45f) * u, c.y + y / 32767f * (r - 0.45f) * u))
                }
                // Body: rounded on the outer side, almost square on the rail side.
                fun jcBody(x: Float, y: Float, bw: Float, bh: Float, rail: Char) {
                    val big = androidx.compose.ui.geometry.CornerRadius(minOf(bw, bh) * 0.5f * u)
                    val small = androidx.compose.ui.geometry.CornerRadius(0.25f * u)
                    val tl = at(x, y)
                    val rect = androidx.compose.ui.geometry.RoundRect(
                        tl.x, tl.y, tl.x + bw * u, tl.y + bh * u,
                        topLeftCornerRadius = if (rail == 'L' || rail == 'T') small else big,
                        topRightCornerRadius = if (rail == 'R' || rail == 'T') small else big,
                        bottomRightCornerRadius = if (rail == 'R') small else big,
                        bottomLeftCornerRadius = if (rail == 'L') small else big,
                    )
                    val path = androidx.compose.ui.graphics.Path().apply { addRoundRect(rect) }
                    drawPath(path, shell)
                    drawPath(path, outline, style = Stroke(width = u * 0.08f))
                    // Rail strip (coloured on a Joy-Con 2, dark on a Joy-Con 1)
                    val railColor = if (joyCon2) neon else Color(0xFF3C4043)
                    val t = 0.32f * u
                    when (rail) {
                        'R' -> drawRect(railColor, Offset(tl.x + bw * u - t, tl.y + 0.6f * u), androidx.compose.ui.geometry.Size(t, (bh - 1.2f) * u))
                        'L' -> drawRect(railColor, Offset(tl.x, tl.y + 0.6f * u), androidx.compose.ui.geometry.Size(t, (bh - 1.2f) * u))
                        else -> drawRect(railColor, Offset(tl.x + 0.6f * u, tl.y), androidx.compose.ui.geometry.Size((bw - 1.2f) * u, t))
                    }
                }
                // Four round buttons around [c]: labels / lit bits listed top, right, bottom, left.
                fun cross(c: Offset, labels: List<String>, bits: List<Int>, sp: Float, r: Float) {
                    val d = listOf(Offset(0f, -sp), Offset(sp, 0f), Offset(0f, sp), Offset(-sp, 0f))
                    for (i in 0..3) key(Offset(c.x + d[i].x * u, c.y + d[i].y * u), on(bits[i]), labels[i], r)
                }
                if (!sideways) {
                    if (left) {
                        pill(5.0f, 0f, on(Btn.ZL), "ZL", 3f, lt)
                        pill(5.0f, 1.0f, on(Btn.L), "L", 3f)
                        jcBody(5.6f, 2.0f, 4.4f, 7.4f, 'R')
                        key(at(9.0f, 2.8f), on(Btn.MINUS), "−", 0.32f)
                        jcStick(at(7.7f, 4.2f), lx, ly, on(Btn.LS), 1.05f)
                        cross(at(7.7f, 6.9f), listOf("↑", "→", "↓", "←"), listOf(Btn.UP, Btn.RIGHT, Btn.DOWN, Btn.LEFT), 0.82f, 0.42f)
                        key(at(8.9f, 8.6f), on(Btn.CAPTURE), "◻", 0.3f)
                        pill(10.3f, 3.0f, on(Btn.SL), "SL")
                        pill(10.3f, 7.0f, on(Btn.SR), "SR")
                    } else {
                        pill(8.0f, 0f, on(Btn.ZR), "ZR", 3f, rt)
                        pill(8.0f, 1.0f, on(Btn.R), "R", 3f)
                        jcBody(6.0f, 2.0f, 4.4f, 7.4f, 'L')
                        key(at(7.0f, 2.8f), on(Btn.PLUS), "+", 0.32f)
                        cross(at(8.3f, 4.2f), listOf("X", "A", "B", "Y"), listOf(Btn.X, Btn.A, Btn.B, Btn.Y), 0.82f, 0.42f)
                        jcStick(at(8.3f, 6.9f), rx, ry, on(Btn.RS), 1.05f)
                        key(at(7.1f, 8.6f), on(Btn.HOME), "⌂", 0.3f)
                        if (joyCon2) key(at(7.1f, 7.85f), on(Btn.C), "C", 0.28f)
                        pill(3.9f, 3.0f, on(Btn.SR), "SR")
                        pill(3.9f, 7.0f, on(Btn.SL), "SL")
                    }
                } else {
                    // Held sideways (rail on top). The pad reports mini-controller buttons; each physical
                    // button is drawn where it really is and lit by the logical button it became (Sideways.kt).
                    pill(3.4f, 1.0f, on(Btn.L), "SL", 2.6f)
                    pill(10.0f, 1.0f, on(Btn.R), "SR", 2.6f)
                    jcBody(2.6f, 2.2f, 10.8f, 5.4f, 'T')
                    if (left) {
                        jcStick(at(5.4f, 5.0f), lx, ly, on(Btn.LS), 1.15f)
                        // arrows: ↑ left, → top, ↓ right, ← bottom → logical Y, X, A, B
                        cross(at(10.6f, 5.0f), listOf("→", "↓", "←", "↑"), listOf(Btn.X, Btn.A, Btn.B, Btn.Y), 0.9f, 0.46f)
                        key(at(3.9f, 3.1f), on(Btn.PLUS), "−", 0.32f)
                        key(at(12.1f, 3.1f), on(Btn.HOME), "◻", 0.3f)
                    } else {
                        jcStick(at(10.6f, 5.0f), lx, ly, on(Btn.LS), 1.15f)
                        // Y top, X right, A bottom, B left → logical X, A, B, Y
                        cross(at(5.4f, 5.0f), listOf("Y", "X", "A", "B"), listOf(Btn.X, Btn.A, Btn.B, Btn.Y), 0.9f, 0.46f)
                        key(at(12.1f, 3.1f), on(Btn.PLUS), "+", 0.32f)
                        key(at(3.9f, 3.1f), on(Btn.HOME), "⌂", 0.3f)
                        if (joyCon2) key(at(4.8f, 3.1f), on(Btn.C), "C", 0.28f)
                    }
                }
            }
        }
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
