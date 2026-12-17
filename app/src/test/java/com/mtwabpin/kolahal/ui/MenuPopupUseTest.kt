// LAST_UPDATED: [2026-12-17 Thu 13:44]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every menu opens through [MenuPopup], which scrolls when it has more items than room, and a menu's
 * picked item has [inViewAtOpen], so it is in view when the menu opens.
 */
class MenuPopupUseTest {
    private val root = sourceFile("src/main/java/com/mtwabpin/kolahal")

    /** The one file that may open Material's menu popups itself. */
    private val wrapper = "ui/MenuPopup.kt"

    private val material = Regex("""(?<![A-Za-z.])(?:androidx\.compose\.material3\.)?(DropdownMenuPopup|DropdownMenu|ExposedDropdownMenu|ExposedDropdownMenuBox)\(""")
    private val selectable = Regex("""(?<![A-Za-z.])SelectableDropdownMenuItem\(""")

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

    private fun problems(text: String): List<String> =
        material.findAll(text).map { "${it.groupValues[1]}: use MenuPopup" }.toList() +
                selectable.findAll(text)
                    .filter { "inViewAtOpen(" !in arguments(text, it.range.last + 1) }
                    .map { "SelectableDropdownMenuItem without inViewAtOpen" }.toList()

    @Test
    fun everyMenuScrollsAndShowsItsPick() {
        val files = root.walkTopDown().filter { it.extension == "kt" }
            .associateBy { it.relativeTo(root).invariantSeparatorsPath }
        assertTrue("no sources at ${root.absolutePath}", files.size > 20)
        val found = files.filterKeys { it != wrapper }
            .mapValues { (_, file) -> problems(file.readText()) }
            .filterValues { it.isNotEmpty() }
        assertEquals(emptyMap<String, List<String>>(), found)
    }

    @Test
    fun theCheckFindsWhatItShould() {
        assertEquals(listOf("DropdownMenuPopup: use MenuPopup"), problems("DropdownMenuPopup(expanded = a, onDismissRequest = {}) {}"))
        assertEquals(emptyList<String>(), problems("MenuPopup(expanded = a, onDismissRequest = {}) {}"))
        assertEquals(
            listOf("SelectableDropdownMenuItem without inViewAtOpen"),
            problems("SelectableDropdownMenuItem(selected = a, onClick = {}, text = {})"),
        )
        assertEquals(
            emptyList<String>(),
            problems("SelectableDropdownMenuItem(selected = a, onClick = {}, text = {}, modifier = Modifier.inViewAtOpen(a))"),
        )
    }
}
