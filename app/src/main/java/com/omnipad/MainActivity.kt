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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.omnipad.shell.Profile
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
                this, "Autorisez « Appareils à proximité » pour utiliser les Joy-Con", android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }

    private val setup = mutableStateOf<SetupState?>(null)
    private val showGuide = mutableStateOf(false)
    private val showTest = mutableStateOf(false)
    private val editing = mutableStateOf<RemapProfile?>(null)
    private val remapVersion = androidx.compose.runtime.mutableIntStateOf(0)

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
                    Screen(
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
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshShizuku()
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
        var dsuOn by remember { mutableStateOf(getSharedPreferences("settings", MODE_PRIVATE).getBoolean("dsu", false)) }
        var autoStart by remember { mutableStateOf(getSharedPreferences("settings", MODE_PRIVATE).getBoolean("autoStart", false)) }
        val playersJson by BridgeForegroundService.players.collectAsState()
        fun currentConfig() = BridgeConfig(
            profileId = profile, nintendoLayout = layout, switch1 = s1, switch2 = s2, gamepads = pads,
            cursorMode = if (profile == Profile.DUALSENSE) cursor else 0,
            speed = speed.toInt(), sensitivity = sens.toInt(),
            rumbleEnabled = rumbleOn, rumbleIntensity = rumbleIntensity.toInt(), phoneRumbleFallback = phoneRumble,
            motionEnabled = motionOn, mergeAll = mergeAll, remap = RemapStore.activeText(this@MainActivity),
            dsu = dsuOn,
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
        val status by BridgeForegroundService.status.collectAsState()
        val state = setup.value ?: SetupState.read(this)
        val shizuku = when {
            !state.shizukuRunning -> 0
            !state.permission -> 1
            else -> 2
        }

        LaunchedEffect(Unit) { while (true) { refreshShizuku(); delay(2000) } }
        LaunchedEffect(Unit) { com.omnipad.update.UpdateManager.checkIfDue(this@MainActivity) }

        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("OmniPad", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                OutlinedButton(onClick = { showTest.value = true }) { Text("Tester") }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { showGuide.value = true }) { Text("Manuel") }
            }
            Text(
                "Une manette pour tous vos jeux : Joy-Con Switch 1 ou 2, Xbox ou PS5, exposées comme " +
                    "une manette Xbox, PS5 ou Switch Pro.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Développée par Adam SOUIKI · v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            CollapsibleCard(
                "card_shizuku", "1. Shizuku",
                summary = if (shizuku == 2) "✓ prêt" else "à configurer",
            ) {
                when (shizuku) {
                    0 -> {
                        Text(
                            if (state.shizukuInstalled) "Shizuku est installé mais pas démarré."
                            else "Shizuku n'est pas installé.",
                        )
                        Button(onClick = { showGuide.value = true }) { Text("Installer et activer Shizuku (pas à pas)") }
                        if (state.shizukuInstalled) {
                            OutlinedButton(onClick = {
                                packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { startActivity(it) }
                            }) { Text("Ouvrir Shizuku") }
                        }
                    }
                    1 -> Button(onClick = { Shizuku.requestPermission(1) }) { Text("Autoriser l'accès Shizuku") }
                    else -> Text("✓ Shizuku prêt")
                }
            }

            val profileLabels = listOf("Xbox", "PS5", "Switch Pro")
            val profileColors = listOf(FamilyColors.Xbox, FamilyColors.PlayStation, FamilyColors.JoyCon)
            CollapsibleCard("card_profile", "2. Type de manette émulée", summary = profileLabels[profile]) {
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
                ToggleRow("Boutons selon l'étiquette Nintendo (A = A)", layout, !running) { layout = it }
                Text(
                    if (layout) "Le bouton A de la Joy-Con envoie A (Xbox) / Croix (PS5)."
                    else "Disposition par position : le bouton du bas (B) envoie A (Xbox) / Croix (PS5).",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            val sourceSummary = listOfNotNull(
                "Joy-Con 1".takeIf { s1 }, "Joy-Con 2".takeIf { s2 }, "Xbox / PS / autres".takeIf { pads },
            ).joinToString(" · ").ifEmpty { "aucune" }
            CollapsibleCard("card_sources", "3. Manettes sources", summary = sourceSummary) {
                TintedBlock(color = FamilyColors.JoyCon) {
                    ToggleRow("Joy-Con Switch 1", s1, !running) { s1 = it }
                    Text(
                        "Appairez-les d'abord dans Paramètres › Bluetooth (bouton SYNC sur la tranche).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }) {
                        Text("Ouvrir les réglages Bluetooth")
                    }
                }
                TintedBlock(color = FamilyColors.JoyCon) {
                    ToggleRow("Joy-Con Switch 2", s2, !running) { s2 = it }
                    Text(
                        "Pas d'appairage système : après « Démarrer », maintenez le bouton SYNC de chaque Joy-Con 2.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                ToggleRow("Démarrer automatiquement quand une manette se connecte", autoStart, true) {
                    autoStart = it
                    getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("autoStart", it).apply()
                }
                TintedBlock(brush = FamilyColors.gamepadsBrush) {
                    ToggleRow("Manettes Xbox / PS / Stadia / autres", pads, !running) { pads = it }
                    Text(
                        "Une vraie manette appairée en Bluetooth ou USB est masquée et ré-exposée " +
                            "sous le type choisi ci-dessus (ex. Xbox → PS5).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            val playerRows = com.omnipad.ui.parsePlayers(playersJson)
            val activePlayers = playerRows.count { it.sources.isNotEmpty() }
            CollapsibleCard(
                "card_players", "Joueurs",
                summary = if (mergeAll) "Tout sur le joueur 1" else if (activePlayers <= 1) "1 joueur" else "$activePlayers joueurs",
            ) {
                ToggleRow("Tout sur le joueur 1", mergeAll, true) {
                    mergeAll = it; onSaveMergeAll(it)
                    BridgeForegroundService.update(this@MainActivity, currentConfig())
                }
                val batteries by BridgeForegroundService.batteries.collectAsState()
                com.omnipad.ui.PlayersContent(playerRows, running, batteries) { action, a, b ->
                    BridgeForegroundService.playerAction(this@MainActivity, action, a, b)
                }
            }

            val cursorLabels = listOf("Souris", "Pavé tactile PS5")
            CollapsibleCard(
                "card_cursor", "4. Curseur / souris",
                summary = "${cursorLabels[if (profile == Profile.DUALSENSE) cursor else 0]} · ${speed.toInt()} px/s · sensibilité ${sens.toInt()}/10",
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
                        "Émule le pavé tactile de la DualSense (pour les jeux qui le lisent). Toucher brièvement = clic."
                    else "Curseur fluide, fonctionne avec tous les types de manette.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("Vitesse : ${speed.toInt()} px/s", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = speed, onValueChange = { speed = it }, onValueChangeFinished = { pushPointer() },
                    valueRange = 300f..4000f, steps = 36,
                )
                Text(
                    "Sensibilité : ${sens.toInt()} / 10  (bas = précis près du centre, haut = réactif)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = sens, onValueChange = { sens = it }, onValueChangeFinished = { pushPointer() },
                    valueRange = 1f..10f, steps = 8,
                )
                if (running) {
                    Text("Les réglages s'appliquent en direct.", style = MaterialTheme.typography.bodySmall)
                }
                Text("Commandes par manette (touchez un nom pour l'ouvrir) :", style = MaterialTheme.typography.bodyMedium)
                PointerHelp()
            }

            CollapsibleCard(
                "card_rumble", "5. Vibrations",
                summary = if (rumbleOn) "Activées · ${rumbleIntensity.toInt()} %" else "Désactivées",
            ) {
                ToggleRow("Vibrations", rumbleOn, true) { rumbleOn = it; pushRumble() }
                Text("Intensité : ${rumbleIntensity.toInt()} %", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = rumbleIntensity, onValueChange = { rumbleIntensity = it },
                    onValueChangeFinished = { pushRumble() }, valueRange = 0f..100f, steps = 9, enabled = rumbleOn,
                )
                ToggleRow("Faire vibrer le téléphone si la manette ne peut pas", phoneRumble, rumbleOn) {
                    phoneRumble = it; pushRumble()
                }
                OutlinedButton(onClick = { testRumble(profile) }, enabled = running && rumbleOn) {
                    Text("Tester la vibration")
                }
                Text(
                    "Le test fait vibrer la manette virtuelle comme le ferait un jeu.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            @Suppress("UNUSED_VARIABLE") val rv = remapVersion.intValue // recompose after edits
            val profiles = RemapStore.profiles(this@MainActivity)
            val active = RemapStore.activeName(this@MainActivity)
            CollapsibleCard("card_remap", "7. Remappage", summary = active) {
                for (prof in profiles) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(selected = prof.name == active, onClick = {
                            RemapStore.setActive(this@MainActivity, prof.name)
                            remapVersion.intValue++
                            BridgeForegroundService.update(this@MainActivity, currentConfig())
                        })
                        Text(prof.name, Modifier.weight(1f))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { editing.value = profiles.firstOrNull { it.name == active } },
                        enabled = active != DEFAULT_PROFILE,
                    ) { Text("Modifier") }
                    OutlinedButton(onClick = {
                        var n = profiles.size
                        while (profiles.any { it.name == "Profil $n" }) n++
                        editing.value = RemapProfile("Profil $n", "")
                    }) { Text("Nouveau") }
                    OutlinedButton(
                        onClick = {
                            RemapStore.saveProfiles(this@MainActivity, profiles.filter { it.name != active })
                            RemapStore.setActive(this@MainActivity, DEFAULT_PROFILE)
                            remapVersion.intValue++
                            BridgeForegroundService.update(this@MainActivity, currentConfig())
                        },
                        enabled = active != DEFAULT_PROFILE,
                    ) { Text("Supprimer") }
                }
                Text("Le profil actif s'applique à toutes les manettes, même pendant le jeu.", style = MaterialTheme.typography.bodySmall)
            }

            val hasGyro = profile != Profile.XBOX
            CollapsibleCard(
                "card_motion", "6. Gyroscope",
                summary = when { !hasGyro -> "Indisponible (Xbox)"; motionOn -> "Activé"; else -> "Désactivé" },
            ) {
                ToggleRow("Gyroscope", motionOn && hasGyro, !running && hasGyro) { motionOn = it; onSaveMotion(it) }
                if (!hasGyro) {
                    Text("La manette Xbox n'a pas de gyroscope.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        "Les émulateurs et jeux qui lisent le gyroscope d'une manette le verront " +
                            "(Joy-Con droite en priorité, comme sur Switch).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(
                        onClick = { BridgeForegroundService.recenterGyro(this@MainActivity) },
                        enabled = running && motionOn,
                    ) { Text("Recentrer (manette posée à plat)") }
                    if (running && motionOn) MotionReadout(profile)
                }
                // DSU works with every profile (it is the only gyro path for the Xbox profile).
                ToggleRow("Serveur DSU pour émulateurs", dsuOn, !running) {
                    dsuOn = it
                    getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("dsu", it).apply()
                }
                Text(
                    "Pour les émulateurs qui lisent le gyroscope en « DSU / Cemuhook » : adresse 127.0.0.1, port 26760. " +
                        "Joueurs 1 à 4 = emplacements 1 à 4.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            val updateAvailable by com.omnipad.update.UpdateManager.available.collectAsState()
            CollapsibleCard(
                "card_updates", "8. Mises à jour",
                summary = updateAvailable?.let { "Version ${it.tag} disponible" } ?: "Version ${BuildConfig.VERSION_NAME}",
            ) {
                com.omnipad.ui.UpdatesContent(this@MainActivity)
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
            Spacer(Modifier.padding(8.dp))
        }

        // Start / Stop bar, always visible at the bottom of the screen.
        Surface(Modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 8.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when {
                        running -> "● Actif - manette ${listOf("Xbox", "PS5", "Switch Pro")[profile]} · " +
                            if (profile == Profile.DUALSENSE && cursor == 1) "pavé tactile" else "souris"
                        shizuku != 2 -> "Shizuku doit être prêt avant de démarrer"
                        !(s1 || s2 || pads) -> "Choisissez au moins une manette source"
                        else -> "Prêt à démarrer"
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
                    ) { Text("Démarrer", style = MaterialTheme.typography.titleMedium) }
                } else {
                    Button(
                        onClick = { BridgeForegroundService.stop(this@MainActivity) },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) { Text("Arrêter", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
        }
    }

    /** Vibrates player [slot]'s virtual pad: pads named like the profile, ordered by controller number. */
    private fun testRumbleForPlayer(slot: Int) {
        val wanted = Profile.forId(ConfigStore.load(this).profileId)
        val pads = android.view.InputDevice.getDeviceIds().asSequence()
            .mapNotNull { android.view.InputDevice.getDevice(it) }
            .filter { it.vendorId == wanted.vendor && it.productId == wanted.product && it.name == wanted.deviceName }
            .sortedBy { it.controllerNumber }.toList()
        val vibrator = pads.getOrNull(slot - 1)?.vibratorManager?.defaultVibrator
        if (vibrator == null || !vibrator.hasVibrator()) {
            android.widget.Toast.makeText(this, "Manette du joueur $slot introuvable", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        vibrator.vibrate(android.os.VibrationEffect.createOneShot(500, 255))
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
        var text by remember { mutableStateOf("Recherche des capteurs…") }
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
                    text = "Accél. (m/s²) : %.2f  %.2f  %.2f\nGyro (rad/s) : %.3f  %.3f  %.3f"
                        .format(a[0], a[1], a[2], g[0], g[1], g[2])
                }
                override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) {}
            }
            if (accel == null && gyro == null) {
                text = "Android ne voit pas encore les capteurs de la manette virtuelle."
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
            android.widget.Toast.makeText(this, "Manette virtuelle introuvable ou sans vibration", android.widget.Toast.LENGTH_SHORT).show()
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
