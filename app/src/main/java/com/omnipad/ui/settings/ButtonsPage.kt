package com.omnipad.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.res.stringResource
import com.omnipad.ConfigStore
import com.omnipad.R
import com.omnipad.SLEEP_CHOICES
import com.omnipad.prefBool
import com.omnipad.prefInt
import com.omnipad.ui.AppState
import com.omnipad.ui.ChoiceChips
import com.omnipad.ui.Hint
import com.omnipad.ui.SurfaceCard
import com.omnipad.ui.ToggleRow

/** How many of the controller button options are on (Settings row summary). */
fun buttonsOptionsOn(prefs: Map<String, Any?>): Int = listOf(
    prefBool(prefs, ConfigStore.CAPTURE_BUTTON, false),
    prefBool(prefs, ConfigStore.QUICK_MENU, false),
    prefBool(prefs, ConfigStore.ANDROID_NAV, false),
    prefInt(prefs, ConfigStore.SLEEP_MINUTES, 0) > 0,
).count { it }

/** "Controller buttons": capture button, quick menu (with the overlay permission), Android navigation, sleep. */
@Composable
fun ButtonsPage(app: AppState) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val all = remember { prefs.all }
    var capture by remember { mutableStateOf(prefBool(all, ConfigStore.CAPTURE_BUTTON, false)) }
    var quickMenu by remember { mutableStateOf(prefBool(all, ConfigStore.QUICK_MENU, false)) }
    var nav by remember { mutableStateOf(prefBool(all, ConfigStore.ANDROID_NAV, false)) }
    var sleep by remember { mutableStateOf(prefInt(all, ConfigStore.SLEEP_MINUTES, 0)) }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // Back from Android's permission screen: the state is read again.
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { overlay = Settings.canDrawOverlays(context) }
    }
    fun save(edit: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(edit).apply()
        app.push()
    }
    SurfaceCard {
        ToggleRow(stringResource(R.string.buttons_capture_toggle), capture, true) {
            capture = it; save { putBoolean(ConfigStore.CAPTURE_BUTTON, it) }
        }
        Hint(stringResource(R.string.buttons_capture_hint))
    }
    SurfaceCard {
        ToggleRow(stringResource(R.string.buttons_quick_menu_toggle), quickMenu, true) {
            quickMenu = it; save { putBoolean(ConfigStore.QUICK_MENU, it) }
        }
        Hint(stringResource(R.string.buttons_quick_menu_hint))
        if (overlay) {
            Text(stringResource(R.string.buttons_overlay_granted), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        } else {
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }) { Text(stringResource(R.string.buttons_overlay_allow)) }
        }
    }
    SurfaceCard {
        ToggleRow(stringResource(R.string.buttons_nav_toggle), nav, true) {
            nav = it; save { putBoolean(ConfigStore.ANDROID_NAV, it) }
        }
        Hint(stringResource(R.string.buttons_nav_hint))
    }
    SurfaceCard {
        Text(stringResource(R.string.buttons_sleep_title), style = MaterialTheme.typography.bodyMedium)
        ChoiceChips(SLEEP_CHOICES, sleep, label = {
            if (it == 0) stringResource(R.string.autostop_off) else stringResource(R.string.autostop_minutes, it)
        }) { sleep = it; save { putInt(ConfigStore.SLEEP_MINUTES, it) } }
        Hint(stringResource(R.string.buttons_sleep_hint))
    }
}
