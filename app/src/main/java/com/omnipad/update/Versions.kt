package com.omnipad.update

/** "v1.2.3-beta" → [1, 2, 3] (leading "v", suffix after "-" or "+" ignored, missing parts = 0 when compared). */
fun parseVersion(tag: String): List<Int> =
    tag.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        .split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }

/** True when [remoteTag] is a higher version than [installed]. */
fun isNewer(remoteTag: String, installed: String): Boolean {
    val a = parseVersion(remoteTag)
    val b = parseVersion(installed)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

/** A release asset; [downloadUrl] is its public `browser_download_url`. */
data class ReleaseAsset(val id: Long, val name: String, val size: Long, val downloadUrl: String)

/** The APK to install: an ".apk" asset, preferring one whose name contains "OmniPad". */
fun pickApk(assets: List<ReleaseAsset>): ReleaseAsset? {
    val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
    return apks.firstOrNull { it.name.contains("OmniPad", ignoreCase = true) } ?: apks.firstOrNull()
}
