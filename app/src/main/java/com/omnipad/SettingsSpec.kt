package com.omnipad

import com.omnipad.ui.CalibrationPrefs

/** What a key of the "settings" preferences may hold. */
sealed class PrefSpec {
    /** An Int, one of [allowed] (null = any Int). */
    data class IntPref(val allowed: (Int) -> Boolean = { true }) : PrefSpec()
    data object BoolPref : PrefSpec()
    data object StringPref : PrefSpec()

    fun accepts(v: Any?): Boolean = when (this) {
        is IntPref -> v is Int && allowed(v)
        BoolPref -> v is Boolean
        StringPref -> v is String
    }
}

/**
 * Every key the app reads from the "settings" preferences, with its type and the values the app can write (the
 * ranges of the controls that set them). A backup giving one of them anything else is refused; the readers fall
 * back to the default for such a value.
 */
val SETTINGS_SPEC: Map<String, PrefSpec> = mapOf(
    "profile" to PrefSpec.IntPref { it in PROFILE_LABELS.indices },
    "layout" to PrefSpec.BoolPref,
    "s1" to PrefSpec.BoolPref,
    "s2" to PrefSpec.BoolPref,
    "pads" to PrefSpec.BoolPref,
    "cursor" to PrefSpec.IntPref { it in 0..1 },
    "speed" to PrefSpec.IntPref { it in 200..5000 },
    "sens" to PrefSpec.IntPref { it in 1..10 },
    "rumble" to PrefSpec.BoolPref,
    "rumbleIntensity" to PrefSpec.IntPref { it in 0..100 },
    "phoneRumble" to PrefSpec.BoolPref,
    "motion" to PrefSpec.BoolPref,
    "mergeAll" to PrefSpec.BoolPref,
    "autoStart" to PrefSpec.BoolPref,
    "dsu" to PrefSpec.BoolPref,
    "remapProfiles" to PrefSpec.StringPref,
    "remapActive" to PrefSpec.StringPref,
    CalibrationPrefs.MOTION_AXES to PrefSpec.StringPref,
    CalibrationPrefs.STICK_CALS to PrefSpec.StringPref,
    CalibrationPrefs.CALIB_LABELS to PrefSpec.StringPref,
    JoyCon1Leds.HOME_RING to PrefSpec.BoolPref,
    ConfigStore.AUTO_STOP_MINUTES to PrefSpec.IntPref { it in AUTO_STOP_CHOICES },
    ConfigStore.STICK_DEADZONE to PrefSpec.IntPref { it in 0..30 },
    ConfigStore.STICK_CURVE to PrefSpec.IntPref { it in 0..2 },
    ConfigStore.TURBO_BUTTONS to PrefSpec.IntPref(),
    ConfigStore.TURBO_RATE to PrefSpec.IntPref { it in com.omnipad.shell.TURBO_RATES },
    ConfigStore.GYRO_AIM_MODE to PrefSpec.IntPref { it in 0..2 },
    ConfigStore.GYRO_AIM_SENSITIVITY to PrefSpec.IntPref { it in 1..10 },
    ConfigStore.STICK_SHAPES to PrefSpec.StringPref,
    ConfigStore.HOLD_BUTTONS to PrefSpec.IntPref(),
    ConfigStore.ONE_HAND to PrefSpec.IntPref { it in 0..3 },
    ConfigStore.MACROS to PrefSpec.StringPref,
    APP_RULES_KEY to PrefSpec.StringPref,
    TOUCH_LAYOUTS_KEY to PrefSpec.StringPref,
    BatteryReminder.PREF to PrefSpec.BoolPref,
    ConfigStore.CAPTURE_BUTTON to PrefSpec.BoolPref,
    ConfigStore.QUICK_MENU to PrefSpec.BoolPref,
    ConfigStore.ANDROID_NAV to PrefSpec.BoolPref,
    ConfigStore.SLEEP_MINUTES to PrefSpec.IntPref { it in SLEEP_CHOICES },
    ConfigStore.PAD_LIGHTS to PrefSpec.BoolPref,
    ConfigStore.PLAYER_TYPES to PrefSpec.StringPref,
)

