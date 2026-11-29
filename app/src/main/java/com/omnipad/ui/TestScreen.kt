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

private val buttonLabels = listOf(
    Btn.UP to "↑", Btn.DOWN to "↓", Btn.LEFT to "←", Btn.RIGHT to "→",
    Btn.A to "A", Btn.B to "B", Btn.X to "X", Btn.Y to "Y",
    Btn.L to "L", Btn.R to "R", Btn.ZL to "ZL", Btn.ZR to "ZR",
    Btn.MINUS to "−", Btn.PLUS to "+", Btn.HOME to "Home", Btn.CAPTURE to "Capture",
    Btn.LS to "LS", Btn.RS to "RS",
)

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
    var state by remember { mutableStateOf(IntArray(7)) }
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((bit, label) in buttonLabels) {
                val on = state[0] and bit != 0
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp))
                        .background(if (on) color else MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) { Text(label, color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Stick(stringResource(R.string.test_stick_left), state[1], state[2], color)
            Stick(stringResource(R.string.test_stick_right), state[3], state[4], color)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Trigger("ZL", state[5], color)
                Trigger("ZR", state[6], color)
            }
        }
        OutlinedButton(onClick = { onVibrate(p.slot) }) { Text(stringResource(R.string.test_vibration)) }
    }
}

@Composable
private fun Stick(label: String, x: Int, y: Int, color: Color) {
    val ring = MaterialTheme.colorScheme.outline
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(84.dp)) {
            val r = size.minDimension / 2
            drawCircle(ring, r - 2, style = Stroke(width = 3f))
            val c = Offset(center.x + x / 32767f * (r - 10), center.y + y / 32767f * (r - 10))
            drawCircle(color, 10f.coerceAtLeast(r / 6), c)
        }
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Trigger(label: String, value: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.width(28.dp), style = MaterialTheme.typography.bodySmall)
        Box(Modifier.width(90.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.width((90 * value / 255f).dp).height(12.dp).background(color))
        }
    }
}
