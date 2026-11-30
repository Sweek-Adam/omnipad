package com.omnipad

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every translation (values-fr, values-ar) must match values/strings.xml: same keys, format args, array sizes. */
class StringsParityTest {
    private val base = "src/main/res/values/strings.xml"
    private val translations = listOf("fr", "ar").associateWith { "src/main/res/values-$it/strings.xml" }

    private fun load(path: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val n = nodes.item(i)
            n.attributes.getNamedItem("name").nodeValue to n.textContent
        }
    }

    private fun arrays(path: String): Map<String, List<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
        val nodes = doc.getElementsByTagName("string-array")
        return (0 until nodes.length).associate { i ->
            val n = nodes.item(i) as org.w3c.dom.Element
            val items = n.getElementsByTagName("item")
            n.getAttribute("name") to (0 until items.length).map { items.item(it).textContent }
        }
    }

    @Test fun translationFilesExist() {
        for ((lang, path) in translations) assertTrue("missing values-$lang/strings.xml", File(path).isFile)
    }

    @Test fun arraysMatch() {
        val a = arrays(base)
        for ((lang, path) in translations) {
            val b = arrays(path)
            assertEquals("array names differ for $lang", a.keys, b.keys)
            for (k in a.keys) {
                assertEquals("item count differs for $lang:$k", a[k]!!.size, b[k]!!.size)
                for (v in a[k]!! + b[k]!!) assertTrue("em dash in $lang:$k", !v.contains('—'))
            }
        }
    }

    private val en = load(base)

    @Test fun everyKeyInEveryFile() {
        for ((lang, path) in translations) {
            val tr = load(path)
            assertEquals("only in English (vs $lang): ${en.keys - tr.keys}", emptySet<String>(), en.keys - tr.keys)
            assertEquals("only in $lang: ${tr.keys - en.keys}", emptySet<String>(), tr.keys - en.keys)
        }
    }

    @Test fun sameFormatArgs() {
        val arg = Regex("%\\d\\$[sd]")
        val pct = Regex("%%")
        for ((lang, path) in translations) {
            val tr = load(path)
            for (k in en.keys) {
                assertEquals("format arguments differ for $lang:$k", arg.findAll(en[k]!!).map { it.value }.toSet(), arg.findAll(tr[k] ?: "").map { it.value }.toSet())
                if (lang == "ar") assertEquals("%% count differs for $lang:$k", pct.findAll(en[k]!!).count(), pct.findAll(tr[k] ?: "").count())
                // Doubled spaces collapse in resources: the English \u0020 escapes must survive translation.
                if (lang == "ar") assertEquals("\\u0020 count differs for $lang:$k", en[k]!!.split("\\u0020").size, (tr[k] ?: "").split("\\u0020").size)
            }
        }
    }

    /**
     * An Arabic text that starts with a Latin word or a %s argument ("OmniPad نشط", "%1$s متصلة") would be laid out
     * left to right (first strong character): it must start with a right-to-left mark (\u200F).
     */
    @Test fun arabicTextsStartRightToLeft() {
        val path = translations.getValue("ar")
        val texts = load(path) + arrays(path).flatMap { (k, v) -> v.mapIndexed { i, t -> "$k[$i]" to t } }
        val offenders = texts.filter { (_, v) -> needsRlm(v) }.keys
        assertEquals("Arabic texts starting left to right: $offenders", emptySet<String>(), offenders)
    }

    private fun needsRlm(raw: String): Boolean {
        if (raw.startsWith("\\u200F")) return false
        val v = raw.replace(Regex("\\\\[nt\"'@?]"), " ")
        if (v.none { it in '\u0600'..'\u06FF' }) return false
        val first = v.firstOrNull { it.isLetter() || it == '%' } ?: return false
        return first !in '\u0600'..'\u06FF'
    }

    @Test fun noEmDash() {
        for ((k, v) in en) assertTrue("em dash in $k", !v.contains('—'))
        for ((lang, path) in translations) for ((k, v) in load(path)) assertTrue("em dash in $lang:$k", !v.contains('—'))
    }
}
