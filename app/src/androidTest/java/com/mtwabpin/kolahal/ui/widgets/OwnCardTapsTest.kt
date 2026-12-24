// LAST_UPDATED: [2026-12-24 Thu 12:19]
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.terminal.AgendaRead
import com.mtwabpin.kolahal.terminal.OwnFeed
import com.mtwabpin.kolahal.terminal.OwnTaps
import com.mtwabpin.kolahal.terminal.WidgetCardActions
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.widgets.Shortcut
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetTap
import com.mtwabpin.kolahal.withLab
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Taps on the Todos and Shortcuts cards: a tap on the Todos card beside its rows opens the todo
 * list, a tap on a todo's dot ticks it and one on its words opens its page, in every look with dots,
 * up to 48 dp from the row's start, right to left too, and the space between shortcut buttons does nothing.
 * On the Agenda card a tap up to a todo's title ticks it, with Undo, and one on its title opens it.
 */
@RunWith(AndroidJUnit4::class)
class OwnCardTapsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** What the cards hand their actions, in order: `todos open`, `arrange`. */
    private class Asked : WidgetCardActions {
        val all = CopyOnWriteArrayList<String>()
        override fun refresh(widget: String) {}
        override fun tap(widget: String, tap: WidgetTap) {}
        override fun openBattery() {}
        override fun openScripts() {}
        override fun longPress() {
            all += "arrange"
        }

        override fun own(id: String, what: String) {
            all += "$id $what"
        }
    }

    private val todos = MutableStateFlow<List<Todo>?>(null)
    private val shortcuts = MutableStateFlow<List<Shortcut>?>(null)
    private val reminders = MutableStateFlow<List<Reminder>?>(null)
    private val agenda = MutableStateFlow(AgendaRead.NOT_READ)

    private val feed = OwnFeed(
        todos = todos,
        notes = MutableStateFlow(null),
        reminders = reminders,
        shortcuts = shortcuts,
        playing = MutableStateFlow(null),
        agenda = agenda,
    )

    private fun show(id: String, asked: Asked) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                CompositionLocalProvider(LocalWidgetsShown provides true) {
                    Box(Modifier.width(395.dp)) { OwnWidget(id, 192.dp, asked, feed) }
                }
            }
        }
    }

    private fun card(id: String) = hasTestTag("widget:${WidgetSource.builtin(id)}")
    private fun inCard(id: String) = card(id) or hasAnyAncestor(card(id))

    private val longPressOnly =
        SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and SemanticsMatcher.keyNotDefined(
            SemanticsActions.OnClick
        )

    /**
     * A tap on the Todos card, beside its rows, opens the todo list (`todos open`), and so does
     * "+5 more". A tap on a row's words opens its todo's page, and the long-press still arranges the widgets.
     */
    @Test
    fun aTapOnTheTodosCardOpensTheTodoList() {
        val asked = Asked()
        todos.value = (1L..8L).map { Todo(it, "Todo $it", done = false) }
        show(WidgetSource.TODOS, asked)
        compose.waitForNode(inCard(WidgetSource.TODOS) and hasText("Todo 1"))
        val theCard = compose.onNode(inCard(WidgetSource.TODOS) and hasClickLabel("open todos"))

        compose.onNode(inCard(WidgetSource.TODOS) and hasText("Todo 1") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf("${WidgetSource.TODOS} ${OwnTaps.open(1)}"), asked.all.toList()) }
        asked.all.clear()

        // The card's foot, under its last row: no row is there.
        theCard.performTouchInput { click(Offset(centerX, height - 2f)) }
        compose.runOnIdle { assertEquals(listOf("${WidgetSource.TODOS} ${OwnTaps.OPEN}"), asked.all.toList()) }

        theCard.performSemanticsAction(SemanticsActions.OnLongClick)
        compose.onNode(
            hasTestTag("list-open") and hasText("more", substring = true),
            useUnmergedTree = true
        ).performClick()
        compose.runOnIdle {
            assertEquals(
                listOf("${WidgetSource.TODOS} ${OwnTaps.OPEN}", "arrange", "${WidgetSource.TODOS} ${OwnTaps.OPEN}"),
                asked.all.toList()
            )
        }
    }

    /** Taps the start of the row of [text] in the Todos card, where its dot is, and its words. */
    private fun tapDotAndWords(text: String) {
        val row = compose.onNode(inCard(WidgetSource.TODOS) and hasText(text) and hasClickAction())
        row.performTouchInput { click(Offset(with(compose.density) { 14.dp.toPx() }, centerY)) }
        row.performTouchInput { click(Offset(centerX, centerY)) }
    }

    /**
     * In each look with rows and dots, a tap on a row's dot (its start, 48 dp) ticks the todo
     * (`done #1`), and a tap on its words opens its page (`open #1`). A ticked row's dot opens it
     * again. A screen reader has the row's click as Open todo, and the dot's as an action on it.
     */
    @Test
    fun theDotTicksAndTheWordsOpenTheTodo() {
        val asked = Asked()
        todos.value = (1L..3L).map { Todo(it, "Todo $it", done = false, rank = it.toInt()) }
        var shown by mutableStateOf(WidgetLook.PLAIN)
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetsShown provides true, LocalWidgetLook provides shown) {
                        Box(Modifier.width(395.dp)) { OwnWidget(WidgetSource.TODOS, 192.dp, asked, feed) }
                    }
                }
            }
        }
        for (look in listOf(WidgetLook.PLAIN, WidgetLook.BOLD, WidgetLook.SPLIT, WidgetLook.SHAPE)) {
            compose.runOnIdle {
                shown = look
                asked.all.clear()
            }
            // Bold's large card has the first todo as its lead; the second is a row in every look.
            compose.waitForNode(inCard(WidgetSource.TODOS) and hasText("Todo 2"))
            tapDotAndWords("Todo 2")
            compose.runOnIdle {
                assertEquals(
                    "$look",
                    listOf("${WidgetSource.TODOS} ${OwnTaps.done(2)}", "${WidgetSource.TODOS} ${OwnTaps.open(2)}"),
                    asked.all.toList(),
                )
            }
            val row = compose.onNode(inCard(WidgetSource.TODOS) and hasText("Todo 2") and hasClickAction()).fetchSemanticsNode()
            assertEquals("$look", "open todo", row.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label)
            assertTrue("$look", row.config.getOrElseNullable(SemanticsActions.CustomActions) { null }.orEmpty().any { it.label == "mark as done" })
        }
    }

    /**
     * The dot's reach ends [MARK_REACH_DP] from the row's start: a tap just inside it ticks the todo
     * (`done #2`), and one just past it opens the todo (`open #2`). Right to left, the start is the
     * row's right edge.
     */
    @Test
    fun theDotsReachEndsAtItsEdgeBothWays() {
        val asked = Asked()
        todos.value = (1L..3L).map { Todo(it, "Todo $it", done = false, rank = it.toInt()) }
        var direction by mutableStateOf(LayoutDirection.Ltr)
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetsShown provides true, LocalLayoutDirection provides direction) {
                        Box(Modifier.width(395.dp)) { OwnWidget(WidgetSource.TODOS, 192.dp, asked, feed) }
                    }
                }
            }
        }
        for (dir in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            compose.runOnIdle {
                direction = dir
                asked.all.clear()
            }
            compose.waitForNode(inCard(WidgetSource.TODOS) and hasText("Todo 2"))
            val row = compose.onNode(inCard(WidgetSource.TODOS) and hasText("Todo 2") and hasClickAction())
            // [by] px from the row's start: from its left edge, right to left from its right one.
            fun fromStart(width: Int, by: Float) = if (dir == LayoutDirection.Rtl) width - by else by
            row.performTouchInput { click(Offset(fromStart(width, (MARK_REACH_DP - 2).dp.toPx()), centerY)) }
            row.performTouchInput { click(Offset(fromStart(width, (MARK_REACH_DP + 2).dp.toPx()), centerY)) }
            compose.runOnIdle {
                assertEquals(
                    "$dir",
                    listOf("${WidgetSource.TODOS} ${OwnTaps.done(2)}", "${WidgetSource.TODOS} ${OwnTaps.open(2)}"),
                    asked.all.toList(),
                )
            }
        }
    }

    /** In the Next look the check ticks the next todo, and a tap on its words opens its page. */
    @Test
    fun theNextLooksCheckTicksAndItsWordsOpen() {
        val asked = Asked()
        todos.value = (1L..3L).map { Todo(it, "Todo $it", done = false, rank = it.toInt()) }
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetsShown provides true, LocalWidgetLook provides WidgetLook.NEXT) {
                        Box(Modifier.width(395.dp)) { OwnWidget(WidgetSource.TODOS, 192.dp, asked, feed) }
                    }
                }
            }
        }
        compose.waitForNode(inCard(WidgetSource.TODOS) and hasTestTag(NEXT_WORDS_TAG))
        compose.onNode(inCard(WidgetSource.TODOS) and hasTestTag(NEXT_WORDS_TAG)).performClick()
        compose.runOnIdle { assertEquals(listOf("${WidgetSource.TODOS} ${OwnTaps.open(1)}"), asked.all.toList()) }
        asked.all.clear()
        compose.onNode(inCard(WidgetSource.TODOS) and hasTestTag("todo-check")).performClick()
        compose.runOnIdle { assertEquals(listOf("${WidgetSource.TODOS} ${OwnTaps.done(1)}"), asked.all.toList()) }
    }

    /** The Agenda card in [look], with its reminders and todos ([plans]) or as a card placed before them. */
    private fun showAgenda(asked: Asked, plans: () -> Boolean = { true }, look: () -> WidgetLook = { WidgetLook.PLAIN }) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                CompositionLocalProvider(
                    LocalWidgetsShown provides true,
                    LocalWidgetLook provides look(),
                    LocalShownParts provides if (plans()) setOf(WidgetParts.PLANS) else emptySet(),
                ) {
                    Box(Modifier.width(395.dp)) { OwnWidget(WidgetSource.AGENDA, 260.dp, asked, feed) }
                }
            }
        }
    }

    private fun agendaRow(text: String) = compose.onNode(inCard(WidgetSource.AGENDA) and hasText(text) and hasClickAction())

    /**
     * In each look with boxes, a tap at the start of a todo on the Agenda card ticks it and one on its
     * title opens it; a reminder opens its Edit from anywhere on its row. A ticked todo leaves, with Undo.
     */
    @Test
    fun theAgendasBoxTicksAndItsWordsOpen(): Unit = withLab(Lab.Feature.AGENDA) {
        val asked = Asked()
        val rent = Todo(1, "Pay the rent", done = false, dueDay = LocalDate.now())
        todos.value = listOf(rent)
        reminders.value = listOf(Reminder(5, System.currentTimeMillis() + 26 * 3_600_000L, "Bins"))
        agenda.value = AgendaRead(allowed = true, events = emptyList(), at = System.currentTimeMillis())
        var shown by mutableStateOf(WidgetLook.PLAIN)
        showAgenda(asked, look = { shown })
        for (look in listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.BOLD, WidgetLook.SPLIT, WidgetLook.SHAPE, WidgetLook.NOW)) {
            compose.runOnIdle {
                shown = look
                asked.all.clear()
            }
            compose.waitForNode(inCard(WidgetSource.AGENDA) and hasText("Pay the rent"))
            compose.onNode(hasTestTag(PLAN_BOX_TAG), useUnmergedTree = true).assertExists()
            val row = agendaRow("Pay the rent")
            row.performTouchInput { click(Offset(with(compose.density) { 14.dp.toPx() }, centerY)) }
            row.performTouchInput { click(Offset(width * 0.75f, centerY)) }
            compose.runOnIdle {
                assertEquals("$look", listOf("${WidgetSource.AGENDA} ${OwnTaps.done(1)}", "${WidgetSource.AGENDA} ${OwnTaps.open(1)}"), asked.all.toList())
            }
            val node = row.fetchSemanticsNode()
            assertTrue("$look", node.config.getOrElseNullable(SemanticsActions.CustomActions) { null }.orEmpty().any { it.label == "mark as done" })
            // Its box is a word for a screen reader.
            assertTrue("$look", "todo" in node.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }.orEmpty())
        }
        compose.runOnIdle {
            shown = WidgetLook.PLAIN
            asked.all.clear()
        }
        compose.waitForNode(inCard(WidgetSource.AGENDA) and hasText("Bins", substring = true))
        compose.onNode(inCard(WidgetSource.AGENDA) and hasText("Bins", substring = true) and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(listOf("${WidgetSource.AGENDA} ${OwnTaps.reminder(5)}"), asked.all.toList()) }

        // The store has the tick: the todo leaves, and Undo brings it back.
        agendaRow("Pay the rent").performTouchInput { click(Offset(with(compose.density) { 14.dp.toPx() }, centerY)) }
        compose.runOnIdle {
            asked.all.clear()
            todos.value = listOf(rent.copy(done = true))
        }
        compose.waitForNode(hasTestTag(UNDO_TAG))
        compose.onAllNodes(inCard(WidgetSource.AGENDA) and hasText("Pay the rent")).assertCountEquals(0)
        compose.onNode(hasTestTag(UNDO_TAG)).performClick()
        compose.runOnIdle { assertEquals(listOf("${WidgetSource.AGENDA} ${OwnTaps.undo(1)}"), asked.all.toList()) }
    }

    /** With Lab off a card that had them shows the calendar's events alone. */
    @Test
    fun withoutLabTheAgendaHasEventsAlone() {
        todos.value = listOf(Todo(1, "Pay the rent", done = false, dueDay = LocalDate.now()))
        reminders.value = emptyList()
        agenda.value = AgendaRead(allowed = true, events = emptyList(), at = System.currentTimeMillis())
        showAgenda(Asked())
        compose.waitForNode(inCard(WidgetSource.AGENDA) and hasText("No events in the next", substring = true))
        compose.onAllNodes(inCard(WidgetSource.AGENDA) and hasText("Pay the rent")).assertCountEquals(0)
    }

    /**
     * A card placed before reminders and todos could join shows events alone. Without calendar access,
     * a card with them has them over one row that asks; with none it is the ask, as before.
     */
    @Test
    fun theAgendaIsAsItWasUntilPlansAreOnAndAsksInOneRow(): Unit = withLab(Lab.Feature.AGENDA) {
        val asked = Asked()
        todos.value = listOf(Todo(1, "Pay the rent", done = false, dueDay = LocalDate.now()))
        reminders.value = emptyList()
        agenda.value = AgendaRead(allowed = true, events = emptyList(), at = System.currentTimeMillis())
        var plans by mutableStateOf(false)
        showAgenda(asked, plans = { plans })
        compose.waitForNode(inCard(WidgetSource.AGENDA) and hasText("No events in the next", substring = true))
        compose.onAllNodes(inCard(WidgetSource.AGENDA) and hasText("Pay the rent")).assertCountEquals(0)

        compose.runOnIdle {
            plans = true
            agenda.value = AgendaRead(allowed = false, events = emptyList(), at = System.currentTimeMillis())
        }
        compose.waitForNode(inCard(WidgetSource.AGENDA) and hasText("Pay the rent"))
        agendaRow(OwnCards.ALLOW_CALENDAR).performClick()
        compose.runOnIdle { assertEquals(listOf("${WidgetSource.AGENDA} ${OwnTaps.ALLOW}"), asked.all.toList()) }
        compose.onNode(inCard(WidgetSource.AGENDA) and hasClickLabel("open the agenda")).assertExists()

        compose.runOnIdle { todos.value = emptyList() }
        // The card's own tap asks now, with no agenda to open.
        compose.waitUntil(5_000) {
            compose.onAllNodes(inCard(WidgetSource.AGENDA) and hasClickLabel("open the agenda")).fetchSemanticsNodes().isEmpty()
        }
        compose.onNode(inCard(WidgetSource.AGENDA) and hasClickLabel("allow calendar access")).assertExists()
    }

    /** With buttons, the Shortcuts card takes no tap of its own; empty, a tap on it opens the editor. */
    @Test
    fun theSpaceBetweenShortcutsDoesNothing() {
        val asked = Asked()
        shortcuts.value =
            listOf(Shortcut("torch", "torch", "torch"), Shortcut("dnd", "dnd", "moon"))
        show(WidgetSource.SHORTCUTS, asked)
        compose.waitForNode(
            inCard(WidgetSource.SHORTCUTS) and (hasText("torch") or hasContentDescription(
                "torch"
            ))
        )
        compose.onAllNodes(inCard(WidgetSource.SHORTCUTS) and hasClickLabel("edit shortcuts"))
            .assertCountEquals(0)
        compose.onAllNodes(inCard(WidgetSource.SHORTCUTS) and longPressOnly).onFirst()
            .performSemanticsAction(SemanticsActions.OnLongClick)
        compose.runOnIdle { assertEquals(listOf("arrange"), asked.all.toList()) }

        compose.runOnIdle { shortcuts.value = emptyList() }
        compose.waitForNode(inCard(WidgetSource.SHORTCUTS) and hasClickLabel("edit shortcuts"))
        compose.onNode(inCard(WidgetSource.SHORTCUTS) and hasClickLabel("edit shortcuts"))
            .performClick()
        compose.runOnIdle {
            assertTrue(
                asked.all.toString(),
                "${WidgetSource.SHORTCUTS} ${OwnTaps.EDIT}" in asked.all
            )
        }
    }
}
