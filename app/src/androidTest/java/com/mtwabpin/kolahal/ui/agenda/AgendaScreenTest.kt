// LAST_UPDATED: [2026-12-25 Fri 04:04]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.agenda

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.commands.AllowCommands
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.withLab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The Agenda window (`gui agenda`, [AgendaScreen]) on the phone's calendar: the events of a test
 * calendar under Today and Tomorrow, one on now that a screen reader hears as "Now, 10:00 to 11:00,
 * title, place", a tap that opens the event, and an event added while the window shows. Reminders and
 * todos with a due day are among them: a todo's box ticks it with Undo, a tap on its words opens it, a
 * reminder opens, and the menu hides them. The calendar
 * is a local one the test adds and deletes as its sync adapter, as `agenda`'s test does
 * (ProductivityCommandsTest).
 */
@RunWith(AndroidJUnit4::class)
class AgendaScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.systemDefault()
    private val clock = DateTimeFormatter.ofPattern("HH:mm")
    private val opened = CopyOnWriteArrayList<AgendaEvent>()
    private val todos = TodoStore.get(context)
    private val reminders = ReminderStore.get(context)
    private var calendar: String? = null

    @Before
    fun setUp() {
        // As the app asks for it. Not taken back after: Android stops an app whose permission is revoked.
        shell("pm grant ${context.packageName} android.permission.READ_CALENDAR")
        AllowCommands.answered(Accesses.CALENDAR, granted = true)
        Config.get(context).set(Keys.CLOCK_24H, "on")
        // A calendar an aborted run left would be found first, its events with it.
        shell("content delete --uri $CALENDARS --where account_name='$ACCOUNT'")
        shell("content insert --uri $CALENDARS --bind account_name:s:$ACCOUNT --bind account_type:s:LOCAL --bind name:s:$ACCOUNT --bind calendar_displayName:s:$ACCOUNT --bind calendar_access_level:i:700 --bind ownerAccount:s:$ACCOUNT --bind visible:i:1 --bind sync_events:i:1")
        calendar = Regex("_id=(\\d+)").find(
            shell("content query --uri content://com.android.calendar/calendars --projection _id --where account_name='$ACCOUNT'")
        )?.groupValues?.get(1)
        assertNotNull("the test calendar", calendar)
    }

    @After
    fun tearDown() {
        todos.all().filter { ACCOUNT in it.text }.forEach { todos.remove(it.id) }
        reminders.all().filter { ACCOUNT in it.text }.forEach { reminders.remove(it.id) }
        // Its events go with it.
        shell("content delete --uri $CALENDARS --where account_name='$ACCOUNT'")
    }

    private fun insert(title: String, begin: Long, end: Long, where: String? = null) {
        // The shell command is split at spaces, with no quotes: one word each.
        val place = where?.let { " --bind eventLocation:s:$it" }.orEmpty()
        shell("content insert --uri content://com.android.calendar/events --bind calendar_id:i:$calendar --bind title:s:$title --bind dtstart:l:$begin --bind dtend:l:$end --bind eventTimezone:s:${zone.id}$place")
    }

    private fun at(ms: Long) = clock.format(Instant.ofEpochMilli(ms).atZone(zone))

    private fun show() = compose.setContent {
        KolahalTheme { AgendaScreen(onClose = {}, onAllow = {}, onOpen = { _, e -> opened += e }) }
    }

    @Test
    fun theNextDaysUnderTodayAndTomorrowWithTheOneOnNowSaidSo() {
        // On now: began 10 minutes ago. Minutes only, as the row shows them. Within today: past midnight it would
        // be on two days, and say so.
        val now = System.currentTimeMillis() / 60_000 * 60_000
        fun midnight(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val begin = maxOf(now - 10 * 60_000, midnight(LocalDate.now(zone)))
        val end = minOf(now + 50 * 60_000, midnight(LocalDate.now(zone).plusDays(1)))
        insert("$ACCOUNT-standup", begin, end, where = "Room-2")
        val tomorrow = LocalDate.now(zone).plusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        insert("$ACCOUNT-dentist", tomorrow, tomorrow + 1_800_000)
        show()

        val spoken = "Now, ${at(begin)} to ${at(end)}, $ACCOUNT-standup, Room-2"
        compose.waitForNode(hasContentDescription(spoken))
        compose.waitForText("Today")
        compose.waitForText("Tomorrow")
        compose.waitForNode(hasContentDescription("10:00 to 10:30, $ACCOUNT-dentist"))

        // A tap opens that event, at its time.
        compose.onNodeWithContentDescription(spoken).performClick()
        compose.waitFor("the event opened") { opened.isNotEmpty() }
        assertEquals("$ACCOUNT-standup", opened.single().title)
        assertEquals(begin, opened.single().begin)
    }

    /** The window follows the calendar: an event added while it shows comes in. */
    @Test
    fun anEventAddedWhileTheWindowShowsComesIn() {
        show()
        compose.waitForNode(hasText("Agenda"))
        val day = LocalDate.now(zone).plusDays(2).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        insert("$ACCOUNT-offsite", day, day + 3_600_000)
        compose.waitForNode(hasContentDescription("09:00 to 10:00, $ACCOUNT-offsite"), ms = 10_000)
    }

    /** Without Lab's reminders and todos in the agenda the window has the calendar alone, and no menu. */
    @Test
    fun withoutLabTheCalendarIsAlone() {
        val tomorrow = LocalDate.now(zone).plusDays(1)
        fun moment(h: Int) = tomorrow.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        insert("$ACCOUNT-dentist", moment(10), moment(11))
        val rent = todos.add("$ACCOUNT rent", dueDay = tomorrow)
        val bins = reminders.add(moment(8), "$ACCOUNT bins")
        show()
        compose.waitForNode(hasContentDescription("10:00 to 11:00, $ACCOUNT-dentist"))
        compose.onNodeWithTag("agenda-todo-$rent").assertDoesNotExist()
        compose.onNodeWithTag("agenda-reminder-${bins.id}").assertDoesNotExist()
        compose.onNodeWithTag("agenda-menu").assertDoesNotExist()
    }

    /** Overdue first, then the day in its order; each opens its own, and the menu leaves the calendar alone. */
    @Test
    fun remindersAndTodosAreAmongTheEvents(): Unit = withLab(Lab.Feature.AGENDA) {
        val tomorrow = LocalDate.now(zone).plusDays(1)
        fun moment(h: Int) = tomorrow.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        insert("$ACCOUNT-dentist", moment(10), moment(11))
        // Only stored, with no alarm: it is for tomorrow and goes after the test.
        val bins = reminders.add(moment(8), "$ACCOUNT bins")
        val rent = todos.add("$ACCOUNT rent", dueDay = tomorrow)
        val late = todos.add("$ACCOUNT letter", dueDay = LocalDate.now(zone).minusDays(1))
        val openedReminders = CopyOnWriteArrayList<Long>()
        val openedTodos = CopyOnWriteArrayList<Long>()
        compose.setContent {
            KolahalTheme {
                AgendaScreen(
                    onClose = {},
                    onAllow = {},
                    onOpen = { _, e -> opened += e },
                    onReminder = { _, id -> openedReminders += id },
                    onTodo = { _, id -> openedTodos += id },
                )
            }
        }
        compose.waitForNode(hasContentDescription("Overdue, $ACCOUNT letter, Todo, due yesterday"))
        val list = compose.onNodeWithTag("agenda-list")
        list.performScrollToNode(hasTestTag("agenda-reminder-${bins.id}"))
        compose.waitForNode(hasContentDescription("08:00, $ACCOUNT bins, Reminder"))
        compose.onNodeWithTag("agenda-reminder-${bins.id}").performClick()
        list.performScrollToNode(hasTestTag("agenda-todo-$rent"))
        compose.waitForNode(hasContentDescription("Any time, $ACCOUNT rent, Todo, due tomorrow"))
        compose.onNodeWithTag("agenda-todo-$rent").performClick()
        compose.runOnIdle {
            assertEquals(listOf(bins.id), openedReminders.toList())
            assertEquals(listOf(rent), openedTodos.toList())
        }

        // The box ticks it: it leaves, and Undo brings it back.
        compose.onNodeWithTag("agenda-check-$rent", useUnmergedTree = true).performClick()
        compose.waitFor("the todo is ticked") { todos.byId(rent)?.done == true }
        compose.waitForText("Marked done")
        compose.waitFor("the todo left") { compose.onAllNodes(hasTestTag("agenda-todo-$rent")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("the todo is open again") { todos.byId(rent)?.done == false }

        compose.onNodeWithTag("agenda-menu").performClick()
        compose.waitForNode(hasTestTag("agenda-plans"))
        compose.onNodeWithTag("agenda-plans").performClick()
        compose.waitFor("the setting is off") { !Config.get(context)[Keys.AGENDA_PLANS] }
        compose.waitFor("the overdue todo left") { compose.onAllNodes(hasTestTag("agenda-todo-$late")).fetchSemanticsNodes().isEmpty() }
        compose.waitForNode(hasContentDescription("10:00 to 11:00, $ACCOUNT-dentist"))
    }

    private companion object {
        const val ACCOUNT = "agtest"

        /** The calendars a test may add and delete, as their sync adapter (a local account: nothing to sync). */
        const val CALENDARS =
            "content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=$ACCOUNT&account_type=LOCAL"
    }
}
