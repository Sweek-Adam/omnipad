package com.omnipad

import android.os.Bundle

/** Everything the bridge needs to run; travels app → shell service as a Bundle. */
data class BridgeConfig(
    val profileId: Int = 0,
    val nintendoLayout: Boolean = false,
    val switch1: Boolean = true,
    val switch2: Boolean = true,
    val gamepads: Boolean = false,
    val cursorMode: Int = 0,
    val speed: Int = 1500,
    val sensitivity: Int = 5,
    val rumbleEnabled: Boolean = true,
    val rumbleIntensity: Int = 100,
    val phoneRumbleFallback: Boolean = false,
    val motionEnabled: Boolean = true,
    val mergeAll: Boolean = false,
    val autoStart: Boolean = false,
    /** Active remap profile, text form of shell.Remap ("" = none). */
    val remap: String = "",
    /** DSU (Cemuhook) motion server on 127.0.0.1:26760. */
    val dsu: Boolean = false,
    /** UI language ("fr", "en"…) for the shell service's texts. */
    val lang: String = "en",
    /** Gyro orientation per controller type (shell.MotionAxes text). */
    val motionAxes: String = "",
    /** Stick calibrations per controller type and stick (shell.StickCals text). */
    val stickCals: String = "",
    /** Blue ring around the Home button of right Joy-Con 1 (set over Bluetooth by the shell). */
    val homeRing: Boolean = false,
    /** Stop OmniPad after this many minutes without any controller (0 = never). */
    val autoStopMinutes: Int = 0,
    /** Radial dead zone of the sticks sent to the game, in percent (0..30). */
    val stickDeadzone: Int = 8,
    /** Stick response curve: 0 linear, 1 soft, 2 strong (shell.curveExponent). */
    val stickCurve: Int = 0,
    /** Buttons repeated while held (shell.Btn bits; 0 = no turbo). */
    val turboButtons: Int = 0,
    /** Turbo speed in presses per second. */
    val turboRate: Int = 10,
    /** Gyro aim: the controller's rotation added to the right stick. 0 off, 1 always, 2 while ZL is held. */
    val gyroAimMode: Int = 0,
    /** Gyro aim sensitivity 1..10 (5: 100 deg/s = full deflection). */
    val gyroAimSensitivity: Int = 5,
    /** Dead zone and curve per controller model (shell.StickShapes text; "" = the global setting for all). */
    val stickShapes: String = "",
    /** Auto-hold buttons (shell.Btn bits; 0 = off): one press locks, the next releases. */
    val holdButtons: Int = 0,
    /** One-hand mode for a Joy-Con alone, upright (shell.ONE_HAND_LEFT / ONE_HAND_RIGHT bits; 0 = off). */
    val oneHand: Int = 0,
    /** Macros (shell.encodeMacros text; "" = none). */
    val macros: String = "",
    /** Capture / C / Create button: short press = screenshot, long press = screen recording (not sent to the game). */
    val captureButton: Boolean = false,
    /** Long press on Home opens the quick menu (a short press still reaches the game). */
    val quickMenu: Boolean = false,
    /** On the home screen and system UI: Home = Android Home, right stick = scroll. */
    val androidNav: Boolean = false,
    /** Disconnect a Bluetooth controller unused for this many minutes (0 = never). */
    val sleepMinutes: Int = 0,
    /** PlayStation light bar in the player's colour and player LEDs showing the player number. */
    val padLights: Boolean = true,
    /** Emulated type per player (shell.PlayerTypes text, "" = every player follows [profileId]). */
    val playerTypes: String = "",
) {
    fun toMap(): Map<String, Any> = mapOf(
        "profileId" to profileId, "nintendoLayout" to nintendoLayout,
        "switch1" to switch1, "switch2" to switch2, "gamepads" to gamepads,
        "cursorMode" to cursorMode, "speed" to speed, "sensitivity" to sensitivity,
        "rumbleEnabled" to rumbleEnabled, "rumbleIntensity" to rumbleIntensity,
        "phoneRumbleFallback" to phoneRumbleFallback, "motionEnabled" to motionEnabled,
        "mergeAll" to mergeAll, "autoStart" to autoStart, "remap" to remap, "dsu" to dsu, "lang" to lang,
        "motionAxes" to motionAxes, "stickCals" to stickCals, "homeRing" to homeRing,
        "autoStopMinutes" to autoStopMinutes,
        "stickDeadzone" to stickDeadzone, "stickCurve" to stickCurve,
        "turboButtons" to turboButtons, "turboRate" to turboRate,
        "gyroAimMode" to gyroAimMode, "gyroAimSensitivity" to gyroAimSensitivity,
        "stickShapes" to stickShapes,
        "holdButtons" to holdButtons,
        "oneHand" to oneHand,
        "macros" to macros,
        "captureButton" to captureButton, "quickMenu" to quickMenu, "androidNav" to androidNav,
        "sleepMinutes" to sleepMinutes, "padLights" to padLights,
        "playerTypes" to playerTypes,
    )

    fun toBundle(): Bundle = Bundle().apply {
        for ((k, v) in toMap()) when (v) {
            is Int -> putInt(k, v)
            is Boolean -> putBoolean(k, v)
            is String -> putString(k, v)
        }
    }

    companion object {
        private val defaults = BridgeConfig()

        fun fromMap(m: Map<String, Any?>): BridgeConfig {
            fun int(k: String, d: Int) = (m[k] as? Int) ?: d
            fun bool(k: String, d: Boolean) = (m[k] as? Boolean) ?: d
            fun str(k: String, d: String) = (m[k] as? String) ?: d
            return BridgeConfig(
                int("profileId", defaults.profileId), bool("nintendoLayout", defaults.nintendoLayout),
                bool("switch1", defaults.switch1), bool("switch2", defaults.switch2), bool("gamepads", defaults.gamepads),
                int("cursorMode", defaults.cursorMode), int("speed", defaults.speed), int("sensitivity", defaults.sensitivity),
                bool("rumbleEnabled", defaults.rumbleEnabled), int("rumbleIntensity", defaults.rumbleIntensity),
                bool("phoneRumbleFallback", defaults.phoneRumbleFallback),
                bool("motionEnabled", defaults.motionEnabled),
                bool("mergeAll", defaults.mergeAll),
                bool("autoStart", defaults.autoStart),
                str("remap", defaults.remap),
                bool("dsu", defaults.dsu),
                str("lang", defaults.lang),
                str("motionAxes", defaults.motionAxes),
                str("stickCals", defaults.stickCals),
                bool("homeRing", defaults.homeRing),
                int("autoStopMinutes", defaults.autoStopMinutes),
                int("stickDeadzone", defaults.stickDeadzone),
                int("stickCurve", defaults.stickCurve),
                int("turboButtons", defaults.turboButtons),
                int("turboRate", defaults.turboRate),
                int("gyroAimMode", defaults.gyroAimMode),
                int("gyroAimSensitivity", defaults.gyroAimSensitivity),
                str("stickShapes", defaults.stickShapes),
                int("holdButtons", defaults.holdButtons),
                int("oneHand", defaults.oneHand),
                str("macros", defaults.macros),
                bool("captureButton", defaults.captureButton),
                bool("quickMenu", defaults.quickMenu),
                bool("androidNav", defaults.androidNav),
                int("sleepMinutes", defaults.sleepMinutes),
                bool("padLights", defaults.padLights),
                str("playerTypes", defaults.playerTypes),
            )
        }

        fun fromBundle(b: Bundle): BridgeConfig = fromMap(b.keySet().associateWith { @Suppress("DEPRECATION") b.get(it) })
    }
}
