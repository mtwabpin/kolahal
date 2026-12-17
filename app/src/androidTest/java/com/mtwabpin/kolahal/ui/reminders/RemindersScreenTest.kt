// LAST_UPDATED: [2026-12-17 Thu 11:53]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.RemindersViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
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

    /** The words in the composer's field, as typed. */
    private fun fieldText(tag: String = "reminder-add") =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    /** Today's or tomorrow's [hour]:00 on the wall clock, in milliseconds. */
    private fun clockMs(day: LocalDate, hour: Int): Long {
        val zone = ZoneId.systemDefault()
        return day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    }

    /** By touch alone: the words, a When chip, Add. It is set, shows under Today, and the composer empties. */
    @Test
    fun addByTouchOnly() {
        // Fifteen minutes from now must still be today.
        assumeTrue("too near midnight", LocalTime.now().isBefore(LocalTime.of(23, 30)))
        show()
        compose.waitForText(EXAMPLES)
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("$MARK tea")
        compose.onNodeWithTag("reminder-add-when-in15").performClick()
        compose.onNodeWithTag("reminder-add-when-in15").assertIsSelected()
        compose.waitForText("In 15 min (", substring = true)
        val before = System.currentTimeMillis()
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK tea") }
        val r = mine().single()
        assertTrue("due at ${r.at}", r.at in before + 14 * 60_000L..System.currentTimeMillis() + 15 * 60_000L)
        assertEquals(null, r.repeat)
        compose.waitForText("$MARK tea")
        // Under Today: the heading is above it, and its row is before Tomorrow's, if there is one.
        val today = compose.onNodeWithText("Today").fetchSemanticsNode().boundsInRoot
        val row = compose.onNodeWithText("$MARK tea").fetchSemanticsNode().boundsInRoot
        assertTrue("Today at ${today.bottom}, the row at ${row.top}", row.top >= today.bottom)
        // Empty again for the next one: the words, and the chips.
        compose.waitForText(EXAMPLES)
        compose.onNodeWithTag("reminder-add-when-in15").assertIsNotSelected()
        compose.onNodeWithTag("reminder-add-repeat-once").assertIsSelected()
    }

    /** A Repeat chip with a When chip: Tomorrow 9:00, every day. */
    @Test
    fun addARepeatingOneByTouch() {
        show()
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("$MARK pills")
        compose.onNodeWithTag("reminder-add-when-tomorrow").performClick()
        compose.onNodeWithTag("reminder-add-repeat-day").performClick()
        compose.waitForText("every day", substring = true)
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK pills") }
        val r = mine().single()
        assertEquals("day", r.repeat)
        assertEquals("09:00", r.time)
    }

    /**
     * By keyboard: the time typed among the words is highlighted, its own chip is chosen and the
     * summary says it; Enter adds, with the words without the time as the text.
     */
    @Test
    fun addByKeyboard() {
        show()
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("in 20 min $MARK call mom")
        compose.waitForNode(hasTestTag("reminder-add") and SemanticsMatcher.expectValue(TimeWords, "in 20 min"))
        compose.onNodeWithTag("reminder-add-when-own").assertIsSelected().assertTextContains("In 20 min")
        compose.onNodeWithTag("reminder-add-summary").assertTextContains("In 20 min (", substring = true)
        val before = System.currentTimeMillis()
        field.performImeAction()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK call mom") }
        val r = mine().single()
        assertTrue("due at ${r.at}", r.at in before + 19 * 60_000L..System.currentTimeMillis() + 20 * 60_000L)
        compose.waitFor("the own chip goes") { gone("In 20 min") }
    }

    /** A typed time that is a chip's shows on that chip; a time typed last works as one typed first. */
    @Test
    fun aTypedTimeChoosesItsChip() {
        show()
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("$MARK call mom in 15 min")
        compose.waitForNode(hasTestTag("reminder-add") and SemanticsMatcher.expectValue(TimeWords, "in 15 min"))
        compose.onNodeWithTag("reminder-add-when-in15").assertIsSelected()
        assertTrue("no chip of its own", compose.onAllNodesWithTag("reminder-add-when-own").fetchSemanticsNodes().isEmpty())
    }

    /** A chip tapped after a typed time takes its place: the time's words leave the field. */
    @Test
    fun aChipReplacesATypedTime() {
        show()
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("$MARK call mom in 20 min")
        compose.waitForNode(hasTestTag("reminder-add-when-own"))
        compose.onNodeWithTag("reminder-add-when-tomorrow").performClick()
        compose.waitFor("the time's words leave the field") { fieldText() == "$MARK call mom" }
        compose.onNodeWithTag("reminder-add-when-tomorrow").assertIsSelected()
        assertTrue("no chip of its own", compose.onAllNodesWithTag("reminder-add-when-own").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK call mom") }
        assertEquals(clockMs(LocalDate.now().plusDays(1), 9), mine().single().at)
    }

    /** Add with no time sets nothing and says so on the line under the field, the composer's height kept. */
    @Test
    fun addWithoutATimeSaysSo() {
        show()
        compose.waitForText(EXAMPLES)
        fun height() = compose.onNodeWithTag("reminder-composer").fetchSemanticsNode().boundsInRoot.height
        val empty = height()
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("$MARK whenever")
        compose.waitForIdle()
        assertEquals("height while typing", empty, height())
        compose.onNodeWithTag("reminder-add-button").performClick()
        compose.waitForText(NO_TIME)
        assertEquals("height with the message", empty, height())
        assertEquals(emptyList<Any>(), mine())
        // A chip takes the message away.
        compose.onNodeWithTag("reminder-add-when-in1h").performClick()
        compose.waitFor("the message goes") { gone(NO_TIME) }
    }

    /** Pick…: a day by its chip, the time by its steppers, Done; the picked time is its own chip, and Add sets it. */
    @Test
    fun pickMakesAReminderForAChosenDayAndTime() {
        show()
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("$MARK dentist")
        compose.onNodeWithTag("reminder-add-when-pick").performClick()
        compose.waitForText("Pick a time")
        // The day after tomorrow, at 10:10: it starts at 9:00.
        compose.onNodeWithTag("reminder-add-pick-day-2").performClick()
        compose.onNodeWithTag("reminder-add-pick-hour-more").performClick()
        compose.onNodeWithTag("reminder-add-pick-minute-more").performClick()
        compose.onNodeWithTag("reminder-add-pick-minute-more").performClick()
        compose.onNodeWithTag("reminder-add-pick-done").performClick()
        compose.waitFor("the sheet closes") { gone("Pick a time") }
        compose.onNodeWithTag("reminder-add-when-own").assertIsSelected()
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK dentist") }
        val zone = ZoneId.systemDefault()
        val at = LocalDate.now(zone).plusDays(2).atTime(10, 10).atZone(zone).toInstant().toEpochMilli()
        assertEquals(at, mine().single().at)
    }

    /** More…: days of the week; the Repeat row shows them on More…. */
    @Test
    fun moreSetsDaysOfTheWeek() {
        show()
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput("$MARK bins")
        compose.onNodeWithTag("reminder-add-when-tomorrow").performClick()
        compose.onNodeWithTag("reminder-add-repeat-more").performClick()
        compose.waitForText("On these days")
        compose.onNodeWithTag("reminder-add-more-mon").performClick()
        compose.onNodeWithTag("reminder-add-more-thu").performClick()
        compose.onNodeWithTag("reminder-add-more-done").performClick()
        compose.waitFor("the sheet closes") { gone("On these days") }
        compose.onNodeWithTag("reminder-add-repeat-more").assertIsSelected().assertTextContains("Every Mon and Thu")
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK bins") }
        assertEquals("mon,thu", mine().single().repeat)
        assertEquals("09:00", mine().single().time)
    }

    /** The ? beside the title opens What you can type, with each example and what it becomes; Close closes it. */
    @Test
    fun theHelpSheetOpens() {
        show()
        compose.onNodeWithTag("reminder-help").performClick()
        compose.waitForText("What you can type")
        compose.waitForText("every mon 19:00 bins")
        compose.waitForText("→ every Mon at", substring = true)
        compose.onNodeWithText("Close").performClick()
        compose.waitFor("the sheet closes") { gone("What you can type") }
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

    /** A long press opens the actions sheet: Delete removes it, and Undo puts it back. */
    @Test
    fun deleteFromTheSheetAndUndo() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK to delete")
        show()
        compose.waitForText("$MARK to delete")
        rowMenu("$MARK to delete", "Delete")
        waitUntil("deleted") { store.byId(r.id) == null }
        compose.waitFor("the row goes") { gone("$MARK to delete") }
        compose.waitForText("Deleted reminder: $MARK to delete")
        compose.onNodeWithText("Undo").performClick()
        // Back with its id and its time.
        waitUntil("back after Undo") { store.byId(r.id) == r }
        compose.waitForText("$MARK to delete")
    }

    /** The actions sheet's Snooze 1 h moves it an hour later. */
    @Test
    fun snoozeAnHourFromTheSheet() {
        val at = System.currentTimeMillis() + 2 * 3_600_000L
        val r = store.add(at, "$MARK later")
        show()
        compose.waitForText("$MARK later")
        rowMenu("$MARK later", "Snooze 1 h")
        waitUntil("snoozed") { store.byId(r.id)?.at == at + 60 * 60_000L }
    }

    /** A short swipe to the right snoozes it 10 minutes, and the row stays. */
    @Test
    fun swipeRightSnoozes() {
        val at = System.currentTimeMillis() + 2 * 3_600_000L
        val r = store.add(at, "$MARK swipe snooze")
        show()
        compose.waitForText("$MARK swipe snooze")
        compose.onNodeWithTag("reminder-${r.id}").performTouchInput {
            swipeRight(startX = centerX - width / 8f, endX = centerX + width / 8f)
        }
        waitUntil("snoozed") { store.byId(r.id)?.at == at + 10 * 60_000L }
        compose.waitForText("$MARK swipe snooze")
    }

    /** A long swipe to the left deletes it, with Undo. */
    @Test
    fun swipeLeftDeletesAndUndoPutsItBack() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK swipe delete")
        show()
        compose.waitForText("$MARK swipe delete")
        compose.onNodeWithTag("reminder-${r.id}").performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        waitUntil("deleted") { store.byId(r.id) == null }
        compose.waitForText("Deleted reminder: $MARK swipe delete")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { store.byId(r.id) == r }
        compose.waitForText("$MARK swipe delete")
    }

    /** A swipe to the left that stops short of a third deletes nothing. */
    @Test
    fun aShortSwipeLeftDeletesNothing() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK keep")
        show()
        compose.waitForText("$MARK keep")
        compose.onNodeWithTag("reminder-${r.id}").performTouchInput {
            swipeLeft(startX = centerX + width / 10f, endX = centerX - width / 10f)
        }
        compose.waitForIdle()
        stays("still there") { store.byId(r.id) == r }
    }

    companion object {
        const val MARK = "rmtest"
    }
}
