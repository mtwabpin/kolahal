// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.gone
import com.mtwabpin.kolahal.keyboardUp
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.reminderAlarmSet
import com.mtwabpin.kolahal.productivity.storageFull
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.RemindersViewModel
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Reminders (`gui reminders`): adding one by touch alone (the words, a chip, Add) and by keyboard
 * (the time typed among the words, highlighted, on its chip); a chip that replaces a typed time;
 * Add without a time; the bar as one container with a round Add; Pick… and More…; the ? sheet; the
 * edit sheet on the reminder's own chips; and the actions: swipes to snooze and to delete with
 * Undo, and the long-press sheet. Past: there only with history, folded until a tap opens it, a
 * handled one dimmed, Remind again on a tap, the swipes, the long-press sheet, and Clear history
 * with Undo. Adding, editing, snoozing, Undo and Remind again set the reminder's alarm, and a delete
 * cancels it. Reminders of the test, and past ones, hold [MARK].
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
    private var view: View? = null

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

    /** Deletes the test's reminders and their alarms, and its past ones. */
    private fun clean() {
        mine().forEach {
            ReminderScheduler.cancel(app, it.id)
            store.remove(it.id)
        }
        store.past().filter { MARK in it.text }.forEach { store.removePast(it.id) }
    }

    /** A past reminder of the test: [text] that went off at [at], handled or not. */
    private fun past(text: String, at: Long = System.currentTimeMillis() - 60_000L, handled: Boolean = false): com.mtwabpin.kolahal.productivity.PastReminder {
        val p = store.moveToPast(store.add(1, "$MARK $text"), at)
        if (handled) store.markHandled(p.reminder)
        return store.pastById(p.id)!!
    }

    /** Scrolls the list to the node [matcher] finds: Past is last, after the phone's own reminders. */
    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.waitForNode(hasTestTag("reminder-list"))
        compose.onNodeWithTag("reminder-list").performScrollToNode(matcher)
    }

    /** Opens Past with a tap on its head, and waits for [p]'s row. */
    private fun openPast(p: com.mtwabpin.kolahal.productivity.PastReminder) {
        scrollTo(hasTestTag(PAST_HEAD))
        compose.onNodeWithTag(PAST_HEAD).performClick()
        scrollTo(hasTestTag("reminder-past-${p.id}"))
        compose.waitForNode(hasTestTag("reminder-past-${p.id}"))
    }

    private fun mine() = store.all().filter { MARK in it.text }

    /** Whether reminder [id]'s alarm is set ([reminderAlarmSet]). */
    private fun alarmSet(id: Long) = reminderAlarmSet(app, id)

    private fun show() {
        vm = vms.reminders(app)
        compose.setContent {
            view = LocalView.current
            RemindersScreen(vm, onClose = {})
        }
    }

    /** Types [words] in the composer, with a tap in its field first, and returns the field once the keyboard has brought the composer up. */
    private fun write(words: String): SemanticsNodeInteraction {
        val field = compose.onNodeWithTag("reminder-add")
        field.performClick()
        field.performTextInput(words)
        compose.keyboardUp(view, hasTestTag("reminder-composer"))
        return field
    }

    /** Holds the row that shows [text] and picks [item] in its menu. */
    private fun rowMenu(text: String, item: String) {
        compose.onNodeWithText(text).performTouchInput { longClick() }
        compose.waitForText(item)
        compose.onNodeWithText(item).performClick()
    }

    /**
     * Taps the chip or button tagged [tag], scrolled into view first: a row of chips scrolls sideways,
     * and a chip past the screen's edge takes no tap.
     */
    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performClick()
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
        write("$MARK tea")
        tap("reminder-add-when-in15")
        compose.onNodeWithTag("reminder-add-when-in15").assertIsSelected()
        compose.waitForText("In 15 min (", substring = true)
        val before = System.currentTimeMillis()
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK tea") }
        val r = mine().single()
        assertTrue("due at ${r.at}", r.at in before + 14 * 60_000L..System.currentTimeMillis() + 15 * 60_000L)
        assertEquals(null, r.repeat)
        waitUntil("its alarm") { alarmSet(r.id) }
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

    /** A reminder that can't be stored (the phone's storage is full): the page says so, and the words and the chips come back. */
    @Test
    fun aReminderThatCantBeStoredComesBackToTheComposer() {
        show()
        write("$MARK pills")
        tap("reminder-add-when-tomorrow")
        tap("reminder-add-repeat-day")
        storageFull(app, "reminders", MARK) {
            compose.onNodeWithTag("reminder-add-button").performClick()
            compose.waitForText("Couldn't save the reminder\nThe phone's storage is full")
            compose.waitFor("the words are back") { fieldText() == "$MARK pills" }
            compose.onNodeWithTag("reminder-add-when-tomorrow").assertIsSelected()
            compose.onNodeWithTag("reminder-add-repeat-day").assertIsSelected()
            assertTrue(mine().isEmpty())
        }
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK pills") }
    }

    /** A Repeat chip with a When chip: Tomorrow 9:00, every day. */
    @Test
    fun addARepeatingOneByTouch() {
        show()
        write("$MARK pills")
        tap("reminder-add-when-tomorrow")
        tap("reminder-add-repeat-day")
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
        val field = write("in 20 min $MARK call mom")
        compose.waitForNode(hasTestTag("reminder-add") and SemanticsMatcher.expectValue(TimeWords, "in 20 min"))
        compose.onNodeWithTag("reminder-add-when-own").assertIsSelected().assertTextContains("In 20 min")
        compose.onNodeWithTag("reminder-add-summary").assertTextContains("In 20 min (", substring = true)
        val before = System.currentTimeMillis()
        field.performImeAction()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK call mom") }
        val r = mine().single()
        assertTrue("due at ${r.at}", r.at in before + 19 * 60_000L..System.currentTimeMillis() + 20 * 60_000L)
        compose.waitFor("the own chip goes") { compose.gone("In 20 min") }
    }

    /** A typed time that is a chip's shows on that chip; a time typed last works as one typed first. */
    @Test
    fun aTypedTimeChoosesItsChip() {
        show()
        write("$MARK call mom in 15 min")
        compose.waitForNode(hasTestTag("reminder-add") and SemanticsMatcher.expectValue(TimeWords, "in 15 min"))
        compose.onNodeWithTag("reminder-add-when-in15").assertIsSelected()
        assertTrue("no chip of its own", compose.onAllNodesWithTag("reminder-add-when-own").fetchSemanticsNodes().isEmpty())
    }

    /** A chip tapped after a typed time takes its place: the time's words leave the field. */
    @Test
    fun aChipReplacesATypedTime() {
        show()
        val field = write("$MARK call mom in 20 min")
        compose.waitForNode(hasTestTag("reminder-add-when-own"))
        tap("reminder-add-when-tomorrow")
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
        write("$MARK whenever")
        compose.waitForIdle()
        assertEquals("height while typing", empty, height())
        compose.onNodeWithTag("reminder-add-button").performClick()
        compose.waitForText(NO_TIME)
        assertEquals("height with the message", empty, height())
        assertEquals(emptyList<Any>(), mine())
        // A chip takes the message away.
        tap("reminder-add-when-in1h")
        compose.waitFor("the message goes") { compose.gone(NO_TIME) }
    }

    /**
     * The bar under the chips is one container of one height, as Todo's: the text, and the round Add
     * at its right end, on one line. Add is off while there are no words, and on once there are.
     */
    @Test
    fun theTextAndAddAreOneContainer() {
        show()
        compose.waitForText(EXAMPLES)
        fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val box = bounds("reminder-add-bar")
        val field = bounds("reminder-add")
        val add = bounds("reminder-add-button")
        val min = with(compose.density) { 56.dp.toPx() }
        assertTrue("the bar is ${box.height} high, under 56 dp", box.height >= min - 1f)
        listOf("the text" to field, "Add" to add).forEach { (what, b) ->
            assertTrue(
                "$what ($b) isn't inside the bar ($box)",
                b.left >= box.left - 1f && b.right <= box.right + 1f && b.top >= box.top - 1f && b.bottom <= box.bottom + 1f,
            )
        }
        assertEquals("the text isn't the bar's height", box.height, field.height, 1f)
        assertTrue("Add isn't right of the text", add.left >= field.right - 1f)
        assertEquals("Add isn't at the bar's right end", box.right, add.right, with(compose.density) { 8.dp.toPx() })
        assertEquals("Add isn't round", add.width, add.height, 1f)
        assertEquals("the parts aren't on one line", box.center.y, add.center.y, 2f)
        assertTrue("the bar isn't under the chips", bounds("reminder-add-repeat").bottom <= box.top + 1f)
        assertTrue("the bar isn't in the composer", bounds("reminder-composer").let { box.top >= it.top && box.bottom <= it.bottom })
        compose.onNodeWithTag("reminder-add-button").assertIsNotEnabled()
        val text = compose.onNodeWithTag("reminder-add")
        text.performClick()
        text.performTextInput("$MARK whenever")
        compose.onNodeWithTag("reminder-add-button").assertIsEnabled()
    }

    /** The words and the chips chosen are there again when Android makes the window again. */
    @Test
    fun theChipsChosenAreKept() {
        vm = vms.reminders(app)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            view = LocalView.current
            RemindersScreen(vm, onClose = {})
        }
        write("$MARK kept")
        tap("reminder-add-when-tomorrow")
        tap("reminder-add-repeat-day")
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForNode(hasTestTag("reminder-add"))
        assertEquals("$MARK kept", fieldText())
        compose.onNodeWithTag("reminder-add-when-tomorrow").assertIsSelected()
        compose.onNodeWithTag("reminder-add-repeat-day").assertIsSelected()
    }

    /** Pick…: a day by its chip, the time by its steppers, Done; the picked time is its own chip, and Add sets it. */
    @Test
    fun pickMakesAReminderForAChosenDayAndTime() {
        show()
        write("$MARK dentist")
        tap("reminder-add-when-pick")
        compose.waitForText("Pick a time")
        // The day after tomorrow, at 10:10: it starts at 9:00.
        tap("reminder-add-pick-day-2")
        tap("reminder-add-pick-hour-more")
        tap("reminder-add-pick-minute-more")
        tap("reminder-add-pick-minute-more")
        compose.onNodeWithTag("reminder-add-pick-done").performClick()
        compose.waitFor("the sheet closes") { compose.gone("Pick a time") }
        compose.onNodeWithTag("reminder-add-when-own").assertIsSelected()
        compose.onNodeWithTag("reminder-add-button").performClick()
        waitUntil("it is set") { mine().map { it.text } == listOf("$MARK dentist") }
        val zone = ZoneId.systemDefault()
        val at = LocalDate.now(zone).plusDays(2).atTime(10, 10).atZone(zone).toInstant().toEpochMilli()
        assertEquals(at, mine().single().at)
    }

    /** A chosen chip is filled and has no check mark: it keeps its width, so the ones after it stay in place. */
    @Test
    fun aChosenChipKeepsItsWidth() {
        show()
        for (tag in listOf("reminder-add-when-tomorrow", "reminder-add-repeat-day")) {
            fun width() = compose.onNodeWithTag(tag).fetchSemanticsNode().size.width
            compose.onNodeWithTag(tag).assertIsNotSelected()
            val before = width()
            tap(tag)
            compose.onNodeWithTag(tag).assertIsSelected()
            assertEquals(tag, before, width())
        }
    }

    /** More…: days of the week; the Repeat row shows them on More…. */
    @Test
    fun moreSetsDaysOfTheWeek() {
        show()
        write("$MARK bins")
        tap("reminder-add-when-tomorrow")
        tap("reminder-add-repeat-more")
        compose.waitForText("On these days")
        tap("reminder-add-more-mon")
        tap("reminder-add-more-thu")
        compose.onNodeWithTag("reminder-add-more-done").performClick()
        compose.waitFor("the sheet closes") { compose.gone("On these days") }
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
        compose.waitFor("the sheet closes") { compose.gone("What you can type") }
    }

    /**
     * Each example in What you can type has room for all of its lines: an example or what it becomes
     * that wraps (tomorrow 9am dentist, every weekday 11:00 standup) isn't cut off by its row.
     */
    @Test
    fun theHelpSheetsRowsHoldTheirWrappedLines() {
        show()
        compose.onNodeWithTag("reminder-help").performClick()
        compose.waitForText("What you can type")
        val rows = compose.onAllNodes(hasTestTag("reminder-help-row"), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("rows", rows.size >= 8)
        for (row in rows) {
            val box = row.boundsInRoot
            for (text in row.children) {
                val inner = text.boundsInRoot
                assertTrue("${text.config} runs past its row", inner.bottom <= box.bottom + 0.5f && inner.top >= box.top - 0.5f)
            }
        }
    }

    /** Asked for from the agenda, a reminder's Edit opens over the list, once; one that is gone leaves the list alone. */
    @Test
    fun aReminderAskedForOpensItsEdit() {
        val r = store.add(clockMs(LocalDate.now().plusDays(1), 9), "$MARK asked")
        show()
        compose.waitForText("$MARK asked")
        compose.runOnIdle { vm.edit(r.id) }
        compose.waitForText("Edit reminder")
        assertEquals("$MARK asked", fieldText("reminder-edit-text"))
        compose.onNodeWithTag("reminder-edit-save").performClick()
        compose.waitFor("the sheet closes") { compose.gone("Edit reminder") }
        compose.runOnIdle { vm.edit(-1) }
        compose.waitFor("the ask is done") { vm.asked.value == null }
        assertTrue(compose.gone("Edit reminder"))
    }

    /** The edit sheet opens on the reminder's own chips: Tomorrow 9:00, every week on its day. */
    @Test
    fun theEditSheetKeepsTheReminderTimeChip() {
        val zone = ZoneId.systemDefault()
        val tomorrow = LocalDate.now(zone).plusDays(1)
        val day = tomorrow.dayOfWeek.name.lowercase().take(3)
        val r = store.add(clockMs(tomorrow, 9), "$MARK weekly", day, "09:00")
        val once = store.add(clockMs(tomorrow, 9), "$MARK once")
        show()
        compose.waitForText("$MARK weekly")
        compose.onNodeWithText("$MARK weekly").performClick()
        compose.waitForText("Edit reminder")
        compose.onNodeWithTag("reminder-edit-when-tomorrow").assertIsSelected()
        compose.onNodeWithTag("reminder-edit-repeat-week").assertIsSelected()
        compose.onNodeWithTag("reminder-edit-summary").assertTextContains("Tomorrow", substring = true)
        assertEquals("$MARK weekly", fieldText("reminder-edit-text"))
        // Saved as it is, it stays as it was.
        compose.onNodeWithTag("reminder-edit-save").performClick()
        compose.waitFor("the sheet closes") { compose.gone("Edit reminder") }
        waitUntil("saved as it was") { store.byId(r.id)?.let { it.at == r.at && it.repeat == day && it.time == "09:00" } == true }

        compose.onNodeWithText("$MARK once").performClick()
        compose.waitForText("Edit reminder")
        compose.onNodeWithTag("reminder-edit-when-tomorrow").assertIsSelected()
        compose.onNodeWithTag("reminder-edit-repeat-once").assertIsSelected()
        assertTrue("no chip of its own", compose.onAllNodesWithTag("reminder-edit-when-own").fetchSemanticsNodes().isEmpty())
        assertEquals(once, store.byId(once.id))
    }

    /** The edit sheet changes the words and, by a chip, the time. */
    @Test
    fun editChangesTheTextAndTheTime() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK old words")
        show()
        compose.waitForText("$MARK old words")
        rowMenu("$MARK old words", "Edit")
        compose.waitForText("Edit reminder")
        compose.onNodeWithTag("reminder-edit-text").performTextReplacement("$MARK new words")
        tap("reminder-edit-when-in1h")
        compose.onNodeWithTag("reminder-edit-summary").assertTextContains("In 1 h (", substring = true)
        val before = System.currentTimeMillis()
        compose.onNodeWithTag("reminder-edit-save").performClick()
        waitUntil("edited") {
            store.byId(r.id)?.let { it.text == "$MARK new words" && it.at in before + 59 * 60_000L..System.currentTimeMillis() + 60 * 60_000L } == true
        }
        // Set up with no alarm: the edit sets it.
        waitUntil("its alarm") { alarmSet(r.id) }
        compose.waitForText("$MARK new words")
    }

    /** A time typed in the edit sheet's words is read as in the composer: it leaves the text that is saved. */
    @Test
    fun editReadsATypedTime() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK typed")
        show()
        compose.waitForText("$MARK typed")
        compose.onNodeWithText("$MARK typed").performClick()
        compose.waitForText("Edit reminder")
        compose.onNodeWithTag("reminder-edit-text").performTextReplacement("$MARK typed tomorrow 9:00")
        compose.waitForNode(hasTestTag("reminder-edit-text") and SemanticsMatcher.expectValue(TimeWords, "tomorrow 9:00"))
        compose.onNodeWithTag("reminder-edit-when-tomorrow").assertIsSelected()
        compose.onNodeWithTag("reminder-edit-save").performClick()
        val nine = clockMs(LocalDate.now().plusDays(1), 9)
        waitUntil("edited") { store.byId(r.id)?.let { it.text == "$MARK typed" && it.at == nine } == true }
    }

    /** A time the reminder's words had already is its text: Save keeps it, and the time the reminder was set for. */
    @Test
    fun editKeepsATimeAmongItsOwnWords() {
        val at = clockMs(LocalDate.now().plusDays(1), 18)
        val r = store.add(at, "$MARK standup at 18:30")
        show()
        compose.waitForText("$MARK standup at 18:30")
        compose.onNodeWithText("$MARK standup at 18:30").performClick()
        compose.waitForText("Edit reminder")
        compose.onNodeWithTag("reminder-edit-text").assert(SemanticsMatcher.keyNotDefined(TimeWords))
        // In the daytime the row has This evening too, and Tomorrow is past its end.
        compose.onNodeWithTag("reminder-edit-when-tomorrow").performScrollTo().performClick()
        compose.onNodeWithTag("reminder-edit-save").performClick()
        val nine = clockMs(LocalDate.now().plusDays(1), 9)
        waitUntil("edited") { store.byId(r.id)?.at == nine }
        assertEquals("$MARK standup at 18:30", store.byId(r.id)?.text)
    }

    /** A long press opens the actions sheet: Delete removes it, and Undo puts it back. */
    @Test
    fun deleteFromTheSheetAndUndo() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK to delete")
        ReminderScheduler.schedule(app, r)
        assertTrue("no alarm to start from", alarmSet(r.id))
        show()
        compose.waitForText("$MARK to delete")
        rowMenu("$MARK to delete", "Delete")
        waitUntil("deleted") { store.byId(r.id) == null }
        waitUntil("its alarm is gone") { !alarmSet(r.id) }
        compose.waitFor("the row goes") { compose.gone("$MARK to delete") }
        compose.waitForText("Deleted reminder: $MARK to delete")
        compose.onNodeWithText("Undo").performClick()
        // Back with its id and its time.
        waitUntil("back after Undo") { store.byId(r.id) == r }
        waitUntil("its alarm, set again") { alarmSet(r.id) }
        compose.waitForText("$MARK to delete")
    }

    /** The actions sheet's Snooze 1 hour moves it an hour later. */
    @Test
    fun snoozeAnHourFromTheSheet() {
        val at = System.currentTimeMillis() + 2 * 3_600_000L
        val r = store.add(at, "$MARK later")
        show()
        compose.waitForText("$MARK later")
        rowMenu("$MARK later", "Snooze 1 hour")
        waitUntil("snoozed") { store.byId(r.id)?.at == at + 60 * 60_000L }
        waitUntil("its alarm") { alarmSet(r.id) }
    }

    /** A repeating reminder deleted while its sheet was open: Snooze says so, and sets nothing. */
    @Test
    fun snoozingADeletedRepeatingOneSaysSo() {
        val r = store.add(System.currentTimeMillis() + 2 * 60 * 60_000L, "$MARK gone", "day", "09:00")
        show()
        compose.waitForText("$MARK gone")
        store.remove(r.id)
        compose.runOnIdle { vm.actions.snooze(r, 10) }
        compose.waitForText("Reminder was deleted")
        assertTrue(mine().isEmpty())
        assertFalse("an alarm is set", alarmSet(r.id))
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
        waitUntil("its alarm") { alarmSet(r.id) }
    }

    /** A long swipe to the left deletes it, with Undo. */
    @Test
    fun swipeLeftDeletesAndUndoPutsItBack() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK swipe delete")
        ReminderScheduler.schedule(app, r)
        assertTrue("no alarm to start from", alarmSet(r.id))
        show()
        compose.waitForText("$MARK swipe delete")
        compose.onNodeWithTag("reminder-${r.id}").performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        waitUntil("deleted") { store.byId(r.id) == null }
        waitUntil("its alarm is gone") { !alarmSet(r.id) }
        compose.waitForText("Deleted reminder: $MARK swipe delete")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { store.byId(r.id) == r }
        compose.waitForText("$MARK swipe delete")
        waitUntil("its alarm, set again") { alarmSet(r.id) }
    }

    /** Swipes the row tagged [tag] away while the storage is full: the page [says] so, and the row slides back. */
    private fun staysAfterASwipe(tag: String, says: String) {
        fun place() = compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x
        val before = place()
        compose.onNodeWithTag(tag).performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        compose.waitForText("$says\nThe phone's storage is full")
        compose.waitFor("$tag is back") {
            place() == before && compose.onAllNodesWithTag(REMINDER_SWIPE_STRIP, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
    }

    /** One that can't be deleted (the phone's storage is full) stays, and so does its row. */
    @Test
    fun aRowThatCantBeDeletedSlidesBack() {
        val r = store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK swipe full")
        show()
        scrollTo(hasTestTag("reminder-${r.id}"))
        storageFull(app, "reminders", MARK, deletes = true) { staysAfterASwipe("reminder-${r.id}", "Couldn't delete the reminder") }
        assertEquals(r, store.byId(r.id))
    }

    /** A past one, too. */
    @Test
    fun aPastRowThatCantBeRemovedSlidesBack() {
        val p = past("swipe full")
        show()
        openPast(p)
        storageFull(app, ReminderStore.PAST, MARK, deletes = true) { staysAfterASwipe("reminder-past-${p.id}", "Couldn't change the history") }
        assertEquals(p, store.pastById(p.id))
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

    /**
     * A todo's reminder snoozed here stays snoozed: the todo lets it go (its Remind me goes off), and
     * the todo's next change leaves it at its new time.
     */
    @Test
    fun aTodosReminderSnoozedHereStaysSnoozed() {
        val todos = TodoStore.get(app)
        val day = LocalDate.now().plusDays(2)
        val ten = LocalTime.of(10, 0)
        val id = todos.add("$MARK todo bank", dueDay = day, dueTime = ten, remind = true)
        try {
            val r = mine().single { it.text == "$MARK todo bank" }
            show()
            scrollTo(hasTestTag("reminder-${r.id}"))
            compose.onNodeWithTag("reminder-${r.id}").performTouchInput {
                swipeRight(startX = centerX - width / 8f, endX = centerX + width / 8f)
            }
            waitUntil("snoozed") { store.byId(r.id)?.at == r.at + 10 * 60_000L }
            waitUntil("the todo lets it go") { todos.byId(id)?.remind == false }
            todos.update(id, TodoStore.Fields("$MARK todo bank", description = "Ask for the form", dueDay = day, dueTime = ten))
            assertEquals(r.at + 10 * 60_000L, store.byId(r.id)?.at)
        } finally {
            todos.remove(id)
        }
    }

    // ---- Past --------------------------------------------------------------------------------

    /** With no history there is no Past and no ⋮ for Clear history. Whatever the phone holds comes back after. */
    @Test
    fun noHistoryNoPast() {
        val before = store.clearPast()
        try {
            store.add(System.currentTimeMillis() + 2 * 3_600_000L, "$MARK pending")
            show()
            compose.waitForText("$MARK pending")
            assertTrue(compose.onAllNodesWithTag(PAST_HEAD).fetchSemanticsNodes().isEmpty())
            assertTrue(compose.onAllNodesWithTag("reminder-menu").fetchSemanticsNodes().isEmpty())
            // One goes off while the page is open: Past and the ⋮ come.
            past("went off")
            compose.waitForNode(hasTestTag("reminder-menu"))
            scrollTo(hasTestTag(PAST_HEAD))
        } finally {
            store.putBack(before)
        }
    }

    /** Past is folded until a tap opens it, with how many under it; a second tap folds it again. */
    @Test
    fun pastIsFoldedUntilATapOpensIt() {
        val p = past("folded")
        show()
        scrollTo(hasTestTag(PAST_HEAD))
        compose.onNodeWithTag(PAST_HEAD).assertTextContains("Past · ${store.past().size}")
        assertTrue(compose.onAllNodesWithTag("reminder-past-${p.id}").fetchSemanticsNodes().isEmpty())
        openPast(p)
        compose.waitForText("$MARK folded")
        compose.onNodeWithTag(PAST_HEAD).performClick()
        compose.waitFor("folded again") { compose.gone("$MARK folded") }
    }

    /** The last one that went off comes first, with when it went off; a handled one is dimmed (said as Handled). */
    @Test
    fun theLastFirstAndAHandledOneDimmed() {
        val zone = ZoneId.systemDefault()
        val older = past("older", at = LocalDate.now().minusDays(1).atTime(18, 30).atZone(zone).toInstant().toEpochMilli(), handled = true)
        val newer = past("newer")
        show()
        openPast(older)
        scrollTo(hasTestTag("reminder-past-${newer.id}"))
        val top = { id: Long -> compose.onNodeWithTag("reminder-past-$id").fetchSemanticsNode().boundsInRoot.top }
        assertTrue("the newer one first", top(newer.id) < top(older.id))
        compose.onNodeWithTag("reminder-past-${older.id}").assertTextContains("Yesterday", substring = true)
        compose.onNodeWithTag("reminder-past-${newer.id}").assertTextContains("Today", substring = true)
        val handled = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Handled")
        compose.onNodeWithTag("reminder-past-${older.id}").assert(handled)
        compose.onNodeWithTag("reminder-past-${newer.id}").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    /** A tap opens Remind again on its words; Add sets a new reminder, and the past one is handled. */
    @Test
    fun aTapSetsItAgain() {
        // Fifteen minutes from now must still be today.
        assumeTrue("too near midnight", LocalTime.now().isBefore(LocalTime.of(23, 30)))
        val p = past("call back")
        show()
        openPast(p)
        compose.onNodeWithTag("reminder-past-${p.id}").performClick()
        compose.waitForText("Remind again")
        assertEquals("$MARK call back", fieldText("reminder-again-text"))
        tap("reminder-again-when-in15")
        compose.onNodeWithTag("reminder-again-save").performClick()
        waitUntil("set again") { mine().any { it.text == "$MARK call back" } }
        waitUntil("its alarm") { alarmSet(mine().single { it.text == "$MARK call back" }.id) }
        waitUntil("handled") { store.pastById(p.id)?.handled == true }
    }

    /** A short swipe to the right reminds again in 10 minutes, as a new one; the past one stays, handled. */
    @Test
    fun swipeRightRemindsAgainIn10Min() {
        val p = past("swipe again")
        show()
        openPast(p)
        val before = System.currentTimeMillis()
        compose.onNodeWithTag("reminder-past-${p.id}").performTouchInput {
            swipeRight(startX = centerX - width / 8f, endX = centerX + width / 8f)
        }
        waitUntil("set again") { mine().any { it.text == "$MARK swipe again" } }
        val r = mine().single { it.text == "$MARK swipe again" }
        assertTrue("due at ${r.at}", r.at in before + 9 * 60_000L..System.currentTimeMillis() + 10 * 60_000L)
        waitUntil("handled") { store.pastById(p.id)?.handled == true }
    }

    /** A long swipe to the left removes it from the history, with Undo. */
    @Test
    fun swipeLeftRemovesAndUndoPutsItBack() {
        val p = past("swipe remove")
        show()
        openPast(p)
        compose.onNodeWithTag("reminder-past-${p.id}").performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        waitUntil("removed") { store.pastById(p.id) == null }
        compose.waitForText("Removed from history: $MARK swipe remove")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { store.pastById(p.id) == p }
    }

    /** A long press offers Remind in 10 min, Remind in 1 hour, Remind again… and Remove; Remind in 1 hour sets one an hour away. */
    @Test
    fun theLongPressSheet() {
        val p = past("hold")
        show()
        openPast(p)
        compose.onNodeWithTag("reminder-past-${p.id}").performTouchInput { longClick() }
        compose.waitForText("Remind in 10 min")
        compose.onNodeWithText("Remind again…").assertExists()
        compose.onNodeWithText("Remove").assertExists()
        val before = System.currentTimeMillis()
        compose.onNodeWithText("Remind in 1 hour").performClick()
        waitUntil("set again") { mine().any { it.text == "$MARK hold" } }
        val r = mine().single { it.text == "$MARK hold" }
        assertTrue("due at ${r.at}", r.at in before + 59 * 60_000L..System.currentTimeMillis() + 60 * 60_000L)
        waitUntil("handled") { store.pastById(p.id)?.handled == true }
    }

    /**
     * The actions sheets' buttons at each font size up to 200%, on a narrow phone too: each word whole, no "…", inside
     * the button, and the two buttons of a row as tall as each other. At the usual size they are 56 dp tall.
     */
    @Test
    fun theSheetsButtonsShowTheirWordsAtALargeFont() {
        var font by mutableStateOf(1f)
        var widthDp by mutableStateOf(345)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                GuiTheme {
                    Column(Modifier.requiredWidth(widthDp.dp)) {
                        BigActionRow(BigAction(R.drawable.ic_schedule, "Remind in 10 min", "a") {}, BigAction(R.drawable.ic_schedule, "Snooze 1 hour", "b") {})
                        BigActionRow(BigAction(R.drawable.ic_edit, "Remind again…", "c") {}, BigAction(R.drawable.ic_delete, "Remove", "d", danger = true) {})
                    }
                }
            }
        }
        val rows = listOf(listOf("a" to "Remind in 10 min", "b" to "Snooze 1 hour"), listOf("c" to "Remind again…", "d" to "Remove"))
        for (width in listOf(345, 272)) for (size in listOf(1f, 1.5f, 2f)) {
            widthDp = width
            font = size
            compose.waitForIdle()
            for (row in rows) {
                val heights = row.map { (tag, words) ->
                    val at = "$words at $width dp, font $size"
                    val button = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
                    if (width == 345 && size == 1f) assertEquals(at, 56f, button.height.value, 1f)
                    val label = compose.onNode(hasText(words) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                    val layouts = mutableListOf<TextLayoutResult>()
                    label.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                    val lines = layouts.single()
                    assertFalse("$at ends in an ellipsis", (0 until lines.lineCount).any { lines.isLineEllipsized(it) })
                    assertEquals("$at: the end is missing", words.length, lines.getLineEnd(lines.lineCount - 1, visibleEnd = true))
                    for (line in 0 until lines.lineCount - 1) assertTrue("$at: a word is broken", words[lines.getLineEnd(line) - 1] == ' ')
                    val place = label.getUnclippedBoundsInRoot()
                    assertTrue("$at: $place is out of $button", place.top >= button.top && place.bottom <= button.bottom && place.right <= button.right)
                    button.height
                }
                assertEquals("one height in a row at $width dp, font $size", heights[0].value, heights[1].value, 1f)
            }
        }
    }

    /** Remove in the long-press sheet takes it out, with Undo. */
    @Test
    fun removeFromTheSheetAndUndo() {
        val p = past("sheet remove")
        show()
        openPast(p)
        compose.onNodeWithTag("reminder-past-${p.id}").performTouchInput { longClick() }
        compose.waitForText("Remove")
        compose.onNodeWithTag("reminder-past-action-remove").performClick()
        waitUntil("removed") { store.pastById(p.id) == null }
        compose.waitForText("Removed from history: $MARK sheet remove")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("back after Undo") { store.pastById(p.id) == p }
    }

    /** Clear history in the ⋮ removes it all and hides the ⋮ and Past; one Undo puts it all back. */
    @Test
    fun clearHistoryAndUndo() {
        past("one")
        past("two")
        val all = store.past()
        try {
            show()
            compose.waitForNode(hasTestTag("reminder-menu"))
            compose.onNodeWithTag("reminder-menu").performClick()
            compose.waitForText("Clear history")
            compose.onNodeWithText("Clear history").performClick()
            waitUntil("cleared") { store.past().isEmpty() }
            compose.waitForText("Cleared ${all.size} past reminders")
            compose.waitFor("no ⋮") { compose.onAllNodesWithTag("reminder-menu").fetchSemanticsNodes().isEmpty() }
            assertTrue(compose.onAllNodesWithTag(PAST_HEAD).fetchSemanticsNodes().isEmpty())
            compose.onNodeWithText("Undo").performClick()
            waitUntil("back after Undo") { store.past() == all }
            compose.waitForNode(hasTestTag("reminder-menu"))
        } finally {
            // Whatever the phone held comes back, if a check above failed half way.
            store.putBack(all)
        }
    }

    companion object {
        const val MARK = "rmtest"
        const val PAST_HEAD = "reminder-past-head"
    }
}
