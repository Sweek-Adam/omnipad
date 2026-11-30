package com.omnipad.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omnipad.AUTO_STOP_CHOICES
import com.omnipad.R

/** Chips (wrapping on narrow screens) where exactly one of [options] is selected; [label] gives each chip's text. */
@Composable
fun <T> ChoiceChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in options) {
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

/** "Stop automatically after…": off / 2 / 5 / 10 minutes without any controller. */
@Composable
fun AutoStopRow(minutes: Int, onChange: (Int) -> Unit) {
    Text(stringResource(R.string.card_sources_autostop), style = MaterialTheme.typography.bodyMedium)
    ChoiceChips(AUTO_STOP_CHOICES, minutes, label = {
        if (it == 0) stringResource(R.string.autostop_off) else stringResource(R.string.autostop_minutes, it)
    }, onSelect = onChange)
}
