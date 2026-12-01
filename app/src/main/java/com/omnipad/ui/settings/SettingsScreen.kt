package com.omnipad.ui.settings

import android.content.Context
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnipad.APP_RULES_KEY
import com.omnipad.BridgeForegroundService
import com.omnipad.BuildConfig
import com.omnipad.ConfigStore
import com.omnipad.JoyCon1Leds
import com.omnipad.PROFILE_LABELS
import com.omnipad.R
import com.omnipad.RemapStore
import com.omnipad.decodeAppRules
import com.omnipad.prefBool
import com.omnipad.prefInt
import com.omnipad.prefString
import com.omnipad.shell.Btn
import com.omnipad.shell.Profile
import com.omnipad.ui.AppState
import com.omnipad.ui.GroupLabel
import com.omnipad.ui.Hint
import com.omnipad.ui.LineIcon
import com.omnipad.ui.LineIconView
import com.omnipad.ui.SettingsPage
import com.omnipad.ui.SurfaceCard
import com.omnipad.ui.TabHeader
import com.omnipad.ui.ToggleRow
import com.omnipad.ui.TouchLayoutStore
import com.omnipad.ui.setup.SetupState
import com.omnipad.ui.setup.shizukuStatusLabel
import com.omnipad.ui.setup.shizukuStatus
import com.omnipad.update.UpdateManager

