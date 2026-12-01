package com.omnipad.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omnipad.BridgeForegroundService
import com.omnipad.R
import com.omnipad.TOUCH_LAYOUTS_KEY
import com.omnipad.shell.TouchLayout
import com.omnipad.shell.decodeTouchLayouts
import com.omnipad.shell.encodeTouchLayouts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saved touch layouts by package (preferences "settings", backed up). */
object TouchLayoutStore {
    fun all(context: Context): Map<String, TouchLayout> =
        decodeTouchLayouts(prefs(context).getString(TOUCH_LAYOUTS_KEY, "") ?: "")

    fun save(context: Context, pkg: String, layout: TouchLayout?) {
        val map = LinkedHashMap(all(context))
        if (layout == null) map.remove(pkg) else map[pkg] = layout
        prefs(context).edit().putString(TOUCH_LAYOUTS_KEY, encodeTouchLayouts(map)).apply()
        if (layout == null) screenshotFile(context, pkg).delete()
        BridgeForegroundService.pushTouchLayouts(context)
    }

    /** Last screenshot of [pkg] for the editor (cache: may be gone, the layout still works without it). */
    fun screenshotFile(context: Context, pkg: String) = java.io.File(context.cacheDir, "touch_$pkg.png")

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
}

/** "Touch layouts" card: the apps that have one (edit / delete) and a button to make a new one. */
@Composable
fun TouchLayoutsCard(onEdit: (String?) -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val layouts = remember(version) { TouchLayoutStore.all(context) }
    val import = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) importShared(context, uri) { version++ } }
    CollapsibleCard(
        "card_touch", stringResource(R.string.card_touch_title),
        summary = if (layouts.isEmpty()) stringResource(R.string.card_touch_none)
        else stringResource(R.string.card_touch_count, layouts.size),
    ) {
        if (layouts.isEmpty()) Text(stringResource(R.string.card_touch_empty), style = MaterialTheme.typography.bodyMedium)
        for (pkg in layouts.keys) {
            val icon by produceState<ImageBitmap?>(null, pkg) { value = withContext(Dispatchers.IO) { appIcon(context, pkg) } }
            val label = remember(pkg) { appLabel(context, pkg) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AppIcon(icon)
                Text(label, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge)
            }
            // The actions on their own line, so the app name keeps the width.
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onEdit(pkg) }) { Text(stringResource(R.string.card_touch_edit)) }
                TextButton(onClick = { layouts[pkg]?.let { shareItem(context, com.omnipad.SharedItem.TouchShare(pkg, it)) } }) {
                    Text(stringResource(R.string.share_action))
                }
                TextButton(onClick = { TouchLayoutStore.save(context, pkg, null); version++ }) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        // A line between the saved layouts and the actions for the whole screen.
        if (layouts.isNotEmpty()) androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        // One under the other at full width: side by side, "Importer" was squeezed letter by letter.
        Button(onClick = { onEdit(null) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.card_touch_new))
        }
        OutlinedButton(onClick = { import.launch(SHARE_MIME_TYPES) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.share_import))
        }
        Text(
            stringResource(R.string.card_touch_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
