package com.omnipad

/**
 * Settings backup: SharedPreferences files as versioned JSON,
 * `{"omnipad":1,"prefs":{"settings":{"profile":{"t":"i","v":2},…}}}`.
 * Each value carries its type ("i" Int, "l" Long, "f" Float, "b" Boolean, "s" String) so a restore puts it back
 * exactly as it was. Self-contained JSON code: org.json is only a stub in local unit tests.
 */
const val BACKUP_VERSION = 1

/** Preference files saved in a backup ("settings" also holds remap profiles); "update" and "ui" are left out. */
val BACKUP_PREFS = listOf("settings")

/**
 * JSON text of [prefs] (file name → its entries). Values of other types (string sets, null, non-finite floats)
 * are skipped: the app stores none.
 */
fun backupToJson(prefs: Map<String, Map<String, Any?>>): String = buildString {
    append("{\"omnipad\":").append(BACKUP_VERSION).append(",\"prefs\":{")
    prefs.entries.forEachIndexed { i, (file, entries) ->
        if (i > 0) append(',')
        appendJsonString(file).append(":{")
        var first = true
        for ((k, v) in entries) {
            val typed = typedValue(v) ?: continue
            if (!first) append(',')
            first = false
            appendJsonString(k).append(":{\"t\":\"").append(typed.first).append("\",\"v\":").append(typed.second).append('}')
        }
        append('}')
    }
    append("}}")
}

/** Type tag and JSON text of a preference value, or null if it cannot be saved. */
private fun typedValue(v: Any?): Pair<String, String>? = when (v) {
    is Int -> "i" to v.toString()
    is Long -> "l" to v.toString()
    is Float -> if (v.isFinite()) "f" to v.toString() else null
    is Boolean -> "b" to v.toString()
    is String -> "s" to StringBuilder().appendJsonString(v).toString()
    else -> null
}

internal fun StringBuilder.appendJsonString(s: String): StringBuilder {
    append('"')
    for (ch in s) when {
        ch == '"' -> append("\\\"")
        ch == '\\' -> append("\\\\")
        ch == '\n' -> append("\\n")
        ch == '\r' -> append("\\r")
        ch == '\t' -> append("\\t")
        ch < ' ' -> append("\\u").append(ch.code.toString(16).padStart(4, '0'))
        else -> append(ch)
    }
    return append('"')
}

/**
 * Preference files read from a backup made by [backupToJson]. Fails (and returns nothing) on text that is not
 * JSON, has no or another "omnipad" version, or any entry of the wrong shape or type.
 */
fun backupFromJson(text: String): Result<Map<String, Map<String, Any>>> = runCatching {
    val root = JsonReader(text).readDocument() as? Map<*, *> ?: fail("not an object")
    val version = (root["omnipad"] as? JsonNumber)?.text?.toIntOrNull()
    if (version != BACKUP_VERSION) fail("not an OmniPad backup (version $version)")
    val prefs = root["prefs"] as? Map<*, *> ?: fail("no prefs")
    prefs.entries.associate { (file, entries) ->
        val values = entries as? Map<*, *> ?: fail("prefs $file is not an object")
        file as String to values.entries.associate { (k, v) -> k as String to decodeValue(v) }
    }
}

/**
 * Why a decoded backup must not be applied over the [current] preferences, or null if it can be: it needs the
 * "settings" section; a key the app reads ([SETTINGS_SPEC]) must have its type and an allowed value, even if it
 * does not exist yet on this phone (reading it would crash, or index a list out of range, at every launch); any
 * other key that already exists must keep its type. Other unknown keys are kept as they are.
 */
