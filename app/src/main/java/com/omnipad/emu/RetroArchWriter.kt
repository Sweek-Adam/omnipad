package com.omnipad.emu

import com.omnipad.shell.PlayerPad

/**
 * RetroArch on Android gives each pad a port in the order of its first event; OmniPad makes the pads speak in
 * slot order when RetroArch comes to the front (AutoPrepare), so player N uses port N-1. Buttons come from
 * RetroArch's own autoconfig profiles (Xbox, DualSense and Pro Controller are known).
 */
object RetroArchWriter : EmulatorWriter {
    override val id = "retroarch"
    private const val MAX = 16
    private val OVERRIDE = Regex(""".*/files/config/[^/]+/[^/]+\.cfg""")

    private fun index(n: Int) = "input_player${n}_joypad_index"

    override fun files(pkg: String, list: (dir: String) -> List<String>): List<String> {
        val config = "${filesDir(pkg)}/config"
        val overrides = list(config).sorted().flatMap { core ->
            list("$config/$core").filter { it.endsWith(".cfg") }.sorted().map { "$config/$core/$it" }
        }
        return listOf("${filesDir(pkg)}/retroarch.cfg") + overrides
    }

    override fun controllerKeys(path: String, text: String): Map<String?, Set<String>> {
        val keys = (1..MAX).map(::index).toMutableSet()
        if (!OVERRIDE.matches(path)) keys += setOf("input_max_users", "input_autodetect_enable")
        return mapOf(null to keys)
    }

    private fun indexes(pads: List<PlayerPad>, previousPlayers: Int): Map<String, String?> {
        val k = pads.size.coerceAtMost(MAX)
        val out = LinkedHashMap<String, String?>()
        for (n in 1..k) out[index(n)] = (n - 1).toString()
        for (n in k + 1..previousPlayers.coerceAtMost(MAX)) out[index(n)] = null
        return out
    }

    override fun write(files: Map<String, String>, pads: List<PlayerPad>, previousPlayers: Int, options: WriteOptions): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val values = indexes(pads, previousPlayers)
        for ((path, text) in files) {
            if (OVERRIDE.matches(path)) {
                // A core or game override only follows when it redefines the players' pads itself.
                val redefines = readCfgKeys(text, (1..MAX).map(::index).toSet()).values.any { it != null }
                if (!redefines) continue
                val t = setCfgKeys(text, values)
                if (t != text) out[path] = t
            } else {
                val current = readCfgKeys(text, setOf("input_max_users"))["input_max_users"]?.toIntOrNull() ?: 0
                val t = setCfgKeys(
                    text,
                    values + mapOf(
                        "input_max_users" to maxOf(current, pads.size.coerceAtMost(MAX)).toString(),
                        "input_autodetect_enable" to "true",
                    ),
                )
                if (t != text) out[path] = t
            }
        }
        return out
    }
}
