// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.PagesWindowClosed
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.notFirstStart
import com.mtwabpin.kolahal.resumed
import com.mtwabpin.kolahal.script.DataFile
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.PluginSetups
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.SetupShown
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.widgets.PAGE_SETUP_TAG
import com.mtwabpin.kolahal.ui.widgets.pageButtonTag
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The page of a plugin that has to be set up first ([com.mtwabpin.kolahal.terminal.PluginPageSetup]): the setup runs in the
 * `:script` process, and its page opens by itself after. The setup itself is PluginSetupRunTest's.
 */
@RunWith(AndroidJUnit4::class)
class PluginSetupPageTest {
    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val pagesClosed = PagesWindowClosed()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val scripts = ScriptRepository.get(context)

    /** Its page says how many words it has. */
    private val code = """
        -- @title Learn
        -- @command
        -- @page
        -- @data words.json
        -- @setup
        if event and event.name == "setup" then
          db.exec("CREATE TABLE data.words (id INTEGER PRIMARY KEY)")
          setup.step("Reading words", 1, 4)
          db.load("words.json", "INSERT INTO data.words VALUES (?)", { "id" })
          return
        end
        page.show{ title = "Words", subtitle = db.query("SELECT count(*) AS n FROM data.words")[1].n .. " words", cards = { { kind = "text", text = "x" } } }
    """.trimIndent()

    @Before
    fun setUp() = notFirstStart(context)

    @After
    fun tearDown() {
        scripts.byName(NAME)?.let {
            PluginSetups.cancel(context, it.id).result.get()
            ScriptScheduler.cancel(context, it.id)
            scripts.delete(it.id)
        }
    }

    private fun plugin(code: String = this.code): Script {
        scripts.byName(NAME)?.let { scripts.delete(it.id) }
        return scripts.create(NAME, ScriptLang.LUA, code)
    }

    /** The plugin has [text] as its data file, which is on the phone already. */
    private fun have(s: Script, text: String) =
        PluginDataFiles.want(context, s.id, listOf(PluginDataFiles.take(context, s.id, "words.json", text.byteInputStream())))

