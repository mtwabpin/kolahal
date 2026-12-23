// LAST_UPDATED: [2026-12-23 Wed 23:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sheet is taller than the screen on a phone held sideways or with a large font, and what is below its edge can't be
 * reached unless it scrolls: each one has `scroll = true`, or a part that scrolls inside it.
 */
class SheetsScrollTest {
    /** What scrolls inside a sheet: Compose's own, a sheet's pages ([SheetPager]) and the plugin filters. */
    private val scrolls = listOf("scroll = true", "verticalScroll(", "LazyColumn(", "SheetPager(", "FilterGroups(")

    @Test
    fun everySheetScrolls() {
        var found = 0
        val still = sourceFile("src/main/java/com/mtwabpin/kolahal").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val text = file.readText()
            Regex("""(?<![A-Za-z.])(GuiSheet|ModalBottomSheet)\(""").findAll(text)
                .filterNot { text.substring(0, it.range.first).endsWith("fun ") }
                .filter { call ->
                    found++
                    val brackets = end(text, call.range.last + 1, '(', ')')
                    val content = end(text, text.indexOf('{', brackets) + 1, '{', '}')
                    val sheet = text.substring(call.range.first, content)
                    scrolls.none { it in sheet }
                }
                .map { "${file.name}:${text.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }
                .toList()
        }.toList()
        assertTrue("no sheets found", found >= 15)
        // TermSheet's frame: what it is given scrolls.
        assertEquals("add scroll = true", emptyList<String>(), still.filterNot { it.startsWith("ActionSheet.kt:") })
    }

    /** Where the bracket that is open at [start] closes. */
    private fun end(text: String, start: Int, open: Char, close: Char): Int {
        var depth = 1
        var i = start
        while (i < text.length && depth > 0) {
            if (text[i] == open) depth++ else if (text[i] == close) depth--
            i++
        }
        return i
    }
}
