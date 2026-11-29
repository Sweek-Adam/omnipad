package com.omnipad

private val controllerNames = listOf("Joy-Con", "Pro Controller", "Xbox", "DualSense", "Wireless Controller", "Stadia")

/**
 * True for a Bluetooth device that is a game controller: a known controller name, or the
 * "peripheral" major class with the joystick (0x04) or gamepad (0x08) sub-type.
 */
/**
 * Whether a newly connected Bluetooth device should auto-start OmniPad: the option is on, the device is a
 * controller, and its kind is enabled in "Manettes sources" (Joy-Con ⇒ Switch 1, others ⇒ Xbox / PS / autres).
 */
fun shouldAutoStart(c: BridgeConfig, name: String?, majorClass: Int, deviceClass: Int): Boolean {
    if (!c.autoStart || !isController(name, majorClass, deviceClass)) return false
    val joycon = name?.contains("Joy-Con", ignoreCase = true) == true
    return if (joycon) c.switch1 else c.gamepads
}

fun isController(name: String?, majorClass: Int, deviceClass: Int): Boolean {
    // Only peripherals (or unclassified devices) can be controllers: an "Xbox Wireless Headset" is audio.
    if (majorClass != 0 && majorClass != 0x0500 && majorClass != 0x1F00) return false
    if (name != null && controllerNames.any { name.contains(it, ignoreCase = true) }) return true
    return majorClass == 0x0500 && (deviceClass and 0xFF) in setOf(0x04, 0x08)
}
