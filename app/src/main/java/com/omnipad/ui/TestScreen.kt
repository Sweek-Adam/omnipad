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
                FilledTonalButton(onClick = onBack) {
                    Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("  " + stringResource(R.string.test_back), style = MaterialTheme.typography.titleSmall)
                }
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
        ControllerCanvas(state, color)
        if (state.size >= 13) GyroBars(state[10], state[11], state[12], color)
        val batteries by com.omnipad.BridgeForegroundService.batteries.collectAsState()
        val levels = p.sources.mapNotNull { k -> batteries[k]?.let { sourceLabel(context, k) + " " + it + " %" } }
        if (levels.isNotEmpty()) {
            Text(stringResource(R.string.test_battery, levels.joinToString(" · ")), style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { onVibrate(p.slot) }) { Text(stringResource(R.string.test_vibration)) }
    }
}



/**
 * A gamepad drawn live: D-pad, A/B/X/Y diamond (Nintendo positions), shoulders and triggers (filled with the
 * analog value), −/+, Home, Capture and both sticks. [state] = VirtualPad.liveState().
 */
@Composable
private fun ControllerCanvas(state: IntArray, color: Color) {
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
        // shoulders and triggers
        fun shoulder(x: Float, y: Float, pressed: Boolean, t: String, fill: Float = if (pressed) 1f else 0f) {
            val tl = at(x, y)
            val sz = androidx.compose.ui.geometry.Size(3.4f * u, 0.9f * u)
            drawRoundRect(idle, tl, sz, androidx.compose.ui.geometry.CornerRadius(u * 0.3f))
            if (fill > 0f) drawRoundRect(color, tl, androidx.compose.ui.geometry.Size(sz.width * fill, sz.height), androidx.compose.ui.geometry.CornerRadius(u * 0.3f))
            text(t, Offset(tl.x + sz.width / 2, tl.y + sz.height / 2), fill > 0.5f)
        }
        shoulder(1.2f, 0f, on(Btn.ZL), "ZL", maxOf(if (on(Btn.ZL)) 1f else 0f, state.getOrElse(5) { 0 } / 255f))
        shoulder(11.4f, 0f, on(Btn.ZR), "ZR", maxOf(if (on(Btn.ZR)) 1f else 0f, state.getOrElse(6) { 0 } / 255f))
        shoulder(1.2f, 1.1f, on(Btn.L), "L")
        shoulder(11.4f, 1.1f, on(Btn.R), "R")
        // body
        drawRoundRect(body, at(0.4f, 2.2f), androidx.compose.ui.geometry.Size(15.2f * u, 7f * u), androidx.compose.ui.geometry.CornerRadius(u * 2.5f))
        drawRoundRect(outline, at(0.4f, 2.2f), androidx.compose.ui.geometry.Size(15.2f * u, 7f * u), androidx.compose.ui.geometry.CornerRadius(u * 2.5f), style = Stroke(width = u * 0.08f))
        fun button(c: Offset, pressed: Boolean, t: String, r: Float = 0.55f) {
            drawCircle(if (pressed) color else idle, r * u, c)
            text(t, c, pressed)
        }
        // D-pad (left)
        val d = at(3.2f, 4.2f)
        button(Offset(d.x, d.y - 0.95f * u), on(Btn.UP), "↑")
        button(Offset(d.x, d.y + 0.95f * u), on(Btn.DOWN), "↓")
        button(Offset(d.x - 0.95f * u, d.y), on(Btn.LEFT), "←")
        button(Offset(d.x + 0.95f * u, d.y), on(Btn.RIGHT), "→")
        // face buttons (right): X top, A right, B bottom, Y left
        val f = at(12.8f, 4.2f)
        button(Offset(f.x, f.y - 0.95f * u), on(Btn.X), "X")
        button(Offset(f.x + 0.95f * u, f.y), on(Btn.A), "A")
        button(Offset(f.x, f.y + 0.95f * u), on(Btn.B), "B")
        button(Offset(f.x - 0.95f * u, f.y), on(Btn.Y), "Y")
        // centre buttons
        button(at(6.4f, 3.4f), on(Btn.MINUS), "−", 0.38f)
        button(at(9.6f, 3.4f), on(Btn.PLUS), "+", 0.38f)
        button(at(6.9f, 4.8f), on(Btn.CAPTURE), "◻", 0.38f)
        button(at(9.1f, 4.8f), on(Btn.HOME), "⌂", 0.38f)
        // sticks
        fun stick(c: Offset, x: Int, y: Int, clicked: Boolean) {
            drawCircle(if (clicked) color.copy(alpha = 0.35f) else idle, 1.2f * u, c)
            drawCircle(outline, 1.2f * u, c, style = Stroke(width = u * 0.08f))
            drawCircle(color, 0.45f * u, Offset(c.x + x / 32767f * 0.75f * u, c.y + y / 32767f * 0.75f * u))
        }
        stick(at(5.6f, 7f), state.getOrElse(1) { 0 }, state.getOrElse(2) { 0 }, on(Btn.LS))
        stick(at(10.4f, 7f), state.getOrElse(3) { 0 }, state.getOrElse(4) { 0 }, on(Btn.RS))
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
