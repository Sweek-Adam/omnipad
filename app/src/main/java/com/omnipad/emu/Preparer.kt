package com.omnipad.emu

import com.omnipad.shell.PlayerPad

/** What preparing needs from the phone (the shell service in the app; a fake in tests). */
interface EmuBridge {
    fun pads(): List<PlayerPad>
    fun read(path: String): String?
    fun exists(path: String): Boolean
    fun write(path: String, text: String): Boolean
    fun running(pkg: String): Boolean
    fun forceStop(pkg: String)
    fun list(dir: String): List<String>
}

sealed interface PrepareResult {
    data class Done(val players: Int) : PrepareResult
    /** OmniPad is not running: no virtual pads to bind. */
    data object NotRunning : PrepareResult
    /** The emulator never created its config file: launch it once first. */
    data object NeverLaunched : PrepareResult
    /** The emulator is running and the user did not agree to close it. */
    data object EmulatorOpen : PrepareResult
    data object WriteFailed : PrepareResult
    /** The file exists but could not be read (not "never launched"). */
    data object ReadFailed : PrepareResult
    /** OmniPad cannot write this emulator (yet). */
    data object Unsupported : PrepareResult
}

const val BACKUP_SUFFIX = ".omnipad-backup"

/** One emulator operation at a time (the tab and the automatic pass run on different threads). */
private val LOCK = Any()

/** Identity of the current pads as emulators see them: any change means the files must be written again. */
fun padSignature(pads: List<PlayerPad>): String =
    pads.joinToString(";") { "${it.slot}:${it.controllerNumber}:${it.gamepadRank}:${it.descriptor}:${it.name}" }

private fun stopIfAllowed(b: EmuBridge, pkg: String, allowStop: Boolean): Boolean {
    if (!b.running(pkg)) return true
    if (!allowStop) return false
    b.forceStop(pkg)
    return true
}

/**
 * Writes each player's binding. The first time a file changes, its original is saved next to it
 * (`<file>.omnipad-backup`, never overwritten). Only the writer's controller keys change.
 */
fun prepare(b: EmuBridge, e: Emulator, pkg: String, state: StateStore, options: WriteOptions, allowStop: Boolean): PrepareResult =
    synchronized(LOCK) { prepareLocked(b, e, pkg, state, options, allowStop) }

private fun prepareLocked(b: EmuBridge, e: Emulator, pkg: String, state: StateStore, options: WriteOptions, allowStop: Boolean): PrepareResult {
    val writer = WRITERS[e.id]?.takeIf { e.enabled && e.role == Role.CONFIGURE } ?: return PrepareResult.Unsupported
    val pads = b.pads().sortedBy { it.slot }
    if (pads.isEmpty()) return PrepareResult.NotRunning
    val paths = writer.files(pkg) { b.list(it) }
    if (!b.exists(paths.first())) return PrepareResult.NeverLaunched
    val mainText = b.read(paths.first()) ?: return PrepareResult.ReadFailed
    if (!stopIfAllowed(b, pkg, allowStop)) return PrepareResult.EmulatorOpen
    val current = LinkedHashMap<String, String>()
    current[paths.first()] = mainText
    // A missing secondary file is left out, never created: a file made by the shell would not belong to the emulator.
    for (p in paths.drop(1)) b.read(p)?.let { current[p] = it }
    val changed = writer.write(current, pads, state.players(e.id), options)
    for ((path, text) in changed.filterKeys { it in current }) {
        val backup = path + BACKUP_SUFFIX
        // exists(), not read(): a backup that failed to read must never be replaced by an already modified file.
        if (!b.exists(backup) && !b.write(backup, current[path] ?: "")) return PrepareResult.WriteFailed
        if (!b.write(path, text)) return PrepareResult.WriteFailed
    }
    val n = pads.size.coerceAtMost(e.maxPlayers)
    state.setPrepared(e.id, true)
    state.setSignature(e.id, padSignature(pads))
    state.setPlayers(e.id, n)
    state.setPending(e.id, false)
    return PrepareResult.Done(n)
}

/** Puts the controller keys back to their value before OmniPad (absent then = removed); the rest of each file stays. */
fun restore(b: EmuBridge, e: Emulator, pkg: String, state: StateStore, allowStop: Boolean): PrepareResult =
    synchronized(LOCK) { restoreLocked(b, e, pkg, state, allowStop) }

private fun restoreLocked(b: EmuBridge, e: Emulator, pkg: String, state: StateStore, allowStop: Boolean): PrepareResult {
    val writer = WRITERS[e.id] ?: return PrepareResult.Unsupported
    if (!stopIfAllowed(b, pkg, allowStop)) return PrepareResult.EmulatorOpen
    for (path in writer.files(pkg) { b.list(it) }) {
        val backup = b.read(path + BACKUP_SUFFIX) ?: continue
        val current = b.read(path) ?: continue
        var t = current
        val keys = writer.controllerKeys(path, current).toMutableMap()
        for ((section, k) in writer.controllerKeys(path, backup)) keys[section] = (keys[section] ?: emptySet()) + k
        for ((section, k) in keys) {
            t = if (section == null) setCfgKeys(t, readCfgKeys(backup, k))
            else setIniKeys(t, section, readIniKeys(backup, section, k))
        }
        if (t != current && !b.write(path, t)) return PrepareResult.WriteFailed
    }
    state.setPrepared(e.id, false)
    state.setSignature(e.id, null)
    state.setPlayers(e.id, 0)
    state.setPending(e.id, false)
    return PrepareResult.Done(0)
}
