// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.holdsFor
import com.mtwabpin.kolahal.resumed
import com.mtwabpin.kolahal.script.PluginModules
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.tasksOf
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.SaveRequest
import com.mtwabpin.kolahal.terminal.ScriptEditorViewModel
import com.mtwabpin.kolahal.terminal.ScriptEdits
import com.mtwabpin.kolahal.waitFor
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
 * A plugin's files in its editor window ([EditorFiles]): the button and its menu, switching,
 * one save for all, an error's file and line, a rotation, and adding, renaming, deleting and Undo. Plugins of the test are named from [PREFIX].
 */
@RunWith(AndroidJUnit4::class)
class EditorFilesScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val viewModels = TestViewModels()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val name = "$PREFIX${System.nanoTime() % 1_000_000}"
    private val main = "-- @modules forecast, icons\nlog(require('forecast') .. require('icons'))"

    @Before
    fun setUp() {
        closeWindows()
    }

    @After
    fun tearDown() {
        closeWindows()
        scripts.all().filter { it.name.startsWith(PREFIX) }.forEach {
            ScriptScheduler.cancel(context, it.id)
            scripts.delete(it.id)
        }
    }

    private fun closeWindows() = tasksOf(ScriptEditorActivity::class.java).forEach { runCatching { it.finishAndRemoveTask() } }

    private fun plugin(code: String = main, modules: Map<String, String> = mapOf("forecast" to "return 'sun'", "icons" to "return 'x'")): Script =
        scripts.create(name, ScriptLang.LUA, code, files = PluginModules.files(modules, ScriptLang.LUA))

    private fun now(s: Script) = scripts.withWeb(scripts.byId(s.id)!!)

    private fun open(s: Script, line: Int? = null, module: String? = null): ScriptEditorActivity {
        ScriptEditorActivity.open(context, s.id, line, module)
        val window = resumed(ScriptEditorActivity::class.java) { it.intent?.data == ScriptEditorActivity.address(s.id) }
        compose.waitFor("the editor shows the code", 10_000) { compose.onAllNodesWithTag("editor").fetchSemanticsNodes().isNotEmpty() }
        return window
    }

    private fun editor() = compose.onNodeWithTag("editor").fetchSemanticsNode().config
    private fun text() = editor()[SemanticsProperties.EditableText].text
    private fun type(text: String) = compose.onNodeWithTag("editor").performTextReplacement(text)

    /** The open file's name, with ` *` while it has unsaved text: the one text of the title row, whose buttons have none. */
    private fun title() = compose.onNode(hasAnyAncestor(hasTestTag("editor-title")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
        .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    /** At least 48 dp of [node] take a tap; it can be drawn smaller. */
    private fun fitsAThumb(node: SemanticsNodeInteraction) {
        val height = node.fetchSemanticsNode().touchBoundsInRoot.height
        val least = with(compose.density) { 48.dp.toPx() }
        assertTrue("$height of $least px", height >= least - 1f)
    }
    private fun message() = runCatching {
        compose.onNodeWithTag("message").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    }.getOrDefault("")

    private fun says(text: String) = compose.waitFor("the message \"$text\"") { text in message() }
    private fun tap(button: String) = compose.onNodeWithContentDescription(button).performClick()
    private fun shown(button: String) = compose.onAllNodesWithContentDescription(button).fetchSemanticsNodes().isNotEmpty()

    /**
     * [window] closes, once the save on the way out is done. The compose rule waits, as the screen's coroutines go on only
     * while it does: with the plain [waitUntil] the save is written, and the screen never takes its answer.
     */
    private fun closed(window: ScriptEditorActivity) = compose.waitFor("closed", 10_000) { window.isFinishing }

    /** Opens [file] from the menu. */
    private fun switch(file: String) {
        tap("Files")
        compose.onNodeWithTag("file $file").performClick()
        compose.waitFor("$file is open") { title().removeSuffix(" *") == file }
    }

    private fun menu(item: String) {
        tap("Files")
        compose.onNodeWithText(item).performClick()
    }

    /** Types [text] as the name in the dialog and taps [button]. */
    private fun name(text: String, button: String) {
        compose.onNodeWithTag("file-name").performTextReplacement(text)
        compose.onNode(hasText(button) and hasAnyAncestor(isDialog()) and androidx.compose.ui.test.hasClickAction()).performClick()
    }

    /** The menu has the files, the open one selected. Each keeps its text, cursor and undo steps. */
    @Test
    fun switchingKeepsEachFilesText() {
        open(plugin())
        fitsAThumb(compose.onNodeWithContentDescription("Files"))
        type("$main\n-- a")
        switch("forecast.lua")
        assertEquals("return 'sun'", text())
        type("return 'rain'")
        compose.waitFor("unsaved") { title() == "forecast.lua *" }
        tap("Files")
        fitsAThumb(compose.onNodeWithTag("file forecast.lua").assertIsSelected())
        compose.onNodeWithTag("file $name.lua").assertIsNotSelected()
        compose.onNodeWithText("$name.lua *").assertExists()
        compose.onNodeWithText("icons.lua").assertExists()
        compose.onNodeWithTag("file $name.lua").performClick()
        compose.waitFor("the main file") { text() == "$main\n-- a" }
        tap("Undo")
        compose.waitFor("its own undo") { text() == main }
        switch("forecast.lua")
        assertEquals("return 'rain'", text())
        tap("Undo")
        compose.waitFor("undone here") { text() == "return 'sun'" }
    }

    /** Save writes every file with unsaved text; so does closing. */
    @Test
    fun oneSaveWritesAllFiles() {
        val s = plugin()
        val window = open(s)
        type("$main\n-- a")
        switch("forecast.lua")
        type("return 'rain'")
        tap("Save")
        says("Saved")
        assertEquals("$main\n-- a", now(s).code)
        assertEquals("return 'rain'", now(s).modules["forecast"])
        assertEquals("the file without changes stays", "return 'x'", now(s).modules["icons"])
        switch("icons.lua")
        type("return 'y'")
        switch("$name.lua")
        tap("Close")
        closed(window)
        waitUntil("saved on the way out") { now(s).modules["icons"] == "return 'y'" }
    }

    /** A file that is too large: the others are saved and the message names it. Leaving keeps its text for the next editor. */
    @Test
    fun aFileThatIsTooLargeLosesNothing() {
        val s = plugin()
        val window = open(s)
        type("$main\n-- a")
        switch("forecast.lua")
        val large = "--" + "x".repeat(64 * 1024)
        type(large)
        tap("Save")
        says("Saved, but not forecast.lua: it is over 64 KB")
        assertEquals("$main\n-- a", now(s).code)
        assertEquals("return 'sun'", now(s).modules["forecast"])
        assertEquals("forecast.lua *", title())
        tap("Close")
        closed(window)
        waitUntil("the window is gone") { window.isDestroyed }

        open(s)
        says("Your unsaved text of forecast.lua is here")
        assertEquals("$main\n-- a", text())
        compose.onNodeWithTag("message").performClick()
        compose.waitFor("the file") { title() == "forecast.lua *" }
        assertEquals(large, text())
        type("return 'rain'")
        tap("Save")
        says("Saved")
        assertEquals("return 'rain'", now(s).modules["forecast"])
        assertEquals(null, com.mtwabpin.kolahal.terminal.ScriptEdits(context).unsaved(s.id))
    }

    /** One file changed elsewhere: nothing is written, that file opens, and the question is about it. */
    @Test
    fun aFileChangedElsewhereIsAskedAbout() {
        val s = plugin()
        open(s)
        type("$main\n-- a")
        switch("forecast.lua")
        type("return 'mine'")
        switch("$name.lua")
        scripts.saveCode(s.id, main, byUser = true, files = PluginModules.files(mapOf("forecast" to "return 'theirs'", "icons" to "return 'x'"), ScriptLang.LUA))
        logs.add(LogKind.INFO, "changed for the test")
        says("forecast.lua changed elsewhere")
        tap("Save")
        compose.waitFor("the question") { compose.onAllNodesWithText("forecast.lua changed elsewhere").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("nothing is written", main, now(s).code)
        compose.onNodeWithText("Overwrite").performClick()
        compose.waitFor("both written") { now(s).run { code == "$main\n-- a" && modules["forecast"] == "return 'mine'" } }
        assertEquals("return 'mine'", text())
    }

    /** A file deleted elsewhere and saved again: it is back with its name, and nothing says that the main file changed elsewhere. */
    @Test
    fun aDeletedFileIsSavedAgain() {
        val s = plugin()
        open(s)
        switch("forecast.lua")
        type("return 'mine'")
        com.mtwabpin.kolahal.terminal.ScriptEdits(context).deleteModule(s.id, "forecast")
        logs.add(LogKind.INFO, "deleted for the test")
        says("forecast.lua was deleted")
        tap("Save")
        compose.waitFor("the question") { compose.onAllNodesWithText("forecast.lua was deleted").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Save") and hasAnyAncestor(isDialog()) and androidx.compose.ui.test.hasClickAction()).performClick()
        says("Saved")
        assertEquals("return 'mine'", now(s).modules["forecast"])
        assertTrue(now(s).code.startsWith("-- @modules icons, forecast\n"))
        holdsFor { assertFalse(message(), "changed elsewhere" in message()) }
        switch("$name.lua")
        assertEquals("the line as it was saved, and nothing unsaved", "$name.lua" to now(s).code, title() to text())
    }

    /** A run has the unsaved text of all files, and a tap on its error opens the file at the line. */
    @Test
    fun anErrorOpensItsFile() {
        open(plugin())
        switch("forecast.lua")
        type("local x\nerror('no weather')")
        switch("$name.lua")
        tap("Run")
        compose.waitFor("the error", 20_000) { message() == "forecast.lua, line 2: no weather · tap to go there" }
        compose.onNodeWithTag("message").performClick()
        compose.waitFor("the file") { title() == "forecast.lua" && editor()[SemanticsProperties.TextSelectionRange] == TextRange(8) }
        assertEquals("Line 2: no weather", message())
    }

    /** From the log: a window that opens at a module's line, and one that is open already. */
    @Test
    fun itOpensAtAModulesLine() {
        val s = plugin(modules = mapOf("forecast" to "local x\nreturn 1", "icons" to "local y\nlocal z\nreturn 2"))
        val window = open(s, 2, "forecast")
        assertEquals("forecast.lua", title())
        assertEquals(TextRange(8), editor()[SemanticsProperties.TextSelectionRange])
        assertEquals(window, open(s, 3, "icons"))
        compose.waitFor("the other file") { title() == "icons.lua" && editor()[SemanticsProperties.TextSelectionRange] == TextRange(16) }
    }

    /** A rotation builds the window again: the open file, its cursor and the unsaved text of all files are there. */
    @Test
    fun aRotationKeepsAllFiles() {
        val s = plugin()
        val window = open(s)
        type("$main\n-- a")
        switch("icons.lua")
        type("return 'z'")
        instrumentation.runOnMainSync { window.recreate() }
        waitUntil("built again") { window.isDestroyed }
        compose.waitFor("the open file", 10_000) { runCatching { title().startsWith("icons.lua") }.getOrDefault(false) }
        assertEquals("return 'z'", text())
        assertEquals(TextRange(10), editor()[SemanticsProperties.TextSelectionRange])
        switch("$name.lua")
        assertEquals("$main\n-- a", text())
    }

    /** With one file only the Add file button is there. Adding makes the line and the file, and opens it. */
    @Test
    fun addingTheFirstFile() {
        val s = plugin("log(1)", emptyMap())
        open(s)
        assertFalse(shown("Files"))
        type("log(2)")
        tap("Add file")
        compose.onNodeWithTag("file-name").performTextReplacement("no good")
        compose.onNodeWithText("Small letters, digits and -, at most 40").assertExists()
        compose.onNode(hasText("Add") and hasAnyAncestor(isDialog()) and androidx.compose.ui.test.hasClickAction()).assertIsNotEnabled()
        name("Days", "Add")
        compose.waitFor("the new file") { title() == "days.lua" }
        assertEquals("", text())
        assertEquals("-- @modules days\nlog(2)", now(s).code)
        assertEquals(mapOf("days" to ""), now(s).modules)
        assertTrue(shown("Files"))
        assertFalse("changed elsewhere" in message())
    }

    @Test
    fun aRenameKeepsTheTextAndPointsToItsRequire() {
        val s = plugin()
        open(s)
        switch("forecast.lua")
        type("return 'rain'")
        menu("Rename forecast.lua")
        name("days", "Rename")
        compose.waitFor("its name") { title() == "days.lua" }
        assertEquals("return 'rain'", text())
        assertEquals(mapOf("days" to "return 'rain'", "icons" to "return 'x'"), now(s).modules)
        assertTrue(now(s).code.startsWith("-- @modules days, icons\n"))
        says("$name.lua, line 2")
        compose.onNodeWithTag("message").performClick()
        compose.waitFor("at the require") { title() == "$name.lua" }
        assertEquals(now(s).code, text())
    }

    /** Delete is done at once. Its message takes it back, and so does the menu, as long as the window is open. */
    @Test
    fun aDeleteCanBeUndone() {
        val s = plugin()
        open(s)
        switch("forecast.lua")
        type("return 'rain'")
        menu("Delete forecast.lua")
        says("Deleted forecast.lua · tap to undo")
        assertEquals("$name.lua", title())
        assertEquals(setOf("icons"), now(s).modules.keys)
        assertTrue(text().startsWith("-- @modules icons\n"))
        compose.onNodeWithTag("message").performClick()
        says("forecast.lua is back")
        assertEquals("forecast.lua", title())
        assertEquals("return 'rain'", text())
        assertEquals(main, now(s).code)
        assertEquals("return 'rain'", now(s).modules["forecast"])

        menu("Delete forecast.lua")
        says("Deleted forecast.lua")
        type(text() + "\n-- a")
        tap("Save")
        says("Saved")
        assertEquals(setOf("icons"), now(s).modules.keys)
        switch("icons.lua")
        menu("Delete icons.lua")
        says("Deleted icons.lua")
        assertEquals(emptyMap<String, String>(), now(s).modules)
        // With the main file alone the menu is there for them.
        menu("Restore forecast.lua")
        says("forecast.lua is back")
        assertEquals("return 'rain'", text())
        menu("Restore icons.lua")
        says("icons.lua is back")
        assertEquals(mapOf("forecast" to "return 'rain'", "icons" to "return 'x'"), now(s).modules)
        assertEquals("$main\n-- a", now(s).code)
        tap("Files")
        compose.onNodeWithTag("file icons.lua").assertIsSelected()
        assertTrue(compose.onAllNodesWithText("Restore forecast.lua").fetchSemanticsNodes().isEmpty())
    }

    /** The plugin deleted while its editor is open: each file still opens, to copy its text, and none can be added or changed. */
    @Test
    fun aDeletedPluginsFilesStillOpen() {
        val s = plugin()
        open(s)
        switch("forecast.lua")
        type("return 'mine'")
        switch("$name.lua")
        scripts.delete(s.id)
        logs.add(LogKind.INFO, "deleted for the test")
        says("$name.lua was deleted")
        switch("forecast.lua")
        assertEquals("return 'mine'", text())
        tap("Files")
        compose.onNodeWithTag("file icons.lua").assertExists()
        for (action in listOf("Add file", "Rename forecast.lua", "Delete forecast.lua")) compose.onNodeWithText(action).assertDoesNotExist()
    }

    /** A plugin with web files and no modules has the menu too: they open, are changed and saved, and have no entries of a module. */
    @Test
    fun webFilesOpenAndAreSaved() {
        val code = "-- @web lesson.html, quiz.js\nlog(1)"
        val s = scripts.create(name, ScriptLang.LUA, code, files = mapOf("lesson.html" to "<p>1</p>", "quiz.js" to "let n = 1"))
        val window = open(s)
        tap("Files")
        compose.onNodeWithText("Add file").assertExists()
        compose.onNodeWithTag("file quiz.js").assertExists()
        compose.onNodeWithTag("file lesson.html").performClick()
        compose.waitFor("the page") { title() == "lesson.html" }
        assertEquals("<p>1</p>", text())
        assertFalse("nothing of the plugin's code", shown("API reference"))
        type("<p>2</p>")
        compose.waitFor("unsaved") { title() == "lesson.html *" }
        tap("Files")
        compose.onNodeWithTag("file lesson.html").assertIsSelected()
        for (action in listOf("Add file", "Rename lesson.html", "Delete lesson.html")) compose.onNodeWithText(action).assertDoesNotExist()
        compose.onNodeWithTag("file quiz.js").performClick()
        compose.waitFor("the other file") { title() == "quiz.js" }
        type("let n = 2")
        tap("Save")
        says("Saved")
        assertEquals(mapOf("lesson.html" to "<p>2</p>", "quiz.js" to "let n = 2"), now(s).web)
        switch("lesson.html")
        tap("Undo")
        compose.waitFor("its own undo") { text() == "<p>1</p>" }
        switch("$name.lua")
        assertTrue(shown("API reference"))
        assertEquals(code, text())
        tap("Close")
        closed(window)
        waitUntil("saved on the way out") { now(s).web["lesson.html"] == "<p>1</p>" }
    }

    /** A web file changed elsewhere: the question is about it, and Overwrite writes it. */
    @Test
    fun aWebFileChangedElsewhereIsAskedAbout() {
        val code = "-- @web lesson.html\nlog(1)"
        val s = scripts.create(name, ScriptLang.LUA, code, files = mapOf("lesson.html" to "<p>1</p>"))
        open(s)
        switch("lesson.html")
        type("<p>mine</p>")
        scripts.saveCode(s.id, code, byUser = true, files = mapOf("lesson.html" to "<p>theirs</p>"))
        logs.add(LogKind.INFO, "changed for the test")
        says("changed elsewhere")
        tap("Save")
        compose.waitFor("the question") { compose.onAllNodesWithText("lesson.html changed elsewhere").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("<p>theirs</p>", now(s).web["lesson.html"])
        compose.onNodeWithText("Overwrite").performClick()
        compose.waitFor("written") { now(s).web["lesson.html"] == "<p>mine</p>" }
    }

    /**
     * A window of 1.17.0 comes back after an update, with text it couldn't save as the plugin had changed elsewhere. The text is
     * there as unsaved text, and saving asks. The plugin's modules are there too.
     */
    @Test
    fun theUnsavedTextOfAnOlderWindowComesBack() {
        val s = plugin()
        val old = EditorState(main, TextFieldValue("$main\n-- mine"))
        val kept = with(EditorState.saver(main, null)) { SaverScope { true }.save(old) } as ArrayList<*>
        // As Compose keeps it: by keys that differ from today's, a list for each.
        val window = Bundle().apply {
            putBundle("a", Bundle().apply {
                putBundle("b", Bundle().apply {
                    putSerializable("1", arrayListOf(0))
                    putSerializable("2", arrayListOf(kept))
                })
            })
        }
        // Once through a parcel, as it comes from Android.
        val state = android.os.Parcel.obtain().run {
            writeBundle(window)
            setDataPosition(0)
            readBundle(null)!!.also { recycle() }
        }
        assertEquals(SaveRequest("$main\n-- mine", main), unsavedOfOneFile(state))
        scripts.saveCode(s.id, "$main\n-- theirs", byUser = true)
        lateinit var vm: ScriptEditorViewModel
        instrumentation.runOnMainSync {
            vm = viewModels.scriptEditor(context.applicationContext as android.app.Application)
            vm.open(s.id, null, unsavedOfOneFile(state))
        }
        waitUntil("read") { vm.script.value != null }
        val files = EditorFiles.opened(vm.script.value!!, null, vm.unsaved)
        assertEquals("$main\n-- mine", files.main.value.text)
        assertEquals(listOf<String?>(null) to listOf("forecast", "icons"), files.unsaved to files.names)
        val asked = ScriptEdits(context).saveFiles(s.id, files.toSave())
        assertEquals(CodeSave.Changed("$main\n-- theirs"), asked.result)
    }

    private companion object {
        const val PREFIX = "eftest"
    }
}
