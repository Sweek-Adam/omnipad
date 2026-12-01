package com.omnipad.emu

import com.omnipad.IBridge
import com.omnipad.shell.PlayerPad
import com.omnipad.shell.decodePlayerPads

/** [EmuBridge] over the shell service (blocking binder calls: call off the main thread). Failures read as "nothing". */
class ShellEmuBridge(private val b: IBridge) : EmuBridge {
    override fun pads(): List<PlayerPad> = runCatching { decodePlayerPads(b.emulatorPads() ?: "") }.getOrDefault(emptyList())
    override fun read(path: String): String? = runCatching { b.readEmulatorFile(path) }.getOrNull()
    override fun exists(path: String): Boolean = runCatching { b.emulatorFileExists(path) }.getOrDefault(false)
    override fun write(path: String, text: String): Boolean = runCatching { b.writeEmulatorFile(path, text) }.getOrDefault(false)
    override fun running(pkg: String): Boolean = runCatching { b.isProcessRunning(pkg) }.getOrDefault(false)
    override fun forceStop(pkg: String) { runCatching { b.forceStop(pkg) } }
    override fun list(dir: String): List<String> = runCatching { b.listEmulatorDir(dir)?.toList() }.getOrNull() ?: emptyList()
}
