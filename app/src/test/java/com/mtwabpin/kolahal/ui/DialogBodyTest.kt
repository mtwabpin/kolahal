// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Material's dialog cuts off what doesn't fit between its title and its buttons. So every dialog's content scrolls: with
 * large text, or over the keyboard, its last words and fields are still in reach ([DialogBody]).
 */
class DialogBodyTest {
    private val root = sourceFile("src/main/java/com/mtwabpin/kolahal")

    private val dialog = Regex("""(?<![A-Za-z])(?<!fun )GuiDialog\(""")

    /** Material's own sheets and dialogs, and the files that wrap each. */
    private val material = mapOf(
        "AlertDialog" to setOf("GuiComponents.kt"),
        "BasicAlertDialog" to emptySet<String>(),
        "ModalBottomSheet" to setOf("GuiComponents.kt", "ActionSheet.kt"),
        "DatePickerDialog" to setOf("PickDialogs.kt"),
    )

    /** A call's arguments, from [start], just after its `(`. */
    private fun arguments(text: String, start: Int): String {
        var depth = 1
        var i = start
        while (i < text.length && depth > 0) {
            if (text[i] == '(') depth++ else if (text[i] == ')') depth--
            i++
        }
        return text.substring(start, i)
    }

    @Test
    fun everyDialogScrolls() {
        var calls = 0
        val still = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            val text = f.readText()
            dialog.findAll(text).mapNotNull { m ->
                calls++
                val line = text.substring(0, m.range.first).count { it == '\n' } + 1
                val said = arguments(text, m.range.last + 1)
                if (listOf("DialogBody", "verticalScroll(", "LazyColumn(").any { it in said }) null else "${f.name}:$line"
            }.toList()
        }.toList()
        assertTrue("$calls", calls > 20)
        assertEquals("Put what the dialog says in DialogBody", emptyList<String>(), still)
    }

    /** The app's own dialogs and sheets have grey and red words that read on their color in every theme; Material's don't. */
    @Test
    fun everyDialogAndSheetIsTheAppsOwn() {
        val name = Regex("""(?<![A-Za-z.])(?:androidx\.compose\.material3\.)?(${material.keys.joinToString("|")})\(""")
        val bare = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            name.findAll(f.readText()).map { it.groupValues[1] }.filter { f.name !in material.getValue(it) }.map { "${f.name}: $it" }.toList()
        }.toList()
        assertEquals("Use GuiDialog, GuiSheet or DayPickDialog", emptyList<String>(), bare)
    }
}
