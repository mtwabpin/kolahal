// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

/** A plain answer's code blocks and tables are parts of their own; the rest is prose, as before. */
class AnswerPartsTest {
    @Test
    fun aFencedBlockIsCodeAsItCame() {
        val text = "Use a soft reset:\n\n```bash\ngit reset --soft HEAD~1\n# keeps *your* changes_\n```\n\nThat's all."
        assertEquals(
            listOf(
                Part.Prose("Use a soft reset:"),
                Part.Code("git reset --soft HEAD~1\n# keeps *your* changes_"),
                Part.Prose("That's all."),
            ),
            answerParts(text),
        )
    }

    /** A block left open goes to the end; a longer closing fence closes it; an indented fence takes its indent off the lines. */
    @Test
    fun fencesAsMarkdownHasThem() {
        assertEquals(listOf(Part.Prose("Code:"), Part.Code("a\nb")), answerParts("Code:\n```\na\nb"))
        assertEquals(listOf(Part.Code("x\n```js")), answerParts("~~~\nx\n```js\n~~~~"))
        assertEquals(listOf(Part.Prose("- step:"), Part.Code("run\n  more")), answerParts("- step:\n  ```\n  run\n    more\n  ```"))
    }

    /** A block in a list in a list is indented by more than three spaces, and is code all the same. */
    @Test
    fun aBlockDeepInAListIsCode() {
        assertEquals(
            listOf(Part.Prose("1. Install\n   - Linux:"), Part.Code("sudo apt *\n  more"), Part.Prose("2. Run it")),
            answerParts("1. Install\n   - Linux:\n     ```sh\n     sudo apt *\n       more\n     ```\n2. Run it"),
        )
    }

    /** Three marks around words on one line are code within the line: what comes after them is still prose. */
    @Test
    fun aFenceClosedOnItsLineOpensNothing() {
        val text = "Run this:\n```npm install```\nThen **restart** it."
        assertEquals(listOf(Part.Prose(text)), answerParts(text))
    }

    @Test
    fun aTableIsItsRows() {
        val text = "Compared:\n\n| Command | Keeps changes |\n|---|:---:|\n| `--soft` | yes |\n| --hard | **no** |\nDone."
        assertEquals(
            listOf(
                Part.Prose("Compared:"),
                Part.Table(listOf(listOf("Command", "Keeps changes"), listOf("`--soft`", "yes"), listOf("--hard", "**no**"))),
                Part.Prose("Done."),
            ),
            answerParts(text),
        )
        // Without its outer bars, and with an escaped one in a cell.
        assertEquals(
            listOf(Part.Table(listOf(listOf("a", "b"), listOf("x | y", "z")))),
            answerParts("a | b\n--- | ---\nx \\| y | z"),
        )
    }

    /** A short answer whose table would have millions of cells, or of spaces, shows as it came. */
    @Test(timeout = 5_000)
    fun aTableTooLargeToLineUpIsText() {
        val wide = "|" + "a|".repeat(5_000) + "\n|" + "-|".repeat(5_000) + "\n" + List(5_000) { "|" }.joinToString("\n")
        assertEquals(listOf(Part.Prose("Look:\n$wide\nDone.")), answerParts("Look:\n$wide\nDone."))
        val long = "|a|b|\n|-|-|\n|${"x".repeat(30_000)}|y|\n" + List(1_000) { "|c|d|" }.joinToString("\n")
        assertEquals(listOf(Part.Prose(long)), answerParts(long))
        // A long table of ordinary cells is still one.
        val rows = List(1_000) { listOf("item $it", "yes", "no") }
        val table = "|a|b|c|\n|-|-|-|\n" + rows.joinToString("\n") { it.joinToString("|", "|", "|") }
        assertEquals(listOf(Part.Table(listOf(listOf("a", "b", "c")) + rows)), answerParts(table))
    }

    /** Text with a bar, or a line of dashes that doesn't match the row above, stays prose. */
    @Test
    fun notEveryBarIsATable() {
        assertEquals(listOf(Part.Prose("a | b\n---")), answerParts("a | b\n---"))
        assertEquals(listOf(Part.Prose("a | b | c\n|---|---|")), answerParts("a | b | c\n|---|---|"))
        assertEquals(listOf(Part.Prose("Plain **text**\n\n- a list")), answerParts("\nPlain **text**\n\n- a list\n\n"))
    }

    /** Columns line up for a monospace font, with a rule under the header; a short row gets empty cells. */
    @Test
    fun aTablesColumnsLineUp() {
        val text = tableText(listOf(listOf("Command", "Keeps"), listOf("--soft", "yes"), listOf("--x"))) { AnnotatedString(it) }
        assertEquals(
            "Command  Keeps\n" +
                "──────────────\n" +
                "--soft   yes\n" +
                "--x      ",
            text.text,
        )
    }
}
