package com.omnipad.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.omnipad.BuildConfig
import com.omnipad.R
import com.omnipad.ui.BackTopBar
import com.omnipad.ui.BulletList
import com.omnipad.ui.CollapsibleCard
import com.omnipad.ui.ControllerType
import com.omnipad.ui.Hint
import com.omnipad.ui.PointerHelp
import com.omnipad.ui.TypeDot

/** The manual: how to use OmniPad, section by section (the Shizuku setup has its own stepper). */
@Composable
fun ManualScreen(onBack: () -> Unit, onSetup: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackTopBar(stringResource(R.string.guide_title), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Hint(stringResource(R.string.guide_tap_hint))
            FilledTonalButton(onClick = onSetup, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text(stringResource(R.string.manual_open_setup))
            }

            CollapsibleCard("guide_reboot", stringResource(R.string.guide_reboot_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_reboot_lines).toList())
            }
            CollapsibleCard("guide_use", stringResource(R.string.guide_use_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_use_lines).toList(), numbered = true)
                FamilyBlock(ControllerType.SWITCH1, stringResource(R.string.guide_use_switch1), R.array.guide_use_switch1_lines)
                FamilyBlock(ControllerType.SWITCH2, stringResource(R.string.guide_use_switch2), R.array.guide_use_switch2_lines)
                FamilyBlock(ControllerType.OTHER, stringResource(R.string.guide_use_gamepads), R.array.guide_use_gamepads_lines)
            }
            CollapsibleCard("guide_comfort", stringResource(R.string.guide_comfort_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_comfort_lines).toList())
            }
            CollapsibleCard("guide_remap", stringResource(R.string.guide_remap_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_remap_lines).toList())
            }
            CollapsibleCard("guide_players", stringResource(R.string.guide_players_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_players_lines).toList())
            }
            CollapsibleCard("guide_pointer", stringResource(R.string.guide_pointer_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_pointer_lines).toList())
                Text(stringResource(R.string.guide_pointer_controls), style = MaterialTheme.typography.bodyMedium)
                PointerHelp()
            }
            CollapsibleCard("guide_dsu", stringResource(R.string.guide_dsu_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_dsu_lines).toList())
            }
            CollapsibleCard("guide_calib", stringResource(R.string.guide_calib_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_calib_lines).toList())
            }
            CollapsibleCard("guide_updates", stringResource(R.string.guide_updates_title), defaultExpanded = false) {
                Text(stringResource(R.string.guide_updates_intro), style = MaterialTheme.typography.bodyMedium)
                Hint(stringResource(R.string.guide_updates_after))
            }
            CollapsibleCard("guide_trouble", stringResource(R.string.guide_trouble_title), defaultExpanded = false) {
                BulletList(stringArrayResource(R.array.guide_trouble_lines).toList())
            }
            Text(
                stringResource(R.string.guide_footer, BuildConfig.VERSION_NAME),
                Modifier.fillMaxWidth().padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** One controller family of the manual: its dot, its name, its notes. */
@Composable
private fun FamilyBlock(type: ControllerType, title: String, lines: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TypeDot(type, size = 12.dp)
            Text(title, style = MaterialTheme.typography.titleSmall)
        }
        BulletList(stringArrayResource(lines).toList())
    }
}
