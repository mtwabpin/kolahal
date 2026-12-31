// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a screen reader hears of the app's controls, read from the sources: each rule names what to use instead. */
class ScreenReaderTest {
    private val root = sourceFile("src/main/java/com/mtwabpin/kolahal")

    /** A call in the sources: the file and line it is on, and what is between its brackets. */
    private class Call(val at: String, val arguments: String)

    /** Every call of [name] that isn't its own definition. */
    private fun calls(name: String): List<Call> = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
        val text = file.readText()
        Regex("""(?<![A-Za-z.])(?:androidx\.compose\.material3\.)?$name\(""").findAll(text)
            .filterNot { text.substring(0, it.range.first).endsWith("fun ") }
            .map { Call("${file.name}:${text.substring(0, it.range.first).count { c -> c == '\n' } + 1}", inBrackets(text, it.range.last + 1)) }
    }.toList()

    private fun inBrackets(text: String, start: Int): String {
        var depth = 1
        var i = start
        while (i < text.length && depth > 0) {
            if (text[i] == '(') depth++ else if (text[i] == ')') depth--
            i++
        }
        return text.substring(start, i)
    }

    /** Connected buttons are one choice of a few: radio buttons, not Material's checkboxes. */
    @Test
    fun connectedButtonsAreHeardAsOneChoice() {
        val connected = calls("ToggleButton").filter { "ButtonGroupDefaults.connected" in it.arguments }
        assertTrue("no connected buttons found", connected.size >= 4)
        assertEquals("add saysChoice()", emptyList<String>(), connected.filter { "saysChoice()" !in it.arguments }.map { it.at })
    }

    /** A slider says what it sets and the value as the page shows it: Material's alone says a percentage. */
    @Test
    fun everySliderSaysItsNameAndValue() {
        val sliders = calls("Slider")
        assertTrue("no sliders found", sliders.size >= 5)
        val silent = sliders.filterNot {
            ".saysValue(" in it.arguments || ("contentDescription =" in it.arguments && "stateDescription =" in it.arguments)
        }
        assertEquals("add saysValue(name, value)", emptyList<String>(), silent.map { it.at })
    }

    /** What takes a tap says what it is: a button, or a [Role] of its own. Text, a page or a card that takes one is what it shows. */
    @Test
    fun whatTakesATapSaysItsRole() {
        val content = mapOf(
            "CodeEditor.kt" to 2, // the code, and a message under it
            "LogView.kt" to 1, // a line of the log
            "Prompt.kt" to 1, "TtyPrompt.kt" to 1, // the line around the text field
            "TourPreviews.kt" to 2, "TtySheet.kt" to 1, // what is behind a sheet, and the tour's log line
            "FullScene.kt" to 1, "ScriptWidgets.kt" to 1, "WidgetCode.kt" to 2, "WidgetKinds.kt" to 1, "WidgetsArrangedPage.kt" to 1, // whole cards
        )
        val bare = Regex("""^(?!\s*(?:\*|//|import|.*\bfun )).*\b(?:combinedClickable|clickable)( \{|\()""", RegexOption.MULTILINE)
        val silent = root.walkTopDown().filter { it.extension == "kt" }.mapNotNull { file ->
            val text = file.readText()
            val without = bare.findAll(text).filter { tap ->
                val arguments = if (tap.value.endsWith("(")) inBrackets(text, tap.range.last + 1) else ""
                !Regex("""\brole( =|,)""").containsMatchIn(arguments)
            }.map { text.substring(0, it.range.last).count { c -> c == '\n' } + 1 }.toList()
            if (without.size == (content[file.name] ?: 0)) null else "${file.name}:$without"
        }.toList()
        assertEquals("add role = Role.Button", emptyList<String>(), silent)
    }

    /** A text field says what it is for: a label or a placeholder, or a name of its own where it shows neither. */
    @Test
    fun everyTextFieldSaysWhatItIsFor() {
        // Every field has noAutofill() ([NoAutofillTest]). Without it, the name stands in a comment, as in noAutofill()'s own.
        val fields = (calls("BasicTextField") + calls("TextField")).filter { "noAutofill()" in it.arguments && !it.at.startsWith("NoAutofill.kt:") }
        assertTrue("few fields found: ${fields.size}", fields.size >= 30)
        val name = Regex("""\blabel =|\bplaceholder =|\.fieldName\(""")
        val silent = fields.filterNot { name.containsMatchIn(it.arguments) }
        assertEquals("add fieldName(name)", emptyList<String>(), silent.map { it.at })
        // It is read in place of what is typed.
        val described = fields.filter { "contentDescription =" in it.arguments.substringAfter("modifier =") }
        assertEquals("use fieldName(name), not contentDescription", emptyList<String>(), described.map { it.at })
    }

    /** A sheet's title is a heading, as [SheetTitle] is: any other text of a title's size says so itself. */
    @Test
    fun titlesAreHeadings() {
        val titles = calls("Text").filter {
            Regex("""style = (MaterialTheme\.typography|type)\.(titleLarge|headlineSmall|headlineMedium)\b""").containsMatchIn(it.arguments)
        }
        // A letter beside the finger, a clock's numbers, the tour's second line, a bar's word, words alone on a page, a title being typed.
        val notTitles = setOf("AppsPage.kt", "ReminderPickSheets.kt", "ServicePicker.kt", "TotpScreen.kt", "NotesScreen.kt")
        val silent = titles.filter { "heading()" !in it.arguments && it.at.substringBefore(':') !in notTitles }
            // The numbers on cards.
            .filterNot { it.at.startsWith("Widget") || it.at.startsWith("OwnNext") }
            .filterNot { "A home screen you type into." in it.arguments }
        assertEquals("use SheetTitle(title)", emptyList<String>(), silent.map { it.at })
    }
}
