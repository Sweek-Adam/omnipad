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
        ControllerCanvas(state, color, shapeOf(p))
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
private fun ControllerCanvas(state: IntArray, color: Color, shape: TestShape) {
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
            // Vertical left Joy-Con: rail on its right (SL above SR), stick above the arrows.
            TestShape.LEFT -> {
                pill(5.0f, 0f, on(Btn.ZL), "ZL", 3f, lt)
                pill(5.0f, 1.0f, on(Btn.L), "L", 3f)
                bodyRect(5.6f, 2.0f, 4.4f, 7.4f, 1.8f)
                rail(9.6f, 2.6f, 0.4f, 6.2f)
                button(at(9.0f, 2.7f), on(Btn.MINUS), "−", 0.32f)
                stick(at(7.7f, 4.2f), lx, ly, on(Btn.LS), 1.05f)
                dpad(at(7.7f, 6.9f), 0.82f, 0.42f)
                button(at(8.9f, 8.7f), on(Btn.CAPTURE), "◻", 0.32f)
                pill(10.3f, 3.0f, on(Btn.SL), "SL")
                pill(10.3f, 7.0f, on(Btn.SR), "SR")
            }
            // Vertical right Joy-Con: rail on its left (SR above SL), buttons above the stick.
            TestShape.RIGHT -> {
                pill(8.0f, 0f, on(Btn.ZR), "ZR", 3f, rt)
                pill(8.0f, 1.0f, on(Btn.R), "R", 3f)
                bodyRect(6.0f, 2.0f, 4.4f, 7.4f, 1.8f)
                rail(6.0f, 2.6f, 0.4f, 6.2f)
                button(at(7.0f, 2.7f), on(Btn.PLUS), "+", 0.32f)
                face(at(8.3f, 4.2f), 0.82f, 0.42f)
                stick(at(8.3f, 6.9f), rx, ry, on(Btn.RS), 1.05f)
                button(at(7.1f, 8.7f), on(Btn.HOME), "⌂", 0.32f)
                pill(3.9f, 3.0f, on(Btn.SR), "SR")
                pill(3.9f, 7.0f, on(Btn.SL), "SL")
            }
            // Sideways: the rail is on top and SL / SR are the L / R shoulders of the mini-controller.
            TestShape.LEFT_SIDEWAYS, TestShape.RIGHT_SIDEWAYS -> {
                val left = shape == TestShape.LEFT_SIDEWAYS
                pill(3.4f, 1.0f, on(Btn.L), "L (SL)", 2.8f)
                pill(9.8f, 1.0f, on(Btn.R), "R (SR)", 2.8f)
                bodyRect(2.6f, 2.2f, 10.8f, 5.4f, 2.4f)
                rail(4.0f, 2.2f, 8f, 0.35f)
                stick(at(if (left) 5.4f else 10.6f, 4.9f), lx, ly, on(Btn.LS), 1.15f)
                face(at(if (left) 10.6f else 5.4f, 4.9f), 0.9f, 0.48f)
                button(at(8f, 3.8f), on(Btn.PLUS), "+", 0.34f)
                button(at(8f, 6.0f), on(Btn.HOME), "⌂", 0.34f)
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
