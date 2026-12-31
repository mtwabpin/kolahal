// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import android.app.ActivityManager
import android.app.Application
import android.content.Intent
import android.database.sqlite.SQLiteDiskIOException
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.resumed
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.tasksOf
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.SaveRequest
import com.mtwabpin.kolahal.terminal.ScriptEditorViewModel
import com.mtwabpin.kolahal.terminal.ScriptEdits
import com.mtwabpin.kolahal.terminal.ShaderEdits
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.save
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitUntil
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * The script editor and the shader editor in windows of their own ([ScriptEditorActivity],
 * [ShaderEditorActivity]): `script edit` opens a task that isn't home's, named after the file; the same
 * script twice is one window, two scripts are two, and a rename keeps the window; an error line opens
 * at its line, also in an open window; a save there reaches home; Back saves, closes the window and its
 * card, and home is in front; a change made elsewhere is never written over unasked; a deleted
 * script's text stays. Scripts of the test are named from [PREFIX].
 */
@RunWith(AndroidJUnit4::class)
class EditorWindowsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val vms = TestViewModels()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = context.applicationContext as Application
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val token = "${PREFIX}${System.nanoTime() % 1_000_000}"

    @Before
    fun setUp() {
        // No welcome and tour: home opens on the log.
        context.getSharedPreferences("launcher", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("intro_shown", true).commit()
        closeWindows()
    }

    @After
    fun tearDown() {
        closeWindows()
        scripts.all().filter { it.name.startsWith(PREFIX) }.forEach {
            ScriptScheduler.cancel(app, it.id)
            scripts.delete(it.id)
        }
        Shaders.names.filter { it.startsWith(PREFIX) }.forEach { Shaders.remove(context, it) }
    }

    /** What the card of [task] in Recents says. */
    private fun label(task: ActivityManager.AppTask): String? =
        runCatching { task.taskInfo?.taskDescription?.label?.toString() }.getOrNull()

    /** Closes every editor window a test left open, with its card in Recents. */
    private fun closeWindows() = listOf(ScriptEditorActivity::class.java, ShaderEditorActivity::class.java).forEach { a ->
        tasksOf(a).forEach { runCatching { it.finishAndRemoveTask() } }
    }

    /** The editor window of script [id], in front. */
    private fun scriptWindow(id: Long) = resumed(ScriptEditorActivity::class.java) { it.intent?.data == ScriptEditorActivity.address(id) }

    private fun editorVm(window: ScriptEditorActivity) = ViewModelProvider(window)[ScriptEditorViewModel::class.java]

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

    /** Waits for the editor's code to show, in the one editor window shown. */
    private fun editorShown() = compose.waitFor("the editor shows the code", 10_000) {
        compose.onAllNodesWithTag("editor").fetchSemanticsNodes().isNotEmpty()
    }

    private fun editorText() = compose.onNodeWithTag("editor").fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun selection() = compose.onNodeWithTag("editor").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
    private fun message() = runCatching {
        compose.onNodeWithTag("message").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    }.getOrDefault("")

    @Test
    fun scriptEditOpensATaskOfItsOwnNamedAfterTheFile() {
        val s = scripts.create("${token}a", ScriptLang.LUA, "log(1)")
        home { _, vm, homeTask ->
            vm.runCommand("script edit ${s.name}")
            val window = scriptWindow(s.id)
            assertNotEquals("not home's task", homeTask, window.taskId)
            val task = tasksOf(ScriptEditorActivity::class.java).single()
            waitUntil("the card says the file's name") { label(task) == "${s.name}.lua" }
            editorShown()
            assertEquals("log(1)", editorText())
            // Home leaves it open: it is in Recents, stopped, not closed.
            backHome()
            waitUntil("the window is hidden, not closed") { !window.isFinishing && !window.isDestroyed }
            assertEquals(1, tasksOf(ScriptEditorActivity::class.java).size)
        }
    }

    @Test
    fun theSameScriptTwiceIsOneWindowTwoScriptsAreTwoAndARenameKeepsIt() {
        val a = scripts.create("${token}a", ScriptLang.LUA, "log('a')")
        val b = scripts.create("${token}b", ScriptLang.LUA, "log('b')")
        home { _, vm, _ ->
            vm.runCommand("script edit ${a.name}")
            val first = scriptWindow(a.id)
            backHome()
            vm.runCommand("script edit ${a.name}")
            assertSame(first, scriptWindow(a.id))
            assertEquals(1, tasksOf(ScriptEditorActivity::class.java).size)
            backHome()
            vm.runCommand("script edit ${b.name}")
            val second = scriptWindow(b.id)
            assertNotEquals(first.taskId, second.taskId)
            assertEquals(2, tasksOf(ScriptEditorActivity::class.java).size)
            // A rename keeps the window: its address is the script's id. Its card takes the new name.
            backHome()
            scripts.rename(a.id, "${token}c")
            logs.add(LogKind.INFO, "renamed for the test")
            vm.runCommand("script edit ${token}c")
            assertSame(first, scriptWindow(a.id))
            assertEquals(2, tasksOf(ScriptEditorActivity::class.java).size)
            val task = tasksOf(ScriptEditorActivity::class.java).single { it.taskInfo?.baseIntent?.data == ScriptEditorActivity.address(a.id) }
            waitUntil("the card says the new name") { label(task) == "${token}c.lua" }
        }
    }

    /** An error line's tap opens the editor at its line; another one, with the window open, moves the cursor there. */
    @Test
    fun anErrorLineOpensTheEditorAtItsLine() {
        val code = "log(1)\nlog(2)\nerror(3)\nlog(4)"
        val s = scripts.create("${token}e", ScriptLang.LUA, code)
        home { _, vm, _ ->
            fun tapError(line: Int) {
                val id = logs.add(
                    LogKind.ERROR, "$token failed at $line", source = s.name,
                    ctx = LogContext.of(LogContext.SCRIPT to s.name, LogContext.LINE to "$line"),
                )
                waitUntil("the line shown") { vm.entries.value.any { it.id == id } }
                instrumentation.runOnMainSync { vm.onTap(vm.entries.value.single { it.id == id }) }
            }
            tapError(3)
            val window = scriptWindow(s.id)
            editorShown()
            compose.waitFor("at line 3") { selection() == TextRange(EditorLogic.lineStart(code, 3)) }
            backHome()
            tapError(4)
            assertSame(window, scriptWindow(s.id))
            compose.waitFor("at line 4") { selection() == TextRange(EditorLogic.lineStart(code, 4)) }
            assertEquals(code, scripts.byId(s.id)!!.code)
        }
    }

    /** A save in the window reaches home: its timer is set, and home's script list has it. */
    @Test
    fun aSaveInTheWindowReachesHome() {
        val s = scripts.create("${token}t", ScriptLang.LUA, "log(1)")
        val home = vms.terminal(app)
        waitUntil("home has the script") { home.scriptList.value.any { it.id == s.id } }
        val code = "-- @every 1h\nlog(1)"
        val saved = ScriptEdits(app).save(s.id, SaveRequest(code, base = "log(1)"))
        assertEquals(CodeSave.Done("runs every 1h"), saved)
        assertEquals(60, scripts.byId(s.id)!!.intervalMin)
        waitUntil("home's list has the new code") {
            home.scriptList.value.single { it.id == s.id }.let { it.code == code && it.intervalMin == 60 }
        }
    }

    /** Back saves what was typed, closes the window and its card, and home is in front. */
    @Test
    fun backSavesClosesTheWindowAndHomeIsInFront() {
        val s = scripts.create("${token}b", ScriptLang.LUA, "log(1)")
        home { scenario, vm, _ ->
            vm.runCommand("script edit ${s.name}")
            val window = scriptWindow(s.id)
            editorShown()
            compose.onNodeWithTag("editor").performTextReplacement("log(2)")
            instrumentation.runOnMainSync { window.onBackPressedDispatcher.onBackPressed() }
            // Through the compose rule: the save on the way out runs in the screen's coroutines.
            compose.waitFor("the window is closed") { window.isDestroyed }
            waitUntil("and gone from Recents") { tasksOf(ScriptEditorActivity::class.java).isEmpty() }
            waitUntil("home is in front") { scenario.state == Lifecycle.State.RESUMED }
            assertEquals("log(2)", scripts.byId(s.id)!!.code)
            waitUntil("the log says so") { logs.recent(30).any { it.text == "Saved ${s.name}.lua" } }
        }
    }

    /**
     * A window closed from outside while it is on screen, as by a free window's close button, saves what
     * was typed: Android stops and destroys it in one go.
     */
    @Test
    fun aWindowClosedWhileOnScreenSavesItsText() {
        val s = scripts.create("${token}f", ScriptLang.LUA, "log(1)")
        val name = "${token}f"
        Shaders.save(context, name, SHADER)
        home { _, vm, _ ->
            vm.runCommand("script edit ${s.name}")
            val script = scriptWindow(s.id)
            editorShown()
            compose.onNodeWithTag("editor").performTextReplacement("log(2)")
            assertEquals("not saved yet", "log(1)", scripts.byId(s.id)!!.code)
            instrumentation.runOnMainSync { script.finishAndRemoveTask() }
            waitUntil("the script is saved") { scripts.byId(s.id)!!.code == "log(2)" }
            waitUntil("its window is closed") { script.isDestroyed }

            backHome()
            vm.runCommand("shader edit $name")
            val shader = resumed(ShaderEditorActivity::class.java)
            editorShown()
            compose.onNodeWithTag("editor").performTextReplacement("$SHADER\n// more")
            assertEquals("not saved yet", SHADER, Shaders.source(context, name))
            instrumentation.runOnMainSync { shader.finishAndRemoveTask() }
            waitUntil("the shader is saved") { Shaders.source(context, name) == "$SHADER\n// more" }
        }
    }

    /**
     * A script changed elsewhere while the window has unsaved text: Save asks first and writes nothing,
     * Overwrite then writes. With nothing unsaved, the window shows the change.
     */
    @Test
    fun aChangeMadeElsewhereIsNotWrittenOverUnasked() {
        val s = scripts.create("${token}c", ScriptLang.LUA, "log(1)")
        home { _, vm, _ ->
            vm.runCommand("script edit ${s.name}")
            scriptWindow(s.id)
            editorShown()
            // Nothing unsaved: the change shows.
            scripts.saveCode(s.id, "log('elsewhere')", byUser = true)
            logs.add(LogKind.INFO, "changed for the test")
            compose.waitFor("the change shows") { editorText() == "log('elsewhere')" }
            // Unsaved text: Save asks.
            compose.onNodeWithTag("editor").performTextReplacement("log('mine')")
            scripts.saveCode(s.id, "log('again')", byUser = true)
            logs.add(LogKind.INFO, "changed again for the test")
            compose.waitFor("the note") { "changed elsewhere" in message() }
            compose.onNodeWithContentDescription("Save").performClick()
            compose.waitFor("the question") {
                compose.onAllNodesWithText("${s.name}.lua changed elsewhere").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals("log('again')", scripts.byId(s.id)!!.code)
            compose.onNodeWithText("Overwrite").performClick()
            compose.waitFor("written") { scripts.byId(s.id)!!.code == "log('mine')" }
        }
        // The same, in the actions both use: a stale base writes nothing.
        val edits = ScriptEdits(app)
        assertEquals(CodeSave.Changed("log('mine')"), edits.save(s.id, SaveRequest("x", base = "log(1)")))
        assertTrue(edits.save(s.id, SaveRequest("x", base = "log(1)", overwrite = true)) is CodeSave.Done)
    }

    /** A script deleted while its window is open: the window says so and keeps the text. */
    @Test
    fun aDeletedScriptKeepsItsText() {
        val s = scripts.create("${token}d", ScriptLang.LUA, "log(1)")
        home { _, vm, _ ->
            vm.runCommand("script edit ${s.name}")
            val window = scriptWindow(s.id)
            editorShown()
            compose.onNodeWithTag("editor").performTextReplacement("log('kept')")
            scripts.delete(s.id)
            logs.add(LogKind.INFO, "deleted for the test")
            waitUntil("the window knows") { editorVm(window).gone.value }
            compose.waitFor("says so") { "was deleted" in message() }
            assertEquals("log('kept')", editorText())
            assertEquals(CodeSave.Gone, ScriptEdits(app).save(s.id, SaveRequest("x", base = "log(1)")))
        }
    }

    /** A read that the phone can't do leaves the window the script it had, and later ones show. With none to open, it says so. */
    @Test
    fun aReadThatFailsKeepsWhatTheWindowHas() {
        val s = scripts.create("${token}r", ScriptLang.LUA, "log(1)")
        val fails = AtomicBoolean()
        val failed = AtomicInteger()
        val edits = ScriptEdits(app) { id ->
            if (fails.get()) {
                failed.incrementAndGet()
                throw SQLiteDiskIOException("disk I/O error")
            }
            scripts.byId(id)
        }
        val editor = vms.scriptEditor(app, edits)
        instrumentation.runOnMainSync { editor.open(s.id, null) }
        waitUntil("read") { editor.script.value != null }
        fails.set(true)
        logs.add(LogKind.INFO, "a line for the test")
        waitUntil("read again") { failed.get() > 0 }
        assertEquals("log(1)", editor.script.value!!.code)

        val other = vms.scriptEditor(app, edits)
        instrumentation.runOnMainSync { other.open(s.id, null) }
        waitUntil("the other says why it closes") { other.closes.value == ScriptEditorViewModel.UNREADABLE }

        fails.set(false)
        scripts.saveCode(s.id, "log(2)", byUser = true)
        logs.add(LogKind.INFO, "changed for the test")
        waitUntil("the change shows") { editor.script.value!!.code == "log(2)" }
        KvStore(context, Stores.WORKER).set("failed:Reading a plugin", null)
    }

    /** `shader edit` opens a window for each shader, named after its file; the same one twice is one window. */
    @Test
    fun shaderEditOpensAWindowPerShader() {
        val name = "${token}s"
        Shaders.save(context, name, SHADER)
        home { _, vm, homeTask ->
            vm.runCommand("shader edit $name")
            val window = resumed(ShaderEditorActivity::class.java)
            assertNotEquals(homeTask, window.taskId)
            val task = tasksOf(ShaderEditorActivity::class.java).single()
            waitUntil("the card says the file's name") { label(task) == "$name.agsl" }
            editorShown()
            assertEquals(SHADER, editorText())
            backHome()
            vm.runCommand("shader edit $name")
            assertSame(window, resumed(ShaderEditorActivity::class.java))
            assertEquals(1, tasksOf(ShaderEditorActivity::class.java).size)
            // Saved in the window: the file, and Back closes it.
            compose.onNodeWithTag("editor").performTextReplacement("$SHADER\n// more")
            instrumentation.runOnMainSync { window.onBackPressedDispatcher.onBackPressed() }
            compose.waitFor("gone from Recents") { tasksOf(ShaderEditorActivity::class.java).isEmpty() }
            assertEquals("$SHADER\n// more", Shaders.source(context, name))
        }
    }

    /** A shader saved in its window: what home found wrong with it before is forgotten. */
    @Test
    fun aShaderSavedInItsWindowLosesItsOldProblem() {
        assumeTrue(Shaders.supported)
        val name = "${token}p"
        Shaders.save(context, name, "// @name Broken\nhalf4 main(float2 p) { return nope; }")
        val home = vms.terminal(app)
        instrumentation.runOnMainSync { home.shaderActions.use(name) }
        waitUntil("home found it broken") { name in home.shaderActions.problems.value }
        val saved = runBlocking {
            val editor = vms.shaderEditor(app)
            instrumentation.runOnMainSync { editor.open(name) }
            waitUntil("read") { editor.opened.value != null }
            editor.save(SaveRequest(SHADER, base = editor.opened.value!!.code))
        }
        assertTrue("$saved", saved is CodeSave.Done)
        waitUntil("the problem is gone") { name !in home.shaderActions.problems.value }
    }

    /** A shader's text that a save didn't write is there the next time, until it is saved or discarded, or the shader is removed. */
    @Test
    fun aShadersTextThatWasntSavedIsKept() {
        val name = "${token}k"
        val edits = ShaderEdits(context)
        val update = "$SHADER\n// update"
        val mine = SaveRequest("$SHADER\n// mine", base = SHADER)
        Shaders.save(context, name, update)
        assertEquals(CodeSave.Changed(update), edits.save(name, mine))
        assertEquals(mine, edits.open(name)!!.unsaved)
        // Fewer characters than the editor takes, and more bytes than the file does.
        val large = SaveRequest("// " + "é".repeat(40_000), base = update)
        assertTrue(edits.save(name, large) is CodeSave.Failed)
        assertEquals(large, edits.open(name)!!.unsaved)
        edits.forget(name)
        assertNull(edits.open(name)!!.unsaved)

        edits.save(name, mine)
        assertTrue(edits.save(name, mine.copy(overwrite = true)) is CodeSave.Done)
        assertNull(edits.open(name)!!.unsaved)

        assertTrue(edits.save(name, SaveRequest("// other", base = SHADER)) is CodeSave.Changed)
        Shaders.remove(context, name)
        Shaders.save(context, name, SHADER)
        assertNull(edits.open(name)!!.unsaved)
    }

    private companion object {
        const val PREFIX = "ewt"
        const val SHADER = "// @name Glow\nuniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
    }
}