    private fun open(block: (TerminalViewModel) -> Unit) = ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        lateinit var vm: TerminalViewModel
        scenario.onActivity { vm = SharedTerminal.of(it) }
        vm.runCommand("gui $NAME")
        resumed(PluginPageActivity::class.java)
        block(vm)
    }

    private fun setup(vm: TerminalViewModel): SetupShown? {
        var s: SetupShown? = null
        instrumentation.runOnMainSync { s = vm.pluginPage(NAME).value?.setup }
        return s
    }

    private fun subtitle(vm: TerminalViewModel): String? {
        var s: String? = null
        instrumentation.runOnMainSync { s = vm.pluginPage(NAME).value?.page?.subtitle }
        return s
    }

    private fun shows(text: String) = waitUntil("the page shows $text", 30_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun oneWithNothingToDownloadStartsAtOnceAndThePageOpens() {
        have(plugin(), """[{"id":1},{"id":2}]""")
        open { vm ->
            waitUntil("its page opens by itself", 60_000) { subtitle(vm) == "2 words" }
            waitUntil("nothing of the setup is left") { compose.onAllNodesWithTag(PAGE_SETUP_TAG).fetchSemanticsNodes().isEmpty() }
            assertTrue(setup(vm) == null)
        }
    }

    @Test
    fun aFailedOneSaysWhyAndTriesAgain() {
        val s = plugin()
        have(s, """[{"id":1}""")
        open { vm ->
            waitUntil("it fails", 60_000) { setup(vm)?.stage == SetupShown.Stage.FAILED }
            shows("Learn couldn't be set up")
            assertTrue(setup(vm)!!.why, "can't be read" in setup(vm)!!.why)
            shows("Try again")
            have(s, """[{"id":1}]""")
            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("its page opens", 60_000) { subtitle(vm) == "1 words" }
        }
    }

    /** Whatever its size, a download says how much it is and waits for Download. Nobody answers at its address, so it fails then. */
    @Test
    fun aDownloadAsksFirst() {
        val s = plugin()
        PluginDataFiles.want(context, s.id, listOf(DataFile("words.json", 12_000, "a".repeat(64), "https://127.0.0.1:1/words.json")))
        open { vm ->
            shows("Set up Learn")
            shows("Downloads 12 kB")
            shows("Download")
            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("it can't be downloaded", 60_000) { setup(vm)?.stage == SetupShown.Stage.FAILED }
            shows("Learn couldn't be set up")
        }
    }

    @Test
    fun itSaysWhereItIsAndCancelStopsIt() {
        have(plugin(code.replace("  return\n", "  while true do sleep(0.2) end\n")), "[]")
        open { vm ->
            waitUntil("the step shows", 60_000) { setup(vm)?.let { it.step == "Reading words" && it.share == 0.25f } == true }
            shows("Reading words")
            shows("Cancel")
            compose.onNodeWithTag(pageButtonTag(0)).performClick()
            waitUntil("it asks again", 30_000) { setup(vm)?.stage == SetupShown.Stage.ASK }
            shows("Set up")
        }
    }

    /** An update's data can't come: its page goes on with the data it has, says why, and has a button that tries at once. Then it comes, and the page shows it. */
    @Test
    fun theDataOfAnUpdateShowsAsABar() {
        val s = plugin()
        have(s, """[{"id":1}]""")
        open { vm ->
            waitUntil("its page opens", 60_000) { subtitle(vm) == "1 words" }
            PluginDataFiles.want(context, s.id, listOf(DataFile("words.json", 12_000, "a".repeat(64), "https://127.0.0.1:1/words.json")))
            PluginSetups.start(context, s, asked = false).result.get()
            shows("Try again")
            compose.onNodeWithTag(DOWNLOAD_BAR_TAG).assertExists()
            assertTrue("the page stays", subtitle(vm) == "1 words" && setup(vm) == null)
            have(s, """[{"id":1},{"id":2},{"id":3}]""")
            compose.onNodeWithText("Try again").performClick()
            waitUntil("the page shows the new data", 60_000) {
                // The page loads anew by an effect, and those run only while the test waits for the page.
                compose.waitForIdle()
                subtitle(vm) == "3 words"
            }
            waitUntil("the bar is gone", 30_000) { compose.onAllNodesWithTag(DOWNLOAD_BAR_TAG).fetchSemanticsNodes().isEmpty() }
        }
    }

    /** Clear data while the setup is at a statement that would go on for ever and has the plugin's own database open. */
    @Test
    fun clearDataStopsTheSetup() {
        val endless = "CREATE TABLE data.n AS WITH RECURSIVE c(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM c) SELECT count(*) AS n FROM c"
        val s = plugin(code.replace("  return\n", "  db.exec('CREATE TABLE IF NOT EXISTS mine (a)')\n  setup.step('Counting')\n  db.exec('$endless')\n"))
        have(s, "[]")
        open { vm ->
            waitUntil("the statement goes on", 60_000) { setup(vm)?.step == "Counting" }
            Thread.sleep(500)
            PluginData.clear(context, s)
            assertFalse(PluginDb.file(context, s.id).exists())
            assertFalse(PluginDataFiles.building(context, s.id).exists())
        }
    }

    /** Until then a typed command runs nothing, and says what to do. */
    @Test
    fun aTypedCommandSaysThatItIsntSetUp() {
        have(plugin(), "[]")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity { vm = SharedTerminal.of(it) }
            vm.runCommand(NAME)
            waitUntil("the log says so", 30_000) {
                LogRepository.get(context).recent(50, afterId = logLines.start).any { StyledText.plain(it.text) == "Learn isn't set up yet\n'gui $NAME' sets it up" }
            }
        }
    }

    private companion object {
        const val NAME = "ppsetup"
    }
}
