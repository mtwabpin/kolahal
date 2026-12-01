package com.mtwabpin.kolahal.ui.todo

import android.app.Application
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Todo (`gui todo`): adding with Enter, a tap that ticks and unticks, Edit, Delete with Undo,
 * Delete finished with Undo, and the list following a write made elsewhere. Todos of the test hold [MARK].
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
    private lateinit var vm: TerminalViewModel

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
        vm = vms.terminal(app)
        instrumentation.runOnMainSync { vm.openScreen(Screen.TODO) }
        compose.setContent { TodoScreen(vm) }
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
