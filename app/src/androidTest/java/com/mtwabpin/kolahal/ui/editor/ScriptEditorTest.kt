// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.OneFileEdits
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.waitForText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The editor's save message, a run's lines under the code, Run with, and Run as the floating button. */
@RunWith(AndroidJUnit4::class)
class ScriptEditorTest {
    @get:Rule
    val compose = createComposeRule()

    private val script =
        Script(1, "edtest", ScriptLang.LUA, "log('hi')", 0, true, false, null, null)
    private var lastRun by mutableStateOf<Long?>(null)
    private var status = "ok in 12ms"
    private var ran: Pair<List<String>, Map<String, Any?>?>? = null

    private fun show(
        code: String = script.code,
        changed: String? = null,
        saveFails: Throwable? = null,
        jumpToLine: Int? = null,
    ) {
        compose.setContent {
            KolahalTheme {
                ScriptEditor(
                    script = script.copy(code = code),
                    jumpToLine = jumpToLine,
                    lastRun = lastRun,
                    lastStatus = status,
                    edits = OneFileEdits(save = { CodeSave.Done(changed) }) { args, event ->
                        ran = args to event
                        if (saveFails != null) {
                            CodeSave.Failed(saveFails.message!!)
                        } else {
                            lastRun = System.currentTimeMillis() + 1_000
                            CodeSave.Done()
                        }
                    },
                    runLines = {
                        listOf(
                            line(LogKind.SCRIPT, "first"),
                            line(LogKind.ERROR, "edtest: oops")
                        )
                    },
                    onClose = {},
                )
            }
        }
    }

    private fun line(kind: LogKind, text: String) =
        LogEntry(1, System.currentTimeMillis(), kind, "edtest", text, LogContext.EMPTY)

    /** The editor's code as last laid out. */
    private fun codeLayout(): androidx.compose.ui.text.TextLayoutResult {
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("editor")
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(
            results
        )
        return results.single()
    }

    /** The colors the editor drew its code in. */
    private fun codeColors(): Set<androidx.compose.ui.graphics.Color> =
        codeLayout().layoutInput.text.spanStyles.map { it.item.color }.toSet()

    /** The lines (from 0) of [code] that have a color. */
    private fun coloredLines(code: String): Set<Int> {
        val starts = listOf(0) + code.indices.filter { code[it] == '\n' }.map { it + 1 }
        return codeLayout().layoutInput.text.spanStyles.map { r -> starts.indexOfLast { it <= r.start } }
            .toSet()
    }

    /** The phone turning dark with the editor open: the code changes color along with everything else. */
    @Test
    fun codeFollowsTheThemeWhileOpen() {
        val before = Term.palette
        try {
            Term.palette = Palettes.green
            show()
            compose.waitForIdle()
            assertEquals(setOf(Palettes.green.script), codeColors())
            compose.runOnIdle { Term.palette = Palettes.dracula }
            compose.waitForIdle()
            assertEquals(setOf(Palettes.dracula.script), codeColors())
        } finally {
            Term.palette = before
        }
    }

