package com.omnipad

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** No user-visible sentence may be hard-coded in Kotlin: it must come from strings.xml (symbols alone are fine). */
class NoHardcodedTextTest {
    private val patterns = listOf(
        Regex("""\bText\(\s*"([^"]*)""""),
        Regex("""\bText\(\s*text\s*=\s*"([^"]*)""""),
        Regex("""makeText\([^,]+,\s*"([^"]*)""""),
        Regex("""setContentTitle\(\s*"([^"]*)""""),
        Regex("""setContentText\(\s*"([^"]*)""""),
        Regex("""\bToggleRow\(\s*"([^"]*)""""),
        Regex("""\bCollapsibleCard\(\s*"[^"]*",\s*"([^"]*)""""),
        Regex("""summary\s*=\s*"([^"]*)""""),
        Regex("""\bStep\(\s*"([^"]*)""""),
        Regex("""\bSection\(\s*"([^"]*)""""),
        Regex("""\blog\(\s*"([^"]*)""""),
        Regex("""\bFamily\(\s*"([^"]*)""""),
        Regex("""^\s*"([^"]{12,})",?\s*$"""),
    )

    @Test fun noHardcodedUiText() {
        val offenders = mutableListOf<String>()
        File("src/main/java").walkTopDown().filter { it.extension == "kt" && !it.path.contains("/shell/") }.forEach { f ->
            f.readLines().forEachIndexed { i, line ->
                for (p in patterns) p.findAll(line).forEach { m ->
                    if (m.groupValues[1].any { it.isLetter() }) offenders += "${f.path}:${i + 1}: ${m.groupValues[1].take(40)}"
                }
            }
        }
        assertTrue("hard-coded UI text (${offenders.size}):\n" + offenders.take(30).joinToString("\n"), offenders.isEmpty())
    }
}
