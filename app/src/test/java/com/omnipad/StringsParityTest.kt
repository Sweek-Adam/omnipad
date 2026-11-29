package com.omnipad

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StringsParityTest {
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

    @Test fun arraysMatch() {
        val a = arrays("src/main/res/values/strings.xml")
        val b = arrays("src/main/res/values-fr/strings.xml")
        assertEquals(a.keys, b.keys)
        for (k in a.keys) {
            assertEquals("item count differs for $k", a[k]!!.size, b[k]!!.size)
            for (v in a[k]!! + b[k]!!) assertTrue("em dash in $k", !v.contains('\u2014'))
        }
    }

    private val en = load("src/main/res/values/strings.xml")
    private val fr = load("src/main/res/values-fr/strings.xml")

    @Test fun everyKeyInBothFiles() {
        assertEquals("only in English: ${en.keys - fr.keys}", emptySet<String>(), en.keys - fr.keys)
        assertEquals("only in French: ${fr.keys - en.keys}", emptySet<String>(), fr.keys - en.keys)
    }

    @Test fun sameFormatArgs() {
        val arg = Regex("%\\d\\$[sd]")
        for (k in en.keys) {
            assertEquals("format arguments differ for $k", arg.findAll(en[k]!!).map { it.value }.toSet(), arg.findAll(fr[k] ?: "").map { it.value }.toSet())
        }
    }

    @Test fun noEmDash() {
        for ((k, v) in en + fr.mapKeys { "fr:" + it.key }) assertTrue("em dash in $k", !v.contains('—'))
    }
}