    /** Saving says what it changed beyond the code, and the first thing worth a look, with its line. */
    @Test
    fun savingSaysWhatItFound() {
        show(changed = "runs every 1h")
        compose.onNodeWithTag("editor")
            .performTextReplacement("-- @every 1h\n-- @connects example.com\nlocal r = http.gte('x')")
        compose.onNodeWithContentDescription("Save").performClick()
        fun shown() = runCatching {
            compose.onNodeWithTag("message")
                .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString()
        }.getOrDefault("")
        // The check runs off the main thread: waiting for idle doesn't wait for it.
        compose.waitUntil(5_000) { "line 3" in shown() }
        assertEquals(
            "Saved · runs every 1h · line 3: http.gte isn't in the API: http.get?",
            shown()
        )
        // A screen reader says it as it comes.
        compose.onNodeWithTag("message").assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    fun aRunsLinesShowUnderTheCode() {
        show()
        compose.onNodeWithContentDescription("Run").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("output · 2 lines").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("first").assertExists()
        compose.onNodeWithText("edtest: oops").assertExists()
        compose.onNodeWithText("Ran in 12ms · 2 lines below").assertExists()
        compose.onNodeWithContentDescription("Close output").performClick()
        compose.onNodeWithTag("run-output").assertDoesNotExist()
    }

    /** Run whose save failed: the script didn't run, so its next run (its timer's, old code) isn't shown as this one's. */
    @Test
    fun aRunWhoseSaveFailedTakesNoLaterRun() {
        show(saveFails = java.io.IOException("disk full"))
        fun shown() = compose.onNodeWithTag("message")
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString()
        compose.onNodeWithContentDescription("Run").performClick()
        compose.waitForIdle()
        assertEquals("Couldn't save: disk full", shown())
        compose.runOnIdle { lastRun = System.currentTimeMillis() + 1_000 }
        compose.waitForIdle()
        assertEquals("Couldn't save: disk full", shown())
        compose.onNodeWithTag("run-output").assertDoesNotExist()
    }

    /** A long press on run: words for args, and one of its events with made-up values. */
    @Test
    fun runWithArgsAndAnEvent() {
        show(code = "-- @on charger\nlog(argline)")
        compose.onNodeWithContentDescription("Run").performTouchInput { longClick() }
        compose.onNodeWithTag("run-args").performTextInput("one \"two three\"")
        // The events are one choice, which says which is selected, in rows 48 dp tall.
        compose.onNodeWithText("none").assertIsSelected()
        compose.onNodeWithText("charger").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("charger").assertIsSelected()
        compose.onNodeWithText("none").assertIsNotSelected()
        compose.onNodeWithText("Run").performClick()
        compose.waitUntil(3_000) { ran != null }
        assertEquals(listOf("one", "two three"), ran!!.first)
        assertEquals("charger", ran!!.second?.get("name"))
        assertEquals(64, ran!!.second?.get("level"))
        // Run with… was used: its result doesn't point to it.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Ran in 12ms · 2 lines below").fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /**
     * A plain run of a command, or of a script with @on or @at, points to Run with… on the message
     * line. A script that takes neither isn't told (aRunsLinesShowUnderTheCode).
     */
    @Test
    fun aPlainRunOfACommandPointsToRunWith() {
        show(code = "-- @command\nlog(argline)")
        compose.onNodeWithContentDescription("Run").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Ran in 12ms · 2 lines below · Long-press Run for arguments or an event")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(emptyList<String>() to null, ran)
    }

    /** A plain run of a command that fails: the line that failed, and Run with…. A tap goes to the line. */
    @Test
    fun aFailedRunOfACommandSaysTheLineAndRunWith() {
        status = "error: boom (line 2)"
        show(code = "-- @command\nerror('boom')")
        compose.onNodeWithContentDescription("Run").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Line 2: boom · tap to go there · Long-press Run for arguments or an event")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("message").performClick()
        compose.waitUntil(3_000) {
            compose.onNodeWithTag("editor").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange] == TextRange(12)
        }
    }

    /**
     * The field is as wide as its widest line, worked out by the editor: no line wraps, whether long,
     * in wide letters, with tabs, or in bold keywords (a small script keeps its bold).
     */
    @Test
    fun noLineWrapsInASmallScript() = noLineWraps("$keywords\n$long\nlog(s)")

    @Test
    fun noLineWrapsInABigScript() =
        noLineWraps(List(700) { "local x$it = $it -- some words" }.joinToString("\n") + "\n$long")

    private val long = "local s = '" + "日本語🙂é".repeat(60) + "\t\tend'"
    private val keywords = List(40) { "local function return end" }.joinToString(" ")

    private fun noLineWraps(code: String) {
        show(code)
        compose.waitForIdle()
        assertEquals(code.count { it == '\n' } + 1, codeLayout().lineCount)
    }

    /**
     * A big script is colored around the view, and the colors follow once it's scrolled elsewhere.
     * It opens with the cursor at its end, in view, so the test first goes to the top.
     */
    @Test
    fun aBigScriptIsColoredAroundTheView() {
        val code = bigCode
        showAtTopWithTheCursor(code)
        compose.waitForIdle()
        val top = coloredLines(code)
        assertTrue("top: ${top.min()}..${top.max()}", 0 in top && top.max() < 400)
        // To the end of the script.
        val height = codeLayout().size.height.toFloat()
        compose.onAllNodes(
            androidx.compose.ui.test.hasScrollAction() and androidx.compose.ui.test.hasAnyDescendant(
                androidx.compose.ui.test.hasTestTag("editor")
            )
        )[0]
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {
                it(
                    0f,
                    height
                )
            }
        compose.waitUntil(5_000) { 1_499 in coloredLines(code) }
        val below = coloredLines(code)
        assertTrue("after scrolling: ${below.min()}..${below.max()}", 0 !in below)
    }

    /** A script of 1,500 lines, colored around the view. */
    private val bigCode = List(1_500) { "local x$it = $it -- line" }.joinToString("\n")

    /** The code's own vertical scroll. */
    private fun codeScroll() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                hasAnyDescendant(hasTestTag("editor"))
    )

