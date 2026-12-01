package com.omnipad

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.omnipad.ui.AppState
import com.omnipad.ui.CalibrationMode
import com.omnipad.ui.CalibrationScreen
import com.omnipad.ui.OmniNavBar
import com.omnipad.ui.RemapScreen
import com.omnipad.ui.Route
import com.omnipad.ui.SettingsPage
import com.omnipad.ui.Tab
import com.omnipad.ui.TestScreen
import com.omnipad.ui.TouchLayoutScreen
import com.omnipad.ui.UiPrefs
import com.omnipad.ui.controllers.ControllersScreen
import com.omnipad.ui.home.HomeScreen
import com.omnipad.ui.pairing.PairingDetailScreen
import com.omnipad.ui.pairing.PairingListScreen
import com.omnipad.ui.parsePlayers
import com.omnipad.ui.settings.SettingsDetailScreen
import com.omnipad.ui.settings.SettingsScreen
import com.omnipad.ui.settings.testPlayerRumble
import com.omnipad.ui.setup.ManualScreen
import com.omnipad.ui.setup.SetupState
import com.omnipad.ui.setup.ShizukuSetupScreen
import com.omnipad.ui.theme.OmniPadTheme
import kotlinx.coroutines.delay
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    companion object {
        /** Extra set by the tile when Shizuku is not ready: open the Shizuku setup. */
        const val EXTRA_OPEN_GUIDE = "open_guide"
        /** Opens the Per-app profiles page (empty "My games" widget). */
        const val EXTRA_OPEN_APP_PROFILES = "open_app_profiles"
    }

    private var pendingStart: BridgeConfig? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            pendingStart?.let { c -> pendingStart = null; startIfAllowed(c) }
        }

    private fun missingPermissions(): List<String> = listOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
    ).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    /** Starts the bridge only once Bluetooth permissions are granted (the service needs them). */
    private fun startIfAllowed(c: BridgeConfig) {
        if (missingPermissions().isEmpty()) {
            BridgeForegroundService.start(this, c)
        } else {
            android.widget.Toast.makeText(
                this, getString(R.string.main_toast_nearby_permission), android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }

    /** Start button: starts at once, or asks for the Bluetooth permissions first and starts once answered. */
    private fun requestStart(c: BridgeConfig) {
        if (missingPermissions().isEmpty()) {
            BridgeForegroundService.start(this, c)
        } else {
            pendingStart = c
            requestRuntimePermissions()
        }
    }

    private val setup = mutableStateOf<SetupState?>(null)
    /** Full screens over the tabs (top = shown); kept outside the import refresh so the page stays open. */
    private val stack = mutableStateListOf<Route>()
    private val tab = mutableStateOf(Tab.HOME)
    /** Bumped after a backup import: the screens are rebuilt from the imported preferences. */
    private val importVersion = mutableIntStateOf(0)

    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { _, _ -> refreshShizuku() }
    private val binderListener = Shizuku.OnBinderReceivedListener { refreshShizuku() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refreshShizuku() }

    /** Opens [route]; if it is already open lower in the stack, goes back to it instead (no endless loops). */
    private fun push(route: Route) {
        val at = stack.indexOf(route)
        if (at >= 0) while (stack.size > at + 1) stack.removeAt(stack.lastIndex) else stack.add(route)
    }

    private fun pop() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Always dark: light icons on the system bars whatever the phone's theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        UiPrefs.init(this)
        Shizuku.addRequestPermissionResultListener(shizukuListener)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        requestRuntimePermissions()
        setup.value = SetupState.read(this) // before the first composition, which only reads it
        BatteryReminder.schedule(this) // alarms do not survive a reboot: set again at every launch
        // First launch without Shizuku ready (unless "Later" was touched), or opened from the tile: the setup.
        if (savedInstanceState == null) {
            val notReady = !SetupState.read(this).ready && !UiPrefs.setupDismissed()
            if (notReady || intent.getBooleanExtra(EXTRA_OPEN_GUIDE, false)) push(Route.Setup)
            else if (intent.getBooleanExtra(EXTRA_OPEN_APP_PROFILES, false)) push(Route.Settings(SettingsPage.APP_PROFILES))
        }

        setContent {
            OmniPadTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Root()
                }
            }
        }
    }

    @Composable
    private fun Root() {
        val state = setup.value ?: return // set in onCreate before setContent
        // Shizuku state read again every 2 s (the setup moves on by itself), update check once a day.
        LaunchedEffect(Unit) { while (true) { refreshShizuku(); delay(2000) } }
        LaunchedEffect(Unit) { com.omnipad.update.UpdateManager.checkIfDue(this@MainActivity) }
        BackHandler(enabled = stack.isNotEmpty() || tab.value != Tab.HOME) {
            if (stack.isNotEmpty()) pop() else tab.value = Tab.HOME
        }
        // Tab scroll positions survive opening a page and coming back.
        val scrolls = remember { Tab.entries.associateWith { ScrollState(0) } }
        key(importVersion.intValue) {
            val app = remember { AppState(this@MainActivity, ::requestStart) }
            val top = stack.lastOrNull()
            AnimatedContent(
                targetState = top,
                transitionSpec = {
                    val forward = (targetState != null && initialState == null) ||
                        (targetState != null && stack.size > 1 && stack.getOrNull(stack.size - 2) == initialState)
                    if (forward) {
                        (slideInHorizontally(tween(260)) { it / 4 } + fadeIn(tween(260))) togetherWith fadeOut(tween(180))
                    } else {
                        fadeIn(tween(220)) togetherWith (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(200)))
                    }
                },
                label = "screens",
            ) { route ->
                if (route == null) Tabs(app, state, scrolls) else RouteScreen(route, app, state)
            }
        }
    }

    @Composable
    private fun Tabs(app: AppState, state: SetupState, scrolls: Map<Tab, ScrollState>) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = { OmniNavBar(tab.value) { tab.value = it } },
        ) { padding ->
            AnimatedContent(
                targetState = tab.value,
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(240)) { dir * it / 6 } + fadeIn(tween(240)) + scaleIn(tween(240), initialScale = 0.98f)) togetherWith
                        fadeOut(tween(160))
                },
                label = "tabs",
            ) { t ->
                when (t) {
                    Tab.HOME -> HomeScreen(
                        app, state, scrolls.getValue(t), padding,
                        onOpenSetup = { push(Route.Setup) },
                        onTest = { push(Route.Test) },
                        onCalibrate = { push(Route.Calibrate(it)) },
                        onButtonProfiles = { push(Route.Settings(SettingsPage.REMAP)) },
                        onAppProfiles = { push(Route.Settings(SettingsPage.APP_PROFILES)) },
                        onTouchLayouts = { push(Route.Settings(SettingsPage.TOUCH)) },
                        onPairing = { push(Route.Pairing) },
                        onGames = { push(Route.Games) },
                    )
                    Tab.CONTROLLERS -> ControllersScreen(
                        app, scrolls.getValue(t), padding,
                        onTest = { push(Route.Test) },
                        onCalibrate = { push(Route.Calibrate(it)) },
                        onPairing = { push(Route.Pairing) },
                    )
                    Tab.EMULATORS -> com.omnipad.ui.emulators.EmulatorsScreen(scrolls.getValue(t), padding)
                    Tab.SETTINGS -> SettingsScreen(
                        app, state, scrolls.getValue(t), padding,
                        onOpen = { push(Route.Settings(it)) },
                        onSetup = { push(Route.Setup) },
                        onManual = { push(Route.Manual) },
                    )
                }
            }
        }
    }

    @Composable
    private fun RouteScreen(route: Route, app: AppState, state: SetupState) {
        when (route) {
            is Route.Remap -> RemapScreen(route.profile, onSave = { edited ->
                val prof = route.profile
                val list = RemapStore.profiles(this).toMutableList()
                val i = list.indexOfFirst { it.name == prof.name }
                val saved = edited.copy(
                    name = profileName(edited.name, list.map { it.name }, current = if (i >= 0) prof.name else null),
                )
                if (i >= 0) list[i] = saved else list += saved
                RemapStore.saveProfiles(this, list)
                if (RemapStore.activeName(this) == prof.name || i < 0) RemapStore.setActive(this, saved.name)
                app.remapVersion++
                BridgeForegroundService.update(this, ConfigStore.load(this))
                pop()
            }) { pop() }
            is Route.Touch -> TouchLayoutScreen(route.pkg.ifEmpty { null }) { pop() }
            is Route.Calibrate -> CalibrationScreen(route.mode) { pop() }
            Route.Games -> com.omnipad.ui.GamesScreen(onBack = { pop() }, onNeedSetup = { push(Route.Setup) })
            Route.Test -> {
                val runningNow by BridgeForegroundService.running.collectAsState()
                val pj by BridgeForegroundService.players.collectAsState()
                TestScreen(
                    runningNow, parsePlayers(pj), { testPlayerRumble(this, it) },
                    onCalibrateSticks = { push(Route.Calibrate(CalibrationMode.STICKS)) },
                ) { pop() }
            }
            Route.Setup -> ShizukuSetupScreen(
                this, state,
                onLater = { UiPrefs.setSetupDismissed(true); pop() },
                onClose = { pop() },
                onManual = { push(Route.Manual) },
            )
            Route.Manual -> ManualScreen(onBack = { pop() }, onSetup = { push(Route.Setup) })
            Route.Pairing -> PairingListScreen(onBack = { pop() }, onOpen = { push(Route.PairingSteps(it)) })
            is Route.PairingSteps -> PairingDetailScreen(
                route.kind, app, state.ready, onBack = { pop() }, onSources = { push(Route.Settings(SettingsPage.SOURCES)) },
            )
            is Route.Settings -> SettingsDetailScreen(
                route.page, app, onBack = { pop() },
                onEditTouch = { push(Route.Touch(it)) },
                onEditRemap = { push(Route.Remap(it)) },
                onImported = {
                    com.omnipad.Widgets.refreshGames(this@MainActivity)
                    com.omnipad.Widgets.refreshStatus(this@MainActivity)
                    BatteryReminder.schedule(this@MainActivity) // the import may turn the reminder on or off
                    app.remapVersion++
                    importVersion.intValue++
                },
                onOpenPage = { push(Route.Settings(it)) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshShizuku()
        // SL+SR / L+R only while OmniPad is on screen: in a game, L+R together must not re-pair Joy-Cons.
        BridgeForegroundService.setGesturesEnabled(true)
    }

    override fun onPause() {
        BridgeForegroundService.setGesturesEnabled(false)
        super.onPause()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        super.onDestroy()
    }

    private fun refreshShizuku() {
        setup.value = SetupState.read(this)
    }

    private fun requestRuntimePermissions() {
        val wanted = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.POST_NOTIFICATIONS,
        ).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }
}
