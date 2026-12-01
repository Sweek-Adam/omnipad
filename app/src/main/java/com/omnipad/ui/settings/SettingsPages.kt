package com.omnipad.ui.settings

import com.omnipad.shell.effectiveType
import com.omnipad.shell.parsePlayerTypes
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.omnipad.BridgeForegroundService
import com.omnipad.BuildConfig
import com.omnipad.DEFAULT_PROFILE
import com.omnipad.DiagnosticsCollector
import com.omnipad.R
import com.omnipad.RemapProfile
import com.omnipad.RemapStore
import com.omnipad.shell.Profile
import com.omnipad.ui.AppProfilesCard
import com.omnipad.ui.AppState
import com.omnipad.ui.AutoStopRow
import com.omnipad.ui.BackTopBar
import com.omnipad.ui.BackupCard
import com.omnipad.ui.ControllerType
import com.omnipad.ui.GyroAimRow
import com.omnipad.ui.HoldCard
import com.omnipad.ui.OneHandCard
import com.omnipad.ui.Hint
import com.omnipad.ui.LedsCard
import com.omnipad.ui.LocalSectionMode
import com.omnipad.ui.PointerHelp
import com.omnipad.ui.SectionMode
import com.omnipad.ui.SectionTitle
import com.omnipad.ui.SettingsPage
import com.omnipad.ui.SticksCard
import com.omnipad.ui.SurfaceCard
import com.omnipad.ui.ToggleRow
import com.omnipad.ui.TouchLayoutsCard
import com.omnipad.ui.TurboCard
import com.omnipad.ui.TypeChip
import com.omnipad.ui.TypeDot
import com.omnipad.ui.UpdatesContent

/** A settings page: top bar with back, then the page's cards (open, without fold headers). */
@Composable
fun SettingsDetailScreen(
    page: SettingsPage,
    app: AppState,
    onBack: () -> Unit,
    onEditTouch: (String) -> Unit,
    onEditRemap: (RemapProfile) -> Unit,
    onImported: () -> Unit,
    onOpenPage: (SettingsPage) -> Unit = {},
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackTopBar(stringResource(page.title), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CompositionLocalProvider(LocalSectionMode provides SectionMode(flat = true, showTitles = page == SettingsPage.STICKS_TURBO)) {
                when (page) {
                    SettingsPage.SOURCES -> SourcesPage(app)
                    SettingsPage.POINTER -> PointerPage(app)
                    SettingsPage.RUMBLE -> RumblePage(app)
                    SettingsPage.GYRO -> GyroPage(app)
                    SettingsPage.STICKS_TURBO -> { SticksCard(); TurboCard(); HoldCard(); OneHandCard() }
                    SettingsPage.REMAP -> RemapPage(app, onEditRemap)
                    SettingsPage.MACROS -> com.omnipad.ui.MacrosPage()
                    SettingsPage.APP_PROFILES -> AppProfilesCard(app.remapVersion, onEditTouch)
                    SettingsPage.TOUCH -> TouchLayoutsCard { onEditTouch(it ?: "") }
                    SettingsPage.AUTO -> SurfaceCard {
                        ToggleRow(stringResource(R.string.card_sources_autostart), app.autoStart, true) { app.saveAutoStart(it) }
                        AutoStopRow(app.autoStop) { app.saveAutoStop(it) }
                    }
                    SettingsPage.BUTTONS -> ButtonsPage(app)
                    SettingsPage.LEDS -> LedsCard()
                    SettingsPage.BATTERY -> BatteryPage()
                    SettingsPage.BACKUP -> BackupCard(onImported)
                    SettingsPage.UPDATES -> SurfaceCard { UpdatesContent(LocalContext.current) }
                    SettingsPage.ABOUT -> AboutPage { onOpenPage(SettingsPage.AUTOMATION) }
                    SettingsPage.AUTOMATION -> AutomationPage()
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun running(): Boolean = BridgeForegroundService.running.collectAsState().value

/** Emulated type the running bridge uses (a per-app rule may apply another than the saved one), null when stopped. */
@Composable
private fun runningProfile(): Int? = BridgeForegroundService.runningProfile.collectAsState().value

/** Per-player types the running bridge uses (none under a per-app rule), null when stopped. */
@Composable
private fun runningPlayerTypes(): String? = BridgeForegroundService.runningPlayerTypes.collectAsState().value

@Composable
private fun SourcesPage(app: AppState) {
    val context = LocalContext.current
    val running = running()
    SourceCard(ControllerType.SWITCH1) {
        ToggleRow(stringResource(R.string.card_sources_switch1), app.s1, !running) { app.s1 = it }
        Hint(stringResource(R.string.card_sources_switch1_hint))
        OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.card_sources_open_bluetooth))
        }
    }
    SourceCard(ControllerType.SWITCH2) {
        ToggleRow(stringResource(R.string.card_sources_switch2), app.s2, !running) { app.s2 = it }
        Hint(stringResource(R.string.card_sources_switch2_hint))
    }
    SourceCard(null) {
        ToggleRow(stringResource(R.string.card_sources_gamepads), app.pads, !running) { app.pads = it }
        Hint(stringResource(R.string.card_sources_gamepads_hint))
    }
    if (running) Hint(stringResource(R.string.settings_profile_locked))
}

/** A source card marked with its type chip, or the dots of every other family ([type] null). */
@Composable
private fun SourceCard(type: ControllerType?, content: @Composable ColumnScope.() -> Unit) {
    SurfaceCard {
        if (type != null) TypeChip(type)
        else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (t in listOf(ControllerType.XBOX, ControllerType.PLAYSTATION, ControllerType.STADIA, ControllerType.OTHER)) TypeDot(t, size = 14.dp)
        }
        content()
    }
}

