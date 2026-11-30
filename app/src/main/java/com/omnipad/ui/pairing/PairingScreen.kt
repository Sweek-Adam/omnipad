package com.omnipad.ui.pairing

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.omnipad.BridgeForegroundService
import com.omnipad.R
import com.omnipad.ui.AppState
import com.omnipad.ui.BackTopBar
import com.omnipad.ui.BulletList
import com.omnipad.ui.ControllerIcon
import com.omnipad.ui.ControllerIconTile
import com.omnipad.ui.Hint
import com.omnipad.ui.LineIcon
import com.omnipad.ui.LineIconView
import com.omnipad.ui.SectionTitle
import com.omnipad.ui.SurfaceCard
import com.omnipad.ui.ToggleRow
import com.omnipad.ui.color

private fun openBluetoothSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

/** "Connect a controller": the controller kinds, each opening its pairing steps. */
@Composable
fun PairingListScreen(onBack: () -> Unit, onOpen: (PairingKind) -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackTopBar(stringResource(R.string.pair_title), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.pair_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (k in PairingKind.entries) KindRow(k) { onOpen(k) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun KindRow(kind: PairingKind, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ControllerIconTile(kind.icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(kind.title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(kind.subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LineIconView(LineIcon.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, size = 18.dp)
    }
}

/**
 * Pairing steps of one controller kind: the drawing with the button(s) to press pulsing, the numbered steps, the
 * Bluetooth settings button and the OmniPad source it needs (toggle while stopped, like Settings > Source controllers).
 */
@Composable
fun PairingDetailScreen(kind: PairingKind, app: AppState, shizukuReady: Boolean, onBack: () -> Unit, onSources: () -> Unit) {
    val context = LocalContext.current
    val running by BridgeForegroundService.running.collectAsState()
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackTopBar(stringResource(kind.title), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SurfaceCard(padding = 20.dp) {
                PairingArt(kind, Modifier.align(Alignment.CenterHorizontally))
                Text(
                    stringResource(kind.press), Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                )
            }
            SectionTitle(stringResource(R.string.pair_steps_title))
            SurfaceCard {
                BulletList(stringArrayResource(kind.steps).toList(), numbered = true)
                if (kind.systemPairing) {
                    Button(onClick = { openBluetoothSettings(context) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text(stringResource(R.string.card_sources_open_bluetooth))
                    }
                } else {
                    if (!running) {
                        // Same condition as Home's Start: Shizuku ready and this kind's source on.
                        Button(
                            onClick = { app.start() },
                            enabled = shizukuReady && kind.source.isOn(app.s1, app.s2, app.pads),
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) {
                            Text(stringResource(R.string.main_start))
                        }
                    }
                    OutlinedButton(onClick = { openBluetoothSettings(context) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Text(stringResource(R.string.card_sources_open_bluetooth))
                    }
                    Hint(stringResource(R.string.pair_no_system_pairing))
                }
            }
            SectionTitle(stringResource(R.string.pair_source_title))
            SurfaceCard {
                val source = kind.source
                ToggleRow(stringResource(source.label), source.isOn(app.s1, app.s2, app.pads), !running) { on ->
                    when (source) {
                        PairingSource.SWITCH1 -> app.s1 = on
                        PairingSource.SWITCH2 -> app.s2 = on
                        PairingSource.GAMEPADS -> app.pads = on
                    }
                }
                Hint(stringResource(if (running) R.string.settings_profile_locked else R.string.pair_source_hint))
                TextButton(onClick = onSources, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.pair_open_sources))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The controller drawn large (ControllerIcon) with a pulsing ring on each button to press. */
@Composable
private fun PairingArt(kind: PairingKind, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse",
    )
    Box(modifier.size(180.dp), contentAlignment = Alignment.Center) {
        ControllerIcon(kind.art, size = 180.dp, color = kind.art.color())
        Canvas(Modifier.size(180.dp)) {
            val u = size.minDimension / 56f
            for (s in kind.spots) {
                val c = Offset(s.x * u, s.y * u)
                drawCircle(accent.copy(alpha = (1f - pulse) * 0.9f), (2.5f + 5f * pulse) * u, c, style = Stroke(1.2f * u))
                drawCircle(accent, 1.8f * u, c)
            }
        }
    }
}
