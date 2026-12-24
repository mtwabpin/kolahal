// LAST_UPDATED: [2026-12-25 Fri 01:03]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.WallpaperManager
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.CrashReportsAside
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TableRows
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.control.WallpaperMatch
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.withLab
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** One test per command family: what each prints and what it changes. */
@RunWith(AndroidJUnit4::class)
class CommandFamiliesTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val config = Config.get(context)
    private val prefs = AppPrefs.get(context)
    private val apps = AppRepository.get(context)
    private var cleared = 0
    private val todoStore = com.mtwabpin.kolahal.productivity.TodoStore.get(context)
    private val noteStore = com.mtwabpin.kolahal.productivity.NoteStore.get(context)
    private val reminderStore = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val crashReports = CrashReportsAside()

    // Its commands and what they print, and the ↑ recall `clear history` empties.
    @get:Rule
    val logLines = LogLinesSince()
    private val commands = CommandRunner(context, object : TerminalUiStub() {
        override fun clearScreen() {
            cleared++
        }
    })
    private val crashDir = File(context.filesDir, "crash")

    @Before
    fun setUp() {
        clearMine()
        apps.refresh()
        eventually(5_000) { apps.apps.value.isNotEmpty() }
    }

    @After
    fun tearDown() {
        prefs.setAlias("tt", null)
        clearMine()
    }

    /** This class's todos, notes and reminders (each says cptest), and the reminders' alarms: a test that fails leaves none behind. */
    private fun clearMine() {
        val todos = com.mtwabpin.kolahal.productivity.TodoStore.get(context)
        todos.all().filter { "cptest" in it.text }.forEach { todos.remove(it.id) }
        val notes = com.mtwabpin.kolahal.productivity.NoteStore.get(context)
        notes.all().filter { "cptest" in it.text }.forEach { notes.remove(it.id) }
        val reminders = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        reminders.all().filter { "cptest" in it.text }.forEach {
            com.mtwabpin.kolahal.productivity.ReminderScheduler.cancel(context, it.id)
            reminders.remove(it.id)
        }
        reminders.past().filter { "cptest" in it.text }.forEach { reminders.removePast(it.id) }
    }

    /** Runs [line] and returns the non-command lines it printed. */
    private fun run(line: String) = commands.run(line)

    @Test
    fun helpListsEveryCommandAndPipesFilterIt() {
        val help = run("help")
        // The commands of the home style the test runs in (TtyCommands), but those off until turned on (t):
        // help leaves them out while they are, as it does any command that is off.
        for (spec in com.mtwabpin.kolahal.commands.TtyCommands.offered(
            com.mtwabpin.kolahal.data.HomeStyles.ttyNow(config)
        ).filter { it.name !in com.mtwabpin.kolahal.commands.CommandsOff.UNTIL_ON }) assertTrue(
            "${spec.name} missing from help",
            spec.name in help
        )
        val grepped = run("help | grep crashes")
        assertTrue(
            grepped.toString(),
            grepped.isNotEmpty() && grepped.all { it.contains("crashes", ignoreCase = true) })
        // A row is found by its description and its arguments too.
        assertTrue(run("help | grep vibrate").contains("ring"))
        assertEquals(2, run("help | grep -v zzz | head 2").size)
        // Last in the line, copy takes the output with Lab's Answers: it isn't printed. The first line, a heading, stays out.
        withLab(Lab.Feature.ANSWERS) {
            assertEquals(listOf("Copied 2 lines"), run("help | grep -v zzz | head 3 | copy"))
            assertEquals(listOf("Copied"), run("= 6*7 | copy"))
            assertTrue(run("help | grep zzzzz | copy").single().startsWith("Nothing to copy"))
        }
    }

    /** Lines of somebody else's words, here a reminder made from a message: what a pipe makes of them is marked as they are. */
    @Test
    fun aPipeKeepsTheMarkOfPeoplesWords(): Unit = withLab(Lab.Feature.ANSWERS) {
        val reminders = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        val at = System.currentTimeMillis() + 3_600_000
        fun marked(line: String) = commands.lines(line).map { it.text to it.ctx.values[LogContext.PERSONAL] }
        reminders.add(at, "cptest own")
        assertEquals(listOf("Copied" to null), marked("remind | grep cptest | copy"))
        reminders.add(at, "cptest theirs", opens = LogContext.of(LogContext.PERSONAL to "1"))
        assertEquals(listOf("Copied 2 lines" to "1"), marked("remind | grep cptest | copy"))
        assertEquals(listOf("Note saved" to "1"), marked("remind | grep cptest | note"))
    }

    /** `help todo` is that command alone; a synonym finds its command, a near miss the nearest ones. */
    @Test
    fun helpForOneCommand() {
        val todo = CommandCatalog.COMMANDS.first { it.name == "todo" }
        val one = run("help todo").map(com.mtwabpin.kolahal.data.StyledText::plain)
        assertEquals("todo", one.first().trim())
        assertTrue(one.toString(), todo.help in one && todo.uses.all { it.first in one })
        val cls = run("help cls").map(com.mtwabpin.kolahal.data.StyledText::plain)
        assertTrue(cls.toString(), cls.first().trim() == "clear" && "Also known as cls" in cls)
        assertTrue(run("help tod").toString(), "todo" in run("help tod"))
        assertTrue(run("help zzzzzz").single().startsWith("No command called 'zzzzzz'"))
        assertTrue(run("help flashlight").single().startsWith("No command called 'flashlight'"))
        assertFalse(run("flashlight on").single().contains("torch"))
        withLab(Lab.Feature.ANSWERS) {
            // A command by what it does, also in more than one word.
            assertTrue(run("help flashlight").toString(), "torch" in run("help flashlight"))
            assertTrue("brightness" in run("help change the brightness"))
            // Another word for a command: the line that does it, to tap.
            with(commands.lines("flashlight on").single()) {
                assertEquals("Command not found: flashlight\nDid you mean 'torch on'?\nTap to put it in the prompt", text)
                assertEquals("torch on ", ctx.values[LogContext.COMMAND])
            }
        }
    }

    /** Arithmetic is answered at once, the number large with the sum under it; what has no answer says why. */
    @Test
    fun calculatorAnswersHere() {
        assertEquals(
            listOf(com.mtwabpin.kolahal.data.StyledText.stats(listOf("1024" to "2^10"))),
            run("= 2^10")
        )
        assertEquals(
            listOf("12 15% of 80"),
            run("= 15% of 80").map(com.mtwabpin.kolahal.data.StyledText::plain)
        )
        assertEquals(listOf("1/0: can't divide by zero"), run("= 1/0"))
    }

    /** Without Lab's Answers such a line is no command. */
    @Test
    fun withoutLabALineAloneIsNotAnswered() {
        for (line in listOf("2^10", "5 km in mi", "days until 2099-03-14", "555-1234")) {
            assertTrue(line, run(line).single().startsWith("Command not found"))
        }
        assertTrue(run("date until 2099-03-14").single().startsWith("Unknown place 'until 2099-03-14'"))
    }

    /** A sum, a conversion or a question about a day needs no command; a phone number is offered to `call`. */
    @Test
    fun answersWithoutACommand(): Unit = withLab(Lab.Feature.ANSWERS) {
        fun said(line: String) = run(line).single().let(com.mtwabpin.kolahal.data.StyledText::plain)
        assertEquals("1024 2^10", said("2^10"))
        assertTrue(said("5 km in mi").startsWith("3.1069 mi"))
        assertTrue(said("days until 2099-03-14").contains("Until"))
        assertEquals("1/0: can't divide by zero", said("1/0"))
        with(commands.lines("555-1234").single()) {
            assertEquals("Command not found: 555-1234\nDid you mean 'call 555-1234'?\nTap to put it in the prompt", text)
            assertEquals("call 555-1234 ", ctx.values[LogContext.COMMAND])
        }
        assertTrue(said("zzcptest 5").startsWith("Command not found"))
    }

    @Test
    fun unitConversion() {
        val out = run("= 5 km in mi")
        assertTrue(out.toString(), out.single().contains("3.1"))
    }

    /** [item]'s number in [list], as `todo`, `notes` and `reminders` number them: the phone's own may come first. */
    private fun <T> numberOf(list: List<T>, item: (T) -> Boolean) = list.indexOfFirst(item) + 1

    @Test
    fun todoAddDoneClear() {
        assertTrue(run("todo cptest milk").any { it.endsWith("[ ] cptest milk") })
        assertTrue(run("todo").any { it.endsWith("[ ] cptest milk") })
        run("todo done ${numberOf(todoStore.all()) { it.text == "cptest milk" }}")
        assertTrue(todoStore.all().single { it.text == "cptest milk" }.done)
        assertTrue(run("todo").none { it.endsWith("cptest milk") })
        // `todo clear` takes every finished todo: the phone's own are set aside meanwhile.
        val others = TableRows.take(
            Db.get(context).writableDatabase,
            "todos",
            "done = 1 AND text != ?",
            "cptest milk"
        )
        others.rows.forEach { todoStore.remove(it.getAsLong("id")) }
        try {
            assertEquals(listOf("Cleared 1 finished todo"), run("todo clear"))
        } finally {
            others.putBack()
        }
        assertTrue(todoStore.all().none { it.text == "cptest milk" })
        assertTrue(run("todo all").none { it.endsWith("cptest milk") })
    }

    /**
     * `todo <text> due <when>` adds a todo with its day, `todo due` sets or clears it, and the lines
     * say the chip's words; `todo pin` puts one first in the list's numbers, `todo unpin` lets it go.
     */
    @Test
    fun todoDueAndPin() {
        val today = java.time.LocalDate.now()
        assertTrue(run("todo cptest rent due tomorrow").any { it.endsWith("[ ] cptest rent · Tomorrow") })
        assertEquals(today.plusDays(1), todoStore.all().single { it.text == "cptest rent" }.dueDay)
        fun number() = numberOf(todoStore.all()) { it.text == "cptest rent" }
        val timed = run("todo due ${number()} today 18:30")
        assertTrue(timed.toString(), timed.any { "[ ] cptest rent · Today " in it })
        val dated = todoStore.all().single { it.text == "cptest rent" }
        assertEquals(today, dated.dueDay)
        assertEquals(java.time.LocalTime.of(18, 30), dated.dueTime)
        assertTrue(run("todo due ${number()} someday").first().startsWith("Usage: todo due"))
        assertTrue(run("todo due ${number()} none").any { it.endsWith("[ ] cptest rent") })
        assertNull(todoStore.all().single { it.text == "cptest rent" }.dueDay)
        // "due" in the middle of a todo is its text.
        run("todo cptest pay the dues")
        assertNull(todoStore.all().single { it.text == "cptest pay the dues" }.dueDay)

        assertEquals(listOf("Pinned to the top: cptest rent"), run("todo pin ${number()}"))
        assertTrue(todoStore.all().single { it.text == "cptest rent" }.pinned)
        assertEquals(1, number())
        assertEquals(listOf("Unpinned: cptest rent"), run("todo unpin 1"))
        assertEquals(listOf("Not pinned: cptest rent"), run("todo unpin ${number()}"))
        assertFalse(todoStore.all().single { it.text == "cptest rent" }.pinned)
    }

    /**
     * A `#tag` typed in a todo makes it a tag and leaves the text; the line shows it after the text.
     * `todo #tag` lists that tag's todos by their numbers in the whole list; `todo tag` and `todo untag`
     * add and take away tags; a word that is no tag says what one is.
     */
    @Test
    fun todoTags() {
        val added = run("todo add cptest rent #CpTestHome due tomorrow")
        assertTrue(added.toString(), added.any { it.endsWith("[ ] cptest rent #cptesthome · Tomorrow") })
        val rent = todoStore.all().single { it.text == "cptest rent" }
        assertEquals(listOf("cptesthome"), rent.tags)
        run("todo cptest milk")
        // "Room #4" stays text.
        run("todo cptest room #4")
        assertTrue(todoStore.all().single { it.text == "cptest room #4" }.tags.isEmpty())

        fun number() = numberOf(todoStore.all()) { it.text == "cptest rent" }
        val listed = run("todo #cptesthome")
        assertEquals(listed.toString(), 2, listed.size)
        assertTrue(listed.toString(), listed[0].trimStart().startsWith("${number()}. [ ] cptest rent #cptesthome"))
        assertEquals("1 open tagged #cptesthome", listed[1])

        val milk = numberOf(todoStore.all()) { it.text == "cptest milk" }
        assertTrue(run("todo tag $milk cptesthome #CpTestShop").any { it.endsWith("[ ] cptest milk #cptesthome #cptestshop") })
        assertEquals(listOf("cptesthome", "cptestshop"), todoStore.all().single { it.text == "cptest milk" }.tags)
        assertEquals(2, run("todo #cptesthome").size - 1)
        assertTrue(run("todo untag $milk cptesthome").any { it.endsWith("[ ] cptest milk #cptestshop") })
        assertEquals(listOf("cptestshop"), todoStore.all().single { it.text == "cptest milk" }.tags)
        assertEquals(listOf("Todo $milk has no tag #cptestnone"), run("todo untag $milk cptestnone"))
        assertTrue(run("todo tag $milk 4th").first().startsWith("Not a tag: '4th'"))
        assertEquals(listOf("No todos tagged #cptestnone\n'todo <text> #cptestnone' adds one"), run("todo #cptestnone"))
    }

    @Test
    fun notesAddFindRemove() {
        assertTrue(run("note cptest idea").single().startsWith("Note saved"))
        assertTrue(run("notes").any { it.contains("cptest idea") })
        assertTrue(run("notes grep cptest").any { it.contains("cptest idea") })
        assertTrue(
            run("notes rm ${numberOf(noteStore.all()) { "cptest idea" in it.text }}").single()
                .contains("cptest idea")
        )
        assertTrue(noteStore.all().none { "cptest idea" in it.text })
        assertTrue(run("notes").none { it.contains("cptest idea") })
    }

    @Test
    fun remindListCancel() {
        assertTrue(run("remind 10m cptest tea").first().contains("cptest tea"))
        assertTrue(run("reminders").any { it.contains("cptest tea") })
        assertEquals(
            "Canceled reminder: cptest tea",
            run("remind rm ${numberOf(reminderStore.all()) { "cptest tea" in it.text }}").single()
        )
        assertTrue(reminderStore.all().none { "cptest tea" in it.text })
        assertTrue(run("reminders").none { it.contains("cptest tea") })
        assertTrue(run("remind someday x").single().startsWith("Usage: remind"))
    }

    /**
     * `remind past`: the ones that went off, the last one first, each with when it went off; a tap puts
     * it in the prompt again, in 10 minutes. `remind past rm` removes one and `remind past clear` all,
     * and a reminder whose text starts with past is set as one.
     */
    @Test
    fun remindPastListsRemovesAndClears() {
        val older = reminderStore.moveToPast(reminderStore.add(1, "cptest older"), at = System.currentTimeMillis() - 60_000L)
        val newer = reminderStore.moveToPast(reminderStore.add(1, "cptest newer"))
        val out = run("remind past")
        val first = out.indexOfFirst { it.endsWith(". cptest newer") }
        assertTrue(out.toString(), first >= 0 && first < out.indexOfFirst { it.endsWith(". cptest older") })
        assertTrue(out.last(), out.last().startsWith("${reminderStore.past().size} past reminder"))
        val line = logs.recent(50).first { it.text.endsWith(". cptest newer") }
        assertEquals("remind 10m cptest newer", line.ctx.command)
        assertEquals(newer.id.toString(), line.ctx.values[com.mtwabpin.kolahal.data.LogContext.PAST_REMINDER])
        assertTrue(line.ctx.values[com.mtwabpin.kolahal.data.LogContext.DESC].orEmpty().startsWith("Today "))

        assertEquals("Removed from history: cptest older", run("remind past rm #${older.id}").single())
        assertEquals(null, reminderStore.pastById(older.id))
        assertTrue(run("remind past rm").single().startsWith("Usage: remind past rm"))
        assertTrue(run("remind 10m past cptest bills").first().startsWith("Reminder set: past cptest bills\n"))

        // Clear takes them all; whatever the phone held comes back after.
        val before = reminderStore.past()
        try {
            val n = before.size
            assertEquals("Cleared $n past reminder${if (n == 1) "" else "s"}", run("remind past clear").single())
            assertTrue(run("remind past").single().startsWith("No past reminders\n"))
            assertEquals("No past reminders to clear", run("remind past clear").single())
        } finally {
            reminderStore.putBack(before)
        }
    }

    /** A time typed for before 6 AM sets nothing until it's tapped, and says what else it could mean. */
    @Test
    fun aTimeBeforeSixAsksFirst() {
        val store = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        fun mine() = store.all().filter { "cptest" in it.text }
        fun time(r: com.mtwabpin.kolahal.productivity.Reminder) =
            java.time.Instant.ofEpochMilli(r.at).atZone(java.time.ZoneId.systemDefault())
                .toLocalTime()

        fun cancelAll() = mine().forEach {
            com.mtwabpin.kolahal.productivity.ReminderScheduler.cancel(context, it.id)
            store.remove(it.id)
        }

        /** What tapping the newest line starting with [start] runs. */
        fun tap(start: String) = run(
            logs.recent(20)
                .last { it.text.startsWith(start) }.ctx.values.getValue(com.mtwabpin.kolahal.data.LogContext.RUN)
        )
        try {
            val asked = run("remind tomorrow 2 cptest tickets")
            assertEquals(asked.toString(), 3, asked.size)
            assertTrue(
                asked[0],
                asked[0].startsWith("Not set yet: cptest tickets\nTomorrow ") && asked[0].endsWith(" is before 6 AM")
            )
            assertTrue(asked[1], asked[1].startsWith("Tap to set it for tomorrow "))
            assertTrue(
                asked[2],
                asked[2].startsWith("Or tap to set it for tomorrow ") && asked[2].endsWith(": 2 cptest tickets")
            )
            assertEquals(emptyList<Any>(), mine())

            // Either reading, and tapped twice it's still one reminder.
            assertTrue(tap("Tap to set it").first().startsWith("Reminder set: cptest tickets\nTomorrow "))
            assertEquals("cptest tickets", mine().single().text)
            assertEquals(java.time.LocalTime.of(2, 0), time(mine().single()))
            assertEquals(listOf("Already set: cptest tickets"), tap("Tap to set it"))
            assertEquals(1, mine().size)
            cancelAll()
            assertTrue(tap("Or tap to set it").first().startsWith("Reminder set: 2 cptest tickets\nTomorrow "))
            assertEquals("2 cptest tickets", mine().single().text)
            assertEquals(java.time.LocalTime.of(9, 0), time(mine().single()))
            cancelAll()

            // Any time typed for then, with nothing else to offer when it says what it means.
            for (typed in listOf("5:59", "at 2", "tomorrow at 2", "12am", "tomorrow 5am")) {
                assertEquals(typed, 2, run("remind $typed cptest x").size)
                assertEquals(typed, emptyList<Any>(), mine())
            }
            run("remind every day 2:30 cptest pills").let {
                assertTrue(
                    it.toString(),
                    it[1].endsWith(", then every day")
                )
            }
            assertEquals(emptyList<Any>(), mine())
            tap("Tap to set it").first().let {
                assertTrue(it, it.startsWith("Reminder set: cptest pills\n") && it.endsWith(", then every day"))
            }
            assertEquals("day", mine().single().repeat)
            assertEquals(listOf("Already set: cptest pills"), tap("Tap to set it"))
            cancelAll()

            // From 6 on, a duration, or --yes: it's set at once.
            for (typed in listOf(
                "6:00",
                "tomorrow 9",
                "10m",
                "in 2h",
                "--yes 5:00",
                "--yes tomorrow 2"
            )) {
                assertTrue(
                    typed,
                    run("remind $typed cptest x").first().startsWith("Reminder set: cptest x\n")
                )
                assertEquals(typed, 1, mine().size)
                cancelAll()
            }
        } finally {
            cancelAll()
        }
    }

    /** A repeating reminder is set again for its next time when it fires; Snooze adds a one-off copy. */
    @Test
    fun aRepeatingReminderComesBack() {
        val store = com.mtwabpin.kolahal.productivity.ReminderStore.get(context)
        fun mine() = store.all().filter { it.text == "cptest pills" }
        try {
            // The reminder's text on the first line, when it comes and that it repeats under it.
            val set = run("remind every day 8:00 cptest pills").first()
            assertTrue(set, set.startsWith("Reminder set: cptest pills\n"))
            assertTrue(set, set.endsWith(", then every day"))
            val r = mine().single()
            assertEquals("day", r.repeat)
            assertEquals("08:00", r.time)
            assertTrue(
                run("reminders").toString(),
                logs.recent(20)
                    .any { it.ctx.values[com.mtwabpin.kolahal.data.LogContext.DESC]?.endsWith("every day") == true })

            // Its time comes. An alarm before that does nothing (ReminderFiringTest.oneStillAheadDoesNotFire).
            val due = System.currentTimeMillis() - 1_000
            store.setAt(r.id, due, null)
            context.sendBroadcast(
                android.content.Intent(
                    context,
                    com.mtwabpin.kolahal.productivity.ReminderReceiver::class.java
                )
                    .putExtra(com.mtwabpin.kolahal.productivity.ReminderScheduler.EXTRA_ID, r.id),
            )
            waitUntil("set for the next day") { mine().singleOrNull()?.at?.let { it > due } == true }
            val next = java.time.Instant.ofEpochMilli(mine().single().at)
                .atZone(java.time.ZoneId.systemDefault())
            assertEquals(java.time.LocalTime.of(8, 0), next.toLocalTime())

            context.sendBroadcast(
                android.content.Intent(
                    context,
                    com.mtwabpin.kolahal.productivity.ReminderActionReceiver::class.java
                )
                    .setAction(com.mtwabpin.kolahal.productivity.ReminderActionReceiver.ACTION_SNOOZE)
                    .putExtra(com.mtwabpin.kolahal.productivity.ReminderScheduler.EXTRA_ID, r.id)
                    .putExtra(
                        com.mtwabpin.kolahal.productivity.ReminderActionReceiver.EXTRA_TEXT,
                        "cptest pills"
                    )
                    .putExtra(
                        com.mtwabpin.kolahal.productivity.ReminderActionReceiver.EXTRA_MINUTES,
                        10
                    ),
            )
            waitUntil("a snoozed copy") { mine().size == 2 }
            val snoozed = mine().single { it.repeat == null }
            assertTrue(kotlin.math.abs(snoozed.at - (System.currentTimeMillis() + 600_000)) < 60_000)
        } finally {
            mine().forEach {
                com.mtwabpin.kolahal.productivity.ReminderScheduler.cancel(
                    context,
                    it.id
                ); store.remove(it.id)
            }
        }
    }

    /** `plugin set` checks an option that is a number or a time as its field in the sheet does, and stores it as the plugin reads it. */
    @Test
    fun optionsWithAFieldAreCheckedAtThePrompt() {
        val repo = com.mtwabpin.kolahal.data.ScriptRepository.get(context)
        val s = repo.create(
            "cptestfield",
            com.mtwabpin.kolahal.data.ScriptLang.LUA,
            "-- @option goal 8 [number 0..20] Glasses\n-- @option at 07:30 [time] When\nreturn 1"
        )
        try {
            assertEquals(listOf("cptestfield: goal = 12"), run("plugin set cptestfield goal 12"))
            assertEquals("goal must be a whole number from 0 to 20", run("plugin set cptestfield goal 40").single())
            assertEquals(listOf("cptestfield: goal = 12"), run("plugin set cptestfield goal"))
            assertEquals(listOf("cptestfield: at = 06:05"), run("plugin set cptestfield at 6:05"))
            assertEquals("at must be a time\nWrite it as 07:30", run("plugin set cptestfield at soon").single())
        } finally {
            repo.delete(s.id)
        }
    }

    /** `script set` lists a script's options, changes one, and puts its default back. */
    @Test
    fun scriptSetChangesAnOption() {
        val repo = com.mtwabpin.kolahal.data.ScriptRepository.get(context)
        val s = repo.create(
            "cptestopt",
            com.mtwabpin.kolahal.data.ScriptLang.LUA,
            "-- @option city London The city\nreturn 1"
        )
        try {
            assertTrue(
                run("script set cptestopt").toString(),
                run("script set cptestopt").any { it.startsWith("city") && it.endsWith("London (default)") })
            assertEquals(
                listOf("cptestopt: city = New York"),
                run("script set cptestopt city New York")
            )
            assertTrue(run("script set cptestopt").any { it.startsWith("city") && it.endsWith("New York") })
            assertEquals(
                listOf("cptestopt: city reset to default, London"),
                run("script set cptestopt city --reset")
            )
            // An empty text, and the option's name alone still says its value.
            assertEquals(listOf("cptestopt: city = \"\""), run("plugin set cptestopt city \"\""))
            assertEquals(listOf("cptestopt: city = \"\""), run("plugin set cptestopt city"))
            assertEquals("", com.mtwabpin.kolahal.script.ScriptOptions(context).values(s.name, com.mtwabpin.kolahal.script.ScriptMeta.options(s.code))["city"])
            assertTrue(
                run("script set cptestopt town x").single()
                    .startsWith("cptestopt has no @option town")
            )
        } finally {
            repo.delete(s.id)
        }
    }

    /** `backup every` sets automatic backups, which schedule themselves, and asks for a folder when there is none. */
    @Test
    fun backupEverySchedulesBackups() {
        val wm = androidx.work.WorkManager.getInstance(context)
        fun state() = wm.getWorkInfosForUniqueWork("auto-backup").get().lastOrNull()?.state
        // The first backup starts by itself, at any moment from here on. With no folder it fails, and says
        // so in the log: not a line of the command this test ran.
        val failed = "Automatic backup failed"
        fun said(line: String) = run(line).filterNot { it.startsWith(failed) }
        val before = logs.maxId()
        try {
            assertTrue(said("backup every weekly").first().startsWith("Backing up weekly to "))
            assertEquals("weekly", config[Keys.BACKUP_AUTO])
            val scheduled =
                setOf(androidx.work.WorkInfo.State.ENQUEUED, androidx.work.WorkInfo.State.RUNNING)
            assertTrue("scheduled: ${state()}", eventually(5_000) { state() in scheduled })
            // Over and done with, so its line can't turn up in the next test's output.
            eventually(3_000) {
                logs.recent(50).any { it.id > before && it.text.startsWith(failed) }
            }
            assertEquals(
                listOf("Usage: backup every <daily|weekly|off>"),
                said("backup every hourly")
            )
            assertEquals(listOf("Automatic backups off"), said("backup every off"))
            assertTrue(
                "canceled: ${state()}",
                eventually(5_000) { state() == androidx.work.WorkInfo.State.CANCELLED })
        } finally {
            config.reset(Keys.BACKUP_AUTO)
        }
    }

    @Test
    fun sourceOpensGitHub() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val opened = mutableListOf<Intent>()
        val browser = object : android.app.Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): android.app.Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                opened += intent
                return android.app.Instrumentation.ActivityResult(0, null)
            }
        }
        instrumentation.addMonitor(browser)
        try {
            assertEquals(listOf("Opened https://github.com/mtwabpin/kolahal"), run("source"))
            assertEquals("https://github.com/mtwabpin/kolahal", opened.single().dataString)
        } finally {
            instrumentation.removeMonitor(browser)
        }
        assertTrue(run("help").any { it.contains("source") })
    }

    /** It says whose the wallpaper is, asks before replacing one, and doesn't ask twice. */
    @Test
    fun wallpaperCommand() {
        val wallpapers = WallpaperManager.getInstance(context)
        val system = WallpaperManager.FLAG_SYSTEM
        WallpaperMatch.forget(context)
        try {
            assertTrue(
                run("wallpaper").first().startsWith("Home screen wallpaper: your own\n")
            )
            assertEquals(listOf("Usage: wallpaper [theme|shader <name>|live]"), run("wallpaper bogus"))

            val before = wallpapers.getWallpaperId(system)
            val asked = run("wallpaper theme")
            assertTrue(asked.toString(), asked.first().contains("can't restore the old one"))
            assertEquals("Tap to replace it", asked.last())
            assertEquals("wallpaper theme --yes", logs.recent(1).last().ctx.values[LogContext.RUN])
            assertEquals("only asked so far", before, wallpapers.getWallpaperId(system))

            // Before home has shown a theme, the color isn't known: it refuses and paints nothing.
            WallpaperMatch.themeColor = null
            assertTrue(
                run("wallpaper theme --yes").single()
                    .startsWith("The theme's color isn't known yet\n")
            )
            assertEquals("nothing painted", before, wallpapers.getWallpaperId(system))
            // Home applying a theme tells it the color, as MainActivity does.
            WallpaperMatch.follow(context, android.graphics.Color.rgb(0x29, 0x28, 0x28))
            assertTrue(
                run("wallpaper theme --yes").single().startsWith("Home screen wallpaper set\n")
            )
            assertNotEquals(before, wallpapers.getWallpaperId(system))
            // The lock screen keeps the wallpaper it had, which may have a line of its own after this one.
            assertTrue(run("wallpaper").first().contains("follows the theme"))
            val ours = wallpapers.getWallpaperId(system)
            assertEquals(
                listOf("Your wallpaper already follows the theme"),
                run("wallpaper theme")
            )
            assertEquals(ours, wallpapers.getWallpaperId(system))
        } finally {
            WallpaperMatch.forget(context)
            wallpapers.clear(system or WallpaperManager.FLAG_LOCK)
        }
    }

    /** `wallpaper shader` refuses what can't be a wallpaper, as `shader wallpaper` did; `shader wallpaper` is no command. */
    @Test
    fun wallpaperShaderRefuses() {
        assertEquals(listOf("Usage: wallpaper [theme|shader <name>|live]"), run("wallpaper shader"))
        assertEquals(listOf("No shader 'zz-none'\n'shader' lists them"), run("wallpaper shader zz-none"))
        if (android.os.Build.VERSION.SDK_INT >= com.mtwabpin.kolahal.shader.Shaders.MIN_SDK) {
            assertEquals(listOf("Shader hearts can't be used\nHearts is a one-off: it plays once"), run("wallpaper shader hearts"))
            assertEquals(listOf("Shader crt can't be used\nCrt works on text, and a wallpaper has none"), run("wallpaper shader crt"))
        }
        assertEquals(listOf("No shader 'wallpaper'\n'shader' lists them"), run("shader wallpaper pond"))
        assertEquals("shader", logs.recent(1).last().ctx.values[LogContext.COPY])
    }

    /**
     * `calls` prints call lines, as the ones logged by themselves are, so they stay out of backups;
     * the newest call first.
     */
    @Test
    fun callsPrintsCallLines() {
        val older = "5550142"
        val newer = "5550143"
        shell("pm grant ${context.packageName} android.permission.READ_CALL_LOG")
        val now = System.currentTimeMillis()
        shell("content insert --uri content://call_log/calls --bind number:s:$older --bind type:i:1 --bind date:l:${now - 60_000} --bind duration:l:5")
        shell("content insert --uri content://call_log/calls --bind number:s:$newer --bind type:i:2 --bind date:l:$now --bind duration:l:7")
        val before = logs.maxId()
        try {
            commands.processor.run("calls 5")
            val lines = logs.recent(50).filter { it.id > before && it.kind != LogKind.COMMAND }
            val numbers = lines.mapNotNull { it.ctx.values[LogContext.PHONE] }
            assertTrue(lines.toString(), older in numbers && newer in numbers)
            assertTrue(numbers.toString(), numbers.indexOf(newer) < numbers.indexOf(older))
            assertTrue(
                lines.toString(),
                lines.all { it.source == com.mtwabpin.kolahal.calls.CallEvents.SOURCE })
        } finally {
            logs.recent(50).filter { it.id > before }.forEach { logs.delete(it.id) }
            // No shell runs these: no spaces or quotes round the condition, or it matches nothing.
            for (number in listOf(
                older,
                newer
            )) shell("content delete --uri content://call_log/calls --where number='$number'")
        }
    }

    @Test
    fun crashesListAndClear() {
        assertTrue(run("crashes").single().startsWith("No crash reports"))
        crashDir.mkdirs()
        File(crashDir, "20260101-120000-crash.txt").writeText(
            "Kolahal crash report\nKolahal 0.0 (1, debug)\nAndroid\nWhen: x\nWhat: crash in test, thread main\n\njava.lang.IllegalStateException: boom\n\tat a.b(c:1)\n",
        )
        val listed = run("crashes")
        assertTrue(
            listed.toString(),
            listed.first().startsWith("#1 crash") && listed.first()
                .endsWith("IllegalStateException: boom")
        )
        assertTrue(run("crashes share 5").single().startsWith("No crash report 5"))
        assertTrue(run("crashes bogus").single().startsWith("Usage: crashes"))
        assertEquals(listOf("Deleted 1 crash report"), run("crashes clear"))
        assertEquals(listOf("No crash reports to delete"), run("crashes clear"))
        assertFalse(crashDir.listFiles().orEmpty().any())
    }

    @Test
    fun configGetSetReset() {
        assertEquals(listOf("font.size = 14"), run("config get font.size"))
        assertEquals(listOf("font.size = 14", "clock.24h = ${if (config[Keys.CLOCK_24H]) "on" else "off"}"), run("config get font.size clock.24h"))
        run("config set clock.24h on")
        assertTrue(config[Keys.CLOCK_24H])
        run("config reset clock.24h")
        assertFalse(config[Keys.CLOCK_24H])
        assertTrue(run("config set no.such.key 1").single().startsWith("Unknown setting"))
    }

    @Test
    fun fontSansSetsTheMode() {
        assertEquals(listOf("font.sans = prompt"), run("font sans prompt"))
        assertEquals("prompt", config[Keys.FONT_SANS])
        assertTrue(run("font sans bogus").single().startsWith("Invalid value"))
        assertEquals("prompt", config[Keys.FONT_SANS])
        assertTrue(run("font sans").single().startsWith("font.sans = prompt"))
        assertTrue(run("font").any { it.startsWith("System font: prompt") })
    }

    @Test
    fun historyAndClear() {
        run("echo cptest-one")
        assertTrue(run("history").contains("echo cptest-one"))
        assertEquals(listOf("Command history cleared"), run("clear history"))
        assertFalse(run("history").contains("echo cptest-one"))
        val before = cleared
        run("clear")
        assertEquals(before + 1, cleared)
    }

    @Test
    fun aliasesAreListed() {
        run("alias tt = echo cptest")
        assertTrue(run("alias").any { it.contains("tt") && it.contains("echo cptest") })
    }

    @Test
    fun pinAndUnpinApp() {
        val app = apps.apps.value.first { it.profile.kind == ProfileKind.PERSONAL }
        try {
            run("pin ${app.label}")
            assertTrue(prefs.isPinned(app.key))
            run("unpin ${app.label}")
            assertFalse(prefs.isPinned(app.key))
        } finally {
            prefs.setPinned(app.key, false)
        }
    }

    @Test
    fun setupTextAndDeviceCommands() {
        val setup = run("setup text")
        assertTrue(
            setup.toString(),
            setup.first().startsWith("Setup") && setup.size > 1 && setup.drop(1)
                .all { it.startsWith("[") })
        assertTrue(run("date").single().isNotBlank())
        // The time elsewhere: each place on a line of its own, the detail in its second column.
        assertEquals(listOf("Tokyo", "New York"), run("date tokyo new york"))
        assertTrue(run("date nowhere").single().startsWith("Unknown place"))
        // A day: how far away it is, and a tap starts a reminder on it.
        withLab(Lab.Feature.ANSWERS) {
            with(commands.lines("date until 2099-03-14").single()) {
                assertTrue(text, text.contains("days") && text.contains("2099"))
                assertEquals("remind 2099-03-14 ", ctx.values[LogContext.COMMAND])
            }
        }
        // The title, the day names, and four to six weeks (a February starting on the week's first day has four).
        val cal = run("cal")
        assertTrue(cal.toString(), cal.size in 6..8 && cal[1].trim().split(" ").size == 7)
        assertTrue(run("cal nope").single().startsWith("Unknown month"))
    }
}
