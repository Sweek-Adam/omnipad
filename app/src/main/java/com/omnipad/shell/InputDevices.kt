package com.omnipad.shell

/** One input device as `dumpsys input` lists it in "Event Hub State" (ids are EventHub ids, created in order). */
data class InputDeviceEntry(
    val id: Int,
    val name: String,
    val location: String,
    val controllerNumber: Int,
    val descriptor: String,
    val gamepad: Boolean,
)

/**
 * A player's virtual pad as emulators see it: Android controller number, descriptor and rank among all gamepads
 * (real ones included, even grabbed), sorted by id like `InputDevice.getDeviceIds()`.
 */
data class PlayerPad(
    val slot: Int,
    val id: Int,
    val name: String,
    val controllerNumber: Int,
    val descriptor: String,
    val gamepadRank: Int,
)

private val HEADER = Regex("""^\s{4}(-?\d+): (.*)$""")

/** Parses the "Event Hub State" devices of `dumpsys input`; everything after "Input Reader State" is ignored. */
fun parseInputDevices(dump: String): List<InputDeviceEntry> {
    val out = ArrayList<InputDeviceEntry>()
    var id: Int? = null
    var name = ""
    var location = ""
    var controller = 0
    var descriptor = ""
    var gamepad = false
    fun flush() {
        id?.let { out += InputDeviceEntry(it, name, location, controller, descriptor, gamepad) }
        id = null
    }
    var inHub = false
    for (raw in dump.lineSequence()) {
        val line = raw.trimEnd()
        if (line.startsWith("Event Hub State")) { inHub = true; continue }
        if (line.startsWith("Input Reader State")) break
        if (!inHub) continue
        val h = HEADER.matchEntire(line)
        if (h != null) {
            flush()
            id = h.groupValues[1].toInt()
            name = h.groupValues[2]
            location = ""; controller = 0; descriptor = ""; gamepad = false
            continue
        }
        val t = line.trim()
        when {
            t.startsWith("Classes:") -> gamepad = t.substringAfter(':').split('|').map { it.trim() }
                .any { it == "GAMEPAD" || it == "JOYSTICK" }
            t.startsWith("Location:") -> location = t.substringAfter(':').trim()
            t.startsWith("ControllerNumber:") -> controller = t.substringAfter(':').trim().toIntOrNull() ?: 0
            t.startsWith("Descriptor:") -> descriptor = t.substringAfter(':').trim()
        }
    }
    flush()
    return out
}

private val OWN_PAD = Regex("""omnipad/p(\d+)""")

/** The players' virtual pads, by slot. */
fun playerPads(devices: List<InputDeviceEntry>): List<PlayerPad> {
    val gamepads = devices.filter { it.gamepad }.sortedBy { it.id }
    return gamepads.mapIndexedNotNull { rank, d ->
        OWN_PAD.matchEntire(d.location)?.let { m ->
            PlayerPad(m.groupValues[1].toInt(), d.id, d.name, d.controllerNumber, d.descriptor, rank)
        }
    }.sortedBy { it.slot }
}

/** One pad per line: `slot|id|controllerNumber|gamepadRank|descriptor|name` (the name last, so it may hold `|`). */
fun encodePlayerPads(pads: List<PlayerPad>): String =
    pads.joinToString("\n") { "${it.slot}|${it.id}|${it.controllerNumber}|${it.gamepadRank}|${it.descriptor}|${it.name}" }

fun decodePlayerPads(text: String): List<PlayerPad> = text.lineSequence().mapNotNull { line ->
    val p = line.split('|', limit = 6)
    if (p.size < 6) return@mapNotNull null
    PlayerPad(
        p[0].toIntOrNull() ?: return@mapNotNull null, p[1].toIntOrNull() ?: return@mapNotNull null, p[5],
        p[2].toIntOrNull() ?: 0, p[4], p[3].toIntOrNull() ?: 0,
    )
}.toList()

/** Live list, read from `dumpsys input` (shell only). */
fun currentPlayerPads(): List<PlayerPad> {
    val bytes = processOutput(listOf("dumpsys", "input"), 5000) ?: return emptyList()
    return playerPads(parseInputDevices(String(bytes)))
}
