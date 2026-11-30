package com.omnipad

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.omnipad.shell.Profile
import com.omnipad.ui.BackTopBar
import com.omnipad.ui.CalibrationMode
import com.omnipad.ui.CalibrationPrefs
import com.omnipad.ui.CalibrationScreen
import com.omnipad.ui.CalibrationsCard
import com.omnipad.ui.CollapsibleCard
import com.omnipad.ui.FamilyColors
import com.omnipad.ui.GuideScreen
import com.omnipad.ui.TintedBlock
import com.omnipad.ui.UiPrefs
import com.omnipad.ui.PointerHelp
import com.omnipad.ui.SHIZUKU_PACKAGE
import com.omnipad.ui.SetupState
import kotlinx.coroutines.delay
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    companion object {
        /** Extra set by the tile when Shizuku is not ready: open the setup manual. */
        const val EXTRA_OPEN_GUIDE = "open_guide"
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

    private val setup = mutableStateOf<SetupState?>(null)
    private val showGuide = mutableStateOf(false)
    private val showTest = mutableStateOf(false)
    private val showConfig = mutableStateOf(false)
    private val calibration = mutableStateOf<CalibrationMode?>(null)
    /** Touch layout editor open: the app's package, "" = a new layout (the app is picked first). */
    private val touchEditor = mutableStateOf<String?>(null)
    private val editing = mutableStateOf<RemapProfile?>(null)
    private val remapVersion = androidx.compose.runtime.mutableIntStateOf(0)
    /** Bumped after a backup import: the main screen is rebuilt from the imported preferences. */
    private val importVersion = androidx.compose.runtime.mutableIntStateOf(0)

    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { _, _ -> refreshShizuku() }
    private val binderListener = Shizuku.OnBinderReceivedListener { refreshShizuku() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refreshShizuku() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UiPrefs.init(this)
        Shizuku.addRequestPermissionResultListener(shizukuListener)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        requestRuntimePermissions()
        // First launch without Shizuku ready: open the setup manual directly.
        if (savedInstanceState == null && (!SetupState.read(this).ready || intent.getBooleanExtra(EXTRA_OPEN_GUIDE, false))) {
            showGuide.value = true
        }

        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    val state = setup.value ?: SetupState.read(this).also { setup.value = it }
                    editing.value?.let { prof ->
                        BackHandler { editing.value = null }
                        com.omnipad.ui.RemapScreen(prof, onSave = { edited ->
                            val list = RemapStore.profiles(this).toMutableList()
                            val i = list.indexOfFirst { it.name == prof.name }
                            val saved = edited.copy(
                                name = profileName(edited.name, list.map { it.name }, current = if (i >= 0) prof.name else null),
                            )
                            if (i >= 0) list[i] = saved else list += saved
                            RemapStore.saveProfiles(this, list)
                            if (RemapStore.activeName(this) == prof.name || i < 0) RemapStore.setActive(this, saved.name)
                            remapVersion.intValue++
                            BridgeForegroundService.update(this, ConfigStore.load(this))
                            editing.value = null
                        }) { editing.value = null }
                        return@Surface
                    }
                    touchEditor.value?.let { pkg ->
                        BackHandler { touchEditor.value = null }
                        com.omnipad.ui.TouchLayoutScreen(pkg.ifEmpty { null }) { touchEditor.value = null }
                        return@Surface
                    }
                    calibration.value?.let { mode ->
                        BackHandler { calibration.value = null }
                        CalibrationScreen(mode) { calibration.value = null }
                        return@Surface
                    }
                    if (showTest.value) {
                        BackHandler { showTest.value = false }
                        val runningNow by BridgeForegroundService.running.collectAsState()
                        val pj by BridgeForegroundService.players.collectAsState()
                        com.omnipad.ui.TestScreen(runningNow, com.omnipad.ui.parsePlayers(pj), ::testRumbleForPlayer) {
                            showTest.value = false
                        }
                        return@Surface
                    }
                    if (showGuide.value) {
                        BackHandler { showGuide.value = false }
                        GuideScreen(this, state) { showGuide.value = false }
                        return@Surface
                    }
                    androidx.compose.runtime.key(importVersion.intValue) { Screen(
                        initialProfile = prefs.getInt("profile", Profile.XBOX),
                        initialLayout = prefs.getBoolean("layout", false),
                        initialS1 = prefs.getBoolean("s1", true),
                        initialS2 = prefs.getBoolean("s2", true),
                        initialPads = prefs.getBoolean("pads", false),
                        initialCursor = prefs.getInt("cursor", 0),
                        initialSpeed = prefs.getInt("speed", 1500),
                        initialSens = prefs.getInt("sens", 5),
                        initialMergeAll = prefs.getBoolean("mergeAll", false),
                        onSaveMergeAll = { prefs.edit().putBoolean("mergeAll", it).apply() },
                        initialMotion = prefs.getBoolean("motion", true),
                        onSaveMotion = { prefs.edit().putBoolean("motion", it).apply() },
                        initialRumble = prefs.getBoolean("rumble", true),
                        initialRumbleIntensity = prefs.getInt("rumbleIntensity", 100),
                        initialPhoneRumble = prefs.getBoolean("phoneRumble", false),
                        onSaveRumble = { on, intensity, phone ->
                            prefs.edit().putBoolean("rumble", on).putInt("rumbleIntensity", intensity)
                                .putBoolean("phoneRumble", phone).apply()
                        },
                        onSavePointer = { cursor, speed, sens ->
                            prefs.edit().putInt("cursor", cursor).putInt("speed", speed).putInt("sens", sens).apply()
                        },
                        onSave = { c ->
                            prefs.edit().putInt("profile", c.profileId).putBoolean("layout", c.nintendoLayout)
                                .putBoolean("s1", c.switch1).putBoolean("s2", c.switch2)
                                .putBoolean("pads", c.gamepads).apply()
                        },
                    ) }
                }
            }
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

    @Composable
    private fun Screen(
        initialProfile: Int, initialLayout: Boolean, initialS1: Boolean, initialS2: Boolean,
        initialPads: Boolean,
        initialCursor: Int, initialSpeed: Int, initialSens: Int,
        initialMergeAll: Boolean, onSaveMergeAll: (Boolean) -> Unit,
        initialMotion: Boolean, onSaveMotion: (Boolean) -> Unit,
        initialRumble: Boolean, initialRumbleIntensity: Int, initialPhoneRumble: Boolean,
        onSaveRumble: (Boolean, Int, Boolean) -> Unit,
        onSavePointer: (Int, Int, Int) -> Unit,
        onSave: (BridgeConfig) -> Unit,
    ) {
        var profile by remember { mutableIntStateOf(initialProfile) }
        var layout by remember { mutableStateOf(initialLayout) }
        var s1 by remember { mutableStateOf(initialS1) }
        var s2 by remember { mutableStateOf(initialS2) }
        var pads by remember { mutableStateOf(initialPads) }
        var cursor by remember { mutableIntStateOf(initialCursor) }
        var speed by remember { mutableFloatStateOf(initialSpeed.toFloat()) }
        var sens by remember { mutableFloatStateOf(initialSens.toFloat()) }
        var rumbleOn by remember { mutableStateOf(initialRumble) }
        var rumbleIntensity by remember { mutableFloatStateOf(initialRumbleIntensity.toFloat()) }
        var phoneRumble by remember { mutableStateOf(initialPhoneRumble) }
        var motionOn by remember { mutableStateOf(initialMotion) }
        var mergeAll by remember { mutableStateOf(initialMergeAll) }
        var confirmDelete by remember { mutableStateOf(false) }
        var dsuOn by remember { mutableStateOf(getSharedPreferences("settings", MODE_PRIVATE).getBoolean("dsu", false)) }
        var autoStart by remember { mutableStateOf(getSharedPreferences("settings", MODE_PRIVATE).getBoolean("autoStart", false)) }
        var autoStop by remember { mutableIntStateOf(getSharedPreferences("settings", MODE_PRIVATE).getInt(ConfigStore.AUTO_STOP_MINUTES, 0)) }
        val playersJson by BridgeForegroundService.players.collectAsState()
        val settings = getSharedPreferences("settings", MODE_PRIVATE)
        fun currentConfig() = BridgeConfig(
            profileId = profile, nintendoLayout = layout, switch1 = s1, switch2 = s2, gamepads = pads,
            cursorMode = if (profile == Profile.DUALSENSE) cursor else 0,
            speed = speed.toInt(), sensitivity = sens.toInt(),
            rumbleEnabled = rumbleOn, rumbleIntensity = rumbleIntensity.toInt(), phoneRumbleFallback = phoneRumble,
            motionEnabled = motionOn, mergeAll = mergeAll, remap = RemapStore.activeText(this@MainActivity),
            dsu = dsuOn, lang = resources.configuration.locales[0].language,
            // Saved calibrations, so that starting or a live update never drops them.
            motionAxes = settings.getString(CalibrationPrefs.MOTION_AXES, "") ?: "",
            stickCals = settings.getString(CalibrationPrefs.STICK_CALS, "") ?: "",
            homeRing = settings.getBoolean(JoyCon1Leds.HOME_RING, false),
            autoStopMinutes = autoStop,
            stickDeadzone = settings.getInt(ConfigStore.STICK_DEADZONE, 8),
            stickCurve = settings.getInt(ConfigStore.STICK_CURVE, 0),
            turboButtons = settings.getInt(ConfigStore.TURBO_BUTTONS, 0),
            turboRate = settings.getInt(ConfigStore.TURBO_RATE, 10),
            gyroAimMode = settings.getInt(ConfigStore.GYRO_AIM_MODE, 0),
            gyroAimSensitivity = settings.getInt(ConfigStore.GYRO_AIM_SENSITIVITY, 5),
        )
        fun pushRumble() {
            onSaveRumble(rumbleOn, rumbleIntensity.toInt(), phoneRumble)
            BridgeForegroundService.update(this@MainActivity, currentConfig())
        }
        fun pushPointer() {
            onSavePointer(cursor, speed.toInt(), sens.toInt())
            BridgeForegroundService.update(this@MainActivity, currentConfig())
        }
        val running by BridgeForegroundService.running.collectAsState()
        val connected by BridgeForegroundService.connected.collectAsState()
        val status by BridgeForegroundService.status.collectAsState()
        val state = setup.value ?: SetupState.read(this)
        val shizuku = when {
            !state.shizukuRunning -> 0
            !state.permission -> 1
            else -> 2
        }

        LaunchedEffect(Unit) { while (true) { refreshShizuku(); delay(2000) } }
        LaunchedEffect(Unit) { com.omnipad.update.UpdateManager.checkIfDue(this@MainActivity) }

        val config = showConfig.value
        BackHandler(enabled = config) { showConfig.value = false }
        val mainScroll = rememberScrollState()
        val configScroll = rememberScrollState()
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (config) BackTopBar(stringResource(R.string.config_title), onBack = { showConfig.value = false })
        Column(
            Modifier.weight(1f).verticalScroll(if (config) configScroll else mainScroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!config) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    OutlinedButton(onClick = { showConfig.value = true }) { Text(stringResource(R.string.main_configurations)) }
                }
                Text(
                    stringResource(R.string.main_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.main_credits, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                CollapsibleCard(
                    "card_shizuku", stringResource(R.string.card_shizuku_title),
                    summary = if (shizuku == 2) stringResource(R.string.card_shizuku_ready_summary) else stringResource(R.string.card_shizuku_todo_summary),
                ) {
                    when (shizuku) {
                        0 -> {
                            Text(
                                if (state.shizukuInstalled) stringResource(R.string.card_shizuku_installed_not_started)
                                else stringResource(R.string.card_shizuku_not_installed),
                            )
                            Button(onClick = { showGuide.value = true }) { Text(stringResource(R.string.card_shizuku_install_steps)) }
                            if (state.shizukuInstalled) {
                                OutlinedButton(onClick = {
                                    packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { startActivity(it) }
                                }) { Text(stringResource(R.string.card_shizuku_open)) }
                            }
                        }
                        1 -> Button(onClick = { Shizuku.requestPermission(1) }) { Text(stringResource(R.string.card_shizuku_grant)) }
                        else -> Text(stringResource(R.string.card_shizuku_ready))
                    }
                }

                val profileLabels = listOf("Xbox", "PS5", "Switch Pro")
                val profileColors = listOf(FamilyColors.Xbox, FamilyColors.PlayStation, FamilyColors.JoyCon)
                CollapsibleCard("card_profile", stringResource(R.string.card_profile_title), summary = profileLabels[profile]) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        profileLabels.forEachIndexed { i, label ->
                            val c = profileColors[i]
                            SegmentedButton(
                                selected = profile == i,
                                onClick = { profile = i },
                                shape = SegmentedButtonDefaults.itemShape(i, profileLabels.size),
                                enabled = !running,
                                colors = SegmentedButtonDefaults.colors(
                                    activeContainerColor = c,
                                    activeContentColor = Color.White,
                                    inactiveContainerColor = c.copy(alpha = 0.15f),
                                    inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                                    disabledActiveContainerColor = c.copy(alpha = 0.6f),
                                    disabledActiveContentColor = Color.White,
                                    disabledInactiveContainerColor = c.copy(alpha = 0.08f),
                                ),
                            ) { Text(label) }
                        }
                    }
                    ToggleRow(stringResource(R.string.card_profile_nintendo_layout), layout, !running) { layout = it }
                    Text(
                        if (layout) stringResource(R.string.card_profile_layout_label)
                        else stringResource(R.string.card_profile_layout_position),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val sourceSummary = listOfNotNull(
                    stringResource(R.string.card_sources_joycon1).takeIf { s1 }, stringResource(R.string.card_sources_joycon2).takeIf { s2 },
                    stringResource(R.string.card_sources_others).takeIf { pads },
                ).joinToString(" · ").ifEmpty { stringResource(R.string.card_sources_none) }
                CollapsibleCard("card_sources", stringResource(R.string.card_sources_title), summary = sourceSummary) {
                    TintedBlock(color = FamilyColors.JoyCon) {
                        ToggleRow(stringResource(R.string.card_sources_switch1), s1, !running) { s1 = it }
                        Text(
                            stringResource(R.string.card_sources_switch1_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }) {
                            Text(stringResource(R.string.card_sources_open_bluetooth))
                        }
                    }
                    TintedBlock(color = FamilyColors.JoyCon2) {
                        ToggleRow(stringResource(R.string.card_sources_switch2), s2, !running) { s2 = it }
                        Text(
                            stringResource(R.string.card_sources_switch2_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    ToggleRow(stringResource(R.string.card_sources_autostart), autoStart, true) {
                        autoStart = it
                        getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("autoStart", it).apply()
                    }
                    com.omnipad.ui.AutoStopRow(autoStop) {
                        autoStop = it
                        settings.edit().putInt(ConfigStore.AUTO_STOP_MINUTES, it).apply()
                        BridgeForegroundService.update(this@MainActivity, currentConfig())
                    }
                    TintedBlock(brush = FamilyColors.gamepadsBrush) {
                        ToggleRow(stringResource(R.string.card_sources_gamepads), pads, !running) { pads = it }
                        Text(
                            stringResource(R.string.card_sources_gamepads_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                val playerRows = com.omnipad.ui.parsePlayers(playersJson)
                val activePlayers = playerRows.count { it.sources.isNotEmpty() }
                CollapsibleCard(
                    "card_players", stringResource(R.string.card_players_title),
                    summary = if (mergeAll) stringResource(R.string.card_players_merge_all)
                    else if (activePlayers <= 1) stringResource(R.string.card_players_one)
                    else stringResource(R.string.card_players_count, activePlayers),
                ) {
                    ToggleRow(stringResource(R.string.card_players_merge_all), mergeAll, true) {
                        mergeAll = it; onSaveMergeAll(it)
                        BridgeForegroundService.update(this@MainActivity, currentConfig())
                    }
                    val batteries by BridgeForegroundService.batteries.collectAsState()
                    com.omnipad.ui.PlayersContent(playerRows, running, batteries) { action, a, b ->
                        BridgeForegroundService.playerAction(this@MainActivity, action, a, b)
                    }
                }

                if (status.isNotBlank()) {
                    Card(Modifier.fillMaxWidth()) {
                        Text(
                            status,
                            Modifier.padding(16.dp),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        )
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showTest.value = true }) { Text(stringResource(R.string.main_test)) }
                    OutlinedButton(onClick = { showGuide.value = true }) { Text(stringResource(R.string.main_manual)) }
                }
                val cursorLabels = listOf(stringResource(R.string.card_cursor_mouse), stringResource(R.string.card_cursor_touchpad))
                CollapsibleCard(
                    "card_cursor", stringResource(R.string.card_cursor_title),
                    summary = stringResource(
                        R.string.card_cursor_summary,
                        cursorLabels[if (profile == Profile.DUALSENSE) cursor else 0], speed.toInt(), sens.toInt(),
                    ),
                ) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        cursorLabels.forEachIndexed { i, label ->
                            SegmentedButton(
                                selected = cursor == i,
                                onClick = { cursor = i; pushPointer() },
                                shape = SegmentedButtonDefaults.itemShape(i, cursorLabels.size),
                                enabled = !running && (i == 0 || profile == Profile.DUALSENSE),
                            ) { Text(label) }
                        }
                    }
                    Text(
                        if (cursor == 1 && profile == Profile.DUALSENSE)
                            stringResource(R.string.card_cursor_touchpad_hint)
                        else stringResource(R.string.card_cursor_mouse_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(stringResource(R.string.card_cursor_speed, speed.toInt()), style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = speed, onValueChange = { speed = it }, onValueChangeFinished = { pushPointer() },
                        valueRange = 300f..4000f, steps = 36,
                    )
                    Text(
                        stringResource(R.string.card_cursor_sensitivity, sens.toInt()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = sens, onValueChange = { sens = it }, onValueChangeFinished = { pushPointer() },
                        valueRange = 1f..10f, steps = 8,
                    )
                    if (running) {
                        Text(stringResource(R.string.card_cursor_live), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(stringResource(R.string.card_cursor_controls), style = MaterialTheme.typography.bodyMedium)
                    PointerHelp()
                }

                com.omnipad.ui.SticksCard()

                com.omnipad.ui.TurboCard()

                com.omnipad.ui.AppProfilesCard { touchEditor.value = it }

                com.omnipad.ui.TouchLayoutsCard { touchEditor.value = it ?: "" }

                CollapsibleCard(
                    "card_rumble", stringResource(R.string.card_rumble_title),
                    summary = if (rumbleOn) stringResource(R.string.card_rumble_on_summary, rumbleIntensity.toInt())
                    else stringResource(R.string.card_rumble_off_summary),
                ) {
                    ToggleRow(stringResource(R.string.card_rumble_toggle), rumbleOn, true) { rumbleOn = it; pushRumble() }
                    Text(stringResource(R.string.card_rumble_intensity, rumbleIntensity.toInt()), style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = rumbleIntensity, onValueChange = { rumbleIntensity = it },
                        onValueChangeFinished = { pushRumble() }, valueRange = 0f..100f, steps = 9, enabled = rumbleOn,
                    )
                    ToggleRow(stringResource(R.string.card_rumble_phone_fallback), phoneRumble, rumbleOn) {
                        phoneRumble = it; pushRumble()
                    }
                    OutlinedButton(onClick = { testRumble(profile) }, enabled = running && rumbleOn) {
                        Text(stringResource(R.string.card_rumble_test))
                    }
                    Text(
                        stringResource(R.string.card_rumble_test_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val hasGyro = profile != Profile.XBOX
                CollapsibleCard(
                    "card_motion", stringResource(R.string.card_motion_title),
                    summary = when {
                        !hasGyro -> stringResource(R.string.card_motion_unavailable_summary)
                        motionOn -> stringResource(R.string.card_motion_on_summary)
                        else -> stringResource(R.string.card_motion_off_summary)
                    },
                ) {
                    ToggleRow(stringResource(R.string.card_motion_toggle), motionOn && hasGyro, !running && hasGyro) { motionOn = it; onSaveMotion(it) }
                    if (!hasGyro) {
                        Text(stringResource(R.string.card_motion_no_gyro), style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(
                            stringResource(R.string.card_motion_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(
                            onClick = { BridgeForegroundService.recenterGyro(this@MainActivity) },
                            enabled = running && motionOn,
                        ) { Text(stringResource(R.string.card_motion_recenter)) }
                        if (running && motionOn) MotionReadout(profile)
                    }
                    // Gyro aim works with every profile (the rotation goes into the right stick).
                    com.omnipad.ui.GyroAimRow()
                    // DSU works with every profile (it is the only gyro path for the Xbox profile).
                    ToggleRow(stringResource(R.string.card_motion_dsu), dsuOn, !running) {
                        dsuOn = it
                        getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("dsu", it).apply()
                    }
                    Text(
                        stringResource(R.string.card_motion_dsu_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                @Suppress("UNUSED_VARIABLE") val rv = remapVersion.intValue // recompose after edits
                val profiles = RemapStore.profiles(this@MainActivity)
                val active = RemapStore.activeName(this@MainActivity)
                CollapsibleCard("card_remap", stringResource(R.string.card_remap_title), summary = RemapStore.displayName(this@MainActivity, active)) {
                    for (prof in profiles) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(selected = prof.name == active, onClick = {
                                RemapStore.setActive(this@MainActivity, prof.name)
                                remapVersion.intValue++
                                BridgeForegroundService.update(this@MainActivity, currentConfig())
                            })
                            Text(RemapStore.displayName(this@MainActivity, prof.name), Modifier.weight(1f))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { editing.value = profiles.firstOrNull { it.name == active } },
                            enabled = active != DEFAULT_PROFILE,
                        ) { Text(stringResource(R.string.card_remap_edit)) }
                        OutlinedButton(onClick = {
                            var n = profiles.size
                            while (profiles.any { it.name == getString(R.string.card_remap_new_profile, n) }) n++
                            editing.value = RemapProfile(getString(R.string.card_remap_new_profile, n), "")
                        }) { Text(stringResource(R.string.card_remap_new)) }
                        OutlinedButton(
                            onClick = { confirmDelete = true },
                            enabled = active != DEFAULT_PROFILE,
                        ) { Text(stringResource(R.string.card_remap_delete)) }
                    }
                    Text(stringResource(R.string.card_remap_hint), style = MaterialTheme.typography.bodySmall)
                }

                if (confirmDelete) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { confirmDelete = false },
                        title = { Text(stringResource(R.string.remap_delete_confirm, RemapStore.displayName(this@MainActivity, active))) },
                        confirmButton = {
                            androidx.compose.material3.TextButton(onClick = {
                                confirmDelete = false
                                RemapStore.saveProfiles(this@MainActivity, profiles.filter { it.name != active })
                                RemapStore.setActive(this@MainActivity, DEFAULT_PROFILE)
                                remapVersion.intValue++
                                BridgeForegroundService.update(this@MainActivity, currentConfig())
                            }) { Text(stringResource(R.string.common_delete)) }
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) }
                        },
                    )
                }
                val updateAvailable by com.omnipad.update.UpdateManager.available.collectAsState()
                CollapsibleCard(
                    "card_updates", stringResource(R.string.card_updates_title),
                    summary = updateAvailable?.let { stringResource(R.string.card_updates_available_summary, it.tag) }
                        ?: stringResource(R.string.card_updates_version_summary, BuildConfig.VERSION_NAME),
                ) {
                    com.omnipad.ui.UpdatesContent(this@MainActivity)
                }

                CalibrationsCard(connected) { calibration.value = it }

                com.omnipad.ui.LedsCard()

                com.omnipad.ui.BackupCard {
                    remapVersion.intValue++
                    importVersion.intValue++
                }
            }
            Spacer(Modifier.padding(8.dp))
        }

        if (!config) {
            // Start / Stop bar, always visible at the bottom of the screen.
            Surface(Modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 8.dp) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        when {
                            running -> stringResource(
                                R.string.main_status_active, listOf("Xbox", "PS5", "Switch Pro")[profile],
                                if (profile == Profile.DUALSENSE && cursor == 1) stringResource(R.string.main_status_touchpad)
                                else stringResource(R.string.main_status_mouse),
                            )
                            shizuku != 2 -> stringResource(R.string.main_status_need_shizuku)
                            !(s1 || s2 || pads) -> stringResource(R.string.main_status_need_source)
                            else -> stringResource(R.string.main_status_ready)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (running) FamilyColors.Xbox else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!running) {
                        Button(
                            onClick = {
                                val c = currentConfig()
                                onSave(c)
                                if (missingPermissions().isEmpty()) {
                                    BridgeForegroundService.start(this@MainActivity, c)
                                } else {
                                    pendingStart = c
                                    requestRuntimePermissions()
                                }
                            },
                            enabled = shizuku == 2 && (s1 || s2 || pads),
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) { Text(stringResource(R.string.main_start), style = MaterialTheme.typography.titleMedium) }
                    } else {
                        Button(
                            onClick = { BridgeForegroundService.stop(this@MainActivity) },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) { Text(stringResource(R.string.main_stop), style = MaterialTheme.typography.titleMedium) }
                    }
                }
            }
        }
        }
    }

    /** Vibrates player [slot]'s virtual pad: pads named like the profile, ordered by controller number. */
    /** Test screen "Vibration": OmniPad rumbles that player's real controllers itself (same path as a game). */
    private fun testRumbleForPlayer(slot: Int) {
        Thread {
            if (!BridgeForegroundService.testRumble(slot)) runOnUiThread {
                android.widget.Toast.makeText(this, getString(R.string.main_toast_player_not_found, slot), android.widget.Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    /** OmniPad's virtual pad as Android sees it, or null. */
    private fun virtualPadDevice(profileId: Int): android.view.InputDevice? {
        val wanted = Profile.forId(profileId)
        return android.view.InputDevice.getDeviceIds().asSequence()
            .mapNotNull { android.view.InputDevice.getDevice(it) }
            .firstOrNull { it.vendorId == wanted.vendor && it.productId == wanted.product && it.name == wanted.deviceName }
    }

    /** Live accelerometer / gyroscope values read through Android's InputDevice sensor API. */
    @Composable
    private fun MotionReadout(profileId: Int) {
        var text by remember { mutableStateOf(getString(R.string.card_motion_searching)) }
        // The virtual pad appears a moment after "Démarrer": look it up again every 500 ms until found.
        var device by remember { mutableStateOf<android.view.InputDevice?>(null) }
        LaunchedEffect(profileId) {
            while (device == null) {
                device = virtualPadDevice(profileId)?.takeIf {
                    it.sensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE) != null
                }
                if (device == null) delay(500)
            }
        }
        androidx.compose.runtime.DisposableEffect(profileId, device) {
            val sm = device?.sensorManager
            val accel = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
            val gyro = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE)
            var a = FloatArray(3)
            var g = FloatArray(3)
            val listener = object : android.hardware.SensorEventListener {
                override fun onSensorChanged(e: android.hardware.SensorEvent) {
                    if (e.sensor.type == android.hardware.Sensor.TYPE_ACCELEROMETER) a = e.values.copyOf() else g = e.values.copyOf()
                    text = getString(
                        R.string.card_motion_readout,
                        "%.2f".format(a[0]), "%.2f".format(a[1]), "%.2f".format(a[2]),
                        "%.3f".format(g[0]), "%.3f".format(g[1]), "%.3f".format(g[2]),
                    )
                }
                override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) {}
            }
            if (accel == null && gyro == null) {
                text = getString(R.string.card_motion_no_sensors)
            } else {
                accel?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
                gyro?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
            }
            onDispose { sm?.unregisterListener(listener) }
        }
        Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }

    /** Vibrates OmniPad's virtual pad through Android, exactly like a game would. */
    private fun testRumble(profileId: Int) {
        val vibrator = virtualPadDevice(profileId)?.vibratorManager?.defaultVibrator
        if (vibrator == null || !vibrator.hasVibrator()) {
            android.widget.Toast.makeText(this, getString(R.string.main_toast_virtual_pad_missing), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        vibrator.vibrate(android.os.VibrationEffect.createOneShot(500, 255))
    }

    @Composable
    private fun ToggleRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
        }
    }
}