fun backupImportError(incoming: Map<String, Map<String, Any>>, current: Map<String, Map<String, Any?>>): BackupRefusal? {
    if ("settings" !in incoming) return BackupRefusal(null)
    for ((file, values) in incoming) for ((k, v) in values) {
        val spec = if (file == "settings") SETTINGS_SPEC[k] else null
        if (spec != null) {
            if (!spec.accepts(v)) return BackupRefusal(k)
            continue
        }
        val old = current[file]?.get(k) ?: continue
        if (old.javaClass != v.javaClass) return BackupRefusal(k)
    }
    return null
}

/** Why a backup is refused: [key] holds a value the app cannot read, or (null) there is no settings section. */
data class BackupRefusal(val key: String?)

private fun decodeValue(v: Any?): Any {
    val o = v as? Map<*, *> ?: fail("value is not an object")
    val raw = o["v"]
    val num = (raw as? JsonNumber)?.text
    return when (o["t"]) {
        "i" -> num?.toIntOrNull()
        "l" -> num?.toLongOrNull()
        "f" -> num?.toFloatOrNull()
        "b" -> raw as? Boolean
        "s" -> raw as? String
        else -> null
    } ?: fail("bad value $v")
}

private fun fail(msg: String): Nothing = throw IllegalArgumentException(msg)

/** A JSON number kept as text, converted according to its type tag. */
internal data class JsonNumber(val text: String)

/** Minimal JSON reader: objects, strings, numbers, booleans and null (no arrays: backups and shared files have none). */
internal class JsonReader(private val s: String) {
    private var i = 0

    fun readDocument(): Any? {
        val v = readValue()
        skipSpace()
        if (i != s.length) fail("trailing text at $i")
        return v
    }

    private fun readValue(): Any? {
        skipSpace()
        if (i >= s.length) fail("unexpected end")
        return when (val c = s[i]) {
            '{' -> readObject()
            '"' -> readString()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            else -> if (c == '-' || c.isDigit()) readNumber() else fail("unexpected '$c' at $i")
        }
    }

    private fun readObject(): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        i++ // '{'
        skipSpace()
        if (peek() == '}') { i++; return out }
        while (true) {
            skipSpace()
            if (peek() != '"') fail("key expected at $i")
            val key = readString()
            skipSpace()
            expect(':')
            out[key] = readValue()
            skipSpace()
            when (peek()) {
                ',' -> i++
                '}' -> { i++; return out }
                else -> fail("',' or '}' expected at $i")
            }
        }
    }

    private fun readString(): String {
        val out = StringBuilder()
        i++ // opening quote
        while (true) {
            if (i >= s.length) fail("unterminated string")
            val c = s[i++]
            when {
                c == '"' -> return out.toString()
                c == '\\' -> out.append(readEscape())
                c < ' ' -> fail("control character in string")
                else -> out.append(c)
            }
        }
    }

    private fun readEscape(): Char {
        if (i >= s.length) fail("unterminated escape")
        return when (val e = s[i++]) {
            '"' -> '"'; '\\' -> '\\'; '/' -> '/'
            'b' -> '\b'; 'f' -> '\u000c'; 'n' -> '\n'; 'r' -> '\r'; 't' -> '\t'
            'u' -> {
                if (i + 4 > s.length) fail("short unicode escape")
                val code = s.substring(i, i + 4).toIntOrNull(16) ?: fail("bad unicode escape")
                i += 4
                code.toChar()
            }
            else -> fail("bad escape \\$e")
        }
    }

    private fun readNumber(): JsonNumber {
        val start = i
        while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
        val text = s.substring(start, i)
        if (!NUMBER.matches(text)) fail("bad number $text")
        return JsonNumber(text)
    }

    private fun literal(word: String, value: Any?): Any? {
        if (!s.startsWith(word, i)) fail("unexpected text at $i")
        i += word.length
        return value
    }

    private fun peek(): Char? = s.getOrNull(i)

    private fun expect(c: Char) {
        if (peek() != c) fail("'$c' expected at $i")
        i++
    }

    private fun skipSpace() {
        while (i < s.length && s[i] in " \t\r\n") i++
    }

    companion object {
        private val NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")
    }
}
