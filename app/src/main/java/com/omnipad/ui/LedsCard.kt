package com.omnipad.ui

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.omnipad.BridgeForegroundService
import com.omnipad.JoyCon1Leds
import com.omnipad.R

/** "Lights" card: the player LEDs follow the player number; the Home ring of a right Joy-Con 1 is the user's choice. */
@Composable
fun LedsCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var homeRing by remember { mutableStateOf(prefs.getBoolean(JoyCon1Leds.HOME_RING, false)) }
    CollapsibleCard(
        "card_leds", stringResource(R.string.card_leds_title),
        summary = stringResource(if (homeRing) R.string.card_leds_summary_on else R.string.card_leds_summary_off),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.card_leds_home), Modifier.weight(1f))
            Switch(checked = homeRing, onCheckedChange = { on ->
                homeRing = on
                prefs.edit().putBoolean(JoyCon1Leds.HOME_RING, on).apply()
                // Sent to the shell, which sets it in the Joy-Con over Bluetooth.
                BridgeForegroundService.update(context, com.omnipad.ConfigStore.load(context))
            })
        }
        var padLights by remember { mutableStateOf(prefs.getBoolean(com.omnipad.ConfigStore.PAD_LIGHTS, true)) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.card_leds_pad_lights), Modifier.weight(1f))
            Switch(checked = padLights, onCheckedChange = { on ->
                padLights = on
                prefs.edit().putBoolean(com.omnipad.ConfigStore.PAD_LIGHTS, on).apply()
                BridgeForegroundService.update(context, com.omnipad.ConfigStore.load(context))
            })
        }
        Text(
            stringResource(R.string.card_leds_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
