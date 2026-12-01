package com.omnipad.ui.home

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnipad.BridgeForegroundService
import com.omnipad.PROFILE_LABELS
import com.omnipad.R
import com.omnipad.ui.AppState
import com.omnipad.ui.CalibrationMode
import com.omnipad.ui.ControllerIcon
import com.omnipad.ui.ControllerIconTile
import com.omnipad.ui.ControllerKind
import com.omnipad.ui.ExpandChevron
import com.omnipad.ui.HeroPadGlyph
import com.omnipad.ui.Hint
import com.omnipad.ui.IconShape
import com.omnipad.ui.LineIcon
import com.omnipad.ui.LineIconView
import com.omnipad.ui.PlayerRow
import com.omnipad.ui.SectionTitle
import com.omnipad.ui.SurfaceCard
import com.omnipad.ui.TypeChip
import com.omnipad.ui.batteryText
import com.omnipad.ui.controllerKind
import com.omnipad.ui.controllerType
import com.omnipad.ui.parsePlayers
import com.omnipad.ui.playerTitle
import com.omnipad.ui.rememberExpanded
import com.omnipad.ui.setup.SETUP_STEP_COUNT
import com.omnipad.ui.setup.SetupState
import com.omnipad.ui.setup.ShizukuLevel
import com.omnipad.ui.setup.shizukuStatus
import com.omnipad.ui.setup.ShizukuStatus
import com.omnipad.ui.setup.shizukuStatusLabel
import com.omnipad.ui.theme.OverlineStyle
import com.omnipad.ui.theme.StatusColors
import java.util.Calendar

private val setupStepTitles = listOf(
    R.string.guide_step_install_title, R.string.guide_step_dev_title, R.string.guide_step_wifi_title,
    R.string.guide_step_wireless_title, R.string.guide_step_pair_title, R.string.guide_step_start_title,
    R.string.guide_step_allow_title, R.string.guide_step_battery_title,
)

/** Home tab: Shizuku state, the Start / Stop hero, quick actions, connected controllers and the status log. */
@Composable
fun HomeScreen(
    app: AppState,
    setup: SetupState,
    scroll: ScrollState,
    padding: PaddingValues,
    onOpenSetup: () -> Unit,
    onTest: () -> Unit,
    onCalibrate: (CalibrationMode) -> Unit,
    onButtonProfiles: () -> Unit,
    onAppProfiles: () -> Unit,
    onTouchLayouts: () -> Unit,
    onPairing: () -> Unit,
    onGames: () -> Unit,
) {
    val running by BridgeForegroundService.running.collectAsState()
    val connected by BridgeForegroundService.connected.collectAsState()
    val playersJson by BridgeForegroundService.players.collectAsState()
    val batteries by BridgeForegroundService.batteries.collectAsState()
    val status by BridgeForegroundService.status.collectAsState()
    val players = parsePlayers(playersJson).filter { it.sources.isNotEmpty() }
    val shizuku = shizukuStatus(setup)

    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(greeting(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            }
            ShizukuChip(shizuku, onOpenSetup)
        }
        AnimatedVisibility(shizuku.level != ShizukuLevel.READY, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            ShizukuBanner(shizuku.level, shizuku.current, onOpenSetup)
        }
        Hero(app, running, setup.ready, players.size)
        com.omnipad.ui.settings.EmulatedCard(app, running)
        QuickActions(connected, onTest, onCalibrate)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutTile(LineIcon.PROFILES, stringResource(R.string.home_button_profiles), Modifier.weight(1f), onButtonProfiles)
            ShortcutTile(LineIcon.APPS, stringResource(R.string.home_app_profiles), Modifier.weight(1f), onAppProfiles)
            ShortcutTile(LineIcon.TOUCH, stringResource(R.string.home_touch_layouts), Modifier.weight(1f), onTouchLayouts)
        }
        GamesEntry(onGames)
        SectionTitle(stringResource(R.string.home_connected_title))
        when {
            !running -> EmptyControllers(stringResource(R.string.players_start_hint), onPairing = onPairing)
            players.isEmpty() -> EmptyControllers(
                stringResource(R.string.players_none_connected), stringResource(R.string.home_empty_hint), onPairing,
            )
            else -> for (p in players) {
                // The type this player's virtual pad really has (C6), as the shell reports it.
                val type = p.emulated.takeIf { it in PROFILE_LABELS.indices } ?: app.typeOf(p.slot)
                ControllerRow(p, batteries, PROFILE_LABELS[type])
            }
        }
        PlayTimeCard()
        Details(status)
        Text(
            stringResource(R.string.main_credits, com.omnipad.BuildConfig.VERSION_NAME),
            Modifier.fillMaxWidth().padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun greeting(): String {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    return stringResource(
        when (hour) {
            in 5..11 -> R.string.home_greeting_morning
            in 12..17 -> R.string.home_greeting_afternoon
            else -> R.string.home_greeting_evening
        },
    )
}

private fun levelColor(level: ShizukuLevel) = when (level) {
    ShizukuLevel.READY -> StatusColors.Ready
    ShizukuLevel.TODO -> StatusColors.Warning
    ShizukuLevel.STOPPED -> StatusColors.Error
}

@Composable
private fun ShizukuChip(status: ShizukuStatus, onClick: () -> Unit) {
    val level = status.level
    val dot by animateColorAsState(levelColor(level), label = "dot")
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Text(
            shizukuStatusLabel(status),
            style = MaterialTheme.typography.labelLarge, fontSize = 13.sp,
        )
    }
}

