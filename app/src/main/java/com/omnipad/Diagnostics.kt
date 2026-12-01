package com.omnipad

import com.omnipad.ui.PlayerRow

/** Bluetooth (MAC) addresses: six hex pairs separated by ":" or "-". */
val MAC_ADDRESS = Regex("""(?<![0-9A-Fa-f])[0-9A-Fa-f]{2}([:-])(?:[0-9A-Fa-f]{2}\1){4}[0-9A-Fa-f]{2}(?![0-9A-Fa-f])""")

/** [text] with every Bluetooth address replaced by "XX:XX:XX:XX:XX:XX". */
fun redactMacs(text: String): String = MAC_ADDRESS.replace(text, "XX:XX:XX:XX:XX:XX")

/** Everything the diagnostic report shows, read by the caller (app screen or the service's dumpsys). */
data class DiagnosticsInput(
    val appVersion: String,
    val versionCode: Int,
    val androidRelease: String,
    val sdkInt: Int,
    val device: String,
    val shizuku: String,
    val running: Boolean,
    val connected: Boolean,
    /** Emulated type saved as the default, and the one running (null when stopped), as shell.Profile ids. */
    val savedType: Int,
    val runningType: Int?,
    val appRuleApplied: Boolean,
    val players: List<PlayerRow>,
    val batteries: Map<String, Int>,
    /** The saved settings (ConfigStore); its remap text is not printed, only [remapName]. */
    val config: BridgeConfig,
    val remapName: String,
    val appRuleCount: Int,
    val touchLayoutCount: Int,
    val status: String,
)

private fun typeName(id: Int?) = id?.let { PROFILE_LABELS.getOrElse(it) { "?$it" } } ?: "-"
private fun onOff(b: Boolean) = if (b) "on" else "off"

/**
 * Plain-text report for support: versions, device, Shizuku, players (sources and families, never their
 * addresses), batteries, calibrations, main settings and the status log. Keys are stable English identifiers
 * (like dumpsys) so that any reader can compare reports; every Bluetooth address left in it is redacted.
 */
fun buildDiagnostics(d: DiagnosticsInput): String {
    val c = d.config
    val text = buildString {
        appendLine("[OmniPad diagnostic]")
        appendLine("app=${d.appVersion} (${d.versionCode})")
        appendLine("android=${d.androidRelease} (sdk ${d.sdkInt})")
        appendLine("device=${d.device}")
        appendLine("shizuku=${d.shizuku}")
        appendLine("running=${d.running} connected=${d.connected}")
        appendLine("type.saved=${typeName(d.savedType)} type.running=${typeName(d.runningType)} appRuleApplied=${d.appRuleApplied}")
        val overrides = com.omnipad.shell.parsePlayerTypes(c.playerTypes)
        appendLine("type.players=" + overrides.entries.joinToString(",") { "${it.key}:${typeName(it.value)}" }.ifEmpty { "-" })
        appendLine("[players]")
        if (d.players.none { it.sources.isNotEmpty() }) appendLine("-")
        for (p in d.players.sortedBy { it.slot }) {
            if (p.sources.isEmpty()) continue
            val sources = p.sources.joinToString(", ") { k ->
                k + (p.families[k]?.let { "($it)" } ?: "") + (if (k in p.sideways) "[sideways]" else "")
            }
            val emulated = if (p.emulated in PROFILE_LABELS.indices) " [${typeName(p.emulated)}]" else ""
            appendLine("P${p.slot}$emulated: $sources")
        }
        appendLine("[batteries]")
        appendLine(d.batteries.entries.sortedBy { it.key }.joinToString(", ") { "${it.key}=${it.value}" }.ifEmpty { "-" })
        appendLine("[calibrations]")
        appendLine("motionAxes=${c.motionAxes.ifEmpty { "-" }}")
        appendLine("stickCals=${c.stickCals.ifEmpty { "-" }}")
        appendLine("[settings]")
        appendLine("sources: switch1=${onOff(c.switch1)} switch2=${onOff(c.switch2)} gamepads=${onOff(c.gamepads)} mergeAll=${onOff(c.mergeAll)} nintendoLayout=${onOff(c.nintendoLayout)}")
        appendLine("cursorMode=${c.cursorMode} speed=${c.speed} sensitivity=${c.sensitivity}")
        appendLine("rumble=${onOff(c.rumbleEnabled)} intensity=${c.rumbleIntensity} phoneFallback=${onOff(c.phoneRumbleFallback)}")
        appendLine("motion=${onOff(c.motionEnabled)} dsu=${onOff(c.dsu)} gyroAim=${c.gyroAimMode} gyroAimSensitivity=${c.gyroAimSensitivity}")
        appendLine("stickDeadzone=${c.stickDeadzone} stickCurve=${c.stickCurve} turboButtons=${c.turboButtons} turboRate=${c.turboRate}")
        appendLine("autoStart=${onOff(c.autoStart)} autoStopMinutes=${c.autoStopMinutes} homeRing=${onOff(c.homeRing)}")
        appendLine("remap=${d.remapName.ifEmpty { "-" }} appRules=${d.appRuleCount} touchLayouts=${d.touchLayoutCount}")
        appendLine("[status]")
        append(d.status.ifEmpty { "-" })
    }
    return redactMacs(text).trimEnd() + "\n"
}
