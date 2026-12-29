// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.terminal.GuiScreens
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.PluginSheetRequest
import com.mtwabpin.kolahal.terminal.Screen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * `gui <name>` opens a window only it opens (Notes, Todo, Usage, Feeds, 2FA codes), or does what the plain word does
 * (`gui plugins` as `plugins`); `gui` alone lists them, and `notes`, `todo` and `usage` still write
 * in the log.
 */
@RunWith(AndroidJUnit4::class)
class GuiCommandTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val notes = NoteStore.get(context)
    private val todos = TodoStore.get(context)
    private val config = Config.get(context)

    @get:Rule
    val logLines = LogLinesSince()
    private val opened = CopyOnWriteArrayList<Screen>()
    private val windows = CopyOnWriteArrayList<GuiWindow>()
    private val todoPages = CopyOnWriteArrayList<Long>()
    private val commands = CommandRunner(context, object : TerminalUiStub() {
        override fun openScreen(screen: Screen) {
            opened += screen
        }

        override fun openWindow(window: GuiWindow) {
            windows += window
        }

        override fun openTodo(id: Long) {
            todoPages += id
        }
    })

    @After
    fun tearDown() {
        config.set(Keys.COMMANDS_OFF, "")
        notes.all().filter { "guitest" in it.text }.forEach { notes.remove(it.id) }
        todos.all().filter { "guitest" in it.text }.forEach { todos.remove(it.id) }
    }

    @Test
    fun guiNotesOpensTheNotesWindow() {
        assertEquals(emptyList<String>(), commands.run("gui notes"))
        assertEquals(listOf(GuiWindow.NOTES), windows)
        commands.run("gui Notes")
        assertEquals(listOf(GuiWindow.NOTES, GuiWindow.NOTES), windows)
        assertEquals(emptyList<Screen>(), opened)
    }

    @Test
    fun guiTodoOpensTheTodoWindow() {
        assertEquals(emptyList<String>(), commands.run("gui todo"))
        assertEquals(listOf(GuiWindow.TODO), windows)
    }

    /**
     * `gui todo <n>` opens the Todo window on that todo's page: `#12` by its id, a plain number by its
     * place in the list `todo` shows. A todo that isn't there says so in the log, and nothing opens.
     */
    @Test
    fun guiTodoWithATodoOpensItsPage() {
        val id = todos.add("guitest page")
        assertEquals(emptyList<String>(), commands.run("gui todo #$id"))
        assertEquals(listOf(id), todoPages)
        val place = todos.all().indexOfFirst { it.id == id } + 1
        assertEquals(emptyList<String>(), commands.run("gui todo $place"))
        assertEquals(listOf(id, id), todoPages)
        val missing = commands.run("gui todo #999999999")
        assertTrue("no error: $missing", missing.firstOrNull()?.startsWith("No todo '#999999999'") == true)
        assertEquals(listOf(id, id), todoPages)
        assertEquals(emptyList<GuiWindow>(), windows)
    }

    @Test
    fun guiUsageOpensTheUsageWindow() {
        assertEquals(emptyList<String>(), commands.run("gui usage"))
        assertEquals(listOf(GuiWindow.USAGE), windows)
    }

    /** `gui totp` and its other name `gui 2fa` open the one 2FA window. */
    @Test
    fun guiTotpAnd2faOpenThe2faWindow() {
        assertEquals(emptyList<String>(), commands.run("gui totp"))
        assertEquals(emptyList<String>(), commands.run("gui 2fa"))
        assertEquals(emptyList<String>(), commands.run("gui 2FA"))
        assertEquals(listOf(GuiWindow.TOTP, GuiWindow.TOTP, GuiWindow.TOTP), windows)
        assertEquals(emptyList<Screen>(), opened)
    }

    /** `gui agenda` opens the Agenda window; `agenda` alone still writes in the log (the calendar's events, or that it needs access). */
    @Test
    fun guiAgendaOpensTheAgendaWindowAndAgendaStillWritesInTheLog() {
        assertEquals(emptyList<String>(), commands.run("gui agenda"))
        assertEquals(listOf(GuiWindow.AGENDA), windows)
        assertTrue(commands.run("agenda").isNotEmpty())
        assertEquals(listOf(GuiWindow.AGENDA), windows)
        assertEquals(emptyList<Screen>(), opened)
    }

    /** `gui when` and its other name `gui rules` open the one Rules window. */
    @Test
    fun guiWhenAndRulesOpenTheRulesWindow() {
        assertEquals(emptyList<String>(), commands.run("gui when"))
        assertEquals(emptyList<String>(), commands.run("gui rules"))
        assertEquals(listOf(GuiWindow.RULES, GuiWindow.RULES), windows)
        assertEquals(emptyList<Screen>(), opened)
    }

    /** `gui feeds` opens the Feeds window, every feed's items; `feeds` alone still opens the Feeds tab. */
    @Test
    fun guiFeedsOpensTheFeedsWindowAndFeedsTheTab() {
        assertEquals(emptyList<String>(), commands.run("gui feeds"))
        assertEquals(listOf(GuiWindow.FEEDS), windows)
        assertEquals(emptyList<Screen>(), opened)
        assertEquals(emptyList<String>(), commands.run("feeds"))
        assertEquals(listOf(Screen.FEEDS), opened)
        assertEquals(listOf(GuiWindow.FEEDS), windows)
        // With `feeds` turned off, the window still opens: only `gui` opens it.
        config.set(Keys.COMMANDS_OFF, "feeds")
        commands.run("gui feeds")
        assertEquals(listOf(GuiWindow.FEEDS, GuiWindow.FEEDS), windows)
    }

    /** `gui config` opens the Config page of home, even with `config` turned off; `config` alone still opens Settings. */
    @Test
    fun guiConfigOpensTheConfigPage() {
        assertEquals(emptyList<String>(), commands.run("gui config"))
        assertEquals(listOf(Screen.CONFIG), opened)
        assertEquals(emptyList<GuiWindow>(), windows)
        commands.run("config")
        assertEquals(listOf(Screen.CONFIG, Screen.SETTINGS), opened)
        config.set(Keys.COMMANDS_OFF, "config")
        commands.run("gui Config")
        assertEquals(listOf(Screen.CONFIG, Screen.SETTINGS, Screen.CONFIG), opened)
    }

    /** `gui plugins` and `gui settings` open the same screen as `plugins` and `settings`, and print nothing either way. */
    @Test
    fun guiPluginsAndGuiSettingsDoWhatThePlainWordsDo() {
        assertEquals(emptyList<String>(), commands.run("plugins"))
        assertEquals(emptyList<String>(), commands.run("gui plugins"))
        assertEquals(listOf(Screen.SCRIPTS, Screen.SCRIPTS), opened)
        opened.clear()
        assertEquals(emptyList<String>(), commands.run("settings"))
        assertEquals(emptyList<String>(), commands.run("gui Settings"))
        assertEquals(listOf(Screen.SETTINGS, Screen.SETTINGS), opened)
    }

    /** Each of the plain words opens, under `gui`, the screen the word alone opens. */
    @Test
    fun eachPlainWordOpensItsScreenUnderGui() {
        val words = listOf("shaders", "widgets", "setup", "tour")
        for (word in words) {
            commands.run(word)
            commands.run("gui $word")
        }
        val each = listOf(Screen.SHADERS, Screen.WIDGETS, Screen.SETUP, Screen.ONBOARDING)
        assertEquals(each.flatMap { listOf(it, it) }, opened)
    }

    /**
     * `scripts` and `gui scripts`, the names before, typed in full still open the plugins screen, and print nothing;
     * `gui` lists only `plugins`.
     */
    @Test
    fun theNamesBeforeStillOpenThePluginsScreen() {
        assertEquals(emptyList<String>(), commands.run("scripts"))
        assertEquals(emptyList<String>(), commands.run("gui scripts"))
        assertEquals(emptyList<String>(), commands.run("gui Scripts"))
        assertEquals(listOf(Screen.SCRIPTS, Screen.SCRIPTS, Screen.SCRIPTS), opened)
        val listed = commands.lines("gui").map { it.text }
        assertTrue(listed.toString(), "plugins" in listed && "scripts" !in listed)
    }

    /** A plain word turned off (commands.off) isn't listed under `gui`, and `gui` doesn't open its screen, by either name. */
    @Test
    fun aWordTurnedOffIsNeitherListedNorOpened() {
        config.set(Keys.COMMANDS_OFF, "plugins")
        assertTrue(commands.lines("gui").none { it.text == "plugins" })
        val before = commands.lines("gui scripts")
        assertEquals(LogKind.ERROR, before.single().kind)
        assertTrue(before.single().text, before.single().text.startsWith("No GUI screen called scripts"))
        val lines = commands.lines("gui plugins")
        assertEquals(LogKind.ERROR, lines.single().kind)
        assertTrue(lines.single().text, lines.single().text.startsWith("No GUI screen called plugins"))
        assertEquals(emptyList<Screen>(), opened)
        assertEquals(emptyList<GuiWindow>(), windows)
    }

    /** `usage` writes in the log as before, with or without usage access; the screen opens only by `gui usage`. */
    @Test
    fun usageStillWritesInTheLog() {
        assertTrue(commands.run("usage").isNotEmpty())
        assertEquals(emptyList<Screen>(), opened)
        assertEquals(emptyList<GuiWindow>(), windows)
    }

    /** The screens, first; a plugin with a page that is installed comes after them, as its name opens its page. */
    @Test
    fun guiAloneListsTheScreensATapOpensOne() {
        val lines = commands.lines("gui").filter { it.ctx.values[LogContext.DESC] != GuiScreens.PAGE_WHAT }
        val names = listOf("notes", "todo", "reminders", "usage", "feeds", "totp", "config", "alias", "agenda", "when", "settings", "plugins", "shaders", "widgets", "setup", "tour")
        assertEquals(names, lines.map { it.text })
        assertEquals(names.map { "gui $it" }, lines.map { it.ctx.values[LogContext.RUN] })
        assertTrue(lines.all { it.ctx.values[LogContext.DESC].orEmpty().isNotBlank() })
        assertEquals(emptyList<Screen>(), opened)
        assertEquals(emptyList<GuiWindow>(), windows)
    }

    @Test
    fun anUnknownNameSaysWhichThereAre() {
        val lines = commands.lines("gui matrix")
        // A plugin with a page that is installed is named after the screens.
        val screens = "No GUI screen called matrix\nScreens: notes, todo, reminders, usage, feeds, totp, config, alias, agenda, when, settings, plugins, shaders, widgets, setup, tour"
        assertTrue(lines.single().text, lines.single().text.startsWith(screens))
        assertEquals(LogKind.ERROR, lines.single().kind)
        assertEquals(emptyList<Screen>(), opened)
        assertEquals(emptyList<GuiWindow>(), windows)
    }

    /** `notes` lists in the log as before; the screen opens only by `gui notes`. */
    @Test
    fun notesStillListsInTheLog() {
        commands.run("note guitest one")
        val lines = commands.run("notes grep guitest")
        assertTrue(lines.toString(), lines.any { it.endsWith(". guitest one") })
        assertTrue(lines.toString(), commands.run("notes").any { it.endsWith(". guitest one") })
        assertEquals(emptyList<Screen>(), opened)
        assertEquals(emptyList<GuiWindow>(), windows)
    }

    /** `gui plugins <name>` opens the plugins screen with that plugin's sheet; a name that isn't there says so, and nothing opens. */
    @Test
    fun guiPluginsWithANameOpensItsSheet() {
        val scripts = com.mtwabpin.kolahal.data.ScriptRepository.get(context)
        val s = scripts.create("guitest-sheet", com.mtwabpin.kolahal.data.ScriptLang.LUA, "return 1", enabled = false)
        try {
            assertEquals(emptyList<String>(), commands.run("gui plugins guitest-sheet"))
            assertEquals(s.id, PluginSheetRequest.plugin.value)
            assertEquals(listOf(Screen.SCRIPTS), opened)
            PluginSheetRequest.take()
            assertEquals(
                listOf("No plugin named 'guitest-none'\n'plugin ls' lists them"),
                commands.run("gui plugins guitest-none")
            )
            assertEquals(null, PluginSheetRequest.plugin.value)
            assertEquals(listOf(Screen.SCRIPTS), opened)
        } finally {
            PluginSheetRequest.take()
            scripts.delete(s.id)
        }
    }

    /** `todo` lists in the log as before and adds as before; the screen opens only by `gui todo`. */
    @Test
    fun todoStillListsInTheLog() {
        commands.run("todo guitest one")
        assertTrue(todos.all().any { it.text == "guitest one" })
        val lines = commands.run("todo")
        assertTrue(lines.toString(), lines.any { it.endsWith("[ ] guitest one") })
        assertEquals(emptyList<Screen>(), opened)
        assertEquals(emptyList<GuiWindow>(), windows)
    }
}
