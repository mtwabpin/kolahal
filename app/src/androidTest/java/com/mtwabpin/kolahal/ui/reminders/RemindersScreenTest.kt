// LAST_UPDATED: [2026-12-17 Thu 10:54]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.terminal.RemindersViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Reminders (`gui reminders`): adding one from the field, which shows under Today; words it can't
 * read, said under the field only once Add is pressed, with the field's height kept while typing;
 * Edit, and its When field's message only on Save; and Cancel with Undo. Reminders of the test
 * hold [MARK].
 */
@RunWith(AndroidJUnit4::class)
class RemindersScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val store = ReminderStore.get(app)
    private val logs = LogRepository.get(app)
    private var logStart = 0L
    private lateinit var vm: RemindersViewModel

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

    /** Deletes the test's reminders and their alarms. */
    private fun clean() = mine().forEach {
        ReminderScheduler.cancel(app, it.id)
        store.remove(it.id)
    }

    private fun mine() = store.all().filter { MARK in it.text }

    private fun show() {
        vm = vms.reminders(app)
        compose.setContent { RemindersScreen(vm, onClose = {}) }
    }

    private fun gone(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isEmpty()

    /** Holds the row that shows [text] and picks [item] in its menu. */
    private fun rowMenu(text: String, item: String) {
        compose.onNodeWithText(text).performTouchInput { longClick() }
        compose.waitForText(item)
        compose.onNodeWithText(item).performClick()
    }

    /** Typed in the field and added, it is set as `remind` would set it, and shows under Today. */
    @Test
    fun addFromTheFieldShowsUnderToday() {
        // Twenty minutes from now must still be today.
        assumeTrue("too near midnight", LocalTime.now().isBefore(LocalTime.of(23, 30)))
        show()
        compose.waitForText("in 20 min call mom")
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("in 20 min $MARK tea")
        // What it understood, under the field, before Add.
        compose.waitForText(", in ", substring = true)
        val before = System.currentTimeMillis()
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK tea") }
        val r = mine().single()
        assertTrue("due at ${r.at}", r.at in before + 19 * 60_000L..System.currentTimeMillis() + 20 * 60_000L)
        assertEquals(null, r.repeat)
        compose.waitForText("$MARK tea")
        // Under Today: the heading is above it, and its row is before Tomorrow's, if there is one.
        val today = compose.onNodeWithText("Today").fetchSemanticsNode().boundsInRoot
        val row = compose.onNodeWithText("$MARK tea").fetchSemanticsNode().boundsInRoot
        assertTrue("Today at ${today.bottom}, the row at ${row.top}", row.top >= today.bottom)
        compose.onAllNodes(hasText("Tomorrow")).fetchSemanticsNodes().firstOrNull()?.let {
            assertTrue("Tomorrow at ${it.boundsInRoot.top}, the row at ${row.bottom}", it.boundsInRoot.top >= row.bottom)
        }
        // The field is empty again for the next one.
        compose.waitForText("in 20 min call mom")
    }

    /** Words that aren't a reminder set nothing, and the field says why, as `remind` does in the log. */
    @Test
    fun wordsItCantReadAreSaidUnderTheField() {
        show()
        compose.waitForText("in 20 min call mom")
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("$MARK whenever")
        compose.onNodeWithTag("reminder-add-button").performClick()
        compose.waitForText("Can't read this time", substring = true)
        assertEquals(emptyList<Any>(), mine())
        // Changing the words takes it away.
        field.performTextInput(" later")
        compose.waitFor("the message goes") { gone("Can't read this time") }
    }

    /**
     * Typing words that aren't a time yet ("hello") shows no error and keeps the field's height, as
     * does a time it reads; only Add says what is wrong, on the same one line.
     */
    @Test
    fun typingShowsNoErrorAndKeepsTheHeight() {
        show()
        compose.waitForText("in 20 min call mom")
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        compose.waitForIdle()
        fun height() = field.fetchSemanticsNode().boundsInRoot.height
        val empty = height()
        field.performTextInput("hello")
        compose.waitForIdle()
        assertTrue("no message while typing", gone("Can't read this time", substring = true))
        field.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
        compose.onNodeWithTag("reminder-add-said", useUnmergedTree = true).assertTextEquals("")
        assertEquals("height with hello", empty, height())
        // A time it reads: the line says it, in the same room.
        field.performTextReplacement("in 20 min $MARK tea")
        compose.waitForText(", in ", substring = true)
        assertEquals("height with a time", empty, height())
        // Add on words it can't read says why.
        field.performTextReplacement("hello")
        compose.waitForIdle()
        compose.onNodeWithTag("reminder-add-button").performClick()
        compose.waitForText("Can't read this time", substring = true)
        assertTrue("one line only", gone("When: 10m", substring = true))
        assertEquals("height after Add", empty, height())
        assertEquals(emptyList<Any>(), mine())
    }

    /** The Edit sheet's When field: nothing said while typing words it can't read, the message on Save. */
    @Test
    fun editWhenSaysItCantReadOnlyOnSave() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK keep me")
        show()
        compose.waitForText("$MARK keep me")
        rowMenu("$MARK keep me", "Edit")
        compose.waitForText("Edit reminder")
        compose.onNodeWithTag("reminder-edit-when").performTextReplacement("whenever")
        compose.waitForIdle()
        assertTrue("no message while typing", gone("Can't read this time", substring = true))
        compose.onNodeWithTag("reminder-edit-save").performClick()
        compose.waitForText("Can't read this time", substring = true)
        assertEquals(r, store.byId(r.id))
        // Changing the words takes it away.
        compose.onNodeWithTag("reminder-edit-when").performTextReplacement("whenever later")
        compose.waitFor("the message goes") { gone("Can't read this time", substring = true) }
    }

    @Test
    fun editChangesTheTextAndTheTime() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK old words")
        show()
        compose.waitForText("$MARK old words")
        rowMenu("$MARK old words", "Edit")
        compose.waitForText("Edit reminder")
        compose.onNodeWithTag("reminder-edit-text").performTextReplacement("$MARK new words")
        compose.onNodeWithTag("reminder-edit-when").performTextReplacement("tomorrow 9:00")
        compose.waitForText("Tomorrow", substring = true)
        compose.onNodeWithTag("reminder-edit-save").performClick()
        val zone = ZoneId.systemDefault()
        val nine = LocalDate.now(zone).plusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        waitUntil("edited") { store.byId(r.id)?.let { it.text == "$MARK new words" && it.at == nine } == true }
        compose.waitForText("$MARK new words")
    }

    @Test
    fun cancelRemovesItAndUndoPutsItBack() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK to cancel")
        show()
        compose.waitForText("$MARK to cancel")
        rowMenu("$MARK to cancel", "Cancel")
        waitUntil("canceled") { store.byId(r.id) == null }
        compose.waitFor("the row goes") { gone("$MARK to cancel") }
        compose.waitForText("Canceled reminder: $MARK to cancel")
        compose.onNodeWithText("Undo").performClick()
        // Back with its id and its time.
        waitUntil("back after Undo") { store.byId(r.id) == r }
        compose.waitForText("$MARK to cancel")
    }

    companion object {
        const val MARK = "rmtest"
    }
}
