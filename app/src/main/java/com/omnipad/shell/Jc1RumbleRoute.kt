package com.omnipad.shell

/**
 * Picks, per Joy-Con 1, the kernel force feedback or the Bluetooth path, and keeps that choice: a stop must reach
 * the path of the rumble it ends. (A kernel without force feedback still answers "OK" to a stop, since nothing of
 * its own is playing, so trying it first would leave the Bluetooth rumble running.)
 */
class Jc1RumbleRoute(
    private val kernel: (String, Int, Int) -> Boolean,
    private val bluetooth: (String, Int, Int) -> Boolean,
) {
    private val viaBluetooth = HashSet<String>()

    @Synchronized
    fun rumble(key: String, strong: Int, weak: Int): Boolean {
        if (key !in viaBluetooth) {
            if (kernel(key, strong, weak)) return true
            viaBluetooth += key
        }
        return bluetooth(key, strong, weak)
    }
}