@Composable
private fun PointerPage(app: AppState) {
    val running = running()
    val labels = listOf(stringResource(R.string.card_cursor_mouse), stringResource(R.string.card_cursor_touchpad))
    SurfaceCard {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = app.cursor == i,
                    onClick = { app.cursor = i; app.pushPointer() },
                    shape = SegmentedButtonDefaults.itemShape(i, labels.size),
                    enabled = !running && (i == 0 || app.typeOf(1) == Profile.DUALSENSE), // only player 1 has a pointer
                ) { Text(label) }
            }
        }
        Hint(
            if (app.effectiveCursor == 1) stringResource(R.string.card_cursor_touchpad_hint)
            else stringResource(R.string.card_cursor_mouse_hint),
        )
        Text(stringResource(R.string.card_cursor_speed, app.speed.toInt()), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = app.speed, onValueChange = { app.speed = it }, onValueChangeFinished = { app.pushPointer() },
            valueRange = 300f..4000f, steps = 36,
        )
        Text(stringResource(R.string.card_cursor_sensitivity, app.sens.toInt()), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = app.sens, onValueChange = { app.sens = it }, onValueChangeFinished = { app.pushPointer() },
            valueRange = 1f..10f, steps = 8,
        )
        if (running) Hint(stringResource(R.string.card_cursor_live))
    }
    SectionTitle(stringResource(R.string.card_cursor_controls))
    PointerHelp()
}

@Composable
private fun RumblePage(app: AppState) {
    val context = LocalContext.current
    val running = running()
    // Player 1's virtual pad (its type may differ from the global one, C6).
    val type = effectiveType(runningProfile() ?: app.profile, parsePlayerTypes(runningPlayerTypes() ?: app.playerTypes), 1)
    SurfaceCard {
        ToggleRow(stringResource(R.string.card_rumble_toggle), app.rumbleOn, true) { app.rumbleOn = it; app.pushRumble() }
        Text(stringResource(R.string.card_rumble_intensity, app.rumbleIntensity.toInt()), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = app.rumbleIntensity, onValueChange = { app.rumbleIntensity = it },
            onValueChangeFinished = { app.pushRumble() }, valueRange = 0f..100f, steps = 9, enabled = app.rumbleOn,
        )
        ToggleRow(stringResource(R.string.card_rumble_phone_fallback), app.phoneRumble, app.rumbleOn) {
            app.phoneRumble = it; app.pushRumble()
        }
        OutlinedButton(
            onClick = { testVirtualPadRumble(context, type) }, enabled = running && app.rumbleOn,
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.card_rumble_test)) }
        Hint(stringResource(R.string.card_rumble_test_hint))
    }
}

@Composable
private fun GyroPage(app: AppState) {
    val context = LocalContext.current
    val running = running()
    val global = runningProfile() ?: app.profile
    val overrides = parsePlayerTypes(runningPlayerTypes() ?: app.playerTypes)
    // Player 1's pad for the readout; the gyro exists as soon as one player is not an Xbox controller (C6).
    val type = effectiveType(global, overrides, 1)
    val hasGyro = global != Profile.XBOX || overrides.values.any { it != Profile.XBOX }
    SurfaceCard {
        ToggleRow(stringResource(R.string.card_motion_toggle), app.motionOn && hasGyro, !running && hasGyro) { app.saveMotion(it) }
        if (!hasGyro) {
            Hint(stringResource(R.string.card_motion_no_gyro))
        } else {
            Hint(stringResource(R.string.card_motion_hint))
            OutlinedButton(
                onClick = { BridgeForegroundService.recenterGyro(context) },
                enabled = running && app.motionOn, modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.card_motion_recenter)) }
            if (running && app.motionOn) MotionReadout(type)
        }
    }
    // Gyro aim works with every profile (the rotation goes into the right stick).
    SurfaceCard { GyroAimRow() }
    // DSU works with every profile (it is the only gyro path for the Xbox profile).
    SurfaceCard {
        ToggleRow(stringResource(R.string.card_motion_dsu), app.dsuOn, !running) { app.saveDsu(it) }
        Hint(stringResource(R.string.card_motion_dsu_hint))
    }
}

