package com.omnipad.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.omnipad.BridgeForegroundService
import com.omnipad.ConfigStore
import com.omnipad.R
import com.omnipad.shell.ONE_HAND_LEFT
import com.omnipad.shell.ONE_HAND_RIGHT

/** "One-hand mode" card: a Joy-Con alone, held upright, uses its trigger as a shift to reach the other side. */
@Composable
fun OneHandCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var mask by remember { mutableIntStateOf(prefs.getInt(ConfigStore.ONE_HAND, 0)) }
    fun set(bit: Int, on: Boolean) {
        mask = if (on) mask or bit else mask and bit.inv()
        prefs.edit().putInt(ConfigStore.ONE_HAND, mask).apply()
        BridgeForegroundService.update(context, ConfigStore.load(context))
    }
    val summary = when (mask) {
        0 -> stringResource(R.string.card_turbo_off)
        ONE_HAND_LEFT -> stringResource(R.string.card_one_hand_left)
        ONE_HAND_RIGHT -> stringResource(R.string.card_one_hand_right)
        else -> stringResource(R.string.card_one_hand_both)
    }
    CollapsibleCard("card_one_hand", stringResource(R.string.card_one_hand_title), summary = summary) {
        ToggleRow(stringResource(R.string.card_one_hand_left), mask and ONE_HAND_LEFT != 0, true) { set(ONE_HAND_LEFT, it) }
        ToggleRow(stringResource(R.string.card_one_hand_right), mask and ONE_HAND_RIGHT != 0, true) { set(ONE_HAND_RIGHT, it) }
        Hint(stringResource(R.string.card_one_hand_hint))
    }
}
