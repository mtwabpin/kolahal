// LAST_UPDATED: [2026-12-26 Sat 10:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.SharedShaderLists
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.script.KeptPictures
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** The pictures on a plugin's sheet in Get plugins ([SharedPictures]): their row, and one full screen. Nothing goes online. */
@RunWith(AndroidJUnit4::class)
class SharedPicturesTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    /** Keeps the list that was there, and answers for the network. */
    @get:Rule
    val lists = SharedShaderLists()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    /** The files the source has, by the end of their address, and what was asked of it. */
    private val served = ConcurrentHashMap<String, ByteArray>()
    private val asked = CopyOnWriteArrayList<String>()
    private var before: ((String) -> ByteArray)? = null

    @Before
    fun setUp() {
        before = ScriptCatalog.reader
        ScriptCatalog.reader = { url ->
            asked += url
            served.entries.firstOrNull { url.endsWith(it.key) }?.value ?: before?.invoke(url) ?: throw ScriptSources.Missing("HTTP 404")
        }
        File(app.cacheDir, KeptPictures.DIR).deleteRecursively()
    }

    @After
    fun tearDown() {
        ScriptCatalog.reader = before
        File(app.cacheDir, KeptPictures.DIR).deleteRecursively()
    }

    /** Another color for each run, so no picture is in memory from the test before. */
    private var color = System.nanoTime().toInt()

    @Suppress("DEPRECATION")
    private fun webp(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        color += 0x10305
        bitmap.eraseColor(color or Color.BLACK)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.WEBP, 90, it) }.toByteArray()
    }

    /** A plugin with [pictures]: each one's file and its size in pixels. */
    private fun plugin(name: String, title: String, vararg pictures: Pair<String, Pair<Int, Int>>): JSONObject {
        val code = "log('$name')\n".toByteArray()
        served["scripts/$name/$name.lua"] = code
        val listed = pictures.map { (file, size) ->
            val path = "scripts/$name/pictures/$file"
            val bytes = webp(size.first, size.second)
            served[path] = bytes
            JSONObject().put("name", file).put("path", path).put("size", bytes.size).put("sha256", sha256Hex(bytes))
                .put("width", size.first).put("height", size.second)
        }
        return JSONObject().put("name", name).put("lang", "lua").put("path", "scripts/$name/$name.lua").put("title", title)
            .put("desc", "It has pictures").put("author", "ann").put("version", "1.0").put("sha256", sha256Hex(code))
            .put("pictures", JSONArray(listed))
    }

    private val page = 412 to 915
    private val wide = 412 to 204
    private val small = 204 to 204

    private fun many(name: String = "spmany", title: String = "Many") = plugin(
        name, title, "page-1.webp" to page, "page-2.webp" to page, "page-3.webp" to page,
        "widget-1.webp" to wide, "widget-2.webp" to small, "command-1.webp" to wide, "command-2.webp" to page,
    )

    /** Get plugins with [plugins] in its list, and the sheet of the first open. */
    private fun open(vararg plugins: JSONObject) {
        ScriptCatalog(app).keep(
            ScriptSources.DEFAULT,
            JSONObject().put("format", 1).put("scripts", JSONArray(plugins.toList())).put("shaders", JSONArray()).toString(),
        )
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.GET_SCRIPTS)
        }
        compose.setContent { GetMoreScreen(vm, SharedKind.PLUGIN) }
        val row = hasText(plugins[0].getString("title")) and hasClickAction()
        compose.waitForNode(row)
        compose.onNode(row).performClick()
        compose.waitForNode(inSheet("${plugins[0].getString("name")}.lua · v1.0 · by ann"))
    }

    private fun inSheet(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(SHARED_PAGER_TAG))

    private fun inRow(said: String) = hasContentDescription(said) and hasClickAction() and hasAnyAncestor(hasTestTag(SHARED_PICTURES_TAG))

    private fun inFull(said: String) = hasContentDescription(said) and hasAnyAncestor(hasTestTag(FULL_PICTURE_TAG))

    /** A swipe left near the sheet's top, on the title and not on the row. */
    private fun nextPlugin() {
        compose.onNode(hasTestTag(SHARED_PAGER_TAG)).performTouchInput {
            val y = 24.dp.toPx()
            swipe(Offset(width * 0.9f, y), Offset(width * 0.1f, y), 200)
        }
        compose.waitForIdle()
    }

    private fun closed() = compose.waitFor("the picture closed") {
        compose.onAllNodes(hasTestTag(FULL_PICTURE_TAG)).fetchSemanticsNodes().isEmpty()
    }

    /** Pages, the widgets together, then what the command prints, from the sheet's margin on. */
    @Test
    fun theRowHasThemInOrder() {
        open(many())
        val said = listOf("Page", "Page", "Page", "Widget", "Widget", "Command", "Command")
            .mapIndexed { i, word -> "$word of Many, picture ${i + 1} of 7" }
        said.forEach { compose.waitForNode(inRow(it), 10_000) }
        val at = said.map { compose.onNode(inRow(it)).fetchSemanticsNode() }
        // Outside the window a node's bounds are cut, so its place is asked for instead.
        val left = at.map { it.positionInRoot.x }
        assertEquals("pages, widgets, commands", left.filterIndexed { i, _ -> i != 4 }, left.filterIndexed { i, _ -> i != 4 }.sorted())
        assertTrue("the widgets are one over the other", at[4].positionInRoot.y >= at[3].positionInRoot.y + at[3].size.height)
        assertTrue("the last is after the widgets", left[5] > left[4])
        val density = compose.density
        val sheet = compose.onNode(hasTestTag(SHARED_PAGER_TAG)).fetchSemanticsNode().positionInRoot.x
        assertEquals("at the sheet's margin", with(density) { 24.dp.toPx() }, left[0] - sheet, 1.5f)
        assertEquals("300 dp tall", with(density) { 300.dp.toPx() }, at[0].size.height.toFloat(), 1.5f)
    }

    /** A tap opens one full screen. A swipe there shows the next, a tap or Back closes it, and the row shows the one seen last. */
    @Test
    fun aTapOpensOneAndATapOrBackClosesIt() {
        open(many())
        val first = "Page of Many, picture 1 of 7"
        val second = "Page of Many, picture 2 of 7"
        compose.waitForNode(inRow(first), 10_000)
        compose.onNode(inRow(first)).performClick()
        compose.waitForNode(inFull(first))
        compose.onNode(inFull(first)).performClick()
        closed()
        compose.onNode(inRow(first)).performClick()
        compose.waitForNode(inFull(first))
        repeat(5) { i ->
            compose.onNode(hasTestTag(FULL_PICTURE_TAG)).performTouchInput { swipeLeft() }
            compose.waitForIdle()
            if (i == 0) compose.onNode(inFull(second)).assertIsDisplayed()
        }
        compose.onNode(inFull("Command of Many, picture 6 of 7")).assertIsDisplayed()
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        closed()
        compose.waitForIdle()
        // The sheet is still there, and its row went along.
        compose.onNode(inRow("Command of Many, picture 6 of 7")).assertIsDisplayed()
    }

    /** One that doesn't match the list, and one that isn't there, are left out, and the others are counted without them. */
    @Test
    fun oneThatCantBeLoadedIsLeftOut() {
        val plugin = plugin("spsome", "Some", "page-1.webp" to page, "page-2.webp" to page, "widget-1.webp" to small, "command-1.webp" to wide)
        served["scripts/spsome/pictures/page-1.webp"] = webp(412, 915)
        served.remove("scripts/spsome/pictures/widget-1.webp")
        open(plugin)
        compose.waitForNode(inRow("Page of Some, picture 1 of 2"), 10_000)
        compose.waitForNode(inRow("Command of Some, picture 2 of 2"), 10_000)
        compose.onNode(hasText("Widgets")).assertDoesNotExist()
    }

    /** With none left the row goes, without a word. The plugin can be installed all the same. */
    @Test
    fun withNoneLeftTheRowGoes() {
        val plugin = plugin("spnone", "None", "page-1.webp" to page, "command-1.webp" to wide)
        served.keys.filter { "/pictures/" in it }.forEach { served.remove(it) }
        open(plugin)
        compose.waitFor("the row went", 10_000) { compose.onAllNodes(hasTestTag(SHARED_PICTURES_TAG)).fetchSemanticsNodes().isEmpty() }
        assertEquals("both were asked for", 2, asked.count { "/pictures/" in it })
        compose.waitForNode(inSheet("Install") and hasClickAction(), 10_000)
    }

    /** What is left of a swipe at the row's end doesn't turn to the next plugin. */
    @Test
    fun aSwipeAtTheRowsEndStaysOnThePlugin() {
        open(many(), plugin("spnext", "Next"))
        val last = "Command of Many, picture 7 of 7"
        compose.waitForNode(inRow(last), 10_000)
        repeat(6) {
            compose.onNode(hasTestTag(SHARED_PICTURES_TAG)).performTouchInput { swipeLeft() }
            compose.waitForIdle()
        }
        compose.onNode(inRow(last)).assertIsDisplayed()
        compose.onNode(inSheet("1 of 2")).assertIsDisplayed()
    }

    /** A row that fits leaves the swipe to the sheet. */
    @Test
    fun aSwipeOnARowThatFitsTurnsToTheNext() {
        open(plugin("spone", "One", "command-1.webp" to wide), plugin("spnext", "Next"))
        val only = "Command of One, picture 1 of 1"
        compose.waitForNode(inRow(only), 10_000)
        compose.onNode(inRow(only)).performTouchInput { swipeLeft() }
        compose.waitForNode(inSheet("2 of 2"))
        compose.onNode(inSheet("2 of 2")).assertIsDisplayed()
    }

    /** One alone: its row is its tile, as wide as the sheet inside its margins. */
    @Test
    fun oneAloneIsAsWideAsTheSheet() {
        open(plugin("spone", "One", "command-1.webp" to wide))
        val only = inRow("Command of One, picture 1 of 1")
        compose.waitForNode(only, 10_000)
        val sheet = compose.onNode(hasTestTag(SHARED_PAGER_TAG)).fetchSemanticsNode().size.width
        val margins = with(compose.density) { 48.dp.toPx() }
        assertEquals(sheet - margins, compose.onNode(only).fetchSemanticsNode().size.width.toFloat(), 2f)
    }

    /** Only the plugin that the sheet rests on downloads its pictures. */
    @Test
    fun aNeighborDownloadsNothing() {
        open(many(), plugin("spnext", "Next", "page-1.webp" to page))
        compose.waitForNode(inRow("Command of Many, picture 7 of 7"), 10_000)
        assertEquals(emptyList<String>(), asked.filter { "spnext/pictures" in it })
        nextPlugin()
        compose.waitForNode(inSheet("2 of 2"))
        compose.waitForNode(inRow("Page of Next, picture 1 of 1"), 10_000)
        assertEquals(1, asked.count { "spnext/pictures" in it })
    }
}
