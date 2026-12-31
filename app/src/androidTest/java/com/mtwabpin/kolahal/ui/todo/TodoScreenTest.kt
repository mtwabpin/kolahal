// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.TableRows
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoSort
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.storageFull
import com.mtwabpin.kolahal.terminal.TodoActions
import com.mtwabpin.kolahal.terminal.TodoViewModel
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.schemeFrom
import com.mtwabpin.kolahal.gone
import com.mtwabpin.kolahal.holdsFor
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/**
 * Todo (`gui todo`): adding with Enter or Add, a long todo that wraps, the checkbox that ticks and unticks, its reach up to
 * where the text begins (right to left too), a tap on a row that opens it,
 * the folded Done group, Pin to top, a screen reader's Move down, Reorder (the handles and the drag only in
 * it, Done and Back leave it), Set date…, Sort by due date, Delete with Undo, Delete finished with Undo,
 * Undo of a tick, an untick and a date cleared, one snackbar at a time, the search in the composer,
 * the composer as one container with Add off while empty, tags typed as `#tag` and the tag filter,
 * and the list following a write made elsewhere. A todo's page: Back to the list, saving as you go with
 * Undo on leaving, emptied text, Mark done, Delete, changes made elsewhere, its tags, and the window
 * opened on a todo. Todos of the test hold [MARK].
 */
