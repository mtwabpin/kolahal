// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginSetup
import com.mtwabpin.kolahal.script.PluginSetups
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A plugin's Stored data: the row on its sheet with how much it keeps, the page it opens with each key
 * and value, and Clear data, whose dialog says what goes and what stays, with Undo.
 */
@RunWith(AndroidJUnit4::class)
class PluginDataScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val logs = LogRepository.get(app)
    private var logStart = 0L
    private lateinit var vm: TerminalViewModel

    @Before
    fun setUp() {
        // One a stopped run left behind.
        deleteMine()
        logStart = logs.maxId()
    }

    @After
    fun tearDown() {
        deleteMine()
        logs.recent(200).filter { it.id > logStart && NAME in it.text }.forEach { logs.delete(it.id) }
    }

    private fun deleteMine() {
        scripts.byName(NAME)?.let { PluginSetups.cancel(app, it.id).result.get(); ScriptScheduler.cancel(app, it.id); scripts.delete(it.id) }
    }

    private fun create(code: String = "-- @title Night Quiet\nreturn 1"): Script =
        scripts.create(NAME, ScriptLang.LUA, code, true)

    private fun store(s: Script) = KvStore(app, ScriptRepository.scopeOf(s.id))

    /** The Stored data page of [s], as its sheet opens it, once the page has the plugin. */
    private fun showPage(s: Script) {
        vm = vms.terminal(app)
        vm.scriptActions.refreshScripts()
        waitUntil("the plugins aren't read") { vm.scriptList.value.any { it.id == s.id } }
        vm.pluginData.value = s.id
        compose.setContent { PluginDataScreen(vm) }
    }

    /** The Plugins screen, with the sheet of the plugin made here open, once it shows [shows]. */
    private fun openSheet(shows: String = STORED_DATA) {
        vm = vms.terminal(app)
        compose.setContent { ScriptsScreen(vm) }
        val card = hasTestTag("script-card") and hasText("$NAME.lua")
        compose.waitFor("no card for the plugin") { compose.onAllNodes(card).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(card)
        compose.onNode(card).performClick()
        compose.waitForText(shows)
    }

    @Test
    fun theSheetSaysHowMuchItKeepsAndOpensThePage() {
        val s = create()
        store(s).set("count", "3")
        store(s).set("mode", "on")
        openSheet()
        // 2 keys of 5 and 4 bytes, and their values of 1 and 2.
        compose.waitForText("12 B")
        compose.onNodeWithText(STORED_DATA).performScrollTo().performClick()
        compose.waitFor("Stored data didn't open") { vm.screen.value == Screen.PLUGIN_DATA }
        assertEquals(s.id, vm.pluginData.value)
    }

    @Test
    fun aSheetWithNothingKeptHasNoStoredDataRow() {
        val s = create()
        openSheet(shows = "Enabled")
        // The store is read off the main thread: the row would show a moment later.
        stays("a Stored data row with nothing kept") { compose.onAllNodesWithText(STORED_DATA).fetchSemanticsNodes().isEmpty() }
        // Once it keeps something, the row is there.
        store(s).set("count", "1")
        com.mtwabpin.kolahal.terminal.ScriptActions.dataChanged()
        compose.waitForText(STORED_DATA)
    }

    @Test
    fun thePageListsEachKeySortedWithItsValue() {
        val s = create()
        store(s).set("zeta", "last")
        store(s).set("alpha", "first")
        showPage(s)
        compose.waitForText("first")
        compose.onNodeWithTag("$DATA_ROW_TAG alpha").assertExists()
        compose.onNodeWithTag("$DATA_ROW_TAG zeta").assertExists()
        val top = { key: String -> compose.onNodeWithTag("$DATA_ROW_TAG $key").fetchSemanticsNode().boundsInRoot.top }
        assertTrue("alpha comes before zeta", top("alpha") < top("zeta"))
        // 4 and 5 bytes, and their values of 4 and 5.
        compose.waitForText("Night Quiet · 18 B")
    }

    /** A plugin may store any key, also one the page uses for a row of its own. */
    @Test
    fun aKeyNamedAboutShowsBesideTheHint() {
        val s = create()
        store(s).set("about", "the about value")
        showPage(s)
        compose.waitForText("the about value")
        compose.onNodeWithTag("$DATA_ROW_TAG about").assertExists()
        compose.waitForText("Clear data deletes all of this", substring = true)
    }

    @Test
    fun clearDataSaysWhatGoesAndUndoPutsItBack() {
        val s = create()
        store(s).set("count", "3")
        store(s).set("seen", "a\nb")
        val before = store(s).all()
        showPage(s)
        compose.waitForText("count")
        compose.onNodeWithText("Clear data").performClick()
        compose.waitForText("Clears what Night Quiet keeps, 2 keys. Its code and settings stay.")
        compose.onNodeWithText("Clear").performClick()
        compose.waitForText("No stored data")
        compose.waitFor("the store isn't empty") { store(s).all().isEmpty() }
        assertEquals("-- @title Night Quiet\nreturn 1", scripts.byId(s.id)?.code)
        compose.onNodeWithText("Clear data").assertDoesNotExist()

        compose.waitForText("Undo")
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo didn't put the keys back") { store(s).all() == before }
        compose.waitForText("count")
    }

    @Test
    fun cancelKeepsEverything() {
        val s = create()
        store(s).set("count", "3")
        showPage(s)
        compose.waitForText("count")
        compose.onNodeWithText("Clear data").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForText("count")
        assertEquals(mapOf("count" to "3"), store(s).all())
    }

    @Test
    fun aPluginThatKeepsNothingSaysSo() {
        val s = create()
        showPage(s)
        compose.waitForText("No stored data")
        compose.onNodeWithText("Clear data").assertDoesNotExist()
    }

    /** Each kind of what it keeps is a row with its size, and the values are under them. Without an address to download from there is no Download again. */
    @Test
    fun whatItDownloadedAndMadeAreRowsOfTheirOwn() {
        val s = create("-- @title Night Quiet\n-- @data words.json\n-- @setup\nreturn 1")
        setUpWith(s, url = null)
        store(s).set("count", "3")
        showPage(s)
        compose.waitForNode(hasTestTag("$DATA_SIZE_TAG Downloaded files") and hasText("1 kB"))
        compose.onNodeWithTag("$DATA_SIZE_TAG Database made from them").assert(hasText("2 kB")).assert(hasText("Not in your backup", substring = true))
        compose.onNodeWithTag("$DATA_SIZE_TAG Saved by the plugin").assertDoesNotExist()
        compose.onNodeWithText("Saved values").assertExists()
        compose.waitForText("Night Quiet · 3 kB")
        compose.onNodeWithTag("$DATA_ROW_TAG count").assertExists()
        stays("a Download again that can't be") { compose.onAllNodesWithText("Download again").fetchSemanticsNodes().isEmpty() }
    }

    /** Download again marks the files as wanted anew. Nobody answers at their address: the row says why, and the data it has stays. */
    @Test
    fun downloadAgainKeepsWhatItHasUntilTheNewFilesAreHere() {
        val s = create("-- @title Night Quiet\n-- @data words.json\n-- @setup\nreturn 1")
        setUpWith(s, url = "https://127.0.0.1:1/words.json")
        showPage(s)
        compose.waitForText("Download again")
        assertEquals(0, PluginDataFiles.missing(app, s.id, PluginDataFiles.state(app, s.id).wanted).size)
        compose.onNodeWithText("Download again").performClick()
        compose.waitForText("Try again", ms = 60_000)
        compose.onNodeWithTag("$DATA_SIZE_TAG Downloaded files").assert(hasText("1 kB"))
        assertFalse("it goes on with the data it has", scripts.notSetUp(s))
        assertEquals("it is still wanted", 1, PluginDataFiles.missing(app, s.id, PluginDataFiles.state(app, s.id).wanted).size)
    }

    /** [s] is set up with a file of 1 kB from [url], and a database of 2 kB. */
    private fun setUpWith(s: Script, url: String?) {
        val file = PluginDataFiles.take(app, s.id, "words.json", ByteArray(1_000) { 32 }.inputStream()).copy(url = url)
        PluginDataFiles.want(app, s.id, listOf(file))
        val setup = PluginDataFiles.begin(app, s.id)
        PluginDataFiles.building(app, s.id).writeBytes(ByteArray(2_000))
        PluginDataFiles.finish(app, s.id, setup, PluginSetup.stamp(s.parsed, PluginDataFiles.state(app, s.id)), listOf(file))
    }

    /** Long-presses [key]'s row, and waits for its menu to show the item tagged [item]. */
    private fun menuOf(key: String, item: String = DATA_COPY_TAG) {
        compose.onNodeWithTag("$DATA_ROW_TAG $key").performTouchInput { longClick() }
        compose.waitForNode(hasTestTag(item))
    }

    @Test
    fun aLongPressOnJsonBeautifiesItAndShowAsStoredPutsItBack() {
        val s = create()
        val stored = """{"a":1,"b":[1,2]}"""
        store(s).set("cfg", stored)
        showPage(s)
        compose.waitForText(stored)
        // The JSON views are worked out off the main thread: Beautify is offered once they are.
        menuOf("cfg", DATA_BEAUTIFY_TAG)
        compose.onNodeWithTag(DATA_COPY_TAG).assertIsEnabled()
        compose.onNodeWithTag(DATA_PARSE_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DATA_BEAUTIFY_TAG).assertIsEnabled().performClick()
        compose.waitForText("  \"a\": 1", substring = true)
        compose.waitForText("{\n  \"a\": 1,\n  \"b\": [\n    1,\n    2\n  ]\n}")

        menuOf("cfg", DATA_STORED_TAG)
        compose.onNodeWithTag(DATA_STORED_TAG).performClick()
        compose.waitFor("the value is still indented") {
            compose.onAllNodesWithText("  \"a\": 1", substring = true).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForText(stored)
    }

    @Test
    fun plainTextOffersCopyAlone() {
        val s = create()
        store(s).set("mode", "on")
        showPage(s)
        compose.waitForText("on")
        menuOf("mode")
        compose.onNodeWithTag(DATA_COPY_TAG).assertIsEnabled()
        compose.onNodeWithTag(DATA_BEAUTIFY_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DATA_PARSE_TAG).assertDoesNotExist()
    }

    @Test
    fun parseAndBeautifyShowsTheJsonInsideATwiceEncodedValue() {
        val s = create()
        val stored = """"{\"a\":1}""""
        store(s).set("raw", stored)
        showPage(s)
        compose.waitForText(stored)
        menuOf("raw", DATA_PARSE_TAG)
        compose.onNodeWithTag(DATA_BEAUTIFY_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DATA_PARSE_TAG).assertIsEnabled().performClick()
        compose.waitForText("{\n  \"a\": 1\n}")
    }

    /**
     * A value longer than a closed row lays out ([PREVIEW_CHARS]) shows only its start, also to a screen reader; a tap
     * shows all of it, and another its start again.
     */
    @Test
    fun aLongValueShowsItsStartUntilItsRowIsTapped() {
        val s = create()
        store(s).set("long", "word ".repeat(PREVIEW_CHARS) + "the end")
        showPage(s)
        val tag = hasTestTag("$DATA_ROW_TAG long")
        compose.waitForNode(tag)
        val whole = { compose.onAllNodes(tag and hasText("the end", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertFalse("a closed row lays out the whole value", whole())
        compose.onNode(tag).performClick()
        compose.waitFor("a tap didn't show the whole value") { whole() }
        compose.onNode(tag).performClick()
        compose.waitFor("another tap didn't show its start again") { !whole() }
    }

    /** Indented, this array has 400,000 lines: taller than Compose can lay out. The row shows its start and says so. */
    @Test
    fun aVeryLongValueShowsItsStartWhenOpen() {
        val s = create()
        store(s).set("numbers", List(400_000) { 0 }.joinToString(",", "[", "]"))
        showPage(s)
        val tag = "$DATA_ROW_TAG numbers"
        compose.waitForNode(hasTestTag(tag))
        // Beautify is offered once the JSON is worked out, off the main thread.
        compose.onNodeWithTag(tag).performTouchInput { longClick() }
        compose.waitForNode(hasTestTag(DATA_BEAUTIFY_TAG), ms = 60_000)
        compose.onNodeWithTag(DATA_BEAUTIFY_TAG).performClick()
        compose.waitForNode(hasTestTag(tag) and hasText("characters", substring = true), ms = 30_000)
        compose.onNodeWithTag(tag).assert(hasText("[\n  0,\n  0,", substring = true)).assert(hasText("The first ", substring = true))
    }

    private companion object {
        const val NAME = "pdpage"
    }
}
