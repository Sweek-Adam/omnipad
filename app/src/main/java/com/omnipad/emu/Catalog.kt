package com.omnipad.emu

import androidx.annotation.StringRes
import com.omnipad.R

enum class Price { FREE, PAID }

/** CONFIGURE: OmniPad writes each player's binding. AUTO: the emulator assigns pads itself. SINGLE: one player. */
enum class Role { CONFIGURE, AUTO, SINGLE }

/** Where the official APK comes from. */
sealed interface ApkSource {
    /** A GitHub or Forgejo "latest release" API (same JSON: `tag_name`, `assets[].name / browser_download_url`). */
    data class ReleaseApi(val api: String, val asset: Regex) : ApkSource

    /** A fixed official URL (sites without an API, or behind a browser check). */
    data class Fixed(val url: String) : ApkSource

    data class PlayStore(val pkg: String) : ApkSource
}

data class Emulator(
    val id: String,
    val name: String,
    @StringRes val consoles: Int,
    val maxPlayers: Int,
    val price: Price,
    val role: Role,
    val packages: List<String>,
    val source: ApkSource,
    /** SHA-256 of the official signing certificates (lowercase hex). */
    val certSha256: Set<String> = emptySet(),
    /** False while OmniPad cannot write this emulator yet (card shows "soon"). */
    val enabled: Boolean = true,
)

private fun github(repo: String, asset: String) =
    ApkSource.ReleaseApi("https://api.github.com/repos/$repo/releases/latest", Regex(asset))

/** Order of the spec's table: configurable first, then automatic, then one-player; free before paid. */
val EMULATORS: List<Emulator> = listOf(
    Emulator(
        "retroarch", "RetroArch", R.string.emu_consoles_retroarch, 16, Price.FREE, Role.CONFIGURE,
        listOf("com.retroarch", "com.retroarch.aarch64", "com.retroarch.ra32"),
        ApkSource.Fixed("https://buildbot.libretro.com/stable/1.22.2/android/RetroArch_aarch64.apk"),
        setOf("d7a5eab30902c9b2775af6fb4eac2d294a64634fb47dd1382bc3ac5bf669982e"),
    ),
    Emulator(
        "dolphin", "Dolphin", R.string.emu_consoles_dolphin, 4, Price.FREE, Role.CONFIGURE,
        listOf("org.dolphinemu.dolphinemu"),
        ApkSource.Fixed("https://dl.dolphin-emu.org/releases/2609/dolphin-2609.apk"),
        setOf("8e7556d64ce8f7f15e36c4b3380aab0e326431146f9b26d2adee35326951fcab"),
    ),
    Emulator(
        "flycast", "Flycast", R.string.emu_consoles_flycast, 4, Price.FREE, Role.CONFIGURE,
        listOf("com.flycast.emulator"), github("flyinghead/flycast", """flycast-.*\.apk"""),
        setOf("0774794c54c7e463004754e2caba432a2057d917e64c5e24460606a7471b1395"),
    ),
    Emulator(
        "eden", "Eden", R.string.emu_consoles_eden, 8, Price.FREE, Role.CONFIGURE,
        listOf("dev.eden.eden_emulator"),
        ApkSource.ReleaseApi("https://git.eden-emu.dev/api/v1/repos/eden-emu/eden/releases/latest", Regex("""Eden-Android-.*-standard\.apk""")),
        setOf("7fca26483b2d1b3dc3e6d9bb836e2fee18f09dc644353befd2fce8606bd2a40a"),
        enabled = false,
    ),
    Emulator(
        "armsx2", "ARMSX2", R.string.emu_consoles_armsx2, 2, Price.FREE, Role.AUTO,
        listOf("com.armsx2"), github("ARMSX2/ARMSX2", """ARMSX2-.*-a15-.*\.apk"""),
        setOf("df91c9ce39d3f53c9bab5f2c1e0820e761800c93f1805305b87e87486d244d5a"),
    ),
    Emulator(
        "lemuroid", "Lemuroid", R.string.emu_consoles_lemuroid, 4, Price.FREE, Role.AUTO,
        listOf("com.swordfish.lemuroid"), github("Swordfish90/Lemuroid", """lemuroid-app-free-dynamic-release\.apk"""),
        setOf("4fa1cb59ea4d8ca8555315eba215205f667975ba8985bbe736904f21bfebbeaf"),
    ),
    Emulator(
        "mame4droid", "MAME4droid", R.string.emu_consoles_mame, 4, Price.FREE, Role.AUTO,
        listOf("com.seleuco.mame4d2024"), github("seleuco/MAME4droid-Current", """MAME4droid.*-release\.apk"""),
        setOf("218b28a42dba410d29adfd2233041032f521fbfb44b3d075dce406b135ab3077"),
    ),
    Emulator(
        "ppsspp", "PPSSPP", R.string.emu_consoles_ppsspp, 1, Price.FREE, Role.SINGLE,
        listOf("org.ppsspp.ppsspp"), ApkSource.Fixed("https://www.ppsspp.org/files/1_20_4/ppsspp.apk"),
        setOf("c5342629df16762391907b3297aad122b4c1a8a9e608dfb94217a08e3bbf13a2"),
    ),
    Emulator(
        "azahar", "Azahar", R.string.emu_consoles_azahar, 1, Price.FREE, Role.SINGLE,
        listOf("org.azahar_emu.azahar"), github("azahar-emu/azahar", """azahar-android-vanilla-.*\.apk"""),
        setOf("5ba2563e0d13fae2aba067d1c230cd1c863a93005c10d648ce5b331792aa0af1"),
    ),
    Emulator(
        "drastic", "DraStic", R.string.emu_consoles_drastic, 1, Price.PAID, Role.SINGLE,
        listOf("com.dsemu.drastic"), ApkSource.PlayStore("com.dsemu.drastic"),
    ),
    Emulator(
        "myboy", "My Boy!", R.string.emu_consoles_myboy, 1, Price.PAID, Role.SINGLE,
        listOf("com.fastemulator.gba"), ApkSource.PlayStore("com.fastemulator.gba"),
    ),
)