@RunWith(AndroidJUnit4::class)
class TodoScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val store = TodoStore.get(app)
    private val reminders = ReminderStore.get(app)
    private val logs = LogRepository.get(app)
    private var logStart = 0L
    private var sortBefore = TodoSort.CUSTOM
    private var tagBefore: String? = null

    /** The emulator's own todos, set aside during a test. */
    private var others = emptyList<TodoStore.Kept>()
    private lateinit var vm: TodoViewModel

    @Before
    fun setUp() {
        logStart = logs.maxId()
        sortBefore = store.sort()
        store.setSort(TodoSort.CUSTOM)
        tagBefore = store.tag()
        store.setTag(null)
        clean()
        // Other todos count too: for Reorder, which needs two to move, and among the handles.
        others = store.all().mapNotNull { store.take(it.id) }
    }

    @After
    fun tearDown() {
        clean()
        store.restore(others)
        store.setSort(sortBefore)
        store.setTag(tagBefore)
        logs.recent(200).filter { it.id > logStart }.forEach { logs.delete(it.id) }
    }

    private fun clean() {
        store.all().filter { MARK in it.text }.forEach { store.remove(it.id) }
        reminders.all().filter { MARK in it.text }.forEach {
            ReminderScheduler.cancel(app, it.id)
            reminders.remove(it.id)
        }
    }

    private fun mine() = store.all().filter { MARK in it.text }

    /** The Todo page; with [rtl], laid out right to left, as in Arabic or Hebrew. */
    private fun show(rtl: Boolean = false) {
        vm = vms.todo(app)
        compose.setContent {
            val direction = if (rtl) LayoutDirection.Rtl else LocalLayoutDirection.current
            CompositionLocalProvider(LocalLayoutDirection provides direction) { TodoScreen(vm, onClose = {}) }
        }
    }

    /** Taps the checkbox of todo [id]. */
    private fun tick(id: Long) {
        compose.onNodeWithTag("todo-check-$id").performScrollTo().performClick()
    }

    /** Taps the row that shows [text], away from its checkbox: it opens the todo. */
    private fun openTodo(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
    }

    /** Runs the screen reader's [label] on the row of todo [id] (Move up, Move down). */
    private fun rowAction(id: Long, label: String) {
        val node = compose.onNodeWithTag("todo-$id").fetchSemanticsNode()
        val action = node.config.getOrElseNullable(SemanticsActions.CustomActions) { null }?.firstOrNull { it.label == label }
        assertTrue("$label on the row of $id", action != null)
        compose.runOnIdle { action!!.action() }
    }

    /** Holds the row that shows [text] and picks [item] in its menu. */
    private fun rowMenu(text: String, item: String) {
        compose.onNodeWithText(text).performTouchInput { longClick() }
        compose.waitForText(item)
        compose.onNodeWithText(item).performClick()
    }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    /** Opens the folded Done group. */
    private fun openDone() {
        compose.waitFor("the Done group") {
            compose.onAllNodes(hasTestTag("todo-done-head")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("todo-done-head").performScrollTo().performClick()
    }

    @Test
    fun enterAddsAnItemAndKeepsTheFieldForTheNext() {
        show()
        compose.waitForText("Add a todo")
        val field = compose.onNodeWithTag("todo-add")
        field.performClick()
        field.performTextInput("$MARK milk")
        field.performImeAction()
        waitUntil("the first is added") { mine().map { it.text } == listOf("$MARK milk") }
        compose.waitForText("$MARK milk")
        // The field is empty again and keeps the focus, so the keyboard stays up for the next one.
        field.assertIsFocused()
        field.performTextInput("$MARK bread")
        field.performImeAction()
        waitUntil("the second is added") { mine().map { it.text } == listOf("$MARK milk", "$MARK bread") }
        compose.waitForText("$MARK bread")
        assertEquals(listOf(false, false), mine().map { it.done })
    }

    /** A todo that can't be stored (the phone's storage is full): the page says so, and the words come back to the field. */
    @Test
    fun aTodoThatCantBeStoredComesBackToTheField() {
        show()
        compose.waitForText("Add a todo")
        val field = compose.onNodeWithTag("todo-add")
        field.performClick()
        storageFull(app, "todos", MARK) {
            field.performTextInput("$MARK milk #errands")
            field.performImeAction()
            compose.waitForText("Couldn't save the todo\nThe phone's storage is full")
            compose.waitForText("$MARK milk #errands")
            assertTrue(mine().isEmpty())
        }
        field.performImeAction()
        waitUntil("it is added") { mine().map { it.text } == listOf("$MARK milk") }
    }

    /**
     * The add field is docked at the bottom, under the list, with Add at its end; after Enter it is
     * still there, under the new item, and keeps the focus.
     */
    @Test
    fun theAddFieldIsAtTheBottomUnderTheList() {
        store.add("$MARK first")
        show()
        compose.waitForText("$MARK first")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val field = compose.onNodeWithTag("todo-add")
        fun box() = field.fetchSemanticsNode().boundsInRoot
        val first = compose.onNodeWithText("$MARK first").fetchSemanticsNode().boundsInRoot
        assertTrue("the field is at ${box().top}, the first row ends at ${first.bottom}", box().top >= first.bottom)
        assertTrue("the field ends at ${box().bottom} of ${root.bottom}", box().bottom > root.bottom * 3 / 4)
        val add = compose.onNodeWithTag("todo-add-button").fetchSemanticsNode().boundsInRoot
        assertTrue("Add is at ${add.left}, the field ends at ${box().right}", add.left >= box().right)
        assertTrue("Add isn't beside the field", add.center.y in box().top..box().bottom)

        field.performClick()
        field.performTextInput("$MARK second")
        field.performImeAction()
        compose.waitForText("$MARK second")
        field.assertIsFocused()
        // A keyboard may have lifted the field: it stays under the rows, right on the keyboard.
        val second = compose.onNodeWithText("$MARK second").fetchSemanticsNode().boundsInRoot
        assertTrue("the field is at ${box().top}, the new row ends at ${second.bottom}", box().top >= second.bottom)
    }

    /**
     * A long todo wraps in the field as it is typed and on its row; a line break in it is a space,
     * as a todo is one paragraph. The Add button adds it, as Enter does.
     */
    @Test
    fun aLongTodoWrapsAndAddAddsIt() {
        store.add("$MARK short")
        show()
        compose.waitForText("$MARK short")
        val field = compose.onNodeWithTag("todo-add")
        val oneLine = field.fetchSemanticsNode().boundsInRoot.height
        val long = "$MARK renew the passport before the trip, with two photos, the old passport and the form filled in"
        field.performClick()
        field.performTextInput(long.replaceFirst(", with", ",\nwith"))
        compose.waitFor("the field grows") { field.fetchSemanticsNode().boundsInRoot.height > oneLine * 1.3f }
        compose.onNodeWithTag("todo-add-button").performClick()
        waitUntil("the long one is added") { mine().any { it.text == long } }
        compose.waitForText(long)
        val short = compose.onNodeWithText("$MARK short", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
        val wrapped = compose.onNodeWithText(long, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.height
        assertTrue("the long todo is $wrapped high, a short one $short", wrapped > short * 1.5f)
    }

    /**
     * The checkbox ticks a todo, and it goes to the folded Done group; the checkbox there unticks it.
     * It is its own item for a screen reader, named by the todo, at the row's start; a tap in the row's
     * padding beside it is its too, and opens nothing.
     */
    @Test
    fun theCheckboxTicksAndUnticks() {
        val id = store.add("$MARK call the plumber")
        show()
        compose.waitForText("$MARK call the plumber")
        compose.onNodeWithContentDescription("Mark $MARK call the plumber done").assertExists()
        val box = compose.onNodeWithTag("todo-check-$id").fetchSemanticsNode().boundsInRoot
        val row = compose.onNodeWithTag("todo-$id").fetchSemanticsNode().boundsInRoot
        assertTrue("the checkbox isn't at the row's start", box.left - row.left < row.width / 4)
        // The row's padding left of the box is the box's: Material counts it in the box's reach.
        compose.onNodeWithTag("todo-$id").performTouchInput { click(Offset(6.dp.toPx(), centerY)) }
        waitUntil("ticked") { store.all().single { it.id == id }.done }
        assertTrue("the tap opened the todo", compose.onAllNodes(hasTestTag(TodoPageTags.PAGE)).fetchSemanticsNodes().isEmpty())
        compose.waitFor("it goes under the fold") { compose.gone("$MARK call the plumber") }
        openDone()
        compose.waitForText("$MARK call the plumber")
        compose.onNodeWithContentDescription("Mark $MARK call the plumber not done").assertExists()
        tick(id)
        waitUntil("unticked") { !store.all().single { it.id == id }.done }
    }

    /**
     * The checkbox's reach ends where the todo's text begins (CHECK_REACH): a tap just before the text
     * ticks the todo, and one just inside the text opens it.
     */
    @Test
    fun theCheckboxsReachEndsWhereTheTextBegins() = reachEndsAtTheText(rtl = false)

    /** Right to left, the checkbox and its reach are at the row's right edge, up to where the text begins. */
    @Test
    fun rightToLeftTheCheckboxsReachEndsWhereTheTextBegins() = reachEndsAtTheText(rtl = true)

    private fun reachEndsAtTheText(rtl: Boolean) {
        val ticked = store.add("$MARK tick me")
        val opened = store.add("$MARK open me")
        show(rtl)
        compose.waitForText("$MARK open me")
        // Where todo [id]'s text begins, from its row's left edge: the text's left edge, right to left its right one.
        fun textStart(id: Long, text: String): Float {
            val row = compose.onNodeWithTag("todo-$id").fetchSemanticsNode().boundsInRoot
            val words = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            return (if (rtl) words.right else words.left) - row.left
        }
        val two = with(compose.density) { 2.dp.toPx() }
        // Toward the row's start: left, right to left to the right.
        val towardStart = if (rtl) two else -two

        val before = textStart(ticked, "$MARK tick me") + towardStart
        compose.onNodeWithTag("todo-$ticked").performTouchInput { click(Offset(before, centerY)) }
        waitUntil("a tap just before the text didn't tick it") { store.byId(ticked)?.done == true }
        assertTrue("a tap just before the text opened the todo", compose.onAllNodes(hasTestTag(TodoPageTags.PAGE)).fetchSemanticsNodes().isEmpty())
        compose.waitFor("it goes under the fold") { compose.gone("$MARK tick me") }

        val inside = textStart(opened, "$MARK open me") - towardStart
        compose.onNodeWithTag("todo-$opened").performTouchInput { click(Offset(inside, centerY)) }
        onPage()
        compose.onNodeWithTag(TodoPageTags.TEXT).assertTextContains("$MARK open me")
        assertTrue("a tap on the text ticked it", store.byId(opened)?.done == false)
    }

    /** A tap on a row, away from its checkbox, opens the todo and ticks nothing; a finished one's too. */
    @Test
    fun aTapOnARowOpensItAndTicksNothing() {
        val id = store.add("$MARK water the plants")
        val done = store.add("$MARK done already")
        store.setDone(done, true)
        show()
        compose.waitForText("$MARK water the plants")
        openTodo("$MARK water the plants")
        onPage()
        compose.onNodeWithTag(TodoPageTags.TEXT).assertTextContains("$MARK water the plants")
        stays("a tap on the row ticked it") { !store.all().single { it.id == id }.done }
        back()
        onList()
        openDone()
        compose.waitForText("$MARK done already")
        openTodo("$MARK done already")
        onPage()
        stays("a tap on the row unticked it") { store.all().single { it.id == done }.done }
    }

    /** The menu has Pin to top, Set date… and Delete: no Edit, no Move up or Move down. */
    @Test
    fun theMenuHasNoEditAndNoMoves() {
        store.add("$MARK a")
        store.add("$MARK b")
        show()
        compose.waitForText("$MARK b")
        compose.onNodeWithText("$MARK a").performTouchInput { longClick() }
        compose.waitForText("Pin to top")
        compose.onNodeWithText("Set date…").assertExists()
        compose.onNodeWithText("Delete").assertExists()
        listOf("Edit", "Move up", "Move down").forEach { assertTrue("the menu has $it", compose.gone(it)) }
    }

    /** Pin to top puts a todo first, with a pin and no handle; Unpin puts it back in its place. */
    @Test
    fun pinAndUnpin() {
        store.add("$MARK first")
        val id = store.add("$MARK second")
        show()
        compose.waitForText("$MARK second")
        assertTrue(top("$MARK first") < top("$MARK second"))
        rowMenu("$MARK second", "Pin to top")
        waitUntil("pinned") { store.all().single { it.id == id }.pinned }
        compose.waitFor("the pin") {
            compose.onAllNodes(hasTestTag("todo-pinned-$id"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitFor("first in the list") { top("$MARK second") < top("$MARK first") }
        assertTrue(compose.onAllNodes(hasTestTag("drag-todo-$id"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        rowMenu("$MARK second", "Unpin")
        waitUntil("unpinned") { !store.all().single { it.id == id }.pinned }
        compose.waitFor("back in its place") { top("$MARK first") < top("$MARK second") }
    }

    /** A screen reader's Move down, on a row, moves it one place down in your order, outside Reorder too. */
    @Test
    fun moveDownMovesATodo() {
        val a = store.add("$MARK a")
        val b = store.add("$MARK b")
        show()
        compose.waitForText("$MARK b")
        rowAction(a, "Move down")
        waitUntil("moved") { mine().map { it.id } == listOf(b, a) }
        compose.waitFor("shown moved") { top("$MARK b") < top("$MARK a") }
    }

    private fun handles() = compose.onAllNodes(
        SemanticsMatcher("a handle") { it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith("drag-todo-") == true },
        useUnmergedTree = true,
    ).fetchSemanticsNodes().size

    /** Drags on the list from the end of todo [from]'s row to the middle of [to]'s row and a little past it. */
    private fun dragFromRowEnd(from: Long, to: Long) {
        val list = compose.onNodeWithTag("todo-list").fetchSemanticsNode().boundsInRoot
        val start = compose.onNodeWithTag("todo-$from").fetchSemanticsNode().boundsInRoot
        val end = compose.onNodeWithTag("todo-$to").fetchSemanticsNode().boundsInRoot
        val x = start.right - list.left - with(compose.density) { 24.dp.toPx() }
        compose.onNodeWithTag("todo-list").performTouchInput {
            down(Offset(x, start.center.y - list.top))
            val steps = 20
            val by = (end.bottom - start.center.y) / steps
            repeat(steps) {
                advanceEventTime(16)
                moveBy(Offset(0f, by))
            }
            up()
        }
    }

    /**
     * The handles are hidden at first. Reorder, in the menu, shows them on the open todos that
     * aren't pinned, hides the composer and makes Done the title row's one action; a row tap then
     * opens nothing and its checkbox ticks nothing. Done leaves it: the handles go, the composer comes back.
     */
    @Test
    fun reorderShowsTheHandlesOnlyInItsMode() {
        val a = store.add("$MARK a")
        store.add("$MARK b")
        val pinned = store.add("$MARK pinned", pinned = true)
        show()
        compose.waitForText("$MARK b")
        assertEquals(0, handles())
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Reorder")
        compose.onNodeWithTag("todo-reorder").performClick()
        compose.waitFor("the handles") { handles() == 2 }
        assertTrue("a pinned todo has a handle", compose.onAllNodes(hasTestTag("drag-todo-$pinned"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        compose.waitFor("the composer goes") { compose.onAllNodes(hasTestTag("todo-add")).fetchSemanticsNodes().isEmpty() }
        assertTrue("the title isn't Reorder", !compose.gone("Reorder"))
        assertTrue("Search is still in the title row", compose.onAllNodes(hasContentDescription("Search todos")).fetchSemanticsNodes().isEmpty())
        openTodo("$MARK a")
        compose.onNodeWithTag("todo-check-$a", useUnmergedTree = true).performClick()
        holdsFor {
            assertTrue("a row tap opened the todo", compose.onAllNodes(hasTestTag(TodoPageTags.PAGE)).fetchSemanticsNodes().isEmpty())
            assertTrue("the checkbox ticked it", !store.all().single { it.id == a }.done)
        }
        compose.onNodeWithTag("todo-reorder-done").performClick()
        compose.waitFor("the handles go") { handles() == 0 }
        compose.waitForText("Add a todo")
    }

    /** Back leaves Reorder, as Done does, and the window stays. */
    @Test
    fun backLeavesReorder() {
        store.add("$MARK a")
        store.add("$MARK b")
        var closed = false
        vm = vms.todo(app)
        compose.setContent { TodoScreen(vm, onClose = { closed = true }) }
        compose.waitForText("$MARK b")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithTag("todo-reorder").performClick()
        compose.waitFor("the handles") { handles() == 2 }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitFor("the handles go") { handles() == 0 }
        assertTrue("Back closed the window", !closed)
    }

    /** A drag from a row's end moves nothing outside Reorder; in Reorder a drag on the handle moves the todo. */
    @Test
    fun aDragMovesATodoOnlyInReorder() {
        val a = store.add("$MARK a")
        val b = store.add("$MARK b")
        show()
        compose.waitForText("$MARK b")
        dragFromRowEnd(a, b)
        compose.waitForIdle()
        stays("a drag outside Reorder moved it") { mine().map { it.id } == listOf(a, b) }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithTag("todo-reorder").performClick()
        compose.waitFor("the handles") { handles() == 2 }
        dragFromRowEnd(a, b)
        waitUntil("moved") { mine().map { it.id } == listOf(b, a) }
    }

    /** A new order that can't be stored (the phone's storage is full): the page says so, and the list goes back to the order it had. */
    @Test
    fun anOrderThatCantBeStoredGoesBack() {
        val a = store.add("$MARK a")
        val b = store.add("$MARK b")
        show()
        compose.waitForText("$MARK b")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithTag("todo-reorder").performClick()
        compose.waitFor("the handles") { handles() == 2 }
        storageFull(app, "todos", MARK) {
            dragFromRowEnd(a, b)
            compose.waitForText("Couldn't save the change\nThe phone's storage is full")
            compose.waitFor("shown in the old order") { top("$MARK a") < top("$MARK b") }
            assertEquals(listOf(a, b), mine().map { it.id })
        }
        // The next drag is stored.
        dragFromRowEnd(a, b)
        waitUntil("moved") { mine().map { it.id } == listOf(b, a) }
    }

    /**
     * In Reorder, a todo held near the bottom of the list scrolls it
     * ([com.mtwabpin.kolahal.ui.DragEdgeScroll]), so the todo goes past the rows that were on screen.
     * The clock is moved by hand while the todo is held: the scroll runs a frame at a time.
     */
    @Test
    fun aTodoHeldAtTheEdgeGoesPastTheRowsOnScreen() {
        val ids = (1..30).map { store.add("$MARK row $it") }
        show()
        compose.waitForText("$MARK row 1")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithTag("todo-reorder").performClick()
        compose.waitFor("the handles") { handles() > 0 }
        val onScreen = ids.filter { compose.onAllNodes(hasTestTag("todo-$it")).fetchSemanticsNodes().isNotEmpty() }
        val first = ids.first()
        val list = compose.onNodeWithTag("todo-list").fetchSemanticsNode().boundsInRoot
        val start = compose.onNodeWithTag("todo-$first").fetchSemanticsNode().boundsInRoot
        val x = start.right - list.left - with(compose.density) { 24.dp.toPx() }
        val from = start.center.y - list.top
        // Held 20 dp above the list's bottom edge.
        val edge = list.height - with(compose.density) { 20.dp.toPx() }
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("todo-list").performTouchInput {
                down(Offset(x, from))
                val steps = 20
                repeat(steps) {
                    advanceEventTime(16)
                    moveBy(Offset(0f, (edge - from) / steps))
                }
            }
            repeat(90) { i ->
                compose.mainClock.advanceTimeByFrame()
                compose.onNodeWithTag("todo-list").performTouchInput {
                    advanceEventTime(16)
                    moveBy(Offset(0f, if (i % 2 == 0) 1f else -1f))
                }
            }
            compose.onNodeWithTag("todo-list").performTouchInput { up() }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        waitUntil("it went past the rows on screen") { mine().map { it.id }.indexOf(first) > ids.indexOf(onScreen.last()) }
    }

    /** Reorder isn't in the menu while the list can't be dragged: by due date, or with one todo to move. */
    @Test
    fun reorderIsLeftOutWhenNothingCanBeDragged() {
        store.add("$MARK only")
        show()
        compose.waitForText("$MARK only")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Delete finished")
        assertTrue("Reorder with one todo", compose.gone("Reorder"))
    }

    /** Set date… opens the calendar; a day and OK give the todo that day, and its row the chip. */
    @Test
    fun setDateFromTheMenu() {
        val id = store.add("$MARK pay rent")
        show()
        compose.waitForText("$MARK pay rent")
        rowMenu("$MARK pay rent", "Set date…")
        compose.waitForText("Due date")
        // Today's day in the calendar says so first.
        compose.onNode(hasText("Today, ", substring = true) and hasClickAction()).performClick()
        compose.onNodeWithTag("todo-day-ok").performClick()
        waitUntil("dated") { store.all().single { it.id == id }.dueDay == LocalDate.now() }
        compose.waitFor("the chip") {
            compose.onAllNodes(hasTestTag("todo-due-$id"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Sort, By due date: the dated todos come first, the soonest first; Custom puts your order back. */
    @Test
    fun sortByDueDate() {
        val today = LocalDate.now()
        store.add("$MARK plain")
        store.add("$MARK later", dueDay = today.plusDays(5))
        store.add("$MARK soon", dueDay = today.plusDays(1))
        show()
        compose.waitForText("$MARK soon")
        assertTrue(top("$MARK plain") < top("$MARK soon"))
        compose.onNodeWithContentDescription("Sort").performClick()
        compose.onNodeWithTag("todo-sort-due").performClick()
        waitUntil("sorted") { store.sort() == TodoSort.DUE }
        compose.waitFor("the soonest first") { top("$MARK soon") < top("$MARK later") && top("$MARK later") < top("$MARK plain") }
        // No handles: a drag needs your order.
        assertTrue(compose.onAllNodes(hasTestTag("drag-todo-${mine().first().id}"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithContentDescription("Sort").performClick()
        compose.onNodeWithTag("todo-sort-custom").performClick()
        waitUntil("your order") { store.sort() == TodoSort.CUSTOM }
        compose.waitFor("your order shown") { top("$MARK plain") < top("$MARK later") && top("$MARK later") < top("$MARK soon") }
    }

    @Test
    fun deleteRemovesTheItemAndUndoPutsItBack() {
        store.add("$MARK first")
        val id = store.add("$MARK to delete")
        store.add("$MARK last")
        val before = mine()
        show()
        compose.waitForText("$MARK to delete")
        rowMenu("$MARK to delete", "Delete")
        waitUntil("deleted") { store.all().none { it.id == id } }
        compose.waitFor("the row goes") { compose.gone("$MARK to delete") }
        compose.waitForText("Deleted todo")
        compose.onNodeWithText("Undo").performClick()
        // Back with its id, in its place.
        waitUntil("back after Undo") { mine() == before }
        compose.waitForText("$MARK to delete")
    }

    @Test
    fun deleteFinishedRemovesTheTickedOnesWithUndo() {
        // Delete finished takes every finished todo: the phone's own are set aside meanwhile, and put
        // back whatever happens.
        val others = TableRows.take(Db.get(app).writableDatabase, "todos", "done = 1")
        others.rows.forEach { store.remove(it.getAsLong("id")) }
        try {
            val open = store.add("$MARK still open")
            val done = store.add("$MARK finished")
            store.setDone(done, true)
            val before = mine()
            show()
            compose.waitForText("$MARK still open")
            openDone()
            compose.waitForText("$MARK finished")
            compose.onNodeWithContentDescription("More options").performClick()
            compose.waitForText("Delete finished")
            compose.onNodeWithText("Delete finished").performClick()
            waitUntil("the finished one is deleted") { mine().map { it.id } == listOf(open) }
            compose.waitFor("its row goes") { compose.gone("$MARK finished") }
            compose.onNodeWithText("$MARK still open").assertExists()
            compose.waitForText("finished todo", substring = true)
            compose.onNodeWithText("Undo").performClick()
            waitUntil("back after Undo") { mine() == before }
            compose.waitForText("$MARK finished")
        } finally {
            others.putBack()
        }
    }

    private fun alarmOf(text: String) = reminders.all().singleOrNull { it.text == text }?.at

    /**
     * A tick says Marked done, with Undo: the todo is back open in its place, pinned, with its tags,
     * description, date and time, and its reminder at the same time. The snackbar is a live region,
     * so TalkBack reads it, and Undo is a button. A tick is not a line in the log.
     */
    @Test
    fun aTickShowsUndoWhichPutsItBackAsItWas() {
        val day = LocalDate.now().plusDays(2)
        val text = "$MARK pay the bill"
        store.add("$MARK first", pinned = true)
        val id = store.add(
            text,
            description = "Online",
            dueDay = day,
            dueTime = LocalTime.of(10, 0),
            remind = true,
            pinned = true,
            tags = listOf("tdtesthome"),
        )
        store.add("$MARK last", pinned = true)
        val before = mine()
        val alarm = alarmOf(text)!!
        show()
        compose.waitForText(text)
        tick(id)
        waitUntil("ticked") { store.all().single { it.id == id }.done }
        waitUntil("its reminder canceled") { alarmOf(text) == null }
        compose.waitForText("Marked done")
        compose.onNode(
            hasAnyDescendant(hasText("Marked done")) and SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite),
            useUnmergedTree = true,
        ).assertExists()
        compose.onNode(hasText("Undo") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()
        waitUntil("back after Undo") { mine() == before }
        waitUntil("its reminder again, at its time") { alarmOf(text) == alarm }
        compose.waitForText(text)
        assertTrue(logs.recent(200).none { it.id > logStart && it.text == "Marked done" })
    }

    /** An untick says Marked not done, with Undo: the todo goes back among the done ones, where it was. */
    @Test
    fun anUntickShowsUndoWhichPutsItBackAmongTheDone() {
        val first = store.add("$MARK done first")
        store.setDone(first, true)
        Thread.sleep(5)
        val last = store.add("$MARK done last")
        store.setDone(last, true)
        val before = mine()
        show()
        compose.waitForText("Done · ", substring = true)
        openDone()
        compose.waitForText("$MARK done first")
        tick(first)
        waitUntil("unticked") { !store.all().single { it.id == first }.done }
        compose.waitForText("Marked not done")
        compose.onNodeWithText("Undo").performClick()
        // Done again at the time it was done: still after the one done since.
        waitUntil("back where it was") { mine() == before }
    }

    /** Clear in Set date… says Removed date, with Undo: the date, its time and its reminder are back. */
    @Test
    fun clearingTheDateShowsUndo() {
        val day = LocalDate.now().plusDays(2)
        val text = "$MARK pay rent"
        val id = store.add(text, dueDay = day, dueTime = LocalTime.of(10, 0), remind = true)
        val before = mine()
        val alarm = alarmOf(text)!!
        show()
        compose.waitForText(text)
        rowMenu(text, "Set date…")
        compose.waitForText("Due date")
        compose.onNode(hasText("Clear") and hasClickAction()).performClick()
        waitUntil("no date") { store.all().single { it.id == id }.dueDay == null }
        waitUntil("its reminder canceled") { alarmOf(text) == null }
        compose.waitForText("Removed date")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { mine() == before }
        waitUntil("its reminder again, at its time") { alarmOf(text) == alarm }
    }

    /** One snackbar at a time: a delete after a tick replaces its notice, and Undo then takes back only the delete. */
    @Test
    fun aNewNoticeTakesTheLastOnesUndoAway() {
        val ticked = store.add("$MARK ticked")
        val deleted = store.add("$MARK deleted")
        show()
        compose.waitForText("$MARK ticked")
        tick(ticked)
        waitUntil("ticked") { store.all().single { it.id == ticked }.done }
        compose.waitForText("Marked done")
        rowMenu("$MARK deleted", "Delete")
        waitUntil("deleted") { store.all().none { it.id == deleted } }
        compose.waitForText("Deleted todo")
        compose.waitFor("the tick's notice goes") { compose.gone("Marked done") }
        assertEquals(1, compose.onAllNodes(hasText("Undo")).fetchSemanticsNodes().size)
        compose.onNodeWithText("Undo").performClick()
        waitUntil("the delete taken back") { store.all().any { it.id == deleted } }
        assertTrue("the tick stays", store.all().single { it.id == ticked }.done)
    }

    /**
     * Search, in the title row, turns the composer into a search in the same container: typing keeps
     * the todos with every word, the finished ones shown too, after the open ones, and a line says when
     * none has them. × closes the search: every todo shows again, and the composer is back.
     */
    @Test
    fun theSearchFiltersTheTodosAndClosingItShowsThemAll() {
        store.add("$MARK buy oat milk")
        val done = store.add("$MARK buy milk powder")
        store.setDone(done, true)
        store.add("$MARK call the plumber")
        show()
        compose.waitForText("$MARK call the plumber")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val composer = compose.onNodeWithTag("todo-composer").fetchSemanticsNode().boundsInRoot
        // The search button is in the title row, at the top.
        val button = compose.onNodeWithContentDescription("Search todos").fetchSemanticsNode().boundsInRoot
        assertTrue("Search is at ${button.top} of ${root.bottom}", button.bottom < root.bottom / 4)
        compose.onNodeWithContentDescription("Search todos").performClick()
        val search = compose.onNodeWithTag("todo-search")
        search.assertIsFocused()
        assertTrue("the add field is still shown", compose.onAllNodes(hasTestTag("todo-add")).fetchSemanticsNodes().isEmpty())
        assertTrue("the filter is still shown", compose.onAllNodes(hasTestTag("todo-tag-picker")).fetchSemanticsNodes().isEmpty())
        // The same container holds the search, from edge to edge as before (the keyboard may lift it).
        val now = compose.onNodeWithTag("todo-composer").fetchSemanticsNode().boundsInRoot
        assertEquals("the search isn't where the composer was", composer.left, now.left, 1f)
        assertEquals("the search isn't as wide as the composer", composer.right, now.right, 1f)
        val field = search.fetchSemanticsNode().boundsInRoot
        val close = compose.onNodeWithContentDescription("Close search").fetchSemanticsNode().boundsInRoot
        assertTrue("the search isn't in the composer", field.left >= now.left - 1f && field.right <= now.right + 1f)
        assertTrue("× isn't at the composer's end, after the search", close.left >= field.right - 1f && close.right <= now.right + 1f)

        search.performTextInput("MILK $MARK")
        compose.waitFor("only the todos with milk") { compose.gone("$MARK call the plumber") }
        val open = compose.onNodeWithText("$MARK buy oat milk").fetchSemanticsNode().boundsInRoot
        compose.waitForText("$MARK buy milk powder")
        val finished = compose.onNodeWithText("$MARK buy milk powder").fetchSemanticsNode().boundsInRoot
        assertTrue("the finished one isn't after the open one", finished.top >= open.bottom)

        search.performTextReplacement("$MARK nowhere-to-be-found")
        compose.waitForText("No todo matches “$MARK nowhere-to-be-found”")

        compose.onNodeWithContentDescription("Close search").performClick()
        compose.waitForText("$MARK call the plumber")
        compose.onNodeWithText("$MARK buy oat milk").assertExists()
        compose.onNodeWithTag("todo-add").assertExists()
        compose.onNodeWithTag("todo-add-button").assertExists()
        assertTrue("the search is still open", compose.onAllNodes(hasTestTag("todo-search")).fetchSemanticsNodes().isEmpty())
    }

    /**
     * The composer is one container of one height: the tag filter at its left, the text, and the round
     * Add at its right end, all inside it, the text as high as the container. With no filter picked
     * it says All.
     */
    @Test
    fun theFilterTheTextAndAddAreOneContainer() {
        store.add("$MARK seed", tags = listOf("tdtestwork"))
        show()
        compose.waitForText("$MARK seed")
        compose.onNodeWithContentDescription("Tag filter: All").assertExists()
        val box = compose.onNodeWithTag("todo-composer").fetchSemanticsNode().boundsInRoot
        val chip = compose.onNodeWithTag("todo-tag-picker").fetchSemanticsNode().boundsInRoot
        val field = compose.onNodeWithTag("todo-add").fetchSemanticsNode().boundsInRoot
        val add = compose.onNodeWithTag("todo-add-button").fetchSemanticsNode().boundsInRoot
        val min = with(compose.density) { 56.dp.toPx() }
        assertTrue("the composer is ${box.height} high, under 56 dp", box.height >= min - 1f)
        listOf("the filter" to chip, "the text" to field, "Add" to add).forEach { (what, b) ->
            assertTrue(
                "$what ($b) isn't inside the composer ($box)",
                b.left >= box.left - 1f && b.right <= box.right + 1f && b.top >= box.top - 1f && b.bottom <= box.bottom + 1f,
            )
        }
        assertEquals("the text isn't the composer's height", box.height, field.height, 1f)
        assertTrue("the filter isn't left of the text", chip.right <= field.left + 1f)
        assertTrue("Add isn't right of the text", add.left >= field.right - 1f)
        assertEquals("Add isn't round", add.width, add.height, 1f)
        assertEquals("the parts aren't on one line", box.center.y, chip.center.y, 2f)
        assertEquals("the parts aren't on one line", box.center.y, add.center.y, 2f)
    }

    /** Add is off while there is nothing to add, on once there is text, and off again after adding. */
    @Test
    fun addIsOffWhileTheTextIsEmpty() {
        show()
        compose.waitForText("Add a todo")
        val add = compose.onNodeWithTag("todo-add-button")
        add.assertIsNotEnabled()
        compose.onNodeWithContentDescription("Add todo").assertExists()
        val field = compose.onNodeWithTag("todo-add")
        field.performClick()
        field.performTextInput("$MARK stamps")
        add.assertIsEnabled()
        add.performClick()
        waitUntil("added") { mine().any { it.text == "$MARK stamps" } }
        add.assertIsNotEnabled()
        field.assertIsFocused()
    }

    /**
     * Add, on with text, draws its + in the theme's on-color for the accent (`onPrimary`: Rosé Pine's
     * dark background on its rose), not in the text color around it, which a colors call given only the
     * dimmed colors had put there.
     */
    @Test
    fun addDrawsItsPlusInTheAccentsOnColor() {
        show()
        compose.waitForText("Add a todo")
        val field = compose.onNodeWithTag("todo-add")
        field.performClick()
        field.performTextInput("$MARK contrast")
        val add = compose.onNodeWithTag("todo-add-button")
        add.assertIsEnabled()
        compose.waitForIdle()
        val scheme = schemeFrom(Term.palette)
        val image = add.captureToImage().toPixelMap()
        fun count(color: Color) = (0 until image.height).sumOf { y ->
            (0 until image.width).count { x -> near(image[x, y], color) }
        }
        val plus = count(scheme.onPrimary)
        assertTrue("no + pixels in onPrimary ${scheme.onPrimary}", plus > 20)
        if (!near(scheme.onPrimary, Term.palette.fg)) {
            assertEquals("+ pixels in the text color", 0, count(Term.palette.fg))
        }
    }

    private fun near(a: Color, b: Color) =
        abs(a.red - b.red) < 0.03f && abs(a.green - b.green) < 0.03f && abs(a.blue - b.blue) < 0.03f

    /** A write from the prompt, the widget or a script shows at once. */
    @Test
    fun theListFollowsChangesMadeElsewhere() {
        show()
        compose.waitForText("Add a todo")
        val id = store.add("$MARK from elsewhere")
        compose.waitForText("$MARK from elsewhere")
        store.edit(id, "$MARK edited elsewhere")
        compose.waitForText("$MARK edited elsewhere")
        store.remove(id)
        compose.waitFor("removed elsewhere") { compose.gone("$MARK edited elsewhere") }
    }

    /**
     * `#` typed in the add field shows the tags that start so over it; a tap completes the word, and
     * Enter adds the todo with that tag, the word out of its text. Its row shows the tag as a chip.
     */
    @Test
    fun aHashTagTypedTagsTheTodoAndTheRowSuggestsIt() {
        store.add("$MARK seed", tags = listOf("tdtesterrands"))
        show()
        compose.waitForText("$MARK seed")
        val field = compose.onNodeWithTag("todo-add")
        field.performClick()
        field.performTextInput("$MARK milk #tdtesterr")
        compose.waitFor("the suggestion") {
            compose.onAllNodes(hasTestTag("todo-tag-suggestion-tdtesterrands")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("todo-tag-suggestion-tdtesterrands").performClick()
        compose.waitFor("the word completed") {
            compose.onAllNodes(hasTestTag("todo-tag-suggestions")).fetchSemanticsNodes().isEmpty()
        }
        field.assertIsFocused()
        field.performImeAction()
        waitUntil("added with its tag") { mine().any { it.text == "$MARK milk" && it.tags == listOf("tdtesterrands") } }
        val id = mine().single { it.text == "$MARK milk" }.id
        compose.waitFor("its chip") {
            compose.onAllNodes(hasTestTag("todo-tag-$id-tdtesterrands"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        // "Room #4" is text.
        field.performTextInput("$MARK room #4")
        field.performImeAction()
        waitUntil("added as typed") { mine().any { it.text == "$MARK room #4" && it.tags.isEmpty() } }
    }

    /**
     * The tag filter, at the composer's left: a tag shows only its todos, Done too; a todo added then
     * gets that tag; the pick is remembered; All tags shows them all again.
     */
    @Test
    fun theTagPickerShowsOneTagsTodos() {
        val work = store.add("$MARK report", tags = listOf("tdtestwork"))
        val done = store.add("$MARK slides", tags = listOf("tdtestwork"))
        store.setDone(done, true)
        store.add("$MARK garden", tags = listOf("tdtesthome"))
        store.add("$MARK plain")
        show()
        compose.waitForText("$MARK plain")
        compose.onNodeWithTag("todo-tag-picker").performClick()
        compose.waitFor("the menu") {
            compose.onAllNodes(hasTestTag("todo-tag-menu-tdtestwork")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("todo-tag-menu-tdtestwork").performClick()
        waitUntil("remembered") { store.tag() == "tdtestwork" }
        compose.waitFor("only its todos") { compose.gone("$MARK plain") && compose.gone("$MARK garden") }
        compose.onNodeWithText("$MARK report").assertExists()
        compose.onNodeWithContentDescription("Tag filter: tdtestwork").assertExists()
        openDone()
        compose.waitForText("$MARK slides")

        val field = compose.onNodeWithTag("todo-add")
        field.performClick()
        field.performTextInput("$MARK call")
        field.performImeAction()
        waitUntil("added with the tag") { mine().any { it.text == "$MARK call" && it.tags == listOf("tdtestwork") } }
        compose.waitForText("$MARK call")

        compose.onNodeWithTag("todo-tag-picker").performClick()
        compose.waitFor("the menu") {
            compose.onAllNodes(hasTestTag("todo-tag-menu-all")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("todo-tag-menu-all").performClick()
        waitUntil("all") { store.tag() == null }
        compose.waitForText("$MARK plain")
        assertTrue(mine().any { it.id == work })
    }

    /**
     * With more tags than the room above the add field, the tag picker's menu stays on the screen and
     * scrolls: the last tag can be reached and picked, and it is in view when the menu opens again.
     */
    @Test
    fun aLongMenuOfTagsScrollsToTheLast() {
        val tags = (1..30).map { "tdtestmany%02d".format(it) }
        tags.forEach { store.add("$MARK $it", tags = listOf(it)) }
        val last = tags.last()
        show()
        compose.waitFor("the tag picker") { compose.onAllNodes(hasTestTag("todo-tag-picker")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("todo-tag-picker").performClick()
        compose.waitFor("the menu") {
            compose.onAllNodes(hasTestTag("todo-tag-menu-${tags.first()}")).fetchSemanticsNodes().isNotEmpty()
        }
        val item = compose.onNodeWithTag("todo-tag-menu-$last")
        item.assertIsNotDisplayed()
        item.performScrollTo().assertIsDisplayed().performClick()
        waitUntil("picked") { store.tag() == last }
        compose.waitFor("only its todo") { compose.gone("$MARK ${tags.first()}") }
        compose.onNodeWithContentDescription("Tag filter: $last").assertExists()
        // Opened again, the picked tag is in view without a scroll.
        compose.onNodeWithTag("todo-tag-picker").performClick()
        compose.waitFor("the picked tag in view") {
            runCatching { compose.onNodeWithTag("todo-tag-menu-$last").assertIsDisplayed() }.isSuccess
        }
    }

    /** With a tag picked, Delete finished names it on one line, the longest too: its end is cut, and a screen reader has all of it. */
    @Test
    fun deleteFinishedWithALongTagIsOneLine() {
        // The longest there is (TodoTags.MAX_LENGTH).
        val tag = "tdtestlongnamewithwwwwww"
        store.add("$MARK tagged", tags = listOf(tag))
        show()
        compose.waitFor("the tag picker") { compose.onAllNodes(hasTestTag("todo-tag-picker")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("todo-tag-picker").performClick()
        compose.waitFor("the menu") { compose.onAllNodes(hasTestTag("todo-tag-menu-$tag")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("todo-tag-menu-$tag").performScrollTo().performClick()
        waitUntil("picked") { store.tag() == tag }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Delete finished #$tag")
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Delete finished #$tag", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
    }

    // ---- a todo's page ----------------------------------------------------------------------

    private fun onPage() = compose.waitFor("the todo's page") {
        compose.onAllNodes(hasTestTag(TodoPageTags.PAGE)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun onList() = compose.waitFor("the list") {
        compose.onAllNodes(hasTestTag(TodoPageTags.PAGE)).fetchSemanticsNodes().isEmpty() &&
            compose.onAllNodes(hasTestTag("todo-list")).fetchSemanticsNodes().isNotEmpty()
    }

    /** Back, the page's own in its title row. */
    private fun back() {
        compose.onNodeWithContentDescription("Back").performClick()
    }

    /** The page opens on a tap; Back goes to the list, and only Back on the list closes the window. */
    @Test
    fun backGoesFromThePageToTheListThenClosesTheWindow() {
        store.add("$MARK walk the dog")
        var closed = false
        vm = vms.todo(app)
        compose.setContent { TodoScreen(vm, onClose = { closed = true }) }
        compose.waitForText("$MARK walk the dog")
        openTodo("$MARK walk the dog")
        onPage()
        compose.onNodeWithTag(TodoPageTags.TEXT).assertTextContains("$MARK walk the dog")
        back()
        onList()
        assertTrue("Back on the page closed the window", !closed)
        // Nothing changed: no notice.
        stays("a notice with nothing changed") { compose.gone("Saved todo") }
        back()
        compose.waitFor("the window closes") { closed }
    }

    /**
     * Saving as you go: a day, a time, Remind me and Pin to top are kept at once, with the page still
     * open; the text and the description when the page is left. Back then says Saved todo, and Undo
     * puts the todo back as it was when the page opened, its reminder too.
     */
    @Test
    fun thePageSavesAsYouGoAndUndoPutsTheTodoBack() {
        val text = "$MARK call the bank"
        val id = store.add(text, description = "About the card", tags = listOf("tdtesthome"))
        val before = mine()
        show()
        compose.waitForText(text)
        openTodo(text)
        onPage()
        // Time and Remind me are left out until there is a day and a time.
        assertTrue(compose.onAllNodes(hasTestTag(TodoPageTags.TIME)).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodes(hasTestTag(TodoPageTags.REMIND)).fetchSemanticsNodes().isEmpty())
        fun dayWidth() = compose.onNodeWithTag("${TodoPageTags.DAYS}-tomorrow").fetchSemanticsNode().size.width
        val width = dayWidth()
        compose.onNodeWithTag("${TodoPageTags.DAYS}-tomorrow").performScrollTo().performClick()
        waitUntil("the day kept at once") { store.byId(id)?.dueDay == LocalDate.now().plusDays(1) }
        compose.waitFor("Time") { compose.onAllNodes(hasTestTag(TodoPageTags.TIME)).fetchSemanticsNodes().isNotEmpty() }
        // The picked day is filled and has no check mark, so the days after it stay in place.
        compose.onNodeWithTag("${TodoPageTags.DAYS}-tomorrow").assertIsSelected()
        assertEquals(width, dayWidth())
        compose.onNodeWithTag(TodoPageTags.TIME).performScrollTo().performClick()
        compose.waitFor("the time picker") { compose.onAllNodes(hasTestTag("todo-time-ok")).fetchSemanticsNodes().isNotEmpty() }
        // It opens on 9:00.
        compose.onNodeWithTag("todo-time-ok").performClick()
        waitUntil("the time kept at once") { store.byId(id)?.dueTime == LocalTime.of(9, 0) }
        compose.waitFor("Remind me") { compose.onAllNodes(hasTestTag(TodoPageTags.REMIND)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(TodoPageTags.REMIND).performScrollTo().performClick()
        waitUntil("Remind me kept at once") { store.byId(id)?.remind == true }
        waitUntil("its reminder") { reminders.all().count { it.text == text } == 1 }
        compose.onNodeWithTag(TodoPageTags.PIN).performScrollTo().performClick()
        waitUntil("pinned at once") { store.byId(id)?.pinned == true }
        compose.onNodeWithTag(TodoPageTags.DESCRIPTION).performScrollTo().performTextReplacement("About the card\nAsk for a new one")
        compose.onNodeWithTag(TodoPageTags.TEXT).performScrollTo().performTextReplacement("$MARK call the bank today")
        back()
        onList()
        waitUntil("the text and the description kept") {
            store.byId(id)?.let { it.text == "$MARK call the bank today" && it.description == "About the card\nAsk for a new one" } == true
        }
        compose.waitForText("Saved todo")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back as it was when the page opened") { mine() == before }
        waitUntil("its reminder canceled") { reminders.all().none { MARK in it.text } }
        assertTrue("a page's save is in the log", logs.recent(200).none { it.id > logStart && it.text == "Saved todo" })
    }

    /** Remind me turned on for a time that has passed: the page says that no reminder is set. */
    @Test
    fun remindMeForAPassedTimeSaysSo() {
        val text = "$MARK take pills"
        val id = store.add(text, dueDay = LocalDate.now().minusDays(1), dueTime = LocalTime.of(8, 0))
        show()
        compose.waitForText(text)
        openTodo(text)
        onPage()
        compose.waitFor("Remind me") { compose.onAllNodes(hasTestTag(TodoPageTags.REMIND)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(TodoPageTags.REMIND).performScrollTo().performClick()
        compose.waitForText(TodoActions.PASSED)
        assertEquals(true, store.byId(id)?.remind)
        assertTrue(reminders.all().none { it.text == text })
    }

    /** The text is kept when its field loses the focus, the page still open. */
    @Test
    fun thePageKeepsWhatIsTypedWhenItsFieldLosesTheFocus() {
        val id = store.add("$MARK old words")
        show()
        compose.waitForText("$MARK old words")
        openTodo("$MARK old words")
        onPage()
        compose.onNodeWithTag(TodoPageTags.TEXT).performClick()
        compose.onNodeWithTag(TodoPageTags.TEXT).performTextReplacement("$MARK new words")
        // Another field takes the focus: the text is kept, the page still open.
        compose.onNodeWithTag(TodoPageTags.DESCRIPTION).performScrollTo().performClick()
        waitUntil("kept") { store.byId(id)?.text == "$MARK new words" }
        compose.onNodeWithTag(TodoPageTags.PAGE).assertExists()
    }

    /** Emptied text can't be kept: the field says Required, and leaving keeps the text it had. */
    @Test
    fun emptiedTextKeepsTheTextItHad() {
        val id = store.add("$MARK keep me")
        show()
        compose.waitForText("$MARK keep me")
        openTodo("$MARK keep me")
        onPage()
        compose.onNodeWithTag(TodoPageTags.TEXT).performTextReplacement("")
        compose.waitForText("Required")
        back()
        onList()
        stays("emptied text was kept") { store.byId(id)?.text == "$MARK keep me" }
        compose.waitForText("$MARK keep me")
    }

    /** Mark done on the page ticks the todo with Undo and goes back to the list; Mark not done unticks a finished one. */
    @Test
    fun markDoneOnThePageTicksItAndGoesBack() {
        val id = store.add("$MARK post the letter")
        show()
        compose.waitForText("$MARK post the letter")
        openTodo("$MARK post the letter")
        onPage()
        compose.onNodeWithTag(TodoPageTags.DONE).assertTextContains("Mark done").performClick()
        waitUntil("ticked") { store.byId(id)?.done == true }
        onList()
        compose.waitForText("Marked done")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("open again") { store.byId(id)?.done == false }

        store.setDone(id, true)
        openDone()
        compose.waitForText("$MARK post the letter")
        openTodo("$MARK post the letter")
        onPage()
        compose.onNodeWithTag(TodoPageTags.DONE).assertTextContains("Mark not done").performClick()
        waitUntil("unticked") { store.byId(id)?.done == false }
        onList()
    }

    /** Delete, in the page's menu, goes back to the list with Undo, which puts the todo back in its place. */
    @Test
    fun deleteOnThePageGoesBackWithUndo() {
        store.add("$MARK first")
        val id = store.add("$MARK to delete")
        val before = mine()
        show()
        compose.waitForText("$MARK to delete")
        openTodo("$MARK to delete")
        onPage()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Delete")
        compose.onNodeWithText("Delete").performClick()
        waitUntil("deleted") { store.byId(id) == null }
        onList()
        compose.waitForText("Deleted todo")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { mine() == before }
    }

    /** Words typed on the page and not kept yet are there again after Delete and Undo. */
    @Test
    fun deleteOnThePageKeepsWhatWasTyped() {
        val id = store.add("$MARK typed into")
        show()
        compose.waitForText("$MARK typed into")
        openTodo("$MARK typed into")
        onPage()
        compose.onNodeWithTag(TodoPageTags.DESCRIPTION).performScrollTo().performTextReplacement("Half a thought")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Delete")
        compose.onNodeWithText("Delete").performClick()
        waitUntil("deleted") { store.byId(id) == null }
        compose.waitForText("Deleted todo")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back with what was typed") { store.byId(id)?.description == "Half a thought" }
    }

    /** The page shows a change made elsewhere while it is open, and closes to the list when the todo is deleted elsewhere. */
    @Test
    fun thePageFollowsChangesMadeElsewhere() {
        val id = store.add("$MARK from here")
        show()
        compose.waitForText("$MARK from here")
        openTodo("$MARK from here")
        onPage()
        store.edit(id, "$MARK edited elsewhere")
        compose.waitFor("the new text") {
            runCatching { compose.onNodeWithTag(TodoPageTags.TEXT).assertTextContains("$MARK edited elsewhere") }.isSuccess
        }
        store.setPinned(id, true)
        compose.waitFor("pinned elsewhere") {
            runCatching { compose.onNodeWithTag(TodoPageTags.PIN).assertIsOn() }.isSuccess
        }
        store.remove(id)
        onList()
    }

    /**
     * The page's Tags: a tap on a tag's chip takes it away at once; Add tag offers the tags that start
     * with what is typed, and New tag for a word that is none yet; a `#tag` typed in the text is added
     * when the page is left, and leaves the text.
     */
    @Test
    fun thePagesTagsRow() {
        val id = store.add("$MARK call", tags = listOf("tdtestwork"))
        store.add("$MARK seed", tags = listOf("tdtesthome"))
        show()
        compose.waitForText("$MARK call")
        openTodo("$MARK call")
        onPage()
        compose.onNodeWithTag("${TodoPageTags.TAGS}-tdtestwork").performScrollTo().performClick()
        waitUntil("the tag taken away at once") { store.byId(id)?.tags?.isEmpty() == true }

        compose.onNodeWithTag(TodoPageTags.ADD_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(TodoPageTags.NEW_TAG).performScrollTo().performTextInput("tdtestho")
        compose.onNodeWithTag("${TodoPageTags.NEW_TAG}-tdtesthome").performScrollTo().performClick()
        waitUntil("added") { store.byId(id)?.tags == listOf("tdtesthome") }

        compose.onNodeWithTag(TodoPageTags.ADD_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(TodoPageTags.NEW_TAG).performScrollTo().performTextInput("#TdTestNew")
        compose.onNodeWithTag("${TodoPageTags.NEW_TAG}-new").performScrollTo().performClick()
        waitUntil("the new one added") { store.byId(id)?.tags == listOf("tdtesthome", "tdtestnew") }

        compose.onNodeWithTag(TodoPageTags.TEXT).performScrollTo().performTextReplacement("$MARK call #tdtestextra")
        back()
        waitUntil("kept") { store.byId(id)?.tags == listOf("tdtesthome", "tdtestnew", "tdtestextra") }
        assertEquals("$MARK call", store.byId(id)?.text)
    }

    /** A tag typed and not entered is there again after a restore, and is on the todo once the page is left. (The tester closes the page to restore it.) */
    @Test
    fun aTypedTagIsKept() {
        val id = store.add("$MARK draft")
        vm = vms.todo(app)
        instrumentation.runOnMainSync { vm.openTodo(id) }
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent { TodoScreen(vm, onClose = {}) }
        onPage()
        compose.onNodeWithTag(TodoPageTags.ADD_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(TodoPageTags.NEW_TAG).performScrollTo().performTextInput("tdtestleft")
        restoration.emulateSavedInstanceStateRestore()
        onPage()
        compose.onNodeWithTag(TodoPageTags.NEW_TAG).performScrollTo().assertTextContains("tdtestleft")
        back()
        waitUntil("added") { store.byId(id)?.tags == listOf("tdtestleft") }
    }

    /** The window opened on a todo (`gui todo <id>`, a todo's words on the Todos card) shows its page; Back shows the list. */
    @Test
    fun theWindowOpensOnATodosPage() {
        val id = store.add("$MARK asked for")
        vm = vms.todo(app)
        instrumentation.runOnMainSync { vm.openTodo(id) }
        compose.setContent { TodoScreen(vm, onClose = {}) }
        onPage()
        compose.onNodeWithTag(TodoPageTags.TEXT).assertTextContains("$MARK asked for")
        back()
        onList()
        compose.waitForText("$MARK asked for")
    }

    companion object {
        const val MARK = "tdtest"
    }
}