/** "Put to sleep after…" choices, in minutes (0 = never). */
val SLEEP_CHOICES = listOf(0, 5, 10, 15, 30)

/** [key] from [prefs] if it has the expected type and an allowed value, else [default]. */
fun prefInt(prefs: Map<String, Any?>, key: String, default: Int): Int =
    (prefs[key] as? Int)?.takeIf { SETTINGS_SPEC[key]?.accepts(it) != false } ?: default

fun prefBool(prefs: Map<String, Any?>, key: String, default: Boolean): Boolean = prefs[key] as? Boolean ?: default

fun prefString(prefs: Map<String, Any?>, key: String, default: String): String = prefs[key] as? String ?: default

/**
 * Configuration saved in the "settings" preferences ([prefs], SharedPreferences.getAll), with [remap] (text of the
 * active remap profile) and the UI language [lang]. A value of the wrong type or out of range reads as its default.
 */
fun configFromPrefs(prefs: Map<String, Any?>, remap: String, lang: String): BridgeConfig {
    val profile = prefInt(prefs, "profile", 0)
    return BridgeConfig(
        profileId = profile,
        nintendoLayout = prefBool(prefs, "layout", false),
        switch1 = prefBool(prefs, "s1", true),
        switch2 = prefBool(prefs, "s2", true),
        gamepads = prefBool(prefs, "pads", false),
        cursorMode = cursorFor(profile, prefString(prefs, ConfigStore.PLAYER_TYPES, ""), prefInt(prefs, "cursor", 0)),
        speed = prefInt(prefs, "speed", 1500),
        sensitivity = prefInt(prefs, "sens", 5),
        rumbleEnabled = prefBool(prefs, "rumble", true),
        rumbleIntensity = prefInt(prefs, "rumbleIntensity", 100),
        phoneRumbleFallback = prefBool(prefs, "phoneRumble", false),
        motionEnabled = prefBool(prefs, "motion", true),
        mergeAll = prefBool(prefs, "mergeAll", false),
        autoStart = prefBool(prefs, "autoStart", false),
        remap = remap,
        dsu = prefBool(prefs, "dsu", false),
        lang = lang,
        motionAxes = prefString(prefs, CalibrationPrefs.MOTION_AXES, ""),
        stickCals = prefString(prefs, CalibrationPrefs.STICK_CALS, ""),
        homeRing = prefBool(prefs, JoyCon1Leds.HOME_RING, false),
        autoStopMinutes = prefInt(prefs, ConfigStore.AUTO_STOP_MINUTES, 0),
        stickDeadzone = prefInt(prefs, ConfigStore.STICK_DEADZONE, 8),
        stickCurve = prefInt(prefs, ConfigStore.STICK_CURVE, 0),
        turboButtons = prefInt(prefs, ConfigStore.TURBO_BUTTONS, 0),
        turboRate = prefInt(prefs, ConfigStore.TURBO_RATE, 10),
        gyroAimMode = prefInt(prefs, ConfigStore.GYRO_AIM_MODE, 0),
        gyroAimSensitivity = prefInt(prefs, ConfigStore.GYRO_AIM_SENSITIVITY, 5),
        stickShapes = prefString(prefs, ConfigStore.STICK_SHAPES, ""),
        holdButtons = prefInt(prefs, ConfigStore.HOLD_BUTTONS, 0),
        oneHand = prefInt(prefs, ConfigStore.ONE_HAND, 0),
        macros = prefString(prefs, ConfigStore.MACROS, ""),
        captureButton = prefBool(prefs, ConfigStore.CAPTURE_BUTTON, false),
        quickMenu = prefBool(prefs, ConfigStore.QUICK_MENU, false),
        androidNav = prefBool(prefs, ConfigStore.ANDROID_NAV, false),
        sleepMinutes = prefInt(prefs, ConfigStore.SLEEP_MINUTES, 0),
        padLights = prefBool(prefs, ConfigStore.PAD_LIGHTS, true),
        playerTypes = prefString(prefs, ConfigStore.PLAYER_TYPES, ""),
    )
}
