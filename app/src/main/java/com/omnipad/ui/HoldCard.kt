package com.omnipad.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omnipad.BridgeForegroundService
import com.omnipad.ConfigStore
import com.omnipad.R
import com.omnipad.shell.Btn
import com.omnipad.shell.HOLD_BUTTONS

/** "Auto-hold" card: one press locks a button pressed, the next releases it; applied live. Turbo wins on a button. */
@Composable
fun HoldCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var buttons by remember { mutableIntStateOf(prefs.getInt(ConfigStore.HOLD_BUTTONS, 0)) }
    // Followed live: the Turbo card above may change it.
    var turbo by remember { mutableIntStateOf(prefs.getInt(ConfigStore.TURBO_BUTTONS, 0)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == ConfigStore.TURBO_BUTTONS) turbo = p.getInt(ConfigStore.TURBO_BUTTONS, 0)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun save() {
        prefs.edit().putInt(ConfigStore.HOLD_BUTTONS, buttons).apply()
        BridgeForegroundService.update(context, ConfigStore.load(context))
    }
    CollapsibleCard(
        "card_hold", stringResource(R.string.card_hold_title),
        summary = if (buttons == 0) stringResource(R.string.card_turbo_off) else Btn.describe(buttons),
    ) {
        Text(stringResource(R.string.card_hold_buttons), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (bit in HOLD_BUTTONS) {
                FilterChip(
                    selected = buttons and bit != 0,
                    onClick = { buttons = buttons xor bit; save() },
                    label = { Text(Btn.describe(bit)) },
                )
            }
        }
        val both = buttons and turbo
        if (both != 0) Hint(stringResource(R.string.card_hold_turbo_wins, Btn.describe(both)))
        Hint(stringResource(R.string.card_hold_hint))
    }
}
