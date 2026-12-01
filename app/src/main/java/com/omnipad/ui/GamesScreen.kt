package com.omnipad.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.view.InputDevice
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnipad.APP_RULES_KEY
import com.omnipad.GameLaunchActivity
import com.omnipad.LibraryApp
import com.omnipad.R
import com.omnipad.decodeAppRules
import com.omnipad.libraryPackages
import com.omnipad.librarySort
import com.omnipad.ui.home.readPlayLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Installed games for the library, recently played first. Slow (package queries): call off the main thread. */
private fun libraryApps(context: Context): List<LibraryApp> {
    val pm = context.packageManager
    val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.activityInfo.packageName }
    val rules = decodeAppRules(
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(APP_RULES_KEY, "") ?: "",
    ).map { it.packageName }.toSet()
    val pkgs = libraryPackages(launchable, { pkg ->
        runCatching { pm.getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_GAME }.getOrDefault(false)
    }, rules, context.packageName)
    return librarySort(pkgs.map { LibraryApp(it, appLabel(context, it)) }, readPlayLog(context).lastPlayed)
}

/** True when a game controller is connected to the phone (the first game then gets the focus for the D-pad). */
private fun gamepadConnected(): Boolean = InputDevice.getDeviceIds().any { id ->
    InputDevice.getDevice(id)?.let { !it.isVirtual && it.supportsSource(InputDevice.SOURCE_GAMEPAD) } == true
}

/**
 * "My games": installed games (category Game) and apps with a per-app rule, in a grid that a controller can move
 * through (D-pad, A). A game opens through [GameLaunchActivity], which starts OmniPad first; without Shizuku,
 * [onNeedSetup] opens its setup instead.
 */
@Composable
fun GamesScreen(onBack: () -> Unit, onNeedSetup: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<LibraryApp>?>(null) { value = withContext(Dispatchers.IO) { libraryApps(context) } }
    val first = remember { FocusRequester() }
    fun launch(pkg: String) {
        val shizukuReady = runCatching {
            rikka.shizuku.Shizuku.pingBinder() &&
                rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val bt = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        when {
            com.omnipad.BridgeForegroundService.running.value -> context.startActivity(GameLaunchActivity.intent(context, pkg))
            !shizukuReady -> onNeedSetup()
            !bt -> android.widget.Toast.makeText(context, R.string.main_toast_nearby_permission, android.widget.Toast.LENGTH_LONG).show()
            else -> context.startActivity(GameLaunchActivity.intent(context, pkg))
        }
    }
    LaunchedEffect(apps) {
        if (!apps.isNullOrEmpty() && gamepadConnected()) runCatching { first.requestFocus() }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        BackTopBar(stringResource(R.string.games_title), onBack)
        val list = apps
        when {
            list == null -> {}
            list.isEmpty() -> Text(
                stringResource(R.string.games_empty), Modifier.padding(24.dp),
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            )
            else -> LazyVerticalGrid(
                GridCells.Adaptive(104.dp),
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Hint(stringResource(R.string.games_hint), Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
                }
                itemsIndexed(list, key = { _, a -> a.pkg }) { i, a ->
                    GameCell(a, if (i == 0) Modifier.focusRequester(first) else Modifier) { launch(a.pkg) }
                }
            }
        }
    }
}

/** One game: icon above its name; a ring shows the controller focus; a tap, Enter or the A button opens it. */
@Composable
private fun GameCell(app: LibraryApp, modifier: Modifier, onOpen: () -> Unit) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val icon by produceState<ImageBitmap?>(null, app.pkg) { value = withContext(Dispatchers.IO) { appIcon(context, app.pkg) } }
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainer)
            .border(3.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                // Both edges are consumed so Android does not also send its fallback key (Enter) for A.
                if (e.key == Key.ButtonA || e.key == Key.ButtonStart) {
                    if (e.type == KeyEventType.KeyUp) onOpen()
                    true
                } else {
                    false
                }
            }
            .clickable(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(56.dp)) } ?: Spacer(Modifier.size(56.dp))
        }
        Text(
            app.label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, minLines = 2,
        )
    }
}
