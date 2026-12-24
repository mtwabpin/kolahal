// LAST_UPDATED: [2026-12-25 Fri 03:41]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.Instrumentation
import android.content.Intent
import android.provider.AlarmClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.reminderAlarmSet
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.withLab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** todo, notes, remind, timer, alarm and agenda: what each prints, what it changes, and what it opens. */
@RunWith(AndroidJUnit4::class)
class ProductivityCommandsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val logs = LogRepository.get(context)
    private val config = Config.get(context)
    private val todos = TodoStore.get(context)
    private val notes = NoteStore.get(context)
    private val reminders = ReminderStore.get(context)
    private var calendarAsked = 0

    /** The Undo bars the commands offered: their words and their Undo. */
    private val offered = mutableListOf<Pair<String, () -> Unit>>()
    private var calendar: String? = null

    @get:Rule
    val logLines = LogLinesSince()
    @get:Rule
    val configReset = ConfigReset()
    private val ui = object : TerminalUiStub() {
        override fun requestCalendarPermission() {
            calendarAsked++
        }

        override fun offerUndo(text: String, undo: () -> Unit) {
            offered += text to undo
        }
    }
    private val commands = CommandRunner(context, ui)

    /** The screens the commands open, kept here instead of shown: the clock app, Settings. */
    private val opened = CopyOnWriteArrayList<Intent>()
    private val monitor = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult {
            opened += intent
            return Instrumentation.ActivityResult(0, null)
        }
    }

    @Before
    fun setUp() = instrumentation.addMonitor(monitor)

    @After
    fun tearDown() {
        instrumentation.removeMonitor(monitor)
        todos.all().filter { "pctest" in it.text }.forEach { todos.remove(it.id) }
        notes.all().filter { "pctest" in it.text }.forEach { notes.remove(it.id) }
        reminders.all().filter { "pctest" in it.text }
            .forEach { ReminderScheduler.cancel(context, it.id); reminders.remove(it.id) }
        // Its events go with it.
        // Every test calendar, one an aborted run left too.
        if (calendar != null) shell("content delete --uri $CALENDARS --where account_name='pctest'")
    }

    private fun run(line: String) = commands.run(line)

    private fun todo(text: String) = todos.all().single { it.text == text }

    /** A todo is found by its number in the list or by its id; each change prints the todo as it is now. */
    @Test
    fun todoDoneUndoToggleEditRemove() {
        val added = run("todo add pctest milk")
        val t = todo("pctest milk")
        assertEquals(
            listOf(
                "${
                    (todos.open().indexOf(t) + 1).toString().padStart(2)
                }. [ ] pctest milk", "${todos.open().size} open"
            ), added
        )

        val number = todos.all().indexOf(t) + 1
        assertEquals(listOf("[x] pctest milk"), run("todo done $number"))
        assertTrue(todo("pctest milk").done)
        assertEquals(listOf("[ ] pctest milk"), run("todo undo #${t.id}"))
        assertFalse(todo("pctest milk").done)
        assertEquals(listOf("[x] pctest milk"), run("todo toggle #${t.id}"))
        assertTrue(todo("pctest milk").done)
        assertEquals(listOf("[ ] pctest milk"), run("todo undo #${t.id}"))
        assertFalse(todo("pctest milk").done)
        assertEquals(listOf("[x] pctest milk"), run("todo toggle #${t.id}"))
        assertEquals(listOf("[ ] pctest milk"), run("todo toggle #${t.id}"))
        assertFalse(todo("pctest milk").done)

        assertEquals(listOf("[ ] pctest oat milk"), run("todo edit #${t.id} pctest oat milk"))
        assertEquals("pctest oat milk", todos.all().single { it.id == t.id }.text)
        assertEquals(listOf("Removed todo: pctest oat milk"), run("todo rm #${t.id}"))
        assertNull(todos.all().firstOrNull { it.id == t.id })
    }

    /** `todo done`, `undo` and `rm` take several todos, with one Undo for all; one that isn't there changes none. */
    @Test
    fun todoTakesSeveral() {
        val two = listOf("pctest eggs", "pctest flour").map { run("todo add $it"); todo(it) }
        val refs = two.joinToString(" ") { "#${it.id}" }
        fun open() = two.map { !todo(it.text).done }
        assertEquals(listOf("[x] pctest eggs", "[x] pctest flour"), run("todo done $refs"))
        assertEquals(listOf(false, false), open())
        assertEquals("2 todos marked done", offered.single().first)
        offered.removeAt(0).second()
        assertEquals(listOf(true, true), open())
        assertEquals(two, two.map { todo(it.text) })

        // One alone is put back with a tap on its line.
        assertEquals(listOf("[x] pctest eggs"), run("todo done #${two[0].id} #${two[0].id}"))
        assertTrue(offered.isEmpty())
        run("todo undo $refs")
        assertEquals("2 todos marked not done", offered.removeAt(0).first)

        assertEquals(listOf("No todo '#999999'\n'todo' lists them with numbers"), run("todo rm $refs #999999"))
        assertEquals(two, two.map { todo(it.text) })
        assertEquals(listOf("Removed todo: pctest eggs", "Removed todo: pctest flour"), run("todo rm $refs"))
        assertTrue(todos.all().none { t -> two.any { it.id == t.id } })
        assertEquals("Deleted 2 todos", offered.single().first)
        offered.removeAt(0).second()
        assertEquals(two, two.map { todo(it.text) })
    }

    /** What's missing or wrong says how it's used, and changes nothing. */
    @Test
    fun todoUsageErrors() {
        run("todo add pctest bread")
        val t = todo("pctest bread")
        assertEquals(listOf("Usage: todo add <text> [#tag] [due <when>]"), run("todo add"))
        assertEquals(listOf("Usage: todo done <n> …"), run("todo done"))
        assertEquals(listOf("Usage: todo rm <n> …"), run("todo rm"))
        assertEquals(listOf("Usage: todo edit <n> <new text>"), run("todo edit #${t.id}"))
        val none = commands.lines("todo done #999999").single()
        assertEquals("No todo '#999999'\n'todo' lists them with numbers", none.text)
        assertEquals("todo", none.ctx.copy)
        assertEquals(listOf("No todo 'x'\n'todo' lists them with numbers"), run("todo remove x"))
        assertEquals(t, todo("pctest bread"))
    }

    /** A subcommand with more words after it is the todo's own text: `todo list pctest jobs` is a todo. */
    @Test
    fun aSubcommandWordWithMoreIsATodo() {
        assertTrue(run("todo list pctest jobs").first().endsWith("[ ] list pctest jobs"))
        assertEquals(1, todos.all().count { it.text == "list pctest jobs" })
        assertTrue(run("todo ls pctest tasks").first().endsWith("[ ] ls pctest tasks"))
        assertEquals(1, todos.all().count { it.text == "ls pctest tasks" })
        // One that takes a number, with words that are none.
        assertTrue(run("todo pin up the pctest poster").first().endsWith("[ ] pin up the pctest poster"))
        assertTrue(run("todo due diligence pctest report").first().endsWith("[ ] due diligence pctest report"))
        // Not even the first todo goes: `1` starts the text.
        val before = todos.all().map { it.id }
        assertTrue(run("todo rm 1 old pctest chair").first().endsWith("[ ] rm 1 old pctest chair"))
        assertTrue(todos.all().map { it.id }.containsAll(before))
    }

    /** `cancel` and `list` start a reminder's text when a time and other words come with them. */
    @Test
    fun aSubcommandWordWithATimeIsAReminder() {
        assertTrue(run("remind cancel the pctest gym at 23:59").first().startsWith("Reminder set: cancel the pctest gym"))
        assertTrue(run("remind list pctest jobs in 40 min").first().startsWith("Reminder set: list pctest jobs"))
        assertTrue(run("remind rm 1 pctest chair in 40 min").first().startsWith("Reminder set: rm 1 pctest chair"))
        assertEquals(3, reminders.all().count { "pctest" in it.text })
        // Without a time it says which word names no reminder, and cancels none.
        assertEquals("No reminder 'the'\n'reminders' lists them with numbers", run("remind cancel the pctest gym").single())
        assertEquals("No reminder 'pctest'\n'reminders' lists them with numbers", run("remind rm 1 pctest").single())
        assertEquals(3, reminders.all().count { "pctest" in it.text })
    }

    /** `notes rm` takes a note by id and needs one that's there; a search that finds nothing says so; any other word says how `notes` is used. */
    @Test
    fun notesRemoveByIdAndUsage() {
        run("note pctest plan")
        val n = notes.all().single { it.text == "pctest plan" }
        val usage = commands.lines("notes rm").single()
        assertEquals("Usage: notes rm <n> …\n'notes' lists them with numbers", usage.text)
        assertEquals("notes", usage.ctx.copy)
        assertEquals(
            listOf("No note '#999999'\n'notes' lists them with numbers"),
            run("notes rm #999999")
        )
        assertEquals(
            listOf("Usage: notes [grep <text>|rm <n>]\n'note <text>' adds one"),
            run("notes bogus")
        )
        withLab(Lab.Feature.ANSWERS) { assertEquals(listOf("No note contains 'pctest-bogus'"), run("notes pctest-bogus")) }
        assertEquals(listOf("No note contains 'pctest-nowhere'"), run("notes grep pctest-nowhere"))
        assertEquals(listOf("Removed note: pctest plan"), run("notes rm #${n.id}"))
        assertTrue(notes.all().none { it.id == n.id })
    }

    /** `notes rm`, `remind rm` and `todo pin` take several too, and none when one isn't there. */
    @Test
    fun severalNotesRemindersAndPins() {
        val texts = listOf("pctest one", "pctest two")
        texts.forEach { run("note $it") }
        fun mine() = notes.all().filter { it.text in texts }
        val refs = mine().joinToString(" ") { "#${it.id}" }
        assertEquals(listOf("No note '#999999'\n'notes' lists them with numbers"), run("notes rm $refs #999999"))
        assertEquals(2, mine().size)
        assertEquals(mine().map { "Removed note: ${it.text}" }, run("notes rm $refs"))
        assertTrue(mine().isEmpty())

        texts.forEach { run("remind 30m $it") }
        fun set() = reminders.all().filter { it.text in texts }
        val due = set().joinToString(" ") { "#${it.id}" }
        // Words that name nothing cancel nothing: this may have been meant as a reminder.
        assertEquals(listOf("No reminder 'bags'\n'reminders' lists them with numbers"), run("remind rm $due bags"))
        assertEquals(2, set().size)
        assertEquals(2, run("remind rm $due").size)
        assertTrue(set().isEmpty())

        val two = texts.map { run("todo add $it"); todo(it) }
        run("todo pin ${two.joinToString(" ") { "#${it.id}" }}")
        assertEquals(listOf(true, true), texts.map { todo(it).pinned })
    }

    /** Undo of `notes rm` puts the notes back as they were: their ids, their times, and the pinned one on top. */
    @Test
    fun removedNotesComeBackAsTheyWere() {
        notes.add("pctest older", at = 1_000, pinned = true)
        notes.add("pctest newer", at = 2_000)
        fun mine() = notes.all().filter { it.text.startsWith("pctest") }
        val before = mine()
        assertEquals(listOf("pctest older", "pctest newer"), before.map { it.text })
        run("notes rm ${before.joinToString(" ") { "#${it.id}" }}")
        assertTrue(mine().isEmpty())
        assertEquals("Deleted 2 notes", offered.single().first)
        offered.removeAt(0).second()
        assertEquals(before, mine())

        run("notes rm #${before[1].id}")
        assertEquals("Deleted note", offered.removeAt(0).first)
        // One that isn't there removes none, and offers nothing.
        run("notes rm #${before[0].id} #999999")
        assertTrue(offered.isEmpty())
    }

    /** Undo of `remind rm` sets the reminders again: their repeat, their alarm, and the todo one was the Remind me of. */
    @Test
    fun canceledRemindersComeBackAsTheyWere() {
        run("remind every mon 19:00 pctest bins")
        val bank = todos.add("pctest bank", dueDay = LocalDate.now().plusDays(3), dueTime = LocalTime.of(10, 0), remind = true)
        fun mine() = reminders.all().filter { "pctest" in it.text }
        val before = mine()
        assertEquals(2, before.size)
        assertTrue(before.all { reminderAlarmSet(context, it.id) })

        val said = run("remind cancel ${before.joinToString(" ") { "#${it.id}" }}")
        assertEquals(before.map { "Canceled reminder: ${it.text}" }, said)
        assertTrue(mine().isEmpty())
        assertTrue(before.none { reminderAlarmSet(context, it.id) })
        assertFalse("its Remind me goes off", todos.byId(bank)!!.remind)
        assertEquals("Canceled 2 reminders", offered.single().first)

        offered.removeAt(0).second()
        assertEquals(before, mine())
        assertTrue(before.all { reminderAlarmSet(context, it.id) })
        // It is the todo's again: ticking the todo cancels it.
        assertTrue(todos.byId(bank)!!.remind)
        todos.setDone(bank, true)
        assertEquals(listOf("pctest bins"), mine().map { it.text })

        run("remind rm #${mine().single().id}")
        assertEquals("Canceled reminder", offered.removeAt(0).first)
    }

    /** `todo clear`, `remind past rm` and `remind past clear` have Undo too, one for all they took. */
    @Test
    fun whatWasClearedComesBack() {
        listOf("pctest milk", "pctest eggs").forEach { run("todo add $it"); run("todo done #${todo(it).id}") }
        val finished = todos.all().filter { it.done }
        run("todo clear")
        assertTrue(todos.all().none { it.done })
        assertEquals("Deleted ${finished.size} finished todos", offered.single().first)
        offered.removeAt(0).second()
        assertEquals(finished, todos.all().filter { it.done })

        val past = reminders.past()
        val went = listOf("pctest one", "pctest two").map { reminders.moveToPast(reminders.add(1, it)) }
        val all = reminders.past()
        try {
            run("remind past rm ${went.joinToString(" ") { "#${it.id}" }}")
            assertEquals(past, reminders.past())
            assertEquals("Removed 2 from history", offered.single().first)
            offered.removeAt(0).second()
            assertEquals(all, reminders.past())

            run("remind past clear")
            assertTrue(reminders.past().isEmpty())
            assertEquals("Cleared ${all.size} past reminders", offered.single().first)
            offered.removeAt(0).second()
            assertEquals(all, reminders.past())
            run("todo clear out the pctest garage")
            assertTrue(offered.isEmpty())
        } finally {
            reminders.clearPast()
            reminders.putBack(past)
        }
    }

    /** `remind` alone lists the reminders as `reminders` does; a wrong number or rule says how it's used. */
    @Test
    fun remindListsAndRefusesWhatItCantRead() {
        run("remind 30m pctest tea")
        val listed = run("remind")
        assertEquals(run("reminders"), listed)
        assertEquals(listed, run("remind ls"))
        assertTrue(listed.toString(), listed.any { it.endsWith(". pctest tea") })
        assertEquals(
            "Tap one to put 'remind rm' in the prompt\nOr long-press it → Cancel reminder",
            listed.last()
        )

        val usage = commands.lines("remind rm #999999").single()
        assertEquals("No reminder '#999999'\n'reminders' lists them with numbers", usage.text)
        assertEquals("reminders", usage.ctx.copy)
        assertEquals(
            listOf("Usage: remind every <when> [time] <text>\nWhen: day, weekday, weekend, mon,thu, month 1st or year dec 3\n'at' may come before the time"),
            run("remind every sometimes pctest x"),
        )
        assertEquals(
            listOf("pctest tea"),
            reminders.all().filter { "pctest" in it.text }.map { it.text })
    }

    /** A reminder that isn't today or tomorrow says its date, and its year when it's another one; notifications that are off are said too. */
    @Test
    fun aReminderDaysAwaySaysItsDate() {
        config.set(Keys.CLOCK_24H, "on")
        val today = LocalDate.now()
        val canPost = Notifier.canPost(context, Notifier.CHANNEL_REMINDERS)
        for (day in listOf(today.plusDays(10), today.plusYears(1).plusDays(10))) {
            val pattern = if (day.year == today.year) "EEE d MMM" else "EEE d MMM yyyy"
            val label =
                DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(day) + " 10:00"
            val said = run("remind $day 10:00 pctest dentist")
            assertTrue(
                said.toString(),
                said.first().startsWith("Reminder set: pctest dentist\n$label, in ")
            )
            assertEquals(
                said.toString(),
                !canPost,
                said.any { it.startsWith("Notifications are off") })
            run("reminders")
            assertTrue(
                logs.recent(20).any {
                    it.text.endsWith(". pctest dentist") && it.ctx.values[LogContext.DESC].orEmpty()
                        .startsWith("$label · in ")
                })
            reminders.all().filter { "pctest" in it.text }
                .forEach { ReminderScheduler.cancel(context, it.id); reminders.remove(it.id) }
        }
    }

    /** `allow alarms` opens Android's page for exact alarms when Kolahal may not set them yet, and says so when it may. */
    @Test
    fun allowAlarmsOpensTheAlarmsPage() {
        val said = run("allow alarms")
        if (ReminderScheduler.canBeExact(context)) {
            assertEquals(listOf("Exact alarms are already allowed"), said)
            assertEquals(emptyList<Intent>(), opened.toList())
        } else {
            assertEquals(emptyList<String>(), said)
            val page = opened.single()
            assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, page.action)
            assertEquals("package:${context.packageName}", page.dataString)
        }
    }

    /** `timer 5m tea` sets the clock app's timer without showing it; a bare number is minutes; over a day is refused. */
    @Test
    fun timerSetsTheClockAppsTimer() {
        assertEquals(listOf("Timer 5m — pctest tea"), run("timer 5m pctest tea"))
        with(opened.single()) {
            assertEquals(AlarmClock.ACTION_SET_TIMER, action)
            assertEquals(300, getIntExtra(AlarmClock.EXTRA_LENGTH, 0))
            assertTrue(getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
            assertEquals("pctest tea", getStringExtra(AlarmClock.EXTRA_MESSAGE))
        }
        opened.clear()
        assertEquals(listOf("Timer 25m"), run("timer 25"))
        assertEquals(1_500, opened.single().getIntExtra(AlarmClock.EXTRA_LENGTH, 0))
        assertFalse(opened.single().hasExtra(AlarmClock.EXTRA_MESSAGE))
        opened.clear()
        assertEquals(listOf("Timer 1h 30m"), run("timer 1h30m"))
        assertEquals(5_400, opened.single().getIntExtra(AlarmClock.EXTRA_LENGTH, 0))
        opened.clear()

        // A number and its unit apart, and the label first, with Lab's Answers.
        withLab(Lab.Feature.ANSWERS) {
            assertEquals(listOf("Timer 10m — pctest tea"), run("timer 10 min pctest tea"))
            assertEquals(600, opened.single().getIntExtra(AlarmClock.EXTRA_LENGTH, 0))
            opened.clear()
            assertEquals(listOf("Timer 5m — pctest tea"), run("timer pctest tea 5m"))
            opened.clear()
        }
        assertEquals(listOf("Usage: timer <5m|1h30m|90s|25> [label]"), run("timer pctest tea 5m"))

        assertEquals(listOf("Timers can be at most 24h"), run("timer 25h"))
        assertEquals(listOf("Usage: timer <5m|1h30m|90s|25> [label]"), run("timer soon"))
        assertEquals(emptyList<Intent>(), opened.toList())
        // Alone, it shows the clock app's timers.
        assertEquals(emptyList<String>(), run("timer"))
        assertEquals(AlarmClock.ACTION_SHOW_TIMERS, opened.single().action)
    }

    /** `alarm 7am wake` sets an alarm in the clock app; `alarm`, `alarms` and `stopwatch` open the clock app. */
    @Test
    fun alarmSetsTheClockAppsAlarm() {
        assertEquals(listOf("Alarm 07:00 — pctest wake"), run("alarm 7am pctest wake"))
        with(opened.single()) {
            assertEquals(AlarmClock.ACTION_SET_ALARM, action)
            assertEquals(7, getIntExtra(AlarmClock.EXTRA_HOUR, -1))
            assertEquals(0, getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
            assertEquals("pctest wake", getStringExtra(AlarmClock.EXTRA_MESSAGE))
        }
        opened.clear()
        assertEquals(listOf("Alarm 18:45"), run("alarm 18:45"))
        assertEquals(18, opened.single().getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(45, opened.single().getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
        assertFalse(opened.single().hasExtra(AlarmClock.EXTRA_MESSAGE))
        opened.clear()
        withLab(Lab.Feature.ANSWERS) {
            assertEquals(listOf("Alarm 19:00 every weekday — pctest gym"), run("alarm weekdays 7 pm pctest gym"))
            assertEquals(19, opened.single().getIntExtra(AlarmClock.EXTRA_HOUR, -1))
            assertEquals(listOf(2, 3, 4, 5, 6), opened.single().getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS)?.sorted())
            opened.clear()
            // One day further on than the clock app can be given: a tap sets a reminder.
            with(commands.lines("alarm 2099-12-03 7am pctest").single()) {
                assertTrue(text, text.startsWith("The clock app can't be given a day\nTap to set a reminder for "))
                assertEquals("remind --yes 2099-12-03 07:00 pctest", ctx.values[LogContext.RUN])
            }
        }
        assertEquals(listOf("Usage: alarm <HH:MM|7am> [label]"), run("alarm weekdays 7 pm pctest gym"))
        assertEquals(listOf("Usage: alarm <HH:MM|7am> [label]"), run("alarm 25:00"))
        assertEquals(emptyList<Intent>(), opened.toList())

        assertEquals(emptyList<String>(), run("alarm"))
        assertEquals(emptyList<String>(), run("alarms"))
        assertEquals(
            listOf("Opened the clock app\nAndroid can't open its stopwatch directly"),
            run("stopwatch")
        )
        assertEquals(
            listOf(
                AlarmClock.ACTION_SHOW_ALARMS,
                AlarmClock.ACTION_SHOW_ALARMS,
                AlarmClock.ACTION_SHOW_TIMERS
            ), opened.map { it.action })
    }

    /**
     * `agenda` asks for the calendar first; then the next three days, by day: an event's times, an
     * all-day event, a day with nothing left out; `agenda 1` is today alone. (All-day events first
     * within a day: AgendaTest.)
     */
    @Test
    fun agendaListsTheNextDays() {
        // Another test may have answered no already in this process.
        AllowCommands.answered(com.mtwabpin.kolahal.commands.Accesses.CALENDAR, granted = true)
        if (!Agenda.hasPermission(context)) {
            assertEquals(listOf("Agenda needs calendar access\nTap to allow it"), run("agenda"))
            assertEquals("allow calendar", logs.recent(1).single().ctx.values[LogContext.RUN])
            assertEquals(emptyList<String>(), run("allow calendar"))
            assertEquals(1, calendarAsked)
            // Android said no: a tap on the line that says so opens Kolahal's page in Android's settings.
            AllowCommands.answered(com.mtwabpin.kolahal.commands.Accesses.CALENDAR, granted = false)
            assertEquals(emptyList<String>(), run("allow calendar"))
            assertEquals(1, calendarAsked)
            with(opened.single()) {
                assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, action)
                assertEquals("package:${context.packageName}", dataString)
            }
            opened.clear()
            // As the app asks for it. Not taken back after: Android stops an app whose permission is revoked.
            shell("pm grant ${context.packageName} android.permission.READ_CALENDAR")
        }
        assertEquals(listOf("Calendar is allowed"), run("allow calendar"))
        assertEquals(emptyList<Intent>(), opened.toList())

        config.set(Keys.CLOCK_24H, "on")
        // A calendar an aborted run left would be found first, its events with it.
        shell("content delete --uri $CALENDARS --where account_name='pctest'")
        shell("content insert --uri $CALENDARS --bind account_name:s:pctest --bind account_type:s:LOCAL --bind name:s:pctest --bind calendar_displayName:s:pctest --bind calendar_access_level:i:700 --bind ownerAccount:s:pctest --bind visible:i:1 --bind sync_events:i:1")
        calendar =
            Regex("_id=(\\d+)").find(shell("content query --uri content://com.android.calendar/calendars --projection _id --where account_name='pctest'"))?.groupValues?.get(
                1
            )
        assertNotNull("the test calendar", calendar)
        assertEquals(listOf("Nothing on your calendar in the next 3 days"), run("agenda"))

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val begin = today.plusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val end = begin + 3_600_000
        shell("content insert --uri content://com.android.calendar/events --bind calendar_id:i:$calendar --bind title:s:pctest-standup --bind dtstart:l:$begin --bind dtend:l:$end --bind eventTimezone:s:${zone.id}")
        // All day: from UTC midnight to the next.
        val offsite = today.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        shell("content insert --uri content://com.android.calendar/events --bind calendar_id:i:$calendar --bind title:s:pctest-offsite --bind dtstart:l:$offsite --bind dtend:l:${offsite + 86_400_000} --bind allDay:i:1 --bind eventTimezone:s:UTC")

        val day = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
        val listed = run("agenda")
        assertEquals(
            listOf(
                "Tomorrow · ${day.format(today.plusDays(1))}",
                "10:00–11:00  pctest-standup",
                day.format(today.plusDays(2)),
                "All day      pctest-offsite"
            ),
            listed,
        )
        // The event's line opens that one event at its times.
        val line = logs.recent(10).single { it.text.endsWith("pctest-standup") }
        assertEquals(begin.toString(), line.ctx.values[LogContext.BEGIN])
        assertEquals(end.toString(), line.ctx.values[LogContext.END])
        assertNotNull(line.ctx.values[LogContext.EVENT]?.toLongOrNull())

        assertEquals(listOf("Nothing left on your calendar today"), run("agenda 1"))
        assertEquals(listed, run("agenda someday"))
        withLab(Lab.Feature.ANSWERS) { assertTrue(run("agenda someday").single().startsWith("Usage: agenda")) }
        assertEquals(listed.take(2), run("agenda 2"))

        // With Lab's switch, reminders and todos with a due day join the events, in the order of the day.
        val bins = reminders.add(today.plusDays(1).atTime(8, 0).atZone(zone).toInstant().toEpochMilli(), "pctest bins")
        val rent = todos.add("pctest rent", dueDay = today.plusDays(1), tags = listOf("home"))
        val letter = todos.add("pctest letter", dueDay = today.minusDays(1))
        assertEquals("without it, as before", listed, run("agenda"))
        config.set(Keys.LAB_ON, "on")
        config.set(Lab.Feature.AGENDA.switch!!.key, "on")
        assertEquals(
            listOf(
                "Today · ${day.format(today)}",
                "Overdue      [ ] pctest letter · Yesterday",
                listed[0],
                "08:00        Reminder: pctest bins",
                listed[1],
                "Any time     [ ] pctest rent #home",
            ),
            run("agenda 2"),
        )
        val lines = logs.recent(10)
        assertEquals(bins.id.toString(), lines.single { it.text.endsWith("pctest bins") }.ctx.values[LogContext.REMINDER])
        assertEquals("todo toggle #$rent", lines.single { "pctest rent" in it.text }.ctx.values[LogContext.RUN])
        assertEquals(letter.toString(), lines.single { "pctest letter" in it.text }.ctx.values[LogContext.TODO])
        config.set(Keys.AGENDA_PLANS, "off")
        assertEquals(listed, run("agenda"))
    }

    companion object {
        /** The calendars a test may add and delete, as their sync adapter (a local account: nothing to sync). */
        const val CALENDARS =
            "content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=pctest&account_type=LOCAL"
    }
}
