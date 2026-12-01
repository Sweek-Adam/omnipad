package com.omnipad.shell

import java.io.File

/**
 * Emulator packages whose folders the shell may read and write. Same list as the app's catalog
 * (com.omnipad.emu.EMULATORS, checked by a test); held here so a caller cannot widen it.
 */
val EMULATOR_PACKAGES: Set<String> = setOf(
    "com.retroarch", "com.retroarch.aarch64", "com.retroarch.ra32",
    "org.dolphinemu.dolphinemu",
    "com.flycast.emulator",
    "dev.eden.eden_emulator",
    "com.armsx2",
    "com.swordfish.lemuroid",
    "com.seleuco.mame4d2024",
    "org.ppsspp.ppsspp",
    "org.azahar_emu.azahar",
    "com.dsemu.drastic",
    "com.fastemulator.gba",
)

private val ROOTS = listOf("/sdcard/Android/data/", "/storage/emulated/0/Android/data/")

/** True only for a file strictly inside `<root>/<pkg>/` with `pkg` in [packages], without `..` or `.` segments. */
fun emulatorPathAllowed(path: String, packages: Set<String>): Boolean {
    val root = ROOTS.firstOrNull { path.startsWith(it) } ?: return false
    val rest = path.removePrefix(root).split('/')
    if (rest.size < 2 || rest.drop(1).all { it.isEmpty() }) return false
    if (rest.any { it == ".." || it == "." } || rest.drop(1).any { it.isEmpty() }) return false
    return rest[0] in packages
}

/** Shell side of the emulator file calls; every path goes through [emulatorPathAllowed]. */
object EmulatorFiles {
    fun exists(path: String): Boolean = emulatorPathAllowed(path, EMULATOR_PACKAGES) && File(path).isFile

    fun read(path: String): String? {
        if (!emulatorPathAllowed(path, EMULATOR_PACKAGES)) return null
        return runCatching { File(path).takeIf { it.isFile }?.readText() }.getOrNull()
    }

    /**
     * Writes in place (truncate + write): an existing file keeps its owner, the emulator's uid. A temp file renamed
     * over it would belong to the shell (checked on the S25). The emulator is closed whenever OmniPad writes.
     */
    fun write(path: String, content: String): Boolean {
        if (!emulatorPathAllowed(path, EMULATOR_PACKAGES)) return false
        return runCatching {
            val target = File(path)
            // No folder created: OmniPad only writes inside folders the emulator made itself.
            if (target.parentFile?.isDirectory != true) return false
            target.writeText(content)
            true
        }.getOrDefault(false)
    }

    /** Names of the entries of an allowed folder ("" = the folder is missing). */
    fun list(dir: String): Array<String> {
        if (!emulatorPathAllowed("${dir.trimEnd('/')}/x", EMULATOR_PACKAGES)) return emptyArray()
        return runCatching { File(dir).list() ?: emptyArray() }.getOrDefault(emptyArray())
    }

    fun running(pkg: String): Boolean =
        pkg in EMULATOR_PACKAGES && (processOutput(listOf("pidof", pkg), 3000)?.let { String(it).isNotBlank() } ?: false)

    fun forceStop(pkg: String) {
        if (pkg in EMULATOR_PACKAGES) processOutput(listOf("am", "force-stop", pkg), 5000)
    }
}
