package com.omnipad.ui.setup

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omnipad.R
import com.omnipad.ui.BulletList
import com.omnipad.ui.LineIcon
import com.omnipad.ui.LineIconView
import com.omnipad.ui.RoundBackButton
import com.omnipad.ui.rememberExpanded
import com.omnipad.ui.theme.OverlineStyle
import com.omnipad.ui.theme.StatusColors
import rikka.shizuku.Shizuku

private class SetupStep(@StringRes val title: Int, @ArrayRes val lines: Int, val actions: List<Pair<String, () -> Unit>>)

private fun open(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

/**
 * Shizuku setup as a stepper: progress bar, done steps folded with a check, the current step open with its
 * instructions and buttons, the next ones dimmed. It moves on by itself: [state] is read again on resume and
 * every 2 s. [onLater] = "Later" (not shown again at launch); [onClose] = back / done.
 */
@Composable
fun ShizukuSetupScreen(context: Context, state: SetupState, onLater: () -> Unit, onClose: () -> Unit, onManual: () -> Unit) {
    fun openShizuku() {
        context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { open(context, it) }
    }
    // Opens developer options scrolled to (and highlighting) the "Wireless debugging" row.
    val wirelessDebugging = {
        open(
            context,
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
        SetupStep(
            R.string.guide_step_install_title, R.array.guide_step_install_lines,
            listOf(
                "Play Store" to { open(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE"))) },
                "GitHub" to { open(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RikkaApps/Shizuku/releases"))) },
            ),
        ),
        SetupStep(
            R.string.guide_step_dev_title, R.array.guide_step_dev_lines,
            listOf(stringResource(R.string.guide_step_dev_action) to { open(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }),
        ),
        SetupStep(
            R.string.guide_step_wifi_title, R.array.guide_step_wifi_lines,
            listOf(stringResource(R.string.guide_step_wifi_action) to { open(context, Intent(Settings.Panel.ACTION_WIFI)) }),
        ),
        SetupStep(R.string.guide_step_wireless_title, R.array.guide_step_wireless_lines, listOf(openWirelessLabel to wirelessDebugging)),
        SetupStep(
            R.string.guide_step_pair_title, R.array.guide_step_pair_lines,
            listOf(openShizukuLabel to { openShizuku() }, openWirelessLabel to wirelessDebugging),
        ),
        SetupStep(R.string.guide_step_start_title, R.array.guide_step_start_lines, listOf(openShizukuLabel to { openShizuku() })),
        SetupStep(
            R.string.guide_step_allow_title, R.array.guide_step_allow_lines,
            listOf(stringResource(R.string.guide_step_allow_action) to { if (state.shizukuRunning) Shizuku.requestPermission(1) }),
        ),
        SetupStep(
            R.string.guide_step_battery_title, R.array.guide_step_battery_lines,
            listOf(
                stringResource(R.string.guide_step_battery_action) to {
                    open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$SHIZUKU_PACKAGE")))
                },
            ),
        ),
    )
    val done = setupStepsDone(state)
    val status = shizukuStatus(state)
    val current = status.current
    val allDone = current >= steps.size
    val accent = MaterialTheme.colorScheme.primary

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundBackButton(onClose)
            Text(
                stringResource(R.string.setup_overline).uppercase(), Modifier.weight(1f).padding(start = 8.dp),
                style = OverlineStyle, color = accent,
            )
            Text(
                if (allDone) stringResource(R.string.setup_all_done_short)
                else stringResource(R.string.setup_step_of, current + 1, steps.size),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.setup_title), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.setup_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in steps.indices) {
                    val c by animateColorAsState(
                        when {
                            done[i] -> accent
                            i == current -> accent.copy(alpha = 0.53f)
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        label = "bar",
                    )
                    Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c))
                }
            }
            if (allDone) {
                DoneCard(onClose)
            }
            steps.forEachIndexed { i, step ->
                when {
                    i == current -> CurrentStep(i + 1, step)
                    else -> OtherStep(i + 1, step, done[i])
                }
            }
            TextButton(onClick = onManual, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.setup_open_manual))
            }
            Spacer(Modifier.height(8.dp))
        }
        if (!allDone) {
            TextButton(
                onClick = onLater,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp).heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.setup_later), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun DoneCard(onClose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(StatusColors.Ready.copy(alpha = 0.14f)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(StatusColors.Ready), contentAlignment = Alignment.Center) {
                LineIconView(LineIcon.CHECK, StatusColors.OnAccent, size = 18.dp)
            }
            Text(stringResource(R.string.setup_done_title), style = MaterialTheme.typography.titleMedium)
        }
        Text(stringResource(R.string.guide_shizuku_all_ready), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.setup_close)) }
    }
}

@Composable
private fun StepBody(step: SetupStep) {
    val lines = stringArrayResource(step.lines).toList()
    BulletList(lines, numbered = lines.size > 1)
    step.actions.forEachIndexed { i, (label, action) ->
        if (i == 0) Button(onClick = action, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(label) }
        else OutlinedButton(onClick = action, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(label) }
    }
}

@Composable
private fun CurrentStep(number: Int, step: SetupStep) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.5.dp, accent.copy(alpha = 0.4f), MaterialTheme.shapes.medium)
            .padding(18.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                Text(number.toString(), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.ExtraBold)
            }
            Text(stringResource(step.title), style = MaterialTheme.typography.titleMedium)
        }
        StepBody(step)
    }
}

/** A done step (check, folded) or a step still to come (dimmed number); touching it shows its instructions. */
@Composable
private fun OtherStep(number: Int, step: SetupStep, done: Boolean) {
    val expanded = rememberExpanded("step_$number", default = false)
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.outline
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (done) MaterialTheme.colorScheme.surfaceContainerLowest else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { expanded.value = !expanded.value }
            .padding(horizontal = 14.dp, vertical = 10.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (done) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    LineIconView(LineIcon.CHECK, accent, size = 15.dp)
                }
            } else {
                Box(
                    Modifier.size(26.dp).border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(number.toString(), style = MaterialTheme.typography.labelMedium, color = muted, fontWeight = FontWeight.Bold) }
            }
            Text(
                stringResource(step.title), style = MaterialTheme.typography.bodyMedium,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else muted,
            )
        }
        AnimatedVisibility(expanded.value) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { StepBody(step) }
        }
    }
}

/** "Shizuku ready" / "Shizuku stopped" / "Shizuku: N steps left". */
@Composable
fun shizukuStatusLabel(status: ShizukuStatus): String = when (status.level) {
    ShizukuLevel.READY -> stringResource(R.string.home_shizuku_ready)
    ShizukuLevel.STOPPED -> stringResource(R.string.home_shizuku_stopped)
    ShizukuLevel.TODO -> if (status.remaining == 1) stringResource(R.string.home_shizuku_one_step_left)
    else stringResource(R.string.home_shizuku_steps_left, status.remaining)
}
