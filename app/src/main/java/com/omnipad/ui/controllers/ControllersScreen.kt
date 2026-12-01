package com.omnipad.ui.controllers

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.omnipad.BridgeForegroundService
import com.omnipad.R
import com.omnipad.ui.AppState
import com.omnipad.ui.CalibrationMode
import com.omnipad.ui.CalibrationsSection
import com.omnipad.ui.ControllerIcon
import com.omnipad.ui.ControllerKind
import com.omnipad.ui.Hint
import com.omnipad.ui.IconShape
import com.omnipad.ui.PlayersContent
import com.omnipad.ui.SurfaceCard
import com.omnipad.ui.TabHeader
import com.omnipad.ui.ToggleRow
import com.omnipad.ui.parsePlayers

/** Controllers tab: players (drag and drop, split / pair / sideways), test, calibrations, gestures reminder. */
@Composable
fun ControllersScreen(
    app: AppState,
    scroll: ScrollState,
    padding: PaddingValues,
    onTest: () -> Unit,
    onCalibrate: (CalibrationMode) -> Unit,
    onPairing: () -> Unit,
) {
    val context = LocalContext.current
    val running by BridgeForegroundService.running.collectAsState()
    val connected by BridgeForegroundService.connected.collectAsState()
    val playersJson by BridgeForegroundService.players.collectAsState()
    val batteries by BridgeForegroundService.batteries.collectAsState()
    val players = parsePlayers(playersJson)
    val active = players.filter { it.sources.isNotEmpty() }
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TabHeader(
            stringResource(R.string.tab_controllers),
            if (active.size > 1) stringResource(R.string.players_drag_hint) else null,
        )
        val empty = !running || active.isEmpty()
        // The empty card has its own button: only one "Connect a controller" on screen.
        if (!empty) {
            FilledTonalButton(onClick = onPairing, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.pair_title))
            }
        }
        SurfaceCard(padding = 12.dp) {
            ToggleRow(stringResource(R.string.card_players_merge_all), app.mergeAll, true) { app.saveMergeAll(it) }
        }
        if (empty) {
            SurfaceCard(padding = 24.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    ControllerIcon(ControllerKind(IconShape.PAIR), size = 52.dp, color = MaterialTheme.colorScheme.outline)
                    ControllerIcon(ControllerKind(IconShape.XBOX), size = 52.dp, color = MaterialTheme.colorScheme.outline)
                }
                Text(
                    stringResource(if (!running) R.string.players_start_hint else R.string.players_none_connected),
                    Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                )
                if (running) Hint(stringResource(R.string.home_empty_hint), Modifier.fillMaxWidth())
                Button(onClick = onPairing, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(stringResource(R.string.pair_title))
                }
            }
        } else {
            val runningType by BridgeForegroundService.runningProfile.collectAsState()
            PlayersContent(
                players, batteries, onTest = onTest, onCalibrateSticks = { onCalibrate(CalibrationMode.STICKS) },
                playerTypes = com.omnipad.shell.parsePlayerTypes(app.playerTypes), globalType = runningType ?: app.profile,
                onType = app::setPlayerType,
            ) { action, a, b ->
                BridgeForegroundService.playerAction(context, action, a, b)
            }
        }
        CalibrationsSection(connected, onCalibrate)
        SurfaceCard(color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Text(stringResource(R.string.controllers_gestures_title), style = MaterialTheme.typography.titleSmall)
            Hint(stringResource(R.string.players_gestures_hint))
        }
        Spacer(Modifier.height(16.dp))
    }
}
