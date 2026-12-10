// LAST_UPDATED: [2026-12-11 Fri 01:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.NotesViewModel
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.feeds.FeedReaderActivity
import com.mtwabpin.kolahal.ui.notes.NotesActivity
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.darkTheme
import com.mtwabpin.kolahal.ui.todo.TodoActivity
import com.mtwabpin.kolahal.waitForValue
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Notes, Todo, Usage and Feeds open in windows of their own ([GuiWindows]): `gui notes` from home starts a
 * task that isn't home's, opening it again brings back the same window and task, Back on its list
 * closes it and home is in front again, a `note` line's tap opens the note there, and a theme change
 * shows in the open window. Notes of the test hold [MARK].
 */
@RunWith(AndroidJUnit4::class)
class GuiWindowsTest {
    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val notes = NoteStore.get(context)
    private val logs = LogRepository.get(context)
    private val config = Config.get(context)
    private var logStart = 0L

    @Before
    fun setUp() {
        logStart = logs.maxId()
        // No welcome and tour: home opens on the log.
        context.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        closeWindows()
    }

    @After
    fun tearDown() {
        closeWindows()
        notes.all().filter { MARK in it.text }.forEach { notes.remove(it.id) }
    }

    private val tasks: List<ActivityManager.AppTask>
        get() = context.getSystemService(ActivityManager::class.java).appTasks

    /** The tasks whose first activity is [activity]. */
    private fun tasksOf(activity: Class<*>) = tasks.filter {
        runCatching { it.taskInfo?.baseIntent?.component?.className == activity.name }.getOrDefault(false)
    }

    /** Closes every window of its own a test left open, with its card in Recents, the pages' window too. */
    private fun closeWindows() {
        GuiWindow.entries.forEach { w ->
            tasksOf(GuiWindows.activity(w)).forEach { runCatching { it.finishAndRemoveTask() } }
        }
        com.mtwabpin.kolahal.closePagesWindow()
    }

    /** The resumed activity of class [type], once there is one. */
    private fun <T : Activity> resumed(type: Class<T>): T = waitForValue("${type.simpleName} in front") {
        var found: T? = null
        instrumentation.runOnMainSync {
            found = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance(type).firstOrNull()
        }
        found
    }

    /** Home, as Android shows it, with its view model, for [block]. */
    private fun home(block: (ActivityScenario<MainActivity>, TerminalViewModel, homeTask: Int) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            var task = -1
            scenario.onActivity {
                vm = SharedTerminal.of(it)
                task = it.taskId
            }
            block(scenario, vm, task)
        }

    /** Brings home to the front again, as the Home button does: its task, which is singleTask. */
    private fun backHome() {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        resumed(MainActivity::class.java)
    }

    @Test
    fun guiNotesOpensATaskOfItsOwnAndOpeningItAgainBringsItBack() {
        home { _, vm, homeTask ->
            vm.runCommand("gui notes")
            val window = resumed(NotesActivity::class.java)
            assertNotEquals("not home's task", homeTask, window.taskId)
            assertEquals(1, tasksOf(NotesActivity::class.java).size)
            // Home leaves it open: it is in Recents, stopped, not closed.
            backHome()
            waitUntil("the window is hidden, not closed") { !window.isFinishing && !window.isDestroyed }
            assertEquals(1, tasksOf(NotesActivity::class.java).size)
            // Again: the same window in the same task, not a second one.
            vm.runCommand("gui notes")
            val again = resumed(NotesActivity::class.java)
            assertSame(window, again)
            assertEquals(window.taskId, again.taskId)
            assertEquals(1, tasksOf(NotesActivity::class.java).size)
        }
    }

    @Test
    fun backOnTheListClosesTheWindowAndHomeIsInFront() {
        home { scenario, vm, homeTask ->
            vm.runCommand("gui todo")
            val window = resumed(TodoActivity::class.java)
            assertNotEquals(homeTask, window.taskId)
            instrumentation.runOnMainSync { window.onBackPressedDispatcher.onBackPressed() }
            waitUntil("the window is closed") { window.isDestroyed }
            waitUntil("and gone from Recents") { tasksOf(TodoActivity::class.java).isEmpty() }
            waitUntil("home is in front") { scenario.state == Lifecycle.State.RESUMED }
        }
    }

    @Test
    fun aNoteLineOpensItsNoteInTheWindow() {
        home { _, vm, _ ->
            vm.runCommand("note $MARK from the prompt")
            val line = waitForValue("the Note saved line") {
                logs.recent(50).lastOrNull { it.id > logStart && it.kind == LogKind.INFO && it.text == "Note saved" && it.ctx.values[LogContext.OPEN_NOTE] != null }
            }
            val id = line.ctx.values[LogContext.OPEN_NOTE]!!.toLong()
            assertEquals("$MARK from the prompt", notes.byId(id)!!.text)
            instrumentation.runOnMainSync { vm.onTap(line) }
            val window = resumed(NotesActivity::class.java)
            val notesVm = ViewModelProvider(window)[NotesViewModel::class.java]
            waitUntil("the note is open") { notesVm.actions.draft.value?.start?.id == id }
            // One deleted since: home says so, and no second window opens.
            instrumentation.runOnMainSync { notesVm.actions.close() }
            backHome()
            notes.remove(id)
            instrumentation.runOnMainSync { vm.onTap(line) }
            waitUntil("Note not found") { logs.recent(50).any { it.id > logStart && it.text.startsWith("Note not found") } }
            assertEquals(1, tasksOf(NotesActivity::class.java).size)
        }
    }

    /**
     * `gui feeds` opens the Feeds window in a task of its own; its Settings opens the pages' window on
     * the Feeds tab, and the Feeds window stays in Recents.
     */
    @Test
    fun guiFeedsOpensItsWindowAndItsSettingsTheFeedsTab() {
        home { scenario, vm, homeTask ->
            vm.runCommand("gui feeds")
            val window = resumed(FeedReaderActivity::class.java)
            assertNotEquals("not home's task", homeTask, window.taskId)
            instrumentation.runOnMainSync { GuiWindows.openFeedSettings(window) }
            val pages = resumed(PagesActivity::class.java)
            assertNotEquals("not home's task", homeTask, pages.taskId)
            waitUntil("on the Feeds tab") { vm.screen.value == Screen.FEEDS }
            waitUntil("home is behind it") { scenario.state == Lifecycle.State.CREATED }
            waitUntil("the window is hidden, not closed") { !window.isFinishing && !window.isDestroyed }
            assertEquals(1, tasksOf(FeedReaderActivity::class.java).size)
        }
    }

    /** A theme picked while a window is open shows in it, as on home. */
    @Test
    fun aThemeChangeShowsInTheOpenWindow() {
        home { _, vm, _ ->
            vm.runCommand("gui todo")
            val window = resumed(TodoActivity::class.java)
            val dark = darkTheme(config, window.resources.configuration)
            val other = if (config[Keys.THEME] == "nord") "gruvbox" else "nord"
            config.set(Keys.THEME, other)
            waitUntil("the window takes the theme") { Term.palette == Palettes.named(other, dark) }
        }
    }

    companion object {
        const val MARK = "gwtest"
    }
}
