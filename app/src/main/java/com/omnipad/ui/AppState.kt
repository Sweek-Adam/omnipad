package com.omnipad.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.omnipad.BridgeConfig
import com.omnipad.BridgeForegroundService
import com.omnipad.ConfigStore
import com.omnipad.JoyCon1Leds
import com.omnipad.RemapStore
import com.omnipad.Widgets
import com.omnipad.prefBool
import com.omnipad.prefInt
import com.omnipad.prefString
import com.omnipad.cursorFor
import com.omnipad.shell.Profile
import com.omnipad.shell.effectiveType
import com.omnipad.shell.encodePlayerTypes
import com.omnipad.shell.parsePlayerTypes
import com.omnipad.shell.withPlayerType

/**
 * The configuration being edited in the app, shared by every tab and settings page. Built from the saved preferences
 * (again after a backup import). The emulated type and the sources are saved when the bridge is started, as before;
 * the other settings are saved and pushed to a running bridge as soon as they change.
 */
class AppState(private val context: Context, private val onStartRequest: (BridgeConfig) -> Unit) {
    private val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    /** Read once, tolerantly: a value of the wrong type or out of range is its default (never a crash at launch). */
    private val saved = settings.all

    var profile by mutableIntStateOf(prefInt(saved, "profile", Profile.XBOX))
    var layout by mutableStateOf(prefBool(saved, "layout", false))
    var s1 by mutableStateOf(prefBool(saved, "s1", true))
    var s2 by mutableStateOf(prefBool(saved, "s2", true))
    var pads by mutableStateOf(prefBool(saved, "pads", false))
    var cursor by mutableIntStateOf(prefInt(saved, "cursor", 0))
    var speed by mutableFloatStateOf(prefInt(saved, "speed", 1500).toFloat())
    var sens by mutableFloatStateOf(prefInt(saved, "sens", 5).toFloat())
    var rumbleOn by mutableStateOf(prefBool(saved, "rumble", true))
    var rumbleIntensity by mutableFloatStateOf(prefInt(saved, "rumbleIntensity", 100).toFloat())
    var phoneRumble by mutableStateOf(prefBool(saved, "phoneRumble", false))
    var motionOn by mutableStateOf(prefBool(saved, "motion", true))
    var mergeAll by mutableStateOf(prefBool(saved, "mergeAll", false))
    var dsuOn by mutableStateOf(prefBool(saved, "dsu", false))
    var autoStart by mutableStateOf(prefBool(saved, "autoStart", false))
    var autoStop by mutableIntStateOf(prefInt(saved, ConfigStore.AUTO_STOP_MINUTES, 0))
    /** Emulated type per player (shell.PlayerTypes text, "" = every player follows [profile]); also set by the quick menu. */
    var playerTypes by mutableStateOf(prefString(saved, ConfigStore.PLAYER_TYPES, ""))
    /** Bumped when remap profiles change, so the screens showing them read them again. */
    var remapVersion by mutableIntStateOf(0)
    /** Bumped at every change of the saved settings (also from the notification or a widget), for saved summaries. */
    var prefsVersion by mutableIntStateOf(0)

