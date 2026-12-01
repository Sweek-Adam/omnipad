package com.omnipad.emu

import android.content.Context

enum class AutoAction { NONE, WRITE, MARK_PENDING }

/**
 * What to do for one emulator at a poll. Not prepared by hand → nothing. No pads (OmniPad stopping) → nothing:
 * stopping OmniPad is not a change of players. Changed (or pending) while the emulator's process exists → wait;
 * never force-stop automatically.
 */
fun autoAction(prepared: Boolean, savedSignature: String?, currentSignature: String, running: Boolean, pending: Boolean): AutoAction = when {
    !prepared || currentSignature.isEmpty() -> AutoAction.NONE
    savedSignature == currentSignature && !pending -> AutoAction.NONE
    running -> AutoAction.MARK_PENDING
    else -> AutoAction.WRITE
}

/** True when RetroArch just came to the front: the pads then speak in slot order so its ports follow the players. */
fun shouldAnnounce(previousForeground: String?, foreground: String, retroArchPackages: Set<String>): Boolean =
    foreground in retroArchPackages && previousForeground != foreground

/** The installed package of [e] among [installed], or null. */
fun installedPackage(installed: Set<String>, e: Emulator): String? = e.packages.firstOrNull { it in installed }

/** Catalog packages installed on this phone (launchable apps are visible through the manifest's queries). */
fun installedCatalogPackages(context: Context): Set<String> = EMULATORS.flatMap { it.packages }.filter { pkg ->
    runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
}.toSet()

/**
 * One automatic pass (worker thread, every poll while OmniPad runs). Cheap while nothing is prepared; reads the pads
 * only when the players changed or something is pending.
 */
class AutoPreparer(private val context: Context) {
    private var lastForeground: String? = null
    private var lastPlayersKey: String? = null
    private val retroArch = EMULATORS.first { it.id == "retroarch" }.packages.toSet()

    fun tick(b: EmuBridge, foreground: String?, playersKey: String, announce: () -> Unit) {
        if (foreground != null) {
            if (shouldAnnounce(lastForeground, foreground, retroArch)) announce()
            lastForeground = foreground
        }
        val state = EmuState(context)
        val prepared = state.prepared()
        if (prepared.isEmpty()) return
        if (playersKey == lastPlayersKey && state.pending().isEmpty()) return
        lastPlayersKey = playersKey
        val signature = padSignature(b.pads().sortedBy { it.slot })
        val installed = installedCatalogPackages(context)
        for (e in EMULATORS.filter { it.id in prepared }) {
            val pkg = installedPackage(installed, e) ?: continue
            val running = b.running(pkg)
            when (autoAction(true, state.signature(e.id), signature, running, e.id in state.pending())) {
                AutoAction.NONE -> Unit
                AutoAction.MARK_PENDING -> state.setPending(e.id, true)
                AutoAction.WRITE -> if (prepare(b, e, pkg, state, WriteOptions(state.wiiToo()), allowStop = false) == PrepareResult.EmulatorOpen) {
                    state.setPending(e.id, true)
                }
            }
        }
    }
}
