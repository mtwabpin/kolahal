// LAST_UPDATED: [2026-12-11 Fri 23:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every text field in the app is kept from autofill services ([noAutofill]). A field that a
 * Material component draws inside itself takes no modifier of the app's: the date pickers must
 * leave out their typed date ([pickers]), and the components that always hold one are refused
 * ([unmarkable]).
 */
class NoAutofillTest {
    private val root = sourceFile("src/main/java/com/mtwabpin/kolahal")

    /** A text field called, Material's or the foundation's, bare or written out. */
    private val field = Regex("""(?<![A-Za-z])(?:androidx\.compose\.(?:material3|foundation\.text)\.)?((?:Basic)?(?:Secure)?TextField|Outlined(?:Secure)?TextField)\(""")

    /** Material's date pickers, whose pencil turns the calendar into a text field of their own. */
    private val pickers = Regex("""(?<![A-Za-z])(?:androidx\.compose\.material3\.)?(DatePicker|DateRangePicker)\(""")

    /** Material components that always draw a text field of their own. */
    private val unmarkable = Regex("""(?<![A-Za-z])(?:androidx\.compose\.material3\.)?(TimeInput|SearchBar|DockedSearchBar)\(""")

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

    /** The calls of [pattern] in [code] that [bad] says are a problem, by their line. */
    private fun calls(code: String, pattern: Regex, bad: (arguments: String) -> Boolean): List<Pair<Int, String>> =
        pattern.findAll(code)
            // A function of that name being declared isn't a call.
            .filter { !code.substring(0, it.range.first).trimEnd().endsWith("fun") }
            .filter { bad(arguments(code, it.range.last + 1)) }
            .map { it.range.first to "${it.groupValues[1]} on line ${code.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }
            .toList()

    /**
     * The text fields in [text] whose arguments don't take [noAutofill], the date pickers that keep
     * their typed date, and the components whose field can't be marked, by their line.
     */
    private fun problems(text: String): List<String> {
        val code = code(text)
        return (calls(code, field) { "noAutofill()" !in it } +
            calls(code, pickers) { !Regex("""showModeToggle\s*=\s*false""").containsMatchIn(it) } +
            calls(code, unmarkable) { true })
            .sortedBy { it.first }
            .map { it.second }
    }

    @Test
    fun everyTextFieldIsKeptFromAutofill() {
        val files = root.walkTopDown().filter { it.extension == "kt" }
            .associateBy { it.relativeTo(root).invariantSeparatorsPath }
        assertTrue("no sources at ${root.absolutePath}", files.size > 20)
        val found = files.mapValues { (_, file) -> problems(file.readText()) }.filterValues { it.isNotEmpty() }
        assertEquals(
            "Add .noAutofill() to the field's modifier (ui/NoAutofill.kt), showModeToggle = false to a date picker",
            emptyMap<String, List<String>>(),
            found,
        )
    }

    @Test
    fun theCheckFindsWhatItShould() {
        assertEquals(listOf("TextField on line 1"), problems("TextField(value = a, onValueChange = {}, modifier = Modifier.fillMaxWidth())"))
        assertEquals(listOf("BasicTextField on line 2"), problems("\nBasicTextField(state, Modifier.weight(1f))"))
        assertEquals(listOf("SecureTextField on line 1"), problems("androidx.compose.material3.SecureTextField(state)"))
        assertEquals(listOf("OutlinedSecureTextField on line 1"), problems("OutlinedSecureTextField(state)"))
        assertEquals(emptyList<String>(), problems("OutlinedSecureTextField(state, modifier = Modifier.noAutofill())"))
        // A date picker with its pencil holds a field of Material's own; without it, none.
        assertEquals(listOf("DatePicker on line 1"), problems("DatePicker(state = state, title = { Text(label) })"))
        assertEquals(listOf("DateRangePicker on line 1"), problems("DateRangePicker(state, showModeToggle = true)"))
        assertEquals(emptyList<String>(), problems("DatePicker(\n    state = state,\n    showModeToggle = false,\n)"))
        assertEquals(emptyList<String>(), problems("DatePickerDialog(onDismissRequest = {}, confirmButton = {}) {}"))
        // These always hold one.
        assertEquals(listOf("TimeInput on line 1"), problems("TimeInput(state, modifier = Modifier.noAutofill())"))
        assertEquals(listOf("SearchBar on line 1"), problems("SearchBar(inputField = {}, expanded = false, onExpandedChange = {}) {}"))
        assertEquals(listOf("DockedSearchBar on line 1"), problems("DockedSearchBar(inputField = {}, expanded = false, onExpandedChange = {}) {}"))
        assertEquals(emptyList<String>(), problems("TimePicker(clock, shapes = TimePickerDefaults.shapes())"))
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
