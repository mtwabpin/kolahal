// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/** The cards made of rows, one cell wide and four tall (88 by 376 dp): the words that matter are on them, whole. */
@RunWith(AndroidJUnit4::class)
class NarrowRowsCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Card(val spec: WidgetSpec, val look: WidgetLook, val width: Dp, val body: OwnBody?)

    private var shown by mutableStateOf<Card?>(null)
    private val taps = mutableListOf<WidgetTap>()

    private fun show(spec: WidgetSpec, look: WidgetLook = WidgetLook.PLAIN, width: Dp = 88.dp, body: OwnBody? = null) {
        if (shown == null) compose.setContent {
            KolahalTheme {
                GuiTheme {
                    shown?.let { c ->
                        CompositionLocalProvider(LocalWidgetLook provides c.look) {
                            Box(Modifier.width(c.width)) {
                                WidgetCard(title = "Card", height = 376.dp, spec = c.spec, note = null, description = "", onTap = { taps += it }, body = c.body)
                            }
                        }
                    }
                }
            }
        }
        shown = Card(spec, look, width, body)
        compose.waitForIdle()
    }

    /** [text] is on the card and none of it is cut. */
    private fun whole(where: String, text: String) {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val laid = results.last()
        assertFalse("$where: \"$text\" is cut", laid.isLineEllipsized(laid.lineCount - 1))
    }

    private val looks = listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.BOLD, WidgetLook.SPLIT, WidgetLook.SHAPE)

    @Test
    fun aListHasItsTitlesAndEndTexts() {
        val list = WidgetSpec.Rows(
            WidgetBase(title = "Card"),
            listOf(
                WidgetSpec.Row("Read a book", trailing = "12 d", done = true),
                WidgetSpec.Row("Walk", trailing = "3 d", done = false),
            )
        )
        for (look in looks) {
            show(list, look)
            whole("$look", "Read a book")
            whole("$look", "12 d")
            whole("$look", "3 d")
        }
    }

    /** Two cells wide: the details show where every row fits with one. */
    @Test
    fun aTallListHasItsDetails() {
        val list = WidgetSpec.Rows(
            WidgetBase(title = "Card"),
            listOf(WidgetSpec.Row("Asha", detail = "for lunch", trailing = "€12"), WidgetSpec.Row("Tom", detail = "for books", trailing = "€8"))
        )
        for (look in looks) {
            show(list, look, width = 184.dp)
            whole("$look", "for books")
        }
    }

    @Test
    fun anAgendaHasItsTitles() {
        val now = System.currentTimeMillis() / 1000
        val agenda = WidgetSpec.Agenda(
            WidgetBase(title = "Card"),
            // On now all day long, so the hour of the run doesn't matter.
            listOf(WidgetSpec.Event("Team call", now - 600, now + 7200)),
            days = 2
        )
        for (look in looks + WidgetLook.NOW) {
            show(agenda, look)
            whole("$look", "Team call")
        }
    }

    @Test
    fun aTableHasANameAndItsStrongValue() {
        show(
            WidgetSpec.Table(
                WidgetBase(title = "Card"),
                listOf(listOf("#", "Team", "W", "Pts"), listOf("1", "Lions", "9", "27"), listOf("2", "Bears", "7", "21")),
                header = true, align = "rlrr", mark = 2, strong = 4
            )
        )
        whole("table", "1 Lions")
        whole("table", "27")
        compose.onNodeWithTag(TABLE_MARK_TAG, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aTerminalWrapsItsLines() {
        show(WidgetSpec.Terminal(WidgetBase(title = "Card"), listOf("compile", "tests passed"), running = false))
        whole("terminal", "compile")
        whole("terminal", "tests passed")
    }

    @Test
    fun theNextTodoAndItsCheckAreThere() {
        val todos = listOf("Call the bank", "Buy stamps", "Pay the rent").mapIndexed { i, text -> Todo(i + 1L, text, done = false) }
        val body = nextTodosBody(OwnDesigns.nextTodos(todos))
        show(OwnCards.todos(todos), WidgetLook.NEXT, body = body)
        whole("next", "Call the bank")
        compose.onNodeWithTag("todo-check", useUnmergedTree = true).assertIsDisplayed()
        // Two cells wide, the others are rows under it.
        show(OwnCards.todos(todos), WidgetLook.NEXT, width = 184.dp, body = body)
        whole("next", "Buy stamps")
        whole("next", "Pay the rent")
    }

    /** A narrow card's todos have no dots, and a tap opens one wherever it lands: the start of the row ticks nothing. */
    @Test
    fun aTapOnATodoOpensItAndTicksNothing() {
        val todos = listOf("Call the bank", "Buy stamps").mapIndexed { i, text -> Todo(i + 1L, text, done = false) }
        for (look in listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.SHAPE, WidgetLook.SPLIT)) {
            taps.clear()
            show(OwnCards.todos(todos), look)
            compose.onAllNodesWithTag(ROW_DOT_TAG, useUnmergedTree = true).assertCountEquals(0)
            compose.onNodeWithText("Buy stamps").performTouchInput { click(Offset(4f, centerY)) }
            compose.waitForIdle()
            assertEquals("$look", listOf(OwnDesigns.openTap(todos[1])), taps.toList())
        }
    }

    @Test
    fun theNextReminderAndTheLaterOnesAreThere() {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val reminders = listOf(Reminder(1, now + 42 * 60_000L, "Call the bank"), Reminder(2, now + 50 * 60_000L, "Water plants"))
        val timeline = checkNotNull(OwnDesigns.timeline(reminders, now, zone, clock24 = true))
        show(OwnCards.reminders(reminders, now, zone, clock24 = true), WidgetLook.NEXT, body = timelineBody(timeline))
        whole("reminders", "Call the bank")
        whole("reminders", "Water plants")
    }

    @Test
    fun aNoteIsReadableAndTheNewNoteButtonIsThere() {
        val stack = checkNotNull(OwnDesigns.stack(listOf(Note(2, "Gate code 4711", 0L), Note(1, "Old", 0L))))
        show(WidgetSpec.Text(WidgetBase(title = "Card"), "Gate code 4711"), WidgetLook.STACK, body = noteStackBody(stack))
        whole("notes", "Gate code 4711")
        compose.onNodeWithTag("note-new", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(compose.onNodeWithTag("note-new", useUnmergedTree = true).fetchSemanticsNode().size.width > 0)
    }
}
