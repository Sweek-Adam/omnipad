package com.omnipad.shell

/**
 * Picks, per controller, the kernel force feedback or a [fallback] path (Joy-Con 1: straight over Bluetooth; other
 * controllers: the app, through Android's input-device vibrator), and keeps that choice: a stop must reach the path
 * of the rumble it ends. (A kernel without force feedback, or a node the shell may not write, still answers "OK" to
 * a stop since nothing of its own is playing, so trying it first would leave the fallback rumble running.)
 */
class RumbleRoute(
    private val kernel: (String, Int, Int) -> Boolean,
    private val fallback: (String, Int, Int) -> Boolean,
) {
    private val viaFallback = HashSet<String>()

    @Synchronized
    fun rumble(key: String, strong: Int, weak: Int): Boolean {
        if (key !in viaFallback) {
            if (kernel(key, strong, weak)) return true
            viaFallback += key
        }
        return fallback(key, strong, weak)
    }
}
