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
 * only when the players changed or something is pending. A pass that could not read the pads or write a file is
 * tried again at the next poll.
 */
class AutoPreparer(private val state: StateStore, private val installed: () -> Set<String>) {
    private var lastForeground: String? = null
    private var lastPlayersKey: String? = null
    private val retroArch = EMULATORS.first { it.id == "retroarch" }.packages.toSet()

    fun tick(b: EmuBridge, foreground: String?, playersKey: String, announce: () -> Unit) {
        val prepared = state.prepared()
        if (foreground != null) {
            // Only for an emulator prepared by hand: nothing changes for who never opened the tab.
            if ("retroarch" in prepared && shouldAnnounce(lastForeground, foreground, retroArch)) announce()
            lastForeground = foreground
        }
        if (prepared.isEmpty()) return
        val pending = state.pending()
        if (playersKey == lastPlayersKey) {
            if (pending.isEmpty()) return
            // Only waiting for pending emulators to close: no need to read the pads while all are still open.
            val packages = installed()
            val stillOpen = EMULATORS.filter { it.id in pending }.all { e -> installedPackage(packages, e)?.let { b.running(it) } ?: false }
            if (stillOpen) return
        }
        val pads = b.pads().sortedBy { it.slot }
        if (pads.isEmpty()) return // unreadable or not created yet: try again at the next poll
        val signature = padSignature(pads)
        val packages = installed()
        var allDone = true
        for (e in EMULATORS.filter { it.id in prepared }) {
            val pkg = installedPackage(packages, e) ?: continue
            when (autoAction(true, state.signature(e.id), signature, b.running(pkg), e.id in state.pending())) {
                AutoAction.NONE -> Unit
                AutoAction.MARK_PENDING -> state.setPending(e.id, true)
                AutoAction.WRITE -> when (prepare(b, e, pkg, state, WriteOptions(state.wiiToo()), allowStop = false)) {
                    is PrepareResult.Done -> Unit
                    PrepareResult.EmulatorOpen -> state.setPending(e.id, true)
                    else -> allDone = false
                }
            }
        }
        if (allDone) lastPlayersKey = playersKey
    }
}
