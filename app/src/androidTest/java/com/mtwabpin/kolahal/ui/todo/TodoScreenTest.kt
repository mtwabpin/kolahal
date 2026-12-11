// LAST_UPDATED: [2026-12-11 Fri 16:04]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import android.app.Application
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.terminal.TodoViewModel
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

/**
 * Todo (`gui todo`): adding with Enter, a tap that ticks and unticks, Edit, Delete with Undo,
 * Delete finished with Undo, the search, and the list following a write made elsewhere. Todos of the test hold [MARK].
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
    private val logs = LogRepository.get(app)
    private var logStart = 0L
    private lateinit var vm: TodoViewModel

    @Before
    fun setUp() {
        logStart = logs.maxId()
        clean()
    }

    @After
    fun tearDown() {
        clean()
        logs.recent(200).filter { it.id > logStart }.forEach { logs.delete(it.id) }
    }

    private fun clean() = store.all().filter { MARK in it.text }.forEach { store.remove(it.id) }

    private fun mine() = store.all().filter { MARK in it.text }

    private fun show() {
        vm = vms.todo(app)
        compose.setContent { TodoScreen(vm, onClose = {}) }
    }

    private fun gone(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty()

    /** Holds the row that shows [text] and picks [item] in its menu. */
    private fun rowMenu(text: String, item: String) {
        compose.onNodeWithText(text).performTouchInput { longClick() }
        compose.waitForText(item)
        compose.onNodeWithText(item).performClick()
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

    /**
     * The add field is docked at the bottom, under the list, with More at its end; after Enter it is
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
        val more = compose.onNodeWithContentDescription("More options").fetchSemanticsNode().boundsInRoot
        assertTrue("More is at ${more.left}, the field ends at ${box().right}", more.left >= box().right)
        assertTrue("More isn't beside the field", more.center.y in box().top..box().bottom)

        field.performClick()
        field.performTextInput("$MARK second")
        field.performImeAction()
        compose.waitForText("$MARK second")
        field.assertIsFocused()
        // A keyboard may have lifted the field: it stays under the rows, right on the keyboard.
        val second = compose.onNodeWithText("$MARK second").fetchSemanticsNode().boundsInRoot
        assertTrue("the field is at ${box().top}, the new row ends at ${second.bottom}", box().top >= second.bottom)
    }

    @Test
    fun aTapTicksAndUnticks() {
        val id = store.add("$MARK call the plumber")
        show()
        compose.waitForText("$MARK call the plumber")
        compose.onNodeWithText("$MARK call the plumber").performClick()
        waitUntil("ticked") { store.all().single { it.id == id }.done }
        compose.onNodeWithText("$MARK call the plumber").performClick()
        waitUntil("unticked") { !store.all().single { it.id == id }.done }
    }

    @Test
    fun editChangesTheText() {
        val id = store.add("$MARK old words")
        show()
        compose.waitForText("$MARK old words")
        rowMenu("$MARK old words", "Edit")
        compose.waitFor("the edit box") {
            compose.onAllNodes(hasText("Edit todo")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("todo-edit").performTextReplacement("$MARK new words")
        compose.onNodeWithText("Save").performClick()
        waitUntil("edited") { store.all().singleOrNull { it.id == id }?.text == "$MARK new words" }
        compose.waitForText("$MARK new words")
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
        compose.waitFor("the row goes") { gone("$MARK to delete") }
        compose.waitForText("Deleted todo")
        compose.onNodeWithText("Undo").performClick()
        // Back with its id, in its place.
        waitUntil("back after Undo") { mine() == before }
        compose.waitForText("$MARK to delete")
    }

    @Test
    fun deleteFinishedRemovesTheTickedOnesWithUndo() {
        val open = store.add("$MARK still open")
        val done = store.add("$MARK finished")
        store.setDone(done, true)
        val before = mine()
        show()
        compose.waitForText("$MARK finished")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForText("Delete finished")
        compose.onNodeWithText("Delete finished").performClick()
        waitUntil("the finished one is deleted") { mine().map { it.id } == listOf(open) }
        compose.waitFor("its row goes") { gone("$MARK finished") }
        compose.onNodeWithText("$MARK still open").assertExists()
        // Every finished todo went, the phone's own too: Undo puts all of them back.
        compose.waitForText("finished todo", substring = true)
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { mine() == before }
        compose.waitForText("$MARK finished")
    }

    /**
     * Search, beside the add field, turns it into a search at the bottom: typing keeps the todos with
     * every word, open and finished in their places, and a line says when none has them. × closes
     * the search: every todo shows again, and the add field is back.
     */
    @Test
    fun theSearchFiltersTheTodosAndClosingItShowsThemAll() {
        store.add("$MARK buy oat milk")
        val done = store.add("$MARK buy milk powder")
        store.setDone(done, true)
        store.add("$MARK call the plumber")
        show()
        compose.waitForText("$MARK call the plumber")
        // The search takes the add field's place, at the bottom, and has the focus.
        val add = compose.onNodeWithTag("todo-add").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithContentDescription("Search todos").performClick()
        val search = compose.onNodeWithTag("todo-search")
        search.assertIsFocused()
        assertTrue("the add field is still shown", compose.onAllNodes(hasTestTag("todo-add")).fetchSemanticsNodes().isEmpty())
        val field = search.fetchSemanticsNode().boundsInRoot
        assertEquals("the search isn't where the add field was", add.left, field.left, 1f)

        search.performTextInput("MILK $MARK")
        compose.waitFor("only the todos with milk") { gone("$MARK call the plumber") }
        val open = compose.onNodeWithText("$MARK buy oat milk").fetchSemanticsNode().boundsInRoot
        val finished = compose.onNodeWithText("$MARK buy milk powder").fetchSemanticsNode().boundsInRoot
        assertTrue("the finished one isn't after the open one", finished.top >= open.bottom)

        search.performTextReplacement("$MARK nowhere-to-be-found")
        compose.waitForText("No todos match “$MARK nowhere-to-be-found”")

        compose.onNodeWithContentDescription("Close the search").performClick()
        compose.waitForText("$MARK call the plumber")
        compose.onNodeWithText("$MARK buy oat milk").assertExists()
        compose.onNodeWithTag("todo-add").assertExists()
    }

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
        compose.waitFor("removed elsewhere") { gone("$MARK edited elsewhere") }
    }

    companion object {
        const val MARK = "tdtest"
    }
}