    /** Where the code is scrolled to, and the farthest it goes, in pixels. */
    private fun scrolled(): Pair<Float, Float> =
        codeScroll().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            .let { it.value() to it.maxValue() }

    private fun scrollCodeBy(y: Float) {
        codeScroll().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, y) }
    }

    /**
     * Opens [code] with the focus in it and the cursor at its start, scrolled to the top: there
     * the colors are around the first lines, and none at the end.
     */
    private fun showAtTopWithTheCursor(code: String) {
        show(code)
        compose.waitForIdle()
        compose.onNodeWithTag("editor").performTextInputSelection(TextRange(0))
        compose.waitUntil(3_000) {
            compose.onAllNodes(hasTestTag("editor") and isFocused()).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onNodeWithTag("editor").fetchSemanticsNode()
                        .config[SemanticsProperties.TextSelectionRange] == TextRange(0)
        }
        scrollCodeBy(-codeLayout().size.height.toFloat())
        compose.waitUntil(5_000) { 0 in coloredLines(code) }
        assertTrue("the end has no colors yet", 1_499 !in coloredLines(code))
    }

    /**
     * Scrolled far from the cursor, the view stays where the scroll ended: when the colors move to
     * the lines in view, and when the theme changes. The field asks to show its cursor after each
     * new layout of other text, and colors count as text there.
     */
    @Test
    fun aChangeOfColorsLeavesTheViewWhereItWasScrolled() {
        val before = Term.palette
        try {
            Term.palette = Palettes.green
            showAtTopWithTheCursor(bigCode)
            scrollCodeBy(codeLayout().size.height.toFloat())
            compose.waitForIdle()
            val (end, max) = scrolled()
            assertTrue("scrolled to the end: $end of $max", max > 0f)
            assertEquals("the view stays at the end, away from the cursor", max, end)
            // The colors follow the view.
            compose.waitUntil(5_000) { 1_499 in coloredLines(bigCode) }
            compose.waitForIdle()
            assertEquals("after the colors moved", max, scrolled().first)
            compose.runOnIdle { Term.palette = Palettes.dracula }
            compose.waitForIdle()
            // Comments take the theme's dim color.
            assertTrue(Palettes.dracula.dim in codeColors())
            assertEquals("after the theme changed", max, scrolled().first)
        } finally {
            Term.palette = before
        }
    }

    /** Typing at a cursor scrolled out of view brings it back into view, also after the colors moved. */
    @Test
    fun typingShowsTheCursorAgain() {
        showAtTopWithTheCursor(bigCode)
        scrollCodeBy(codeLayout().size.height.toFloat())
        compose.waitUntil(5_000) { 1_499 in coloredLines(bigCode) }
        compose.waitForIdle()
        val (away, max) = scrolled()
        assertTrue("scrolled away from the cursor: $away of $max", away > max / 2)
        compose.onNodeWithTag("editor").performTextInput("x")
        compose.waitForIdle()
        assertEquals(
            "x$bigCode",
            compose.onNodeWithTag("editor").fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        )
        val back = scrolled().first
        assertTrue("the cursor is in view again: $back of $max", back < max / 2)
    }

    // ---- large texts ----------------------------------------------------------------------

    /** The picture of the editor as it shows. */
    private fun pixels(): PixelMap = compose.onRoot().captureToImage().toPixelMap()

    /** Types [query] in the find bar and waits for its [count]. */
    private fun find(query: String, count: String) {
        compose.onNodeWithContentDescription("Find").performClick()
        compose.onNodeWithTag("find").performTextInput(query)
        compose.waitForText(count, ms = 15_000)
        compose.waitForIdle()
    }

    /** One line of 4,000 characters above 300 short ones: too wide and too tall together for one of Compose's sizes. */
    private val longAndWide = "local s = '" + "x".repeat(4_000) + "'\n" + List(300) { "local x$it = $it" }.joinToString("\n")

    @Test
    fun findWorksInALongTextWithAWideLine() {
        show(longAndWide)
        compose.waitForIdle()
        find("x299", "1/1")
        assertEquals(longAndWide.count { it == '\n' } + 1, codeLayout().lineCount)
    }

    @Test
    fun aJumpToALineWorksInALongTextWithAWideLine() {
        show(longAndWide, jumpToLine = 200)
        compose.waitUntil(15_000) { scrolled().first > 0f }
        compose.waitForIdle()
        assertEquals(longAndWide.count { it == '\n' } + 1, codeLayout().lineCount)
    }

    /** Every match has its mark behind it, not only the selected one. */
    @Test
    fun findMarksEachMatch() {
        val code = "apple\napple\napple"
        show(code)
        compose.waitForIdle()
        val before = pixels()
        find("apple", "1/3")
        val after = pixels()
        val at = compose.onNodeWithTag("editor").fetchSemanticsNode().positionInRoot
        for (start in listOf(0, 6, 12)) {
            // Right under the line's top, above its letters.
            val spot = codeLayout().getPathForRange(start, start + 5).getBounds().let { Offset(it.center.x, it.top + 2) } + at
            fun PixelMap.there() = this[spot.x.toInt(), spot.y.toInt()]
            assertNotEquals("the match at $start", before.there(), after.there())
        }
    }

    /** A text taller than Compose can measure a child at (262,143 px) opens, and has its line numbers down to its end. */
    @Test
    fun aTextOfManyLinesOpensWithItsNumbers() {
        val code = List(12_000) { "x = $it" }.joinToString("\n")
        show(code)
        compose.waitUntil(30_000) { codeLayout().size.height > 262_143 }
        scrollCodeBy(codeLayout().size.height.toFloat())
        compose.waitForIdle()
        val (end, max) = scrolled()
        assertEquals("scrolled to the end", max, end)
        val image = pixels()
        val left = compose.onNodeWithTag("editor").fetchSemanticsNode().positionInRoot.x.toInt()
        val rows = bounds("editor-title").bottom.toInt() + 1 until bounds("editor-fab").top.toInt()
        val colors = rows.flatMap { y -> (0 until left).map { x -> image[x, y] } }.toSet()
        assertTrue("a number beside the last lines", colors.size > 1)
    }

    // ---- the floating button --------------------------------------------------------------

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun undo() = compose.onNodeWithContentDescription("Undo").fetchSemanticsNode().boundsInRoot
    private val inTitle = hasAnyAncestor(hasTestTag("editor-title"))

    /** Run is the floating button, and a hold on it is Run with…; Find, the reference, Save and Close stay in the title row. */
    @Test
    fun runIsTheFloatingButton() {
        show()
        compose.onNodeWithTag("editor-fab")
            .assert(hasContentDescription("Run"))
            .assert(SemanticsMatcher("a hold is Run with…") {
                it.config.getOrNull(SemanticsActions.OnLongClick)?.label == "Run with…"
            })
        compose.onNode(hasContentDescription("Run") and inTitle).assertDoesNotExist()
        for (name in listOf("Find", "API reference", "Save", "Close")) {
            compose.onNode(hasContentDescription(name) and inTitle).assertExists()
        }
        assertTrue(bounds("editor-fab").top > bounds("editor-title").bottom)
    }

    /** The floating button sits above the bottom rows, and above a run's lines once they show. */
    @Test
    fun theFloatingButtonStaysAboveTheOutputAndTheBottomRows() {
        show()
        assertTrue("above the bottom rows", bounds("editor-fab").bottom <= undo().top)
        compose.onNodeWithTag("editor-fab").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("output · 2 lines").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        assertTrue("above the output", bounds("editor-fab").bottom <= bounds("run-output").top)
        assertTrue("the output is above the bottom rows", bounds("run-output").bottom <= undo().top)
    }

    /** Scrolled to the end, the last line of a long script ends above the floating button. */
    @Test
    fun theLastLinesScrollClearOfTheFloatingButton() {
        show(List(80) { "log('line $it')" }.joinToString("\n"))
        compose.waitForIdle()
        scrollCodeBy(codeLayout().size.height.toFloat())
        compose.waitForIdle()
        val layout = codeLayout()
        val top = compose.onNodeWithTag("editor").fetchSemanticsNode().positionInRoot.y
        val lastBottom = top + layout.getLineBottom(layout.lineCount - 1)
        val fab = bounds("editor-fab").top
        assertTrue("the last line ends at $lastBottom, the button starts at $fab", lastBottom <= fab)
    }

    /** Typing on the last line keeps the cursor above the floating button. */
    @Test
    fun typingAtTheEndKeepsTheCursorAboveTheFloatingButton() {
        val code = List(80) { "log('line $it')" }.joinToString("\n")
        show(code)
        compose.waitForIdle()
        compose.onNodeWithTag("editor").performTextInputSelection(TextRange(code.length))
        compose.onNodeWithTag("editor").performTextInput("\n")
        compose.waitForIdle()
        compose.onNodeWithTag("editor").performTextInput("x")
        compose.waitForIdle()
        val cursor = codeLayout().getCursorRect(code.length + 2)
        val top = compose.onNodeWithTag("editor").fetchSemanticsNode().positionInRoot.y
        val fab = bounds("editor-fab").top
        assertTrue("the cursor ends at ${top + cursor.bottom}, the button starts at $fab", top + cursor.bottom <= fab)
    }
}
