// LAST_UPDATED: [2026-12-21 Mon 11:12]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.launch

/**
 * Kolahal's own widgets, placed as the picker places them and drawn as the widgets page draws
 * them, with the real view model behind them. No script runs for these cards.
 */
@RunWith(AndroidJUnit4::class)
class OwnWidgetsTest {
    @get:Rule(order = 0)
    val vms = TestViewModels()
    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val host = WidgetHost.get(context)
    private val todos = TodoStore.get(context)

    /** The widgets that were on the page before the test. Any other is the test's, and goes after it. */
    private val hadKeys = host.widgets.value.map { it.key }.toSet()

    /** The todos that were open before the test. They are set aside while it runs, so the card has room for the test's own. */
    private val wereOpen = todos.open().map { it.id }
    private val mine = mutableListOf<Long>()

    @Before
    fun setUp() = wereOpen.forEach { todos.setDone(it, true) }

    @After
    fun tearDown() {
        mine.forEach { todos.remove(it) }
        wereOpen.forEach { todos.setDone(it, false) }
        host.widgets.value.filter { it.key !in hadKeys }.forEach { host.remove(it.key) }
        host.settle()
        // The app writes the placed list a moment later, and a test run's process ends before that.
        Stores.WIDGETS.open(context).edit().commit()
        while (host.takeMessage() != null) Unit
    }

    private fun todo(text: String): Long = todos.add(text).also { mine += it }

    private fun isDone(id: Long): Boolean = todos.all().first { it.id == id }.done

    /** A Todos row: a button that says what a tap does, with no checkbox's state. */
    private val isTodoRow =
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and
                SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState)

    /** A row that says it is done: a todo ticked a moment ago, struck through until it leaves. */
    private val saysDone = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "done")

    /** How [text]'s words are drawn on the card: struck through or not. */
    private fun struck(inCard: SemanticsMatcher, text: String): Boolean {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(inCard and hasText(text), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().layoutInput.style.textDecoration == TextDecoration.LineThrough
    }

    /**
     * The Todos card lists the open todos, each with a dot and no checkbox, and follows the list. A
     * tap on a row's dot marks its todo done: the row is struck through at once, and leaves a moment
     * later. Undo, on the card for a few seconds, brings it back. A tap on a todo's words ticks
     * nothing: it opens the Todo window on that todo's page.
     */
    @Test
    fun aTapOnATodosDotMarksItDone() {
        val vm = vms.terminal(context.applicationContext as Application)
        assertTrue(
            "Todos was on the widgets page before the test",
            host.placeBuiltin("todos", WidgetSize.S4X2)
        )
        val source = WidgetSource.BUILTIN + "todos"
        val placed = host.widgets.value.single { it.source == source }
        // A text no other todo has.
        val stamp = System.nanoTime()
        val milk = "Buy milk $stamp"
        val milkId = todo(milk)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalWidgetsShown provides true) {
                    Box(Modifier.width(360.dp)) {
                        SourceWidget(
                            placed,
                            320.dp,
                            vm.widgetActions,
                            vm.widgetFeed
                        )
                    }
                }
            }
        }
        val inCard = hasAnyAncestor(hasTestTag("widget:$source"))
        val row = inCard and hasText(milk)
        compose.waitForNode(row and isTodoRow and hasClickLabel("open todo"))
        // A dot at its start, and no checkbox anywhere on the card.
        compose.onAllNodes(inCard and hasTestTag(ROW_DOT_TAG), useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodes(inCard and SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
            .assertCountEquals(0)
        assertFalse(struck(inCard, milk))

        // A todo added while the card shows: the card follows the list, with no run and no tap.
        val mum = "Call mum $stamp"
        val mumId = todo(mum)
        compose.waitForNode(inCard and hasText(mum) and isTodoRow)

        // The words: the window opens on the todo's page, and nothing is ticked.
        val opened = java.util.concurrent.CopyOnWriteArrayList<UiEvent>()
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { vm.events.collect { opened += it } }
        compose.onNode(row and hasClickAction()).performClick()
        compose.waitFor("the words didn't open the todo") { UiEvent.OpenWindow(GuiWindow.TODO, todo = milkId) in opened }
        watch.cancel()
        assertFalse("a tap on the words ticked the todo", isDone(milkId))

        // The dot, at the row's start.
        compose.onNode(row and hasClickAction()).performTouchInput { click(Offset(with(compose.density) { 14.dp.toPx() }, centerY)) }
        waitUntil("the tap on the dot didn't mark the todo done") { isDone(milkId) }
        // At once: struck through and said done, in its place, and Undo on the card.
        compose.waitForNode(row and saysDone and hasClickLabel("open todo"))
        assertTrue("the ticked todo isn't struck through", struck(inCard, milk))
        compose.onNode(inCard and hasTestTag(UNDO_TAG) and hasClickLabel("mark as not done")).assertExists()
        assertFalse(isDone(mumId))

        // A moment later it leaves the card; Undo stays a little longer.
        compose.waitFor("the ticked row didn't leave the card", 10_000) {
            compose.onAllNodes(row).fetchSemanticsNodes().isEmpty()
        }
        compose.onNode(inCard and hasText(mum)).assertExists()
        compose.onNode(inCard and hasTestTag(UNDO_TAG)).performClick()
        waitUntil("Undo didn't open the todo again") { !isDone(milkId) }
        compose.waitForNode(row and isTodoRow and hasClickLabel("open todo"))
        assertFalse(struck(inCard, milk))
        // Back where it was: before the one added after it.
        val tops = listOf(milk, mum).map { text ->
            compose.onNode(inCard and hasText(text)).fetchSemanticsNode().boundsInRoot.top
        }
        assertTrue("the todo didn't come back in its place: $tops", tops[0] < tops[1])
        compose.waitFor("Undo didn't leave the card", 10_000) {
            compose.onAllNodes(inCard and hasTestTag(UNDO_TAG), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
    }
}
