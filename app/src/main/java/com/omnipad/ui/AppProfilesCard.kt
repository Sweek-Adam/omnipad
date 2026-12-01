package com.omnipad.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.omnipad.APP_RULES_KEY
import com.omnipad.AppRule
import com.omnipad.BridgeForegroundService
import com.omnipad.TOUCH_LAYOUTS_KEY
import com.omnipad.shell.decodeTouchLayouts
import com.omnipad.PROFILE_LABELS
import com.omnipad.R
import com.omnipad.RemapStore
import com.omnipad.decodeAppRules
import com.omnipad.encodeAppRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** An installed app that can be launched: package, name and icon. */
internal data class LaunchableApp(val packageName: String, val label: String, val icon: ImageBitmap?)

internal fun appIcon(context: Context, pkg: String): ImageBitmap? = runCatching {
    context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
}.getOrNull()

internal fun appLabel(context: Context, pkg: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

/** Launchable apps (MAIN / LAUNCHER), OmniPad left out, sorted by name. Slow: call off the main thread. */
private fun launchableApps(context: Context): List<LaunchableApp> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.distinct()
        .filter { it != context.packageName }
        .map { LaunchableApp(it, appLabel(context, it), appIcon(context, it)) }
        .sortedBy { it.label.lowercase() }
}

/**
 * "Per-app profiles" card: while a chosen app is in front, OmniPad emulates another controller type (and remap
 * profile). Rules are saved in the preferences, where the running service reads them every 2 s.
 */
@Composable
fun AppProfilesCard(remapVersion: Int, onEditTouch: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val rules = remember { mutableStateListOf<AppRule>().apply { addAll(decodeAppRules(prefs.getString(APP_RULES_KEY, "") ?: "")) } }
    var adding by remember { mutableStateOf(false) }
    // Read again only when the remap profiles change (AppState.remapVersion), not at every recomposition.
    val remapNames = remember(remapVersion) { RemapStore.profiles(context).map { it.name } }
    val profileColors = listOf(FamilyColors.Xbox, FamilyColors.PlayStation, FamilyColors.JoyCon)
    val touchLayouts = remember { decodeTouchLayouts(prefs.getString(TOUCH_LAYOUTS_KEY, "") ?: "") }
    fun save() {
        prefs.edit().putString(APP_RULES_KEY, encodeAppRules(rules)).apply()
        BridgeForegroundService.pushTouchLayouts(context)
        com.omnipad.Widgets.refreshGames(context)
    }
    CollapsibleCard(
        "card_app_profiles", stringResource(R.string.card_app_profiles_title),
        summary = if (rules.isEmpty()) stringResource(R.string.card_app_profiles_none)
        else stringResource(R.string.card_app_profiles_count, rules.size),
    ) {
        if (rules.isEmpty()) {
            Text(stringResource(R.string.card_app_profiles_empty), style = MaterialTheme.typography.bodyMedium)
        }
        rules.forEachIndexed { i, rule ->
            val icon by produceState<ImageBitmap?>(null, rule.packageName) {
                value = withContext(Dispatchers.IO) { appIcon(context, rule.packageName) }
            }
            val label = remember(rule.packageName) { appLabel(context, rule.packageName) }
            // A line between two apps, so each block reads as one.
            if (i > 0) androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(icon)
                    Text(label, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { rules.removeAt(i); save() }) {
                        Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                // The three types share the width equally.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PROFILE_LABELS.forEachIndexed { id, name ->
                        FilterChip(
                            selected = rule.profileId == id,
                            onClick = { rules[i] = rule.copy(profileId = id); save() },
                            label = { Text(name, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = profileColors[id],
                                selectedLabelColor = Color(0xFF111318),
                            ),
                        )
                    }
                }
                RemapChoice(rule.remapName, remapNames) { rules[i] = rule.copy(remapName = it); save() }
                ToggleRow(stringResource(R.string.app_profiles_touch), rule.touch, enabled = true) {
                    rules[i] = rule.copy(touch = it); save()
                }
                if (rule.touch) {
                    if (touchLayouts[rule.packageName]?.points.isNullOrEmpty()) Hint(stringResource(R.string.app_profiles_touch_missing))
                    OutlinedButton(onClick = { onEditTouch(rule.packageName) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.app_profiles_touch_edit))
                    }
                }
            }
        }
        if (rules.isNotEmpty()) androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        androidx.compose.material3.Button(onClick = { adding = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.card_app_profiles_add))
        }
        Text(
            stringResource(R.string.card_app_profiles_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (adding) {
        AppPickerDialog(
            exclude = rules.map { it.packageName }.toSet(),
            onDismiss = { adding = false },
            onPick = { pkg ->
                adding = false
                // Starts with the controller type chosen in "Emulated controller type".
                rules += AppRule(pkg, prefs.getInt("profile", 0).coerceIn(PROFILE_LABELS.indices), null)
                save()
            },
        )
    }
}

@Composable
internal fun AppIcon(icon: ImageBitmap?) {
    if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
    else Spacer(Modifier.size(36.dp))
}

/** Remap profile of a rule: "unchanged" (null) or one of the saved profiles. */
@Composable
private fun RemapChoice(selected: String?, names: List<String>, onSelect: (String?) -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val unchanged = stringResource(R.string.card_app_profiles_remap_unchanged)
    fun label(n: String?) = if (n == null) unchanged else RemapStore.displayName(context, n)
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { open = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.card_app_profiles_remap, label(selected)), Modifier.weight(1f))
            LineIconView(LineIcon.CHEVRON, androidx.compose.material3.LocalContentColor.current, // The chevron is mirrored in right-to-left: turn it the other way so it still points down.
                Modifier.rotate(if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) -90f else 90f), size = 18.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (n in listOf<String?>(null) + names) {
                DropdownMenuItem(text = { Text(label(n)) }, onClick = { open = false; onSelect(n) })
            }
        }
    }
}

/** Installed apps that can be launched, searchable by name; [exclude] are the apps that already have a rule. */
@Composable
internal fun AppPickerDialog(exclude: Set<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<LaunchableApp>?>(null) {
        value = withContext(Dispatchers.IO) { launchableApps(context) }
    }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.card_app_profiles_pick_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text(stringResource(R.string.card_app_profiles_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val list = apps
                if (list == null) {
                    Text(stringResource(R.string.card_app_profiles_loading), style = MaterialTheme.typography.bodyMedium)
                } else {
                    val shown = list.filter { it.packageName !in exclude && it.label.contains(query.trim(), ignoreCase = true) }
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(shown, key = { it.packageName }) { app ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick(app.packageName) }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppIcon(app.icon)
                                Text(app.label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
