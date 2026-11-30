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

    fun load(context: Context): BridgeConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val profile = p.getInt("profile", 0)
        return BridgeConfig(
            profileId = profile,
            nintendoLayout = p.getBoolean("layout", false),
            switch1 = p.getBoolean("s1", true),
            switch2 = p.getBoolean("s2", true),
            gamepads = p.getBoolean("pads", false),
            cursorMode = if (profile == 1) p.getInt("cursor", 0) else 0,
            speed = p.getInt("speed", 1500),
            sensitivity = p.getInt("sens", 5),
            rumbleEnabled = p.getBoolean("rumble", true),
            rumbleIntensity = p.getInt("rumbleIntensity", 100),
            phoneRumbleFallback = p.getBoolean("phoneRumble", false),
            motionEnabled = p.getBoolean("motion", true),
            mergeAll = p.getBoolean("mergeAll", false),
            autoStart = p.getBoolean("autoStart", false),
            remap = RemapStore.activeText(context),
            dsu = p.getBoolean("dsu", false),
            lang = context.resources.configuration.locales[0].language,
            motionAxes = p.getString("motionAxes", "") ?: "",
            stickCals = p.getString("stickCals", "") ?: "",
            homeRing = p.getBoolean(JoyCon1Leds.HOME_RING, false),
            autoStopMinutes = p.getInt(AUTO_STOP_MINUTES, 0),
            stickDeadzone = p.getInt(STICK_DEADZONE, 8),
            stickCurve = p.getInt(STICK_CURVE, 0),
            turboButtons = p.getInt(TURBO_BUTTONS, 0),
            turboRate = p.getInt(TURBO_RATE, 10),
            gyroAimMode = p.getInt(GYRO_AIM_MODE, 0),
            gyroAimSensitivity = p.getInt(GYRO_AIM_SENSITIVITY, 5),
        )
    }
}