/** Button remap profiles: pick the active one, edit, create, delete (with confirmation). */
@Composable
private fun RemapPage(app: AppState, onEdit: (RemapProfile) -> Unit) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    @Suppress("UNUSED_VARIABLE") val rv = app.remapVersion // read again after edits
    val profiles = RemapStore.profiles(context)
    val active = RemapStore.activeName(context)
    val import = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) com.omnipad.ui.importShared(context, uri) { app.remapVersion++ } }
    SurfaceCard {
        for (prof in profiles) {
            val select = {
                RemapStore.setActive(context, prof.name)
                app.remapVersion++
                app.push()
            }
            val isActive = prof.name == active
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = select),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = isActive, onClick = select)
                Text(RemapStore.displayName(context, prof.name), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
            // The actions of the active profile under it (the default one cannot be edited, shared or deleted).
            if (isActive && prof.name != DEFAULT_PROFILE) {
                Row(Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onEdit(prof) }) { Text(stringResource(R.string.card_remap_edit)) }
                    TextButton(onClick = {
                        com.omnipad.ui.shareItem(context, com.omnipad.SharedItem.RemapShare(prof.name, prof.text))
                    }) { Text(stringResource(R.string.share_action)) }
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(stringResource(R.string.card_remap_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        // A line between the profiles and the actions for the whole page, then the two at full width.
        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        androidx.compose.material3.Button(onClick = {
            var n = profiles.size
            while (profiles.any { it.name == context.getString(R.string.card_remap_new_profile, n) }) n++
            onEdit(RemapProfile(context.getString(R.string.card_remap_new_profile, n), ""))
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.card_remap_new)) }
        OutlinedButton(
            onClick = { import.launch(com.omnipad.ui.SHARE_MIME_TYPES) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.share_import)) }
        Hint(stringResource(R.string.card_remap_hint))
        Hint(stringResource(R.string.share_hint))
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.remap_delete_confirm, RemapStore.displayName(context, active))) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    RemapStore.saveProfiles(context, profiles.filter { it.name != active })
                    RemapStore.setActive(context, DEFAULT_PROFILE)
                    app.remapVersion++
                    app.push()
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

/** Batteries: the evening reminder (off by default), and what OmniPad tells about batteries anyway. */
@Composable
private fun BatteryPage() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(com.omnipad.BatteryReminder.enabled(context)) }
    SurfaceCard {
        ToggleRow(stringResource(R.string.battery_reminder_toggle), on, true) {
            on = it
            context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit()
                .putBoolean(com.omnipad.BatteryReminder.PREF, it).apply()
            com.omnipad.BatteryReminder.schedule(context)
        }
        Hint(stringResource(R.string.battery_reminder_hint))
    }
    SurfaceCard { Hint(stringResource(R.string.battery_info_hint)) }
}

@Composable
private fun AboutPage(onAutomation: () -> Unit) {
    SurfaceCard(padding = 24.dp) {
        Image(
            painterResource(R.drawable.ic_launcher_foreground), contentDescription = null,
            modifier = Modifier.size(112.dp).align(Alignment.CenterHorizontally),
        )
        Text(
            stringResource(R.string.app_name), Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center,
        )
        Text(stringResource(R.string.main_tagline), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.main_credits, BuildConfig.VERSION_NAME), Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
    SectionTitle(stringResource(R.string.about_types_title))
    SurfaceCard {
        for (t in ControllerType.entries) {
            Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TypeDot(t, size = 18.dp)
                Text(stringResource(t.label), style = MaterialTheme.typography.bodyLarge)
            }
        }
        Hint(stringResource(R.string.about_types_principle))
    }
    SurfaceCard(padding = 0.dp) {
        ListRow(stringResource(R.string.settings_automation), stringResource(R.string.about_automation_summary), last = true, onClick = onAutomation)
    }
    DiagnosticsSection()
}

/** Diagnostic report (versions, Shizuku, players, calibrations, settings, log) to copy or share for support. */
@Composable
private fun DiagnosticsSection() {
    val context = LocalContext.current
    SectionTitle(stringResource(R.string.diag_title))
    SurfaceCard {
        Hint(stringResource(R.string.diag_hint))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText(context.getString(R.string.diag_title), DiagnosticsCollector.report(context)),
                    )
                    android.widget.Toast.makeText(context, R.string.diag_copied, android.widget.Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.diag_copy)) }
            OutlinedButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.diag_subject))
                        .putExtra(Intent.EXTRA_TEXT, DiagnosticsCollector.report(context))
                    context.startActivity(Intent.createChooser(send, context.getString(R.string.diag_share)))
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.diag_share)) }
        }
    }
}
