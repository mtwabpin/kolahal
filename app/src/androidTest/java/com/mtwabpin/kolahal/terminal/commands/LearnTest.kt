// LAST_UPDATED: [2026-12-24 Thu 14:59]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.Application
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogMarks
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.terminal.Lessons
import com.mtwabpin.kolahal.terminal.Suggestion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lab's Learn commands: what `help learn` prints, when a lesson is learned, and `help` as before while it is off. */
@RunWith(AndroidJUnit4::class)
class LearnTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val logs = LogRepository.get(app)
    private val prefs = Stores.TIPS.open(app)
    private val commands = CommandRunner(app)
    private var current: String? = null
    private var learned: Set<String>? = null

    @Before
    fun setUp() {
        current = prefs.getString(LearnCommands.CURRENT, null)
        learned = prefs.getStringSet(LearnCommands.LEARNED, null)?.toSet()
        clear()
        // Nothing typed before the test counts.
        logs.marks.set(LogMarks.HISTORY_FROM to logs.maxId().toString())
    }

    @After
    fun tearDown() = prefs.edit(commit = true) {
        putString(LearnCommands.CURRENT, current)
        putStringSet(LearnCommands.LEARNED, learned)
    }

    private fun clear() = prefs.edit(commit = true) {
        remove(LearnCommands.CURRENT)
        remove(LearnCommands.LEARNED)
    }

    private fun turnOn() {
        config.set(Keys.LAB_ON, "on")
        config.set(Lab.Feature.LEARN.switch!!.key, "on")
    }

    private fun plain(lines: List<LogEntry>) = lines.map { StyledText.plain(it.text) }
    private fun List<LogEntry>.withText(part: String) = single { part in StyledText.plain(it.text) }

    @Test
    fun aLessonIsLearnedByRunningItsCommand() {
        turnOn()
        val lesson = commands.lines("help learn cal")
        assertTrue(plain(lesson).toString(), plain(lesson).first().startsWith("cal · "))
        assertTrue("Shows the month as a calendar" in plain(lesson))
        // A tap puts the line to try in the prompt.
        assertEquals("cal ", lesson.withText("Try it").ctx.command)

        // Another command leaves it waiting.
        assertTrue(plain(commands.lines("echo hello")).none { "learned" in it })
        val ran = commands.lines("cal")
        assertTrue(plain(ran).toString(), plain(ran).any { it.endsWith("cal learned") })
        assertEquals("cal dec ", ran.withText("Another month").ctx.command)
        assertEquals("help learn", ran.withText("Next").ctx.values[LogContext.RUN])
        // Once: the same command again says nothing more.
        assertTrue(plain(commands.lines("cal")).none { "learned" in it })
        // The first lesson not known yet.
        assertTrue(plain(commands.lines("help learn")).first().startsWith("todo · 1 of "))
        assertTrue(plain(commands.lines("help learn next")).first().startsWith("remind · "))
    }

    @Test
    fun aCommandThatFailsTeachesNothing() {
        turnOn()
        commands.lines("help learn theme")
        val failed = commands.lines("theme zqnone")
        assertTrue(failed.any { it.kind == LogKind.ERROR })
        assertTrue(plain(failed).none { "learned" in it })
        assertEquals("theme", prefs.getString(LearnCommands.CURRENT, null))
    }

    @Test
    fun theListIsWhatIsLeft() {
        turnOn()
        config.set(Keys.COMMANDS_OFF, "tts")
        commands.lines("cal")
        val list = commands.lines("help learn list")
        val rows = list.filter { it.ctx.values[LogContext.NAME_COL] != null }
        assertEquals("help learn todo", rows.first().ctx.values[LogContext.RUN])
        // What was typed is known, and a command turned off has no lesson.
        assertTrue(rows.none { it.text == "cal" || it.text == "tts" })
        assertTrue(plain(list).last().let { it.startsWith("You know") && "cal" in it })
        assertTrue(commands.lines("help learn zqnone").single().kind == LogKind.ERROR)

        prefs.edit(commit = true) { putStringSet(LearnCommands.LEARNED, Lessons.ALL.map { it.command }.toSet()) }
        assertTrue(plain(commands.lines("help learn")).single().startsWith("You know every command here"))
    }

    @Test
    fun helpAndCompletionHaveTheWord() {
        turnOn()
        assertTrue(plain(commands.lines("help help")).any { it.startsWith("help learn") })
        assertTrue("help learn" in completions("help le"))
        assertEquals(setOf("help learn next", "help learn list"), completions("help learn ").toSet())
    }

    private fun completions(text: String): List<String> =
        vms.terminal(app).suggestions(text).filterIsInstance<Suggestion.Completion>().map { it.replacement.trim() }
            .filter { it.startsWith("help learn") }

    /** Off, `help learn` looks for commands about the word, as before, no command says more, and nothing is kept. */
    @Test
    fun withTheSwitchOffHelpIsAsBefore() {
        // The switch alone does nothing: Lab is off.
        config.set(Lab.Feature.LEARN.switch!!.key, "on")
        // Before it is typed below: an earlier line is offered again, whatever it says.
        assertEquals(emptyList<String>(), completions("help le"))
        val search = plain(commands.lines("help learn"))
        assertTrue(search.toString(), search.none { "Try it" in it })
        assertTrue(search.first().let { it.startsWith("No command called 'learn'") || it.startsWith("Commands about 'learn'") })
        assertTrue(plain(commands.lines("help help")).none { it.startsWith("help learn") })
        assertNull(prefs.getString(LearnCommands.CURRENT, null))

        // A lesson left waiting from when it was on isn't learned either.
        prefs.edit(commit = true) { putString(LearnCommands.CURRENT, "cal") }
        assertTrue(plain(commands.lines("cal")).none { "learned" in it })
        assertFalse(prefs.contains(LearnCommands.LEARNED))
    }
}