/** Settings tab: one row per settings page (the emulated type lives on Home) (title, current value, chevron). */
@Composable
fun SettingsScreen(
    app: AppState,
    setup: SetupState,
    scroll: ScrollState,
    padding: PaddingValues,
    onOpen: (SettingsPage) -> Unit,
    onSetup: () -> Unit,
    onManual: () -> Unit,
) {
    val context = LocalContext.current
    val running by BridgeForegroundService.running.collectAsState()
    val update by UpdateManager.available.collectAsState()
    // Saved values shown in the rows, read once rather than at every recomposition: read again when a setting
    // is saved (prefsVersion, also for the notification's actions) or a remap profile edited.
    val saved = remember(app.remapVersion, app.prefsVersion) { SavedSummary.read(context) }
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TabHeader(stringResource(R.string.tab_settings))
        GroupLabel(stringResource(R.string.settings_group_game))
        RowGroup {
            PageRow(SettingsPage.SOURCES, sourcesSummary(app), onOpen)
            PageRow(SettingsPage.POINTER, pointerSummary(app), onOpen)
            PageRow(
                SettingsPage.RUMBLE,
                if (app.rumbleOn) stringResource(R.string.card_rumble_on_summary, app.rumbleIntensity.toInt())
                else stringResource(R.string.card_rumble_off_summary),
                onOpen,
            )
            PageRow(SettingsPage.GYRO, gyroSummary(saved, app), onOpen)
            PageRow(SettingsPage.STICKS_TURBO, sticksTurboSummary(saved), onOpen)
            PageRow(SettingsPage.REMAP, saved.remapName, onOpen)
            val macros = remember(app.prefsVersion) {
                com.omnipad.shell.decodeMacros(
                    context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
                        .getString(com.omnipad.ConfigStore.MACROS, "") ?: "",
                ).size
            }
            PageRow(
                SettingsPage.MACROS,
                if (macros == 0) stringResource(R.string.macro_none) else stringResource(R.string.macro_count, macros),
                onOpen,
            )
            val rules = saved.rules
            PageRow(
                SettingsPage.APP_PROFILES,
                if (rules == 0) stringResource(R.string.card_app_profiles_none) else stringResource(R.string.card_app_profiles_count, rules),
                onOpen,
            )
            val layouts = saved.layouts
            PageRow(
                SettingsPage.TOUCH,
                if (layouts == 0) stringResource(R.string.card_touch_none) else stringResource(R.string.card_touch_count, layouts),
                onOpen, last = true,
            )
        }

        GroupLabel(stringResource(R.string.settings_group_app))
        RowGroup {
            val shizuku = shizukuStatus(setup)
            ListRow(
                stringResource(R.string.settings_shizuku),
                shizukuStatusLabel(shizuku),
                onClick = onSetup,
            )
            PageRow(
                SettingsPage.AUTO,
                (if (app.autoStart) stringResource(R.string.settings_auto_start_on) else stringResource(R.string.settings_auto_start_off)) +
                    " · " + (if (app.autoStop == 0) stringResource(R.string.settings_auto_stop_never)
                    else stringResource(R.string.settings_auto_stop_after, app.autoStop)),
                onOpen,
            )
            val buttonsOn = remember(app.prefsVersion) {
                buttonsOptionsOn(context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).all)
            }
            PageRow(
                SettingsPage.BUTTONS,
                if (buttonsOn == 0) stringResource(R.string.buttons_summary_off) else stringResource(R.string.buttons_summary_count, buttonsOn),
                onOpen,
            )
            PageRow(
                SettingsPage.LEDS,
                stringResource(if (saved.homeRing) R.string.card_leds_summary_on else R.string.card_leds_summary_off),
                onOpen,
            )
            PageRow(
                SettingsPage.BATTERY,
                stringResource(if (saved.batteryReminder) R.string.battery_summary_on else R.string.battery_summary_off),
                onOpen,
            )
            PageRow(SettingsPage.BACKUP, stringResource(R.string.card_backup_summary), onOpen)
            PageRow(
                SettingsPage.UPDATES,
                update?.let { stringResource(R.string.card_updates_available_summary, it.tag) }
                    ?: stringResource(R.string.card_updates_version_summary, BuildConfig.VERSION_NAME),
                onOpen,
            )
            ListRow(stringResource(R.string.guide_title), stringResource(R.string.settings_manual_summary), onClick = onManual)
            PageRow(SettingsPage.ABOUT, stringResource(R.string.main_credits, BuildConfig.VERSION_NAME), onOpen, last = true)
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** What the Settings rows show from the saved preferences (read tolerantly: a bad value is its default). */
private data class SavedSummary(
    val remapName: String,
    val rules: Int,
    val layouts: Int,
    val homeRing: Boolean,
    val gyroAimMode: Int,
    val deadzone: Int,
    val curve: Int,
    val turboButtons: Int,
    val turboRate: Int,
    val batteryReminder: Boolean,
) {
    companion object {
        fun read(context: Context): SavedSummary {
            val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE).all
            return SavedSummary(
                remapName = RemapStore.displayName(context, RemapStore.activeName(context)),
                rules = decodeAppRules(prefString(p, APP_RULES_KEY, "")).size,
                layouts = TouchLayoutStore.all(context).size,
                homeRing = prefBool(p, JoyCon1Leds.HOME_RING, false),
                gyroAimMode = prefInt(p, ConfigStore.GYRO_AIM_MODE, 0),
                deadzone = prefInt(p, ConfigStore.STICK_DEADZONE, 8),
                curve = prefInt(p, ConfigStore.STICK_CURVE, 0),
                turboButtons = prefInt(p, ConfigStore.TURBO_BUTTONS, 0),
                turboRate = prefInt(p, ConfigStore.TURBO_RATE, 10),
                batteryReminder = prefBool(p, com.omnipad.BatteryReminder.PREF, false),
            )
        }
    }
}

