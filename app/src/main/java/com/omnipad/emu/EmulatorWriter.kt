package com.omnipad.emu

import com.omnipad.shell.PlayerPad

data class WriteOptions(val wiiToo: Boolean = false)

/** Writes each player's controller binding into one emulator's files. Pure: no I/O. */
interface EmulatorWriter {
    val id: String

    /** The files this emulator needs, given a way to list a folder (entry names; empty when missing). */
    fun files(pkg: String, list: (dir: String) -> List<String>): List<String>

    /** Keys OmniPad may change in [path] (Restore puts these back from the backup). */
    fun controllerKeys(path: String, text: String): Map<String?, Set<String>>

    /**
     * New contents for the files that change. [files] holds the current text of the existing files only;
     * [pads] are the players to bind, in slot order; [previousPlayers] how many were bound last time.
     */
    fun write(files: Map<String, String>, pads: List<PlayerPad>, previousPlayers: Int, options: WriteOptions): Map<String, String>
}

/** Base folder of an emulator's external files. */
fun filesDir(pkg: String) = "/sdcard/Android/data/$pkg/files"

val WRITERS: Map<String, EmulatorWriter> by lazy {
    listOf<EmulatorWriter>(RetroArchWriter, DolphinWriter, FlycastWriter).associateBy { it.id }
}
