package com.omnipad

import android.content.Context

/** The last configuration chosen in the app (same preferences MainActivity writes). */
object ConfigStore {
    private const val PREFS = "settings"
    /** Preference key of [BridgeConfig.autoStopMinutes]. */
    const val AUTO_STOP_MINUTES = "autoStopMinutes"
    /** Preference keys of [BridgeConfig.stickDeadzone] and [BridgeConfig.stickCurve]. */
    const val STICK_DEADZONE = "stickDeadzone"
    const val STICK_CURVE = "stickCurve"
    /** Preference keys of [BridgeConfig.turboButtons] and [BridgeConfig.turboRate]. */
    const val TURBO_BUTTONS = "turboButtons"
    const val TURBO_RATE = "turboRate"
    /** Preference keys of [BridgeConfig.gyroAimMode] and [BridgeConfig.gyroAimSensitivity]. */
    const val GYRO_AIM_MODE = "gyroAimMode"
    const val GYRO_AIM_SENSITIVITY = "gyroAimSensitivity"
    /** Preference key of [BridgeConfig.stickShapes]. */
    const val STICK_SHAPES = "stickShapes"
    /** Preference key of [BridgeConfig.holdButtons]. */
    const val HOLD_BUTTONS = "holdButtons"
    /** Preference key of [BridgeConfig.oneHand]. */
    const val ONE_HAND = "oneHand"
    /** Preference key of [BridgeConfig.macros]. */
    const val MACROS = "macros"
    /** Preference keys of the controller buttons settings (lot C). */
    const val CAPTURE_BUTTON = "captureButton"
    const val QUICK_MENU = "quickMenu"
    const val ANDROID_NAV = "androidNav"
    const val SLEEP_MINUTES = "sleepMinutes"
    const val PAD_LIGHTS = "padLights"
    /** Preference key of [BridgeConfig.playerTypes]. */
    const val PLAYER_TYPES = "playerTypes"

    /** The saved configuration; a value of the wrong type or out of range reads as its default (never a crash). */
    fun load(context: Context): BridgeConfig = configFromPrefs(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all,
        remap = RemapStore.activeText(context),
        lang = context.resources.configuration.locales[0].language,
    )
}
