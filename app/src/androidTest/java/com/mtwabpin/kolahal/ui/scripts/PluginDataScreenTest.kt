// LAST_UPDATED: [2026-12-20 Sun 14:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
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
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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
    private var started = false
    private lateinit var vm: TerminalViewModel

    @Before
    fun setUp() {
        assumeTrue("a plugin by the test's name exists already", scripts.byName(NAME) == null)
        logStart = logs.maxId()
        started = true
    }

    @After
    fun tearDown() {
        if (!started) return
        scripts.byName(NAME)?.let { ScriptScheduler.cancel(app, it.id); scripts.delete(it.id) }
        logs.recent(200).filter { it.id > logStart && NAME in it.text }.forEach { logs.delete(it.id) }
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

    /** The Plugins screen, with the sheet of the plugin made here open. */
    private fun openSheet() {
        vm = vms.terminal(app)
        compose.setContent { ScriptsScreen(vm) }
        val card = hasTestTag("script-card") and hasText("$NAME.lua")
        compose.waitFor("no card for the plugin") { compose.onAllNodes(card).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(card)
        compose.onNode(card).performClick()
        compose.waitForText(STORED_DATA)
    }

    @Test
    fun theSheetSaysHowMuchItKeepsAndOpensThePage() {
        val s = create()
        store(s).set("count", "3")
        store(s).set("mode", "on")
        openSheet()
        // 2 keys of 5 and 4 bytes, and their values of 1 and 2.
        compose.waitForText("2 keys · 12 B")
        compose.onNodeWithText(STORED_DATA).performScrollTo().performClick()
        compose.waitFor("Stored data didn't open") { vm.screen.value == Screen.PLUGIN_DATA }
        assertEquals(s.id, vm.pluginData.value)
    }

    @Test
    fun aSheetWithNothingKeptHasNoPageToOpen() {
        create()
        openSheet()
        val row = hasText(STORED_DATA) and hasText(PluginData.NONE)
        compose.waitFor("the row doesn't say None") { compose.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(row).performScrollTo().assertIsNotEnabled().performClick()
        // Opening it would slide the sheet down first: let that time pass.
        compose.waitForIdle()
        assertNotEquals(Screen.PLUGIN_DATA, vm.screen.value)
        assertEquals(null, vm.pluginData.value)
        compose.onNodeWithText(STORED_DATA).assertExists()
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
        compose.waitForText("$NAME.lua · 2 keys", substring = true)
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
        compose.waitForText("None")
        compose.waitFor("the store isn't empty") { store(s).all().isEmpty() }
        assertEquals("-- @title Night Quiet\nreturn 1", scripts.byId(s.id)?.code)
        compose.onNodeWithText("Clear data").assertIsNotEnabled()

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
    fun aPluginThatKeepsNothingSaysNone() {
        val s = create()
        showPage(s)
        compose.waitForText("None")
        compose.onNodeWithText("Clear data").assertIsNotEnabled()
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
        menuOf("cfg")
        compose.onNodeWithTag(DATA_COPY_TAG).assertIsEnabled()
        compose.onNodeWithTag(DATA_PARSE_TAG).assertIsNotEnabled()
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
    fun plainTextOffersCopyWithTheJsonItemsGreyed() {
        val s = create()
        store(s).set("mode", "on")
        showPage(s)
        compose.waitForText("on")
        menuOf("mode")
        compose.onNodeWithTag(DATA_COPY_TAG).assertIsEnabled()
        compose.onNodeWithTag(DATA_BEAUTIFY_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(DATA_PARSE_TAG).assertIsNotEnabled()
    }

    @Test
    fun parseAndBeautifyShowsTheJsonInsideATwiceEncodedValue() {
        val s = create()
        val stored = """"{\"a\":1}""""
        store(s).set("raw", stored)
        showPage(s)
        compose.waitForText(stored)
        menuOf("raw", DATA_PARSE_TAG)
        compose.onNodeWithTag(DATA_BEAUTIFY_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(DATA_PARSE_TAG).assertIsEnabled().performClick()
        compose.waitForText("{\n  \"a\": 1\n}")
    }

    private companion object {
        const val NAME = "pdpage"
    }
}
