// LAST_UPDATED: [2026-12-03 Thu 23:49]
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