/** The emulated type card, shown on Home: type, Nintendo layout, locked while running. */
@Composable
fun EmulatedCard(app: AppState, running: Boolean) {
    SurfaceCard {
        Text(stringResource(R.string.card_profile_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ProfileSelector(app.profile, enabled = !running) { app.selectProfile(it) }
        ToggleRow(stringResource(R.string.card_profile_nintendo_layout), app.layout, !running) { app.layout = it }
        Hint(stringResource(if (app.layout) R.string.card_profile_layout_label else R.string.card_profile_layout_position))
        if (running) Hint(stringResource(R.string.settings_profile_locked))
    }
}

/** Xbox / PS5 / Switch Pro as a pill segmented control. */
@Composable
fun ProfileSelector(
    selected: Int,
    enabled: Boolean,
    colors: List<androidx.compose.ui.graphics.Color>? = null, // one per type (per-app profiles); else the theme accent
    onSelect: (Int) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PROFILE_LABELS.forEachIndexed { i, label ->
            val on = i == selected
            val accent = colors?.getOrNull(i) ?: primary
            val bg by animateColorAsState(if (on) accent.copy(alpha = if (enabled) 1f else 0.6f) else androidx.compose.ui.graphics.Color.Transparent, label = "seg")
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(bg)
                    .clickable(enabled = enabled) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, style = MaterialTheme.typography.labelLarge,
                    color = when {
                        on && colors != null -> androidx.compose.ui.graphics.Color(0xFF111318)
                        on -> MaterialTheme.colorScheme.onPrimary
                        enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.outline
                    },
                )
            }
        }
    }
}

@Composable
private fun RowGroup(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        content()
    }
}

@Composable
private fun PageRow(page: SettingsPage, summary: String, onOpen: (SettingsPage) -> Unit, last: Boolean = false) =
    ListRow(stringResource(page.title), summary, last = last) { onOpen(page) }

/** One settings row: accent tile, title, current value, chevron. */
@Composable
fun ListRow(title: String, summary: String, last: Boolean = false, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(accent))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        LineIconView(LineIcon.CHEVRON, MaterialTheme.colorScheme.outline, size = 18.dp)
    }
    if (!last) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh)
}

@Composable
private fun sourcesSummary(app: AppState) = listOfNotNull(
    stringResource(R.string.card_sources_joycon1).takeIf { app.s1 }, stringResource(R.string.card_sources_joycon2).takeIf { app.s2 },
    stringResource(R.string.card_sources_others).takeIf { app.pads },
).joinToString(" · ").ifEmpty { stringResource(R.string.card_sources_none) }

@Composable
private fun pointerSummary(app: AppState): String {
    val labels = listOf(stringResource(R.string.card_cursor_mouse), stringResource(R.string.card_cursor_touchpad))
    return stringResource(R.string.card_cursor_summary, labels.getOrElse(app.effectiveCursor) { labels[0] }, app.speed.toInt(), app.sens.toInt())
}

@Composable
private fun gyroSummary(saved: SavedSummary, app: AppState): String {
    val motion = when {
        app.profile == Profile.XBOX && com.omnipad.shell.parsePlayerTypes(app.playerTypes).values.all { it == Profile.XBOX } ->
            stringResource(R.string.card_motion_unavailable_summary)
        app.motionOn -> stringResource(R.string.card_motion_on_summary)
        else -> stringResource(R.string.card_motion_off_summary)
    }
    val aim = when (saved.gyroAimMode) {
        1 -> stringResource(R.string.gyro_aim_always)
        2 -> stringResource(R.string.gyro_aim_zl)
        else -> null
    }
    return listOfNotNull(motion, aim?.let { stringResource(R.string.settings_gyro_aim_summary, it) }).joinToString(" · ")
}

@Composable
private fun sticksTurboSummary(saved: SavedSummary): String {
    val curves = listOf(
        stringResource(R.string.card_sticks_curve_linear),
        stringResource(R.string.card_sticks_curve_soft),
        stringResource(R.string.card_sticks_curve_strong),
    )
    val buttons = saved.turboButtons
    val sticks = stringResource(R.string.card_sticks_summary, saved.deadzone, curves.getOrElse(saved.curve) { curves[0] })
    val turbo = if (buttons == 0) stringResource(R.string.card_turbo_off)
    else stringResource(R.string.card_turbo_summary, Btn.describe(buttons), saved.turboRate)
    return "$sticks · $turbo"
}
