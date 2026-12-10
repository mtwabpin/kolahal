// LAST_UPDATED: [2026-12-10 Thu 17:00]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CommandProcessorTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val config = Config.get(context)
    private val prefs = AppPrefs.get(context)
    private val apps = AppRepository.get(context)
    private val opened = mutableListOf<Script>()

    @get:Rule
    val configReset = ConfigReset()

    // Its commands and what they print, and the screen its `clear` takes out of view.
    @get:Rule
    val logLines = LogLinesSince()
    private val commands = CommandRunner(context, object : TerminalUiStub() {
        override fun openEditor(script: Script) {
            opened += script
        }

        override fun clearScreen() {
            logs.clearScreen()
        }
    })

    @Before
    fun setUp() {
        apps.refresh()
        eventually(5_000) { apps.apps.value.isNotEmpty() }
    }

    @After
    fun tearDown() {
        for (name in listOf("tt", "t2", "tself", "tsec")) prefs.setAlias(name, null)
        for (name in listOf("cptest", "cpchain")) ScriptRepository.get(context).byName(name)
            ?.let { ScriptRepository.get(context).delete(it.id) }
    }

    /** Runs [line] and returns the non-command lines it printed. */
    private fun run(line: String) = commands.run(line)

    @Test
    fun echoAndUnknown() {
        assertEquals(listOf("hello world"), run("echo hello world"))
        assertTrue(run("definitely-not-an-app-zzz").single().startsWith("Command not found"))
    }

    /** A command turned off (commands.off) is as if it weren't there: its names open apps, and help leaves it out. */
    @Test
    fun aCommandTurnedOffOpensTheAppOfItsName() {
        assertTrue(config.set(Keys.COMMANDS_OFF, "yt,maps,wiki"))
        // Another name for it opens the app now; before, it ran the YouTube search.
        assertTrue(apps.apps.value.any { it.label == "YouTube" })
        assertEquals(listOf("Launched YouTube"), run("youtube"))
        // No app matches: it says why.
        assertEquals(
            listOf("Command not found: maps cafe\nmaps is turned off in Settings → Commands"),
            run("maps cafe")
        )
        // help leaves them out, and names them at the end.
        val help = run("help").map(com.mtwabpin.kolahal.data.StyledText::plain)
        assertFalse(help.any { it == "yt" || it == "wiki" || it == "maps" })
        assertTrue(
            help.toString(),
            help.any { it.startsWith("Turned off: ") && "yt" in it && "maps" in it && "wiki" in it })
        assertTrue(run("help youtube").single().startsWith("yt is turned off"))
        // A typo isn't corrected to it.
        assertTrue(run("wikk").none { "Did you mean" in it })
        // The commands that turn it on again stay on.
        assertFalse(config.set(Keys.COMMANDS_OFF, "config"))
        assertTrue(config.set(Keys.COMMANDS_OFF, "none"))
        assertTrue("yt" in run("help").map(com.mtwabpin.kolahal.data.StyledText::plain))
    }

    /** What the prompt shows for an alias is what Enter runs: chained aliases expanded, nothing left to expand. */
    @Test
    fun anAbbreviationIsWhatEnterRuns() {
        val processor = commands.processor
        run("alias tt = t2 extra")
        run("alias t2 = help|grep x")
        assertEquals("help | grep x extra", processor.abbreviation("tt"))
        assertEquals(null, processor.abbreviation("echo"))
        assertEquals(null, processor.abbreviation("nope-zzz"))
        // An alias that leads back to itself would expand again on Enter: it stays as typed.
        run("alias tself = tself again")
        assertEquals(null, processor.abbreviation("tself"))
        // A script secret's value never shows in the prompt.
        prefs.setAlias("tsec", "script secret cptest KEY value")
        assertEquals(null, processor.abbreviation("tsec"))
    }

    /**
     * `--eager` marks an alias eager: `alias` lists it with (eager), and the prompt gets its expansion as
     * written. A misspelt flag and a loop are refused; set again without the flag, it is a normal one.
     */
    @Test
    fun eagerAliases() {
        val processor = commands.processor
        run("alias tt = 'gui ' --eager")
        assertEquals(listOf("tt = 'gui '  (eager)"), run("alias tt"))
        assertEquals("gui ", processor.eager("tt"))
        assertEquals("gui ", processor.eager("TT"))
        run("alias --eager t2 = restart RET")
        assertEquals("restart RET", processor.eager("t2"))
        // Expanded other than by typing (a picked suggestion, the quick menu, a gesture), it runs without the RET.
        assertEquals("restart", processor.abbreviation("t2"))

        assertEquals(listOf("alias: unknown option --eagr\nDid you mean --eager?"), run("alias t2 = ls --eagr"))
        assertEquals("restart RET", prefs.alias("t2"))
        // Other `--` words are part of the expansion, and without the flag the alias is a normal one.
        run("alias tt = ls --all")
        assertEquals(listOf("tt = ls --all"), run("alias tt"))
        assertEquals(null, processor.eager("tt"))

        run("alias tt = tself x")
        assertEquals(
            listOf("'tself' would lead back to itself through 'tt'\nAn alias can't go in a circle"),
            run("alias tself = tt"),
        )
        assertEquals(null, prefs.alias("tself"))
        assertEquals(null, processor.eager("tt"))

        // A script secret's value never shows in the prompt.
        prefs.setAlias("tsec", "script secret cptest KEY value", eager = true)
        assertEquals(null, processor.eager("tsec"))
    }

    @Test
    fun aliasExpands() {
        run("alias tt = echo aliased")
        assertEquals(listOf("aliased extra"), run("tt extra"))
        run("unalias tt")
        assertFalse(run("tt").any { it.contains("aliased") })
    }

    @Test
    fun configSetAndValidate() {
        run("config set font.size 18")
        assertEquals(18, config[Keys.FONT_SIZE])
        assertTrue(run("config set font.size 99").single().startsWith("Invalid value"))
        assertEquals(18, config[Keys.FONT_SIZE])
        run("theme amber")
        assertEquals("amber", config[Keys.THEME])
        run("config set keybar.row1 ESC,TAB,\",|")
        assertEquals("ESC,TAB,\",|", config[Keys.KEYBAR])
        run("config reset all")
        assertEquals(14, config[Keys.FONT_SIZE])
    }

    /**
     * Home starts on a widgets page only with the app selector on, its way to open apps. The page is
     * typed by its number and stored by its id; "on" names no page.
     */
    @Test
    fun widgetsStartNeedsTheAppSelector() {
        config.reset(Keys.SELECTOR_RAIL)
        assertEquals(
            listOf("widgets.start needs the app selector\n'config set selector.rail on' turns it on"),
            run("config set widgets.start 1")
        )
        assertEquals("off", config[Keys.WIDGETS_START])
        run("config set selector.rail on")
        val pages = com.mtwabpin.kolahal.widgets.WidgetHost.get(context).pages.value
        assertEquals(
            listOf("No widgets page 'on'\nType off, a page's number (1 to ${pages.size}) or its name"),
            run("config set widgets.start on")
        )
        val first = com.mtwabpin.kolahal.widgets.WidgetPages.title(pages, 0)
        assertEquals(listOf("widgets.start = widgets ($first)"), run("config set widgets.start 1"))
        assertEquals("widgets", config[Keys.WIDGETS_START])
        // Turning it off needs nothing.
        config.reset(Keys.SELECTOR_RAIL)
        assertEquals(listOf("widgets.start = off"), run("config set widgets.start off"))
        config.reset(Keys.WIDGETS_START)
    }

    /** Names from before 0.3.0 still work in `config`, and say what the setting is called now. */
    @Test
    fun oldSettingNamesStillWork() {
        assertEquals(
            listOf("theme.name = amber", "theme is now called theme.name"),
            run("config set theme amber")
        )
        assertEquals("amber", config[Keys.THEME])
        run("config set keybar2 ESC,TAB,\",|")
        assertEquals("ESC,TAB,\",|", config[Keys.KEYBAR2])
        run("config reset theme")
        assertTrue(config.isDefault(Keys.THEME))
        // The swipe-up switch has no new name: it became gesture.swipe-up's none.
        assertTrue(
            run("config set gesture.swipeup.on on").single()
                .startsWith("gesture.swipeup.on was removed")
        )
        assertTrue(config.isDefault(Keys.GESTURE_SWIPE_UP))
    }

    /** Settings that are gone (0.3.1) say where their job went. */
    @Test
    fun removedSettingsSayWhereTheyWent() {
        assertTrue(
            run("config set widgets.home on").single()
                .startsWith("widgets.home was removed\nWidgets are on the widgets page")
        )
        assertTrue(
            run("config set theme.settings-colors system").single()
                .startsWith("theme.settings-colors was removed\nSettings always use")
        )
    }

    @Test
    fun themeTakesAThemeYouMade() {
        val themes = com.mtwabpin.kolahal.data.CustomThemes
        themes.save(
            context,
            "cptest-theme",
            com.mtwabpin.kolahal.ui.theme.Palettes.colorsOf(com.mtwabpin.kolahal.ui.theme.Palettes.mono)
        )
        try {
            run("theme cptest-theme")
            assertEquals("cptest-theme", config[Keys.THEME])
        } finally {
            themes.delete(context, "cptest-theme")
        }
    }

    @Test
    fun scriptLifecycle() {
        run("script new cptest --cmd")
        val script = ScriptRepository.get(context).byName("cptest")
        assertNotNull(script)
        assertEquals(script!!.id, opened.single().id)
        run("script every cptest 5m")
        assertEquals(15, ScriptRepository.get(context).byName("cptest")!!.intervalMin)
        run("script at cptest 7:05,19:00")
        assertEquals(
            listOf("07:05", "19:00"),
            ScriptRepository.get(context).byName("cptest")!!.atTimes
        )
        assertTrue(run("script at cptest 25:00").single().startsWith("Invalid time"))
        run("script rm cptest")
        assertEquals(null, ScriptRepository.get(context).byName("cptest"))
        assertTrue(run("script new help").single().contains("built-in"))
    }

    /** Commas, spaces or both between the times, as the docs write them and as on an `@at` line. */
    @Test
    fun scriptAtForms() {
        run("script new cptest")
        fun times() = ScriptRepository.get(context).byName("cptest")!!.atTimes
        run("script at cptest 22:30, 06:30")
        assertEquals(listOf("06:30", "22:30"), times())
        run("script at cptest 9:00 18:30")
        assertEquals(listOf("09:00", "18:30"), times())
        run("script at cptest 7:05,19:00")
        assertEquals(listOf("07:05", "19:00"), times())
        // A line that's wrong changes nothing: not one good time of it, and a comma alone isn't `off`.
        assertTrue(run("script at cptest 8:00, 25:00").single().startsWith("Invalid time"))
        assertTrue(run("script at cptest ,").single().startsWith("Usage"))
        assertTrue(run("script at cptest").single().startsWith("Usage"))
        assertEquals(listOf("07:05", "19:00"), times())
        run("script at cptest off")
        assertEquals(emptyList<String>(), times())
    }

    /** Waits up to 5 s for the kept app list to reload into what [done] wants. */
    private fun appsUntil(done: () -> Boolean) =
        waitUntil("the app list didn't reload", 5_000, done)

    @Test
    fun hideAndRenameApp() {
        val app =
            apps.apps.value.first { it.profile.kind == com.mtwabpin.kolahal.apps.ProfileKind.PERSONAL }

        fun now() = apps.apps.value.first { it.key == app.key }
        try {
            prefs.setHidden(app.key, true)
            apps.refresh()
            appsUntil { now().hidden }
            assertFalse(apps.search(app.originalLabel).any { it.key == app.key })
            assertTrue(
                apps.search(app.originalLabel, includeHidden = true).any { it.key == app.key })
            prefs.setLabel(app.key, "Zz Renamed")
            apps.refresh()
            appsUntil { now().label == "Zz Renamed" }
        } finally {
            prefs.setHidden(app.key, false)
            prefs.setLabel(app.key, null)
            apps.refresh()
            // Later tests find it as it was.
            appsUntil { !now().hidden && now().label == app.originalLabel }
        }
    }

    // ---- && ---------------------------------------------------------------------------------

    /** `a && b && c`: the typed line is logged once, as typed, and each command's output follows in order. */
    @Test
    fun aChainRunsEachInOrder() {
        val from = logs.maxId()
        assertEquals(listOf("one", "two", "three"), run("echo one && echo two&&echo three"))
        val commandLines = logs.recent(400, afterId = from).filter { it.kind == LogKind.COMMAND }
        assertEquals(listOf("echo one && echo two&&echo three"), commandLines.map { it.text })
        // Quotes keep `&&` as text (echo prints its words as typed, quotes and all).
        assertEquals(listOf("\"milk && eggs\"", "done"), run("echo \"milk && eggs\" && echo done"))
        // A pipe filters only its own command.
        assertEquals(listOf("1", "after"), run("echo x | count && echo after"))
    }

    /** At the first command that prints an error the rest don't run, silently. */
    @Test
    fun aChainStopsAtAnError() {
        val out = run("echo one && definitely-not-an-app-zzz && echo three")
        assertEquals(2, out.size)
        assertEquals("one", out[0])
        assertTrue(out[1], out[1].startsWith("Command not found"))
        assertEquals(listOf("Usage: unalias <name>"), run("unalias && echo after").map { it.substringBefore('\n') })
    }

    @Test
    fun anEmptyCommandIsAnError() {
        val message = "&& needs a command on each side\nFor example: feed fetch && feed read"
        for (line in listOf("echo a &&", "&& echo b", "echo a && && echo b", "&&")) {
            assertEquals(line, listOf(message), run(line))
        }
    }

    /** An alias may stand for several commands, and `alias` keeps the `&&` in its definition. */
    @Test
    fun anAliasMayHoldAChain() {
        run("alias tt = echo one && echo two")
        assertEquals(listOf("tt = echo one && echo two"), run("alias tt"))
        assertEquals(listOf("one", "two", "three"), run("tt && echo three"))
        // Each command's aliases expand.
        run("alias t2 = echo second")
        assertEquals(listOf("one", "two", "second"), run("tt && t2"))
    }

    /** A script's run ends after its command returned: the next command waits for it, and runs only if it worked. */
    @Test
    fun aChainWaitsForAScriptRun() {
        ScriptRepository.get(context).create(
            "cpchain", ScriptLang.LUA, "-- @command\nsleep(800)\nlog('cpchain printed')"
        )
        val from = logs.maxId()
        commands.processor.run("cpchain && echo after the script")
        waitUntil("the echo ran", 30_000) {
            logs.recent(400, afterId = from).any { it.text == "after the script" }
        }
        val lines = logs.recent(400, afterId = from)
        val printed = lines.indexOfFirst { it.text == "cpchain printed" }
        val after = lines.indexOfFirst { it.text == "after the script" }
        assertTrue(lines.joinToString { it.text }, printed in 0 until after)
    }

    @Test
    fun aScriptThatFailsStopsTheChain() {
        ScriptRepository.get(context).create("cpchain", ScriptLang.LUA, "-- @command\nerror('cpchain broke')")
        val from = logs.maxId()
        commands.processor.run("cpchain && echo after the script")
        waitUntil("the script's error", 30_000) {
            logs.recent(400, afterId = from).any { it.kind == LogKind.ERROR && "cpchain broke" in it.text }
        }
        // The chain goes on, if it does, as soon as it sees the run end.
        Thread.sleep(1_500)
        val texts = logs.recent(400, afterId = from).map { it.text }
        assertFalse(texts.toString(), "after the script" in texts)
    }
}
