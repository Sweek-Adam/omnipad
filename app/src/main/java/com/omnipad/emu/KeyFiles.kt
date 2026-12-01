package com.omnipad.emu

/**
 * Key-preserving edits of emulator config files: only the given keys change, every other line (comments, order,
 * spacing, line endings) stays as it was.
 */

private fun newline(text: String) = if (text.contains("\r\n")) "\r\n" else "\n"

/** Lines without their terminators, and whether the text ended with a newline. */
private fun lines(text: String): Pair<MutableList<String>, Boolean> {
    if (text.isEmpty()) return mutableListOf<String>() to true
    val nl = newline(text)
    val endsWithNl = text.endsWith(nl)
    val body = if (endsWithNl) text.dropLast(nl.length) else text
    return body.split(nl).toMutableList() to endsWithNl
}

private fun join(lines: List<String>, nl: String, endsWithNl: Boolean): String =
    if (lines.isEmpty()) "" else lines.joinToString(nl) + if (endsWithNl) nl else ""

private fun keyOf(line: String): String? {
    val t = line.trim()
    if (t.isEmpty() || t.startsWith("#") || t.startsWith(";") || t.startsWith("[")) return null
    val i = t.indexOf('=')
    return if (i <= 0) null else t.substring(0, i).trim()
}

private fun valueOf(line: String): String = line.substringAfter('=').trim().removeSurrounding("\"")

/** RetroArch style `key = "value"`: replaced in place, missing keys appended, null removes the line. */
fun setCfgKeys(text: String, values: Map<String, String?>): String {
    val nl = newline(text)
    val (ls, endsWithNl) = lines(text)
    val done = HashSet<String>()
    val out = ArrayList<String>()
    for (l in ls) {
        val k = keyOf(l)
        if (k != null && k in values) {
            if (k in done) continue // a duplicate of a key we already set
            done += k
            val v = values[k] ?: continue
            out += if (valueOf(l) == v) l else "$k = \"$v\""
        } else out += l
    }
    for ((k, v) in values) if (k !in done && v != null) out += "$k = \"$v\""
    return join(out, nl, endsWithNl || ls.isEmpty())
}

fun readCfgKeys(text: String, keys: Set<String>): Map<String, String?> {
    val found = HashMap<String, String>()
    for (l in lines(text).first) keyOf(l)?.takeIf { it in keys && it !in found }?.let { found[it] = valueOf(l) }
    return keys.associateWith { found[it] }
}

private fun sectionOf(line: String): String? {
    val t = line.trim()
    return if (t.startsWith("[") && t.endsWith("]")) t.substring(1, t.length - 1) else null
}

/** Same as [setCfgKeys] inside `[section]` (`key = value`, no quotes); the section is created at the end if missing. */
fun setIniKeys(text: String, section: String, values: Map<String, String?>): String {
    val nl = newline(text)
    val (ls, endsWithNl) = lines(text)
    val out = ArrayList<String>()
    val done = HashSet<String>()
    var current: String? = null
    var seen = false
    fun appendMissing() {
        for ((k, v) in values) if (k !in done && v != null) { out += "$k = $v"; done += k }
    }
    for (l in ls) {
        val s = sectionOf(l)
        if (s != null) {
            if (current == section) appendMissing()
            current = s
            if (s == section) seen = true
            out += l
            continue
        }
        val k = keyOf(l)
        if (current == section && k != null && k in values) {
            if (k in done) continue
            done += k
            val v = values[k] ?: continue
            out += if (l.substringAfter('=').trim() == v) l else "$k = $v"
        } else out += l
    }
    if (current == section) appendMissing()
    if (!seen && values.values.any { it != null }) {
        out += "[$section]"
        appendMissing()
    }
    return join(out, nl, endsWithNl || ls.isEmpty())
}

fun readIniKeys(text: String, section: String, keys: Set<String>): Map<String, String?> {
    val found = HashMap<String, String>()
    var current: String? = null
    for (l in lines(text).first) {
        sectionOf(l)?.let { current = it; return@let }
        if (current != section) continue
        keyOf(l)?.takeIf { it in keys && it !in found }?.let { found[it] = l.substringAfter('=').trim() }
    }
    return keys.associateWith { found[it] }
}

/** Keys of `[section]`, in file order. */
fun iniKeysInSection(text: String, section: String): List<String> {
    val out = ArrayList<String>()
    var current: String? = null
    for (l in lines(text).first) {
        val s = sectionOf(l)
        if (s != null) { current = s; continue }
        if (current == section) keyOf(l)?.let { if (it !in out) out += it }
    }
    return out
}
