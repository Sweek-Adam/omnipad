package com.omnipad.ui

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.omnipad.R
import com.omnipad.RemapProfile

/** Bottom tabs. */
enum class Tab(@StringRes val label: Int, val icon: LineIcon) {
    HOME(R.string.tab_home, LineIcon.HOME),
    CONTROLLERS(R.string.tab_controllers, LineIcon.GAMEPAD),
    EMULATORS(R.string.tab_emulators, LineIcon.CARTRIDGE),
    SETTINGS(R.string.tab_settings, LineIcon.SLIDERS),
}

/** Settings detail pages (each hosts one or more of the existing cards). */
enum class SettingsPage(@StringRes val title: Int) {
    SOURCES(R.string.settings_sources),
    POINTER(R.string.settings_pointer),
    RUMBLE(R.string.card_rumble_title),
    GYRO(R.string.settings_gyro),
    STICKS_TURBO(R.string.settings_sticks_turbo),
    REMAP(R.string.settings_remap),
    MACROS(R.string.settings_macros),
    APP_PROFILES(R.string.card_app_profiles_title),
    TOUCH(R.string.card_touch_title),
    AUTO(R.string.settings_auto),
    BUTTONS(R.string.settings_buttons),
    LEDS(R.string.card_leds_title),
    BATTERY(R.string.settings_battery),
    BACKUP(R.string.card_backup_title),
    UPDATES(R.string.card_updates_title),
    ABOUT(R.string.settings_about),
    /** Opened from About. */
    AUTOMATION(R.string.settings_automation),
}

/** Full screens shown over the tabs; the activity keeps them in a stack so system back pops them one by one. */
sealed interface Route {
    data object Test : Route
    /** "My games": the game library. */
    data object Games : Route
    data class Calibrate(val mode: CalibrationMode) : Route
    data class Remap(val profile: RemapProfile) : Route
    /** Touch layout editor: the app's package, "" = a new layout (the app is picked first). */
    data class Touch(val pkg: String) : Route
    data object Setup : Route
    data object Manual : Route
    data class Settings(val page: SettingsPage) : Route
    /** "Connect a controller": the controller kinds. */
    data object Pairing : Route
    /** Pairing steps of one controller kind. */
    data class PairingSteps(val kind: com.omnipad.ui.pairing.PairingKind) : Route
}

@Composable
fun OmniNavBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    NavigationBar(containerColor = scheme.surfaceContainerLowest) {
        for (tab in Tab.entries) {
            val on = tab == selected
            NavigationBarItem(
                selected = on,
                onClick = { onSelect(tab) },
                icon = { LineIconView(tab.icon, if (on) scheme.primary else scheme.onSurfaceVariant) },
                label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = scheme.primary.copy(alpha = 0.2f),
                    selectedTextColor = scheme.onSurface,
                    unselectedTextColor = scheme.onSurfaceVariant,
                ),
            )
        }
    }
}
