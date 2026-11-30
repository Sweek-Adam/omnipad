package com.omnipad.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.omnipad.shell.TURBO_BUTTONS
import com.omnipad.shell.TURBO_RATES

/** "Turbo" card: buttons repeated while held and how fast; applied live. */
@Composable
fun TurboCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var buttons by remember { mutableIntStateOf(prefs.getInt(ConfigStore.TURBO_BUTTONS, 0)) }
    var rate by remember { mutableIntStateOf(prefs.getInt(ConfigStore.TURBO_RATE, 10)) }
    fun save() {
        prefs.edit().putInt(ConfigStore.TURBO_BUTTONS, buttons).putInt(ConfigStore.TURBO_RATE, rate).apply()
        BridgeForegroundService.update(context, ConfigStore.load(context))
    }
    CollapsibleCard(
        "card_turbo", stringResource(R.string.card_turbo_title),
        summary = if (buttons == 0) stringResource(R.string.card_turbo_off)
        else stringResource(R.string.card_turbo_summary, Btn.describe(buttons), rate),
    ) {
        Text(stringResource(R.string.card_turbo_buttons), style = MaterialTheme.typography.bodyMedium)
        // Two rows of four so the chips fit a phone's width.
        for (row in TURBO_BUTTONS.chunked(4)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (bit in row) {
                    FilterChip(
                        selected = buttons and bit != 0,
                        onClick = { buttons = buttons xor bit; save() },
                        label = { Text(Btn.describe(bit)) },
                    )
                }
            }
        }
        Text(stringResource(R.string.card_turbo_rate), style = MaterialTheme.typography.bodyMedium)
        ChoiceChips(TURBO_RATES, rate, label = { stringResource(R.string.card_turbo_rate_value, it) }, onSelect = { rate = it; save() })
        Text(
            stringResource(R.string.card_turbo_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
