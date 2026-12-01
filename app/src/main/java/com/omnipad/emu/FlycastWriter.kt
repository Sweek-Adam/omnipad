package com.omnipad.emu

import com.omnipad.shell.PlayerPad

/**
 * Flycast keeps each Android gamepad's Dreamcast port as `[input] maple_<InputDevice descriptor> = <port 0..3>`
 * in emu.cfg (read when the pad registers); buttons come from its default Android mapping.
 */
object FlycastWriter : EmulatorWriter {
    override val id = "flycast"
    private const val MAX = 4
    private const val SECTION = "input"
    private const val PREFIX = "maple_"

    override fun files(pkg: String, list: (dir: String) -> List<String>) = listOf("${filesDir(pkg)}/emu.cfg")

    override fun controllerKeys(path: String, text: String): Map<String?, Set<String>> =
        mapOf(SECTION to iniKeysInSection(text, SECTION).filter { it.startsWith(PREFIX) }.toSet())

    override fun write(files: Map<String, String>, pads: List<PlayerPad>, previousPlayers: Int, options: WriteOptions): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val bound = pads.take(MAX)
        val mine = bound.mapIndexed { i, p -> PREFIX + p.descriptor to i.toString() }.toMap()
        for ((path, text) in files) {
            val existing = readIniKeys(text, SECTION, iniKeysInSection(text, SECTION).filter { it.startsWith(PREFIX) }.toSet())
            // Another device left on a port a player now uses would share it: unplug it.
            val clash = existing.filter { (k, v) -> k !in mine && v in mine.values }.keys.associateWith { null as String? }
            val t = setIniKeys(text, SECTION, clash + mine)
            if (t != text) out[path] = t
        }
        return out
    }
}
