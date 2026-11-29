package com.omnipad

private val controllerNames = listOf("Joy-Con", "Pro Controller", "Xbox", "DualSense", "Wireless Controller", "Stadia")

/**
 * True for a Bluetooth device that is a game controller: a known controller name, or the
 * "peripheral" major class with the joystick (0x04) or gamepad (0x08) sub-type.
 */
fun isController(name: String?, majorClass: Int, deviceClass: Int): Boolean {
    // Only peripherals (or unclassified devices) can be controllers: an "Xbox Wireless Headset" is audio.
    if (majorClass != 0 && majorClass != 0x0500 && majorClass != 0x1F00) return false
    if (name != null && controllerNames.any { name.contains(it, ignoreCase = true) }) return true
    return majorClass == 0x0500 && (deviceClass and 0xFF) in setOf(0x04, 0x08)
}
