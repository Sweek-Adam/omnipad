package com.omnipad

import com.omnipad.shell.Remap
import com.omnipad.shell.TouchLayout
import com.omnipad.shell.decodeTouchLayout
import com.omnipad.shell.encodeTouchLayout

/** Version of the shared-file format. */
const val SHARE_VERSION = 1

/** Something shared as a file: a button remap profile or an app's touch layout. */
sealed interface SharedItem {
    data class RemapShare(val name: String, val text: String) : SharedItem
    data class TouchShare(val pkg: String, val layout: TouchLayout) : SharedItem
}

private val SHARE_PACKAGE = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*")
private const val MAX_NAME = 60

/**
 * Flat JSON of strings: `{"omnipad-share":1,"kind":"remap","name":"…","remap":"A=B;…"}` or
 * `{"omnipad-share":1,"kind":"touch","package":"…","layout":"1|A:8500:7000|…"}` (the payloads are the texts the
 * app already stores). Self-contained JSON code: org.json is only a stub in local unit tests.
 */
fun encodeShare(item: SharedItem): String {
    val fields = when (item) {
        is SharedItem.RemapShare -> listOf("kind" to "remap", "name" to item.name, "remap" to item.text)
        is SharedItem.TouchShare -> listOf("kind" to "touch", "package" to item.pkg, "layout" to encodeTouchLayout(item.layout))
    }
    return buildString {
        append("{\"omnipad-share\":").append(SHARE_VERSION)
        for ((k, v) in fields) { append(','); appendJsonString(k).append(':'); appendJsonString(v) }
        append('}')
    }
}

/**
 * A shared file read back, null when it is not one this version can use. The file comes from anyone: the remap text
 * goes through the remap parser (unknown parts dropped), the name is cleaned, the package must be a package name and
 * the layout must decode with at least one control.
 */
fun decodeShare(text: String): SharedItem? {
    val root = runCatching { JsonReader(text).readDocument() }.getOrNull() as? Map<*, *> ?: return null
    if ((root["omnipad-share"] as? JsonNumber)?.text?.toIntOrNull() != SHARE_VERSION) return null
    return when (root["kind"]) {
        "remap" -> {
            val name = (root["name"] as? String)?.replace(Regex("[\\t\\n\\r]"), " ")?.replace(Regex(" +"), " ")?.trim()
                ?.take(MAX_NAME)?.takeIf { it.isNotEmpty() } ?: return null
            val remap = root["remap"] as? String ?: return null
            SharedItem.RemapShare(name, Remap.parse(remap).serialize())
        }
        "touch" -> {
            val pkg = (root["package"] as? String)?.takeIf { SHARE_PACKAGE.matches(it) } ?: return null
            val layout = (root["layout"] as? String)?.let(::decodeTouchLayout)?.takeIf { it.points.isNotEmpty() } ?: return null
            SharedItem.TouchShare(pkg, layout)
        }
        else -> null
    }
}

/** File name of a shared [kind] ("remap", "touch") named [name]: only letters, digits, '.', '-' and '_'. */
fun shareFileName(kind: String, name: String): String =
    "omnipad-$kind-" + name.map { if (it.isLetterOrDigit() && it.code < 128 || it == '.' || it == '-') it else '_' }.joinToString("") + ".json"
