package com.omnipad.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnipad.R
import rikka.shizuku.Shizuku

const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

/** What can be detected automatically about the Shizuku setup. `null` = cannot be detected. */
data class SetupState(
    val shizukuInstalled: Boolean,
    val developerOptions: Boolean,
    val wifi: Boolean,
    val wirelessDebugging: Boolean?,
    val shizukuRunning: Boolean,
    val permission: Boolean,
    /** Shizuku exempt from battery restrictions ("Unrestricted"), so the phone does not freeze it in the background. */
    val shizukuUnrestricted: Boolean = true,
) {
    val ready get() = shizukuRunning && permission

    companion object {
        fun read(context: Context): SetupState {
            val cr = context.contentResolver
            val installed = try {
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0); true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
            val dev = Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
            val wifi = context.getSystemService(ConnectivityManager::class.java).let { cm ->
                cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            val adbWifi = try {
                Settings.Global.getInt(cr, "adb_wifi_enabled") == 1
            } catch (_: Exception) {
                null
            }
            val running = Shizuku.pingBinder()
            val granted = running && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            val unrestricted = installed &&
                context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(SHIZUKU_PACKAGE)
            return SetupState(installed, dev, wifi, adbWifi, running, granted, unrestricted)
        }
    }
}

private class Step(
    val title: String,
    val done: Boolean,
    val instructions: List<String>,
    val actions: List<Pair<String, () -> Unit>>,
)

/** Step-by-step manual: install, enable and start Shizuku, then how to use OmniPad. */
@Composable
fun GuideScreen(context: Context, state: SetupState, onBack: () -> Unit) {
    fun open(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }
    fun openShizuku() {
        context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { open(it) }
    }
    // Opens developer options scrolled to (and highlighting) the "Wireless debugging" row.
    val wirelessDebugging = {
        open(
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
                .putExtra(":settings:show_fragment_args", android.os.Bundle().apply {
                    putString(":settings:fragment_args_key", "toggle_adb_wireless")
                }),
        )
    }

    val openShizukuLabel = stringResource(R.string.guide_open_shizuku)
    val openWirelessLabel = stringResource(R.string.guide_open_wireless)
    val steps = listOf(
        Step(
            stringResource(R.string.guide_step_install_title),
            state.shizukuInstalled,
            stringArrayResource(R.array.guide_step_install_lines).toList(),
            listOf(
                "Play Store" to { open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE"))) },
                "GitHub" to { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"))) },
            ),
        ),
        Step(
            stringResource(R.string.guide_step_dev_title),
            state.developerOptions,
            stringArrayResource(R.array.guide_step_dev_lines).toList(),
            listOf(stringResource(R.string.guide_step_dev_action) to { open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }),
        ),
        Step(
            stringResource(R.string.guide_step_wifi_title),
            state.wifi,
            stringArrayResource(R.array.guide_step_wifi_lines).toList(),
            listOf(stringResource(R.string.guide_step_wifi_action) to { open(Intent(Settings.Panel.ACTION_WIFI)) }),
        ),
        Step(
            stringResource(R.string.guide_step_wireless_title),
            state.wirelessDebugging ?: state.shizukuRunning,
            stringArrayResource(R.array.guide_step_wireless_lines).toList(),
            listOf(openWirelessLabel to wirelessDebugging),
        ),
        Step(
            stringResource(R.string.guide_step_pair_title),
            state.shizukuRunning,
            stringArrayResource(R.array.guide_step_pair_lines).toList(),
            listOf(openShizukuLabel to { openShizuku() }, openWirelessLabel to wirelessDebugging),
        ),
        Step(
            stringResource(R.string.guide_step_start_title),
            state.shizukuRunning,
            stringArrayResource(R.array.guide_step_start_lines).toList(),
            listOf(openShizukuLabel to { openShizuku() }),
        ),
        Step(
            stringResource(R.string.guide_step_allow_title),
            state.permission,
            stringArrayResource(R.array.guide_step_allow_lines).toList(),
            listOf(stringResource(R.string.guide_step_allow_action) to { if (state.shizukuRunning) Shizuku.requestPermission(1) }),
        ),
        Step(
            stringResource(R.string.guide_step_battery_title),
            state.shizukuUnrestricted,
            stringArrayResource(R.array.guide_step_battery_lines).toList(),
            listOf(
                stringResource(R.string.guide_step_battery_action) to {
                    open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$SHIZUKU_PACKAGE")))
                },
            ),
        ),
    )
    val current = steps.indexOfFirst { !it.done }.let { if (it < 0) steps.size else it }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    // Top bar, always visible: back button + title.
    Surface(Modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = onBack) {
                Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("  " + stringResource(R.string.guide_back), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                stringResource(R.string.guide_title),
                Modifier.padding(start = 16.dp),
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.guide_heading), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.guide_tap_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        CollapsibleCard(
            "guide_shizuku", stringResource(R.string.guide_shizuku_title),
            summary = if (current >= steps.size) stringResource(R.string.guide_shizuku_done_summary)
            else stringResource(R.string.guide_shizuku_step_summary, current + 1, steps.size),
        ) {
            Text(
                if (current >= steps.size) stringResource(R.string.guide_shizuku_all_ready)
                else stringResource(R.string.guide_shizuku_step_progress, current + 1, steps.size),
                style = MaterialTheme.typography.bodyMedium,
            )
            steps.forEachIndexed { i, step -> StepCard(i + 1, step, isCurrent = i == current) }
        }

        CollapsibleCard("guide_reboot", stringResource(R.string.guide_reboot_title), defaultExpanded = false) {
            BulletList(
                stringArrayResource(R.array.guide_reboot_lines).toList(),
            )
        }

        CollapsibleCard("guide_use", stringResource(R.string.guide_use_title), defaultExpanded = false) {
            BulletList(
                stringArrayResource(R.array.guide_use_lines).toList(),
                numbered = true,
            )
            TintedBlock(color = FamilyColors.JoyCon) {
                Text(stringResource(R.string.guide_use_switch1), style = MaterialTheme.typography.titleSmall)
                BulletList(stringArrayResource(R.array.guide_use_switch1_lines).toList())
            }
            TintedBlock(color = FamilyColors.JoyCon) {
                Text(stringResource(R.string.guide_use_switch2), style = MaterialTheme.typography.titleSmall)
                BulletList(
                    stringArrayResource(R.array.guide_use_switch2_lines).toList(),
                )
            }
            TintedBlock(brush = FamilyColors.gamepadsBrush) {
                Text(stringResource(R.string.guide_use_gamepads), style = MaterialTheme.typography.titleSmall)
                BulletList(
                    stringArrayResource(R.array.guide_use_gamepads_lines).toList(),
                )
            }
        }

        CollapsibleCard("guide_comfort", stringResource(R.string.guide_comfort_title), defaultExpanded = false) {
            BulletList(
                stringArrayResource(R.array.guide_comfort_lines).toList(),
            )
        }

        CollapsibleCard("guide_remap", stringResource(R.string.guide_remap_title), defaultExpanded = false) {
            BulletList(
                stringArrayResource(R.array.guide_remap_lines).toList(),
            )
        }

        CollapsibleCard("guide_players", stringResource(R.string.guide_players_title), defaultExpanded = false) {
            BulletList(
                stringArrayResource(R.array.guide_players_lines).toList(),
            )
        }

        CollapsibleCard("guide_pointer", stringResource(R.string.guide_pointer_title), defaultExpanded = false) {
            BulletList(
                stringArrayResource(R.array.guide_pointer_lines).toList(),
            )
            Text(stringResource(R.string.guide_pointer_controls), style = MaterialTheme.typography.bodyMedium)
            PointerHelp()
        }

        CollapsibleCard("guide_dsu", stringResource(R.string.guide_dsu_title), defaultExpanded = false) {
            BulletList(
                stringArrayResource(R.array.guide_dsu_lines).toList(),
            )
        }

        CollapsibleCard("guide_calib", stringResource(R.string.guide_calib_title), defaultExpanded = false) {
            BulletList(stringArrayResource(R.array.guide_calib_lines).toList())
        }

        CollapsibleCard("guide_updates",stringResource(R.string.guide_updates_title), defaultExpanded = false) {
            Text(
                stringResource(R.string.guide_updates_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            BulletList(
                stringArrayResource(R.array.guide_updates_lines).toList(),
                numbered = true,
            )
            Button(onClick = {
                open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new")))
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.guide_updates_create_token)) }
            Text(
                stringResource(R.string.guide_updates_after),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        CollapsibleCard("guide_trouble", stringResource(R.string.guide_trouble_title), defaultExpanded = false) {
            BulletList(
                stringArrayResource(R.array.guide_trouble_lines).toList(),
            )
        }
        Text(
            stringResource(R.string.guide_footer, com.omnipad.BuildConfig.VERSION_NAME),
            Modifier.fillMaxWidth().padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
    }
    }
}

@Composable
private fun StepCard(number: Int, step: Step, isCurrent: Boolean) {
    val expanded = rememberExpanded("step_$number", default = false)
    val open = isCurrent || expanded.value
    val colors = if (isCurrent) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    else CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    Card(Modifier.fillMaxWidth().clickable { expanded.value = !expanded.value }, colors = colors) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(
                        if (step.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (step.done) "✓" else "$number",
                        color = if (step.done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    step.title,
                    Modifier.padding(start = 12.dp).weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (!isCurrent) Text(if (open) "▾" else "▸", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (open) {
                BulletList(step.instructions, numbered = step.instructions.size > 1)
                step.actions.forEachIndexed { i, (label, action) ->
                    if (i == 0) Button(onClick = action, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    else OutlinedButton(onClick = action, modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
            }
        }
    }
}
