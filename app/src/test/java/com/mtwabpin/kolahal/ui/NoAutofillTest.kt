// LAST_UPDATED: [2026-12-11 Fri 22:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every text field in the app is kept from autofill services ([noAutofill]). */
class NoAutofillTest {
    private val root = sourceFile("src/main/java/com/mtwabpin/kolahal")

    /** A text field called, Material's or the foundation's, bare or written out. */
    private val field = Regex("""(?<![A-Za-z])(?:androidx\.compose\.(?:material3|foundation\.text)\.)?((?:Basic)?(?:Secure)?TextField|OutlinedTextField)\(""")

    /** [text] without its comment lines, so a field named in a comment isn't counted. */
    private fun code(text: String) = text.lines().joinToString("\n") {
        val t = it.trimStart()
        if (t.startsWith("*") || t.startsWith("/*") || t.startsWith("//")) "" else it
    }

    /** What's inside the brackets opening just before [start]. */
    private fun arguments(text: String, start: Int): String {
        var depth = 1
        var i = start
        while (i < text.length && depth > 0) {
            if (text[i] == '(') depth++ else if (text[i] == ')') depth--
            i++
        }
        return text.substring(start, i)
    }

    /** The text fields in [text] whose arguments don't take [noAutofill], by their line. */
    private fun problems(text: String): List<String> {
        val code = code(text)
        return field.findAll(code)
            // A function of that name being declared isn't a call.
            .filter { !code.substring(0, it.range.first).trimEnd().endsWith("fun") }
            .filter { "noAutofill()" !in arguments(code, it.range.last + 1) }
            .map { "${it.groupValues[1]} on line ${code.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }
            .toList()
    }

    @Test
    fun everyTextFieldIsKeptFromAutofill() {
        val files = root.walkTopDown().filter { it.extension == "kt" }
            .associateBy { it.relativeTo(root).invariantSeparatorsPath }
        assertTrue("no sources at ${root.absolutePath}", files.size > 20)
        val found = files.mapValues { (_, file) -> problems(file.readText()) }.filterValues { it.isNotEmpty() }
        assertEquals("Add .noAutofill() to the field's modifier (ui/NoAutofill.kt)", emptyMap<String, List<String>>(), found)
    }

    @Test
    fun theCheckFindsWhatItShould() {
        assertEquals(listOf("TextField on line 1"), problems("TextField(value = a, onValueChange = {}, modifier = Modifier.fillMaxWidth())"))
        assertEquals(listOf("BasicTextField on line 2"), problems("\nBasicTextField(state, Modifier.weight(1f))"))
        assertEquals(listOf("SecureTextField on line 1"), problems("androidx.compose.material3.SecureTextField(state)"))
        assertEquals(
            emptyList<String>(),
            problems("TextField(value = a, onValueChange = {}, modifier = Modifier.noAutofill().fillMaxWidth())")
        )
        assertEquals(
            emptyList<String>(),
            problems("BasicTextField(state, modifier = (if (wrap) Modifier else Modifier.width(w)).noAutofill())")
        )
        // Named in a comment, or declared: not a call.
        assertEquals(emptyList<String>(), problems(" * the `modifier =` of `TextField(`\n// BasicTextField(a)"))
        assertEquals(emptyList<String>(), problems("private fun TextField(value: String) = Unit"))
    }
}
