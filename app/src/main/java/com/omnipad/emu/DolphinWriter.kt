package com.omnipad.emu

import com.omnipad.shell.PlayerPad

/**
 * Dolphin names an Android gamepad `Android/<controller number>/<name>` and its inputs after Android key names
 * (`Button A`, `Start`) and joystick axes (`Axis <MotionEvent axis id><sign>`). Dolphin has no automatic gamepad
 * mapping on Android, so every binding is written. Axis ids: X 0, Y 1, Z 11, RZ 14, HAT_X 15, HAT_Y 16,
 * LTRIGGER 17, RTRIGGER 18 (the three virtual pads' key layouts, read on the S25).
 */
object DolphinWriter : EmulatorWriter {
    override val id = "dolphin"
    private const val MAX = 4
    /** SerialInterface: SIDEVICE_NONE = 0, SIDEVICE_GC_CONTROLLER = 6. */
    private const val SI_NONE = "0"
    private const val SI_STANDARD = "6"
    /** WiimoteSource: 0 none, 1 emulated. */
    private const val WII_NONE = "0"
    private const val WII_EMULATED = "1"

    private fun pad(pkg: String) = "${filesDir(pkg)}/Config/GCPadNew.ini"
    private fun core(pkg: String) = "${filesDir(pkg)}/Config/Dolphin.ini"
    private fun wii(pkg: String) = "${filesDir(pkg)}/Config/WiimoteNew.ini"

    override fun files(pkg: String, list: (dir: String) -> List<String>) = listOf(pad(pkg), core(pkg), wii(pkg))

    private val stick = mapOf(
        "Main Stick/Up" to "`Axis 1-`", "Main Stick/Down" to "`Axis 1+`",
        "Main Stick/Left" to "`Axis 0-`", "Main Stick/Right" to "`Axis 0+`",
        "C-Stick/Up" to "`Axis 14-`", "C-Stick/Down" to "`Axis 14+`",
        "C-Stick/Left" to "`Axis 11-`", "C-Stick/Right" to "`Axis 11+`",
        "D-Pad/Up" to "`Axis 16-`", "D-Pad/Down" to "`Axis 16+`",
        "D-Pad/Left" to "`Axis 15-`", "D-Pad/Right" to "`Axis 15+`",
    )

    /** Standard mapping of the emulated pad (GameCube A = the pad's A / Cross...). */
    fun gcBindings(name: String): Map<String, String> {
        val triggers = when {
            name.contains("Xbox") -> mapOf(
                "Triggers/L" to "`Axis 17+`", "Triggers/R" to "`Axis 18+`",
                "Triggers/L-Analog" to "`Axis 17+`", "Triggers/R-Analog" to "`Axis 18+`",
            )
            name.contains("DualSense") -> mapOf(
                "Triggers/L" to "`Button L2`", "Triggers/R" to "`Button R2`",
                "Triggers/L-Analog" to "`Axis 17+`", "Triggers/R-Analog" to "`Axis 18+`",
            )
            else -> mapOf( // Switch Pro: digital ZL / ZR
                "Triggers/L" to "`Button L2`", "Triggers/R" to "`Button R2`",
                "Triggers/L-Analog" to "`Button L2`", "Triggers/R-Analog" to "`Button R2`",
            )
        }
        return linkedMapOf(
            "Buttons/A" to "`Button A`", "Buttons/B" to "`Button B`",
            "Buttons/X" to "`Button X`", "Buttons/Y" to "`Button Y`",
            "Buttons/Z" to "`Button R1`", "Buttons/Start" to "`Start`",
        ) + stick + triggers + mapOf("Rumble/Motor" to "`Motor 0`")
    }

    /** Emulated Wii Remote held sideways (2 = the pad's A, 1 = X, D-pad turned by Dolphin's option). */
    fun wiiBindings(): Map<String, String> = linkedMapOf(
        "Buttons/A" to "`Button B`", "Buttons/B" to "`Button R1`",
        "Buttons/1" to "`Button X`", "Buttons/2" to "`Button A`",
        "Buttons/-" to "`Select`", "Buttons/+" to "`Start`", "Buttons/Home" to "`Mode`",
        "D-Pad/Up" to "`Axis 16-`", "D-Pad/Down" to "`Axis 16+`",
        "D-Pad/Left" to "`Axis 15-`", "D-Pad/Right" to "`Axis 15+`",
        "Options/Sideways Wiimote" to "True", "Extension" to "None", "Rumble/Motor" to "`Motor 0`",
    )

    override fun controllerKeys(path: String, text: String): Map<String?, Set<String>> = when {
        path.endsWith("GCPadNew.ini") ->
            (1..MAX).associate { "GCPad$it" to (setOf("Device") + gcBindings("Xbox").keys + gcBindings("DualSense").keys) }
        path.endsWith("Dolphin.ini") -> mapOf("Core" to (0 until MAX).map { "SIDevice$it" }.toSet())
        path.endsWith("WiimoteNew.ini") -> (1..MAX).associate { "Wiimote$it" to (setOf("Device", "Source") + wiiBindings().keys) }
        else -> emptyMap()
    }

    private fun device(p: PlayerPad) = "Android/${p.controllerNumber}/${p.name}"

    override fun write(files: Map<String, String>, pads: List<PlayerPad>, previousPlayers: Int, options: WriteOptions): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val bound = pads.take(MAX)
        val gone = (bound.size + 1)..previousPlayers.coerceAtMost(MAX)
        for ((path, text) in files) {
            var t = text
            when {
                path.endsWith("GCPadNew.ini") ->
                    bound.forEachIndexed { i, p -> t = setIniKeys(t, "GCPad${i + 1}", mapOf("Device" to device(p)) + gcBindings(p.name)) }
                path.endsWith("Dolphin.ini") -> {
                    val v = LinkedHashMap<String, String?>()
                    bound.indices.forEach { v["SIDevice$it"] = SI_STANDARD }
                    gone.forEach { v["SIDevice${it - 1}"] = SI_NONE }
                    t = setIniKeys(t, "Core", v)
                }
                path.endsWith("WiimoteNew.ini") -> if (options.wiiToo) {
                    bound.forEachIndexed { i, p ->
                        t = setIniKeys(t, "Wiimote${i + 1}", mapOf("Source" to WII_EMULATED, "Device" to device(p)) + wiiBindings())
                    }
                    gone.forEach { t = setIniKeys(t, "Wiimote$it", mapOf("Source" to WII_NONE)) }
                }
            }
            if (t != text) out[path] = t
        }
        return out
    }
}