    /**
     * The notification's "Type" action and the type widget change the saved type outside the app: follow them, so
     * that starting from the app never brings back the previous one. Held here: preferences keep listeners weakly.
     */
    private val typeListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        if (key == "profile") profile = prefInt(p.all, "profile", profile)
        if (key == ConfigStore.PLAYER_TYPES) playerTypes = prefString(p.all, ConfigStore.PLAYER_TYPES, "")
        prefsVersion++
    }

    init {
        settings.registerOnSharedPreferenceChangeListener(typeListener)
    }

    /** Cursor mode actually used: the touchpad exists only when player 1 (the only one with a pointer) is a PS5. */
    val effectiveCursor get() = cursorFor(profile, playerTypes, cursor)

    /** Type player [slot]'s virtual pad gets with the saved settings (its override, else the global type). */
    fun typeOf(slot: Int): Int = effectiveType(profile, parsePlayerTypes(playerTypes), slot)

    /** Player [slot] gets [type] (null = like the others): saved and sent live (only that player's pad is recreated). */
    fun setPlayerType(slot: Int, type: Int?) {
        playerTypes = encodePlayerTypes(withPlayerType(parsePlayerTypes(playerTypes), slot, type))
        settings.edit().putString(ConfigStore.PLAYER_TYPES, playerTypes).apply()
        push()
    }

    fun currentConfig(): BridgeConfig {
        val p = settings.all
        return BridgeConfig(
            profileId = profile, nintendoLayout = layout, switch1 = s1, switch2 = s2, gamepads = pads,
            cursorMode = effectiveCursor,
            speed = speed.toInt(), sensitivity = sens.toInt(),
            rumbleEnabled = rumbleOn, rumbleIntensity = rumbleIntensity.toInt(), phoneRumbleFallback = phoneRumble,
            motionEnabled = motionOn, mergeAll = mergeAll, remap = RemapStore.activeText(context),
            dsu = dsuOn, lang = context.resources.configuration.locales[0].language,
            // Saved calibrations, so that starting or a live update never drops them.
            motionAxes = prefString(p, CalibrationPrefs.MOTION_AXES, ""),
            stickCals = prefString(p, CalibrationPrefs.STICK_CALS, ""),
            homeRing = prefBool(p, JoyCon1Leds.HOME_RING, false),
            autoStopMinutes = autoStop,
            stickDeadzone = prefInt(p, ConfigStore.STICK_DEADZONE, 8),
            stickCurve = prefInt(p, ConfigStore.STICK_CURVE, 0),
            turboButtons = prefInt(p, ConfigStore.TURBO_BUTTONS, 0),
            turboRate = prefInt(p, ConfigStore.TURBO_RATE, 10),
            gyroAimMode = prefInt(p, ConfigStore.GYRO_AIM_MODE, 0),
            gyroAimSensitivity = prefInt(p, ConfigStore.GYRO_AIM_SENSITIVITY, 5),
            stickShapes = prefString(p, ConfigStore.STICK_SHAPES, ""),
            holdButtons = prefInt(p, ConfigStore.HOLD_BUTTONS, 0),
            oneHand = prefInt(p, ConfigStore.ONE_HAND, 0),
            macros = prefString(p, ConfigStore.MACROS, ""),
            captureButton = prefBool(p, ConfigStore.CAPTURE_BUTTON, false),
            quickMenu = prefBool(p, ConfigStore.QUICK_MENU, false),
            androidNav = prefBool(p, ConfigStore.ANDROID_NAV, false),
            sleepMinutes = prefInt(p, ConfigStore.SLEEP_MINUTES, 0),
            padLights = prefBool(p, ConfigStore.PAD_LIGHTS, true),
            playerTypes = playerTypes,
        )
    }

    /** Sends the current configuration to a running bridge (no-op when stopped). */
    fun push() = BridgeForegroundService.update(context, currentConfig())

    /** Saves the emulated type and the sources (done when starting, like before). */
    private fun saveSelection(c: BridgeConfig) {
        settings.edit().putInt("profile", c.profileId).putBoolean("layout", c.nintendoLayout)
            .putBoolean("s1", c.switch1).putBoolean("s2", c.switch2)
            .putBoolean("pads", c.gamepads).apply()
        Widgets.refreshStatus(context)
    }

    /** Type chosen in the selector: saved at once, so the type widget (and the tile's next start) show it. */
    fun selectProfile(id: Int) {
        profile = id
        settings.edit().putInt("profile", id).apply()
        Widgets.refreshStatus(context)
    }

    fun start() {
        val c = currentConfig()
        saveSelection(c)
        onStartRequest(c)
    }

    fun stop() = BridgeForegroundService.stop(context)

    fun pushRumble() {
        settings.edit().putBoolean("rumble", rumbleOn).putInt("rumbleIntensity", rumbleIntensity.toInt())
            .putBoolean("phoneRumble", phoneRumble).apply()
        push()
    }

    fun pushPointer() {
        settings.edit().putInt("cursor", cursor).putInt("speed", speed.toInt()).putInt("sens", sens.toInt()).apply()
        push()
    }

    fun saveMotion(on: Boolean) {
        motionOn = on
        settings.edit().putBoolean("motion", on).apply()
    }

    fun saveMergeAll(on: Boolean) {
        mergeAll = on
        settings.edit().putBoolean("mergeAll", on).apply()
        push()
    }

    fun saveDsu(on: Boolean) {
        dsuOn = on
        settings.edit().putBoolean("dsu", on).apply()
    }

    fun saveAutoStart(on: Boolean) {
        autoStart = on
        settings.edit().putBoolean("autoStart", on).apply()
    }

    fun saveAutoStop(minutes: Int) {
        autoStop = minutes
        settings.edit().putInt(ConfigStore.AUTO_STOP_MINUTES, minutes).apply()
        push()
    }
}