@Composable
private fun ShizukuBanner(level: ShizukuLevel, current: Int, onClick: () -> Unit) {
    val c = levelColor(level)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.copy(alpha = 0.16f))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(c))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (level == ShizukuLevel.STOPPED) {
                Text(stringResource(R.string.home_banner_stopped_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_banner_stopped_text), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(stringResource(R.string.home_banner_todo_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                val step = current.coerceAtMost(SETUP_STEP_COUNT - 1)
                Text(
                    stringResource(R.string.home_banner_todo_text, step + 1, stringResource(setupStepTitles[step])),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        LineIconView(LineIcon.CHEVRON, MaterialTheme.colorScheme.onSurface, size = 18.dp)
    }
}

@Composable
private fun Hero(app: AppState, running: Boolean, shizukuReady: Boolean, playerCount: Int) {
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current
    val canStart = shizukuReady && (app.s1 || app.s2 || app.pads)
    // While running, the type the virtual pad really has (a per-app rule may apply another than the saved one).
    val runningType by BridgeForegroundService.runningProfile.collectAsState()
    val shownType = runningType ?: app.profile
    val runningTypes by BridgeForegroundService.runningPlayerTypes.collectAsState()
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(accent.copy(alpha = if (running) 0.28f else 0.14f), MaterialTheme.colorScheme.surfaceContainer)))
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(if (running) R.string.home_active else R.string.home_stopped).uppercase(),
                    style = OverlineStyle, color = if (running) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.home_profile_label, PROFILE_LABELS.getOrElse(shownType) { PROFILE_LABELS[0] }),
                    style = MaterialTheme.typography.headlineSmall,
                )
                val touchpad = com.omnipad.cursorFor(shownType, runningTypes ?: app.playerTypes, app.cursor) == 1 // player 1's type decides
                val cursor = stringResource(if (touchpad) R.string.card_cursor_touchpad else R.string.card_cursor_mouse)
                Text(
                    when {
                        running -> (if (playerCount <= 1) stringResource(R.string.card_players_one)
                        else stringResource(R.string.card_players_count, playerCount)) + " · " + cursor
                        !shizukuReady -> stringResource(R.string.main_status_need_shizuku)
                        !(app.s1 || app.s2 || app.pads) -> stringResource(R.string.main_status_need_source)
                        else -> stringResource(R.string.main_status_ready)
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HeroPadGlyph(if (running) accent else MaterialTheme.colorScheme.outline)
        }
        Button(
            onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                if (running) app.stop() else app.start()
            },
            enabled = running || canStart,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = MaterialTheme.colorScheme.onPrimary),
        ) {
            AnimatedContent(running, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "startStop") { on ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineIconView(if (on) LineIcon.STOP else LineIcon.PLAY, androidx.compose.material3.LocalContentColor.current, size = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(if (on) R.string.main_stop else R.string.main_start), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun QuickActions(connected: Boolean, onTest: () -> Unit, onCalibrate: (CalibrationMode) -> Unit) {
    var calibMenu by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        QuickAction(LineIcon.TEST, stringResource(R.string.main_test), Modifier.weight(1f), onTest)
        Box(Modifier.weight(1f)) {
            QuickAction(LineIcon.CALIBRATE, stringResource(R.string.home_calibrate), Modifier.fillMaxWidth()) { calibMenu = true }
            DropdownMenu(expanded = calibMenu, onDismissRequest = { calibMenu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.card_calib_gyro)) }, enabled = connected,
                    onClick = { calibMenu = false; onCalibrate(CalibrationMode.GYRO) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.card_calib_sticks)) }, enabled = connected,
                    onClick = { calibMenu = false; onCalibrate(CalibrationMode.STICKS) },
                )
                if (!connected) {
                    Text(
                        stringResource(R.string.card_calib_need_running),
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).width(240.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Shortcut to a settings page: icon above a label of up to two lines. */
@Composable
private fun ShortcutTile(icon: LineIcon, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(84.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick).padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LineIconView(icon, MaterialTheme.colorScheme.primary, size = 20.dp)
        Text(
            label, style = MaterialTheme.typography.labelLarge, fontSize = 13.sp, maxLines = 2, lineHeight = 16.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** "My games": full-width entry to the game library, under the shortcuts. */
@Composable
private fun GamesEntry(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LineIconView(LineIcon.GAMEPAD, MaterialTheme.colorScheme.primary, size = 22.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.games_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.home_games_summary),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LineIconView(LineIcon.CHEVRON, MaterialTheme.colorScheme.onSurfaceVariant, size = 18.dp)
    }
}

@Composable
private fun QuickAction(icon: LineIcon, label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(52.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        LineIconView(icon, MaterialTheme.colorScheme.primary, size = 18.dp)
        Text(label, style = MaterialTheme.typography.labelLarge, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun ControllerRow(p: PlayerRow, batteries: Map<String, Int>, emulated: String) {
    val context = LocalContext.current
    val estimates by BridgeForegroundService.batteryEstimates.collectAsState()
    val clones = p.clones(context)
    val kind = controllerKind(p.sources, p.families, clones)
    val type = controllerType(p.sources, p.families, clones)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ControllerIconTile(kind)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(playerTitle(context, p, clones), style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(
                    stringResource(R.string.test_player, p.slot), emulated, batteryText(context, p, batteries),
                    com.omnipad.ui.playerRemaining(p, estimates)?.let { com.omnipad.ui.remainingText(context, it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TypeChip(type, gen2 = kind.gen2)
    }
}

/** No controller: a calm illustration and what to do. */
@Composable
private fun EmptyControllers(text: String, hint: String? = null, onPairing: () -> Unit) {
    SurfaceCard(padding = 24.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            ControllerIcon(ControllerKind(IconShape.LEFT), size = 44.dp, color = MaterialTheme.colorScheme.outline)
            ControllerIcon(ControllerKind(IconShape.DUALSENSE), size = 44.dp, color = MaterialTheme.colorScheme.outline)
            ControllerIcon(ControllerKind(IconShape.RIGHT), size = 44.dp, color = MaterialTheme.colorScheme.outline)
        }
        Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (hint != null) Hint(hint, Modifier.fillMaxWidth())
        // "Connect a controller": how to pair each kind.
        OutlinedButton(onClick = onPairing, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text(stringResource(R.string.pair_title))
        }
    }
}

/** Status log of the bridge (diagnostics), folded by default. */
@Composable
private fun Details(status: String) {
    val expanded = rememberExpanded("home_details", default = false)
    SurfaceCard(color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { expanded.value = !expanded.value },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.home_details), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            ExpandChevron(expanded.value, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(expanded.value) {
            Text(
                status.ifBlank { stringResource(R.string.home_details_empty) },
                fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                color = if (status.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            )
        }
    }
}
