// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.terminal.CodePlace
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.FilesSave
import com.mtwabpin.kolahal.terminal.FilesToSave
import com.mtwabpin.kolahal.terminal.ModuleUndo
import com.mtwabpin.kolahal.terminal.SaveRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A plugin's files in its editor ([EditorFiles]): which one shows, what is saved, what changes elsewhere, and what comes back. */
class EditorFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val main = "-- @modules forecast, icons\nlog(1)"
    private val plugin = Script(
        1, "weather", ScriptLang.LUA, main, 0, true, false, null, null,
        modules = mapOf("forecast" to "return 1", "icons" to "return 2"),
    )
    private val files = of(plugin)
    private val drafts get() = EditorDrafts(folder.root.resolve("drafts/1"))

    private fun of(s: Script) = EditorFiles.of(s, emptyMap(), null, androidx.compose.runtime.mutableStateOf(null))
    private fun EditorFiles.type(file: String?, text: String) = this[file]!!.edit(TextFieldValue(text, TextRange(text.length)))
    private fun EditorFiles.said() = current.message?.text

    /** A save that wrote all, of a main file that names [names] then. */
    private fun done(vararg names: String) = FilesSave(CodeSave.Done(), names = names.toList())

    @Test
    fun eachFileKeepsItsOwnTextCursorAndUndo() {
        files.type(null, "$main-- a")
        files.open("forecast")
        assertEquals("return 1", files.current.value.text)
        files.type("forecast", "return 10")
        files.open(null)
        assertEquals(TextFieldValue("$main-- a", TextRange(main.length + 4)), files.current.value)
        files.current.undo()
        assertEquals(main, files.current.value.text)
        assertEquals("return 10", files["forecast"]!!.value.text)
        assertEquals(listOf("forecast"), files.unsaved)
    }

    @Test
    fun theFindBarAndTheKeyboardStayAsTheyWere() {
        files.main.findOpen = true
        files.main.query = TextFieldValue("return")
        files.main.focused = false
        files.open("icons")
        assertTrue(files.current.findOpen)
        assertEquals("return", files.current.query.text)
        assertFalse("the keyboard was down", files.current.takesFocus)
        files.open("forecast", focus = true)
        assertTrue(files.current.takesFocus)
    }

    @Test
    fun whatIsSavedIsWhatHasUnsavedText() {
        assertNull(files.toSave().main)
        files.type("icons", "return 3")
        val sent = files.toSave(overwrite = setOf("icons"))
        assertNull(sent.main)
        val request = sent.others.getValue("icons")
        assertEquals(listOf("return 3", "return 2", true), listOf(request.text, request.base, request.overwrite))
        // Typed on while it was saved: that isn't.
        files.type("icons", "return 33")
        files.saved(sent, done("forecast", "icons"))
        assertEquals("return 3", files["icons"]!!.saved)
        assertEquals(listOf("icons"), files.unsaved)
    }

    /** One that is too large stays open as unsaved text, and the others are saved. */
    @Test
    fun whatASaveHeldBackStaysUnsaved() {
        files.type(null, "$main-- a")
        files.type("forecast", "large")
        files.type("icons", "return 3")
        val sent = files.toSave()
        val why = mapOf("forecast" to "it is over 64 KB")
        files.saved(sent, done("forecast", "icons").copy(main = "$main-- a", held = why))
        assertEquals(listOf("forecast"), files.unsaved)
        assertEquals("return 1", files["forecast"]!!.saved)
        assertEquals("large", files["forecast"]!!.value.text)
        assertEquals("Saved, but not forecast.lua: it is over 64 KB", files.held(why, saved = true))
        assertEquals("forecast.lua isn't saved: it is over 64 KB (and 1 more)", files.held(why + ("icons" to "it too"), saved = false))
        assertNull(files.held(emptyMap(), saved = true))
    }

    /** What the last editor couldn't save is there again, as unsaved text. One that is stored by now is nothing to say. */
    @Test
    fun textThatWasKeptIsThereAgain() {
        val kept = FilesToSave(SaveRequest(main, "older"), mapOf("forecast" to SaveRequest("large", "return 1"), "icons" to SaveRequest("mine", "older"), "gone" to SaveRequest("lost", "x")))
        val back = EditorFiles.opened(plugin, null, kept)
        assertEquals(listOf("forecast", "icons", "gone"), back.unsaved)
        assertEquals("large", back["forecast"]!!.value.text)
        assertEquals("saving it asks nothing", "return 1", back.toSave().others.getValue("forecast").base)
        assertFalse("changed since: saving asks", back.toSave().others.getValue("icons").base == "return 2")
        assertEquals("Your unsaved text of forecast.lua is here (and 2 more) · tap to open it", back.said())
        back.current.message!!.action!!()
        assertEquals("forecast", back.open)
        assertNull(back.said())
        back.current.undo()
        assertEquals("Undo goes to the stored copy", "return 1", back.current.value.text)

        val atLine = EditorFiles.opened(plugin, CodePlace("forecast", 2), FilesToSave(null, mapOf("forecast" to SaveRequest("a\nb", "return 1"))))
        assertEquals(TextFieldValue("a\nb", TextRange(2)), atLine.current.value)
        assertEquals("Your unsaved text of forecast.lua is here", atLine.said())
        assertNull(EditorFiles.opened(plugin, CodePlace(null, 2), null).said())
    }

    /** "Line 12" in the file that shows, with its name in another, and the hint goes with the tap. */
    @Test
    fun aMessageSaysWhereAsSeenFromTheFileThatShows() {
        val at = CodePlace("forecast", 12)
        files.main.message = files.message(EditorPlace(at, "bad value", hint = " · tap to go there"), EditorMessage.Kind.ERROR)
        assertEquals("forecast.lua, line 12: bad value · tap to go there", files.said())
        files.open("icons")
        assertEquals("forecast.lua, line 12: bad value · tap to go there", files.said())
        files.current.message!!.action!!()
        assertEquals("forecast", files.open)
        assertEquals(12, files.current.goTo)
        assertEquals("Line 12: bad value", files.said())
        files.open(null)
        assertEquals("forecast.lua, line 12: bad value", files.said())
        assertEquals("Saved · line 3: x", files.message(EditorPlace(CodePlace(null, 3), "x", "Saved · "), EditorMessage.Kind.ERROR).text)
        assertEquals("modules/weather.lua", files.label("weather"))
    }

    @Test
    fun aChangeElsewhereTouchesOnlyItsFile() {
        files.type("icons", "mine")
        files.stored(main, mapOf("forecast" to "return 9", "icons" to "return 2"))
        assertEquals("return 9", files["forecast"]!!.value.text)
        assertEquals("forecast.lua changed elsewhere: this is how it is now", files.said())
        files.stored(main, mapOf("forecast" to "return 9", "icons" to "theirs"))
        assertEquals("mine", files["icons"]!!.value.text)
        assertEquals("the save finds the change", "return 2", files.toSave().others.getValue("icons").base)
    }

    /** Deleted elsewhere: with unsaved text it stays, last, and that is said once; without, it goes, and the main file shows. */
    @Test
    fun aDeletedFileStaysForItsUnsavedText() {
        files.type("forecast", "mine")
        files.open("icons")
        files.stored("log(1)", emptyMap())
        assertNull(files.open)
        assertEquals(listOf("forecast"), files.names)
        assertEquals("forecast.lua was deleted. Its unsaved text stays here, and saving asks first", files.said())
        files.current.message = null
        files.stored("log(2)", emptyMap())
        assertFalse("not again", files.said().orEmpty().startsWith("forecast.lua"))
        files.remove("forecast")
        assertEquals(emptyList<String>(), files.names)
    }

    /** Its name was taken out of the line by hand and saved with it: its file is kept, and the editor doesn't show it any more. */
    @Test
    fun aFileThatTheSavedMainFileDoesntNameLeaves() {
        files.type("icons", "mine")
        files.type(null, "-- @modules forecast\nlog(1)")
        files.open("icons")
        val sent = files.toSave()
        // The stored copy can be read before the save has answered.
        files.stored("-- @modules forecast\nlog(1)", mapOf("forecast" to "return 1"))
        files.saved(sent, done("forecast"))
        assertEquals(listOf("forecast"), files.names)
        assertNull(files.open)
        assertNull(files.said())
    }

    /** A module that was deleted elsewhere is saved again: its name is back in the main file's line, and that is no change made elsewhere. */
    @Test
    fun aFileSavedAgainPutsItsNameBack(): Unit = runBlocking {
        val with = "-- @modules icons, forecast\nlog(1)"
        for (typed in listOf(false, true)) for (readFirst in listOf(false, true)) {
            val files = of(plugin)
            files.type("forecast", "mine")
            files.stored("-- @modules icons\nlog(1)", mapOf("icons" to "return 2"))
            if (typed) files.type(null, "-- @modules icons\nlog(2)")
            files.main.message = null
            val code = if (typed) with.replace("1", "2") else with
            val now = mapOf("icons" to "return 2", "forecast" to "mine")
            files.saving(files.toSave(setOf("forecast"))) {
                if (readFirst) files.stored(code, now)
                done("icons", "forecast").copy(main = code)
            }
            files.stored(code, now)
            assertNull("typed $typed, read first $readFirst", files.said())
            assertEquals(code, files.main.value.text)
            assertEquals(emptyList<String>(), files.unsaved)
            assertEquals(listOf("icons", "forecast"), files.names)
        }
    }

    /** What is stored while a save is under way waits for its answer, and a change made elsewhere is still found then. */
    @Test
    fun aChangeDuringASaveIsFoundAfterIt(): Unit = runBlocking {
        files.type(null, "$main-- a")
        files.type("icons", "mine")
        val theirs = mapOf("forecast" to "return 9", "icons" to "theirs")
        val answer = files.saving(files.toSave()) {
            files.stored(main, theirs)
            assertNull("not yet", files.said())
            FilesSave(CodeSave.Changed(main), listOf("icons"))
        }
        assertEquals(listOf("icons"), answer.changed)
        assertEquals("return 9", files["forecast"]!!.value.text)
        assertEquals(listOf(null, "icons"), files.unsaved)
        assertTrue(files.said()!!.startsWith("icons.lua changed elsewhere. "))
    }

    /** Typed on while it was saved: that stays, as unsaved text. */
    @Test
    fun whatWasTypedDuringASaveStays(): Unit = runBlocking {
        files.type(null, "$main-- a")
        files.saving(files.toSave()) {
            files.type(null, "$main-- ab")
            done("forecast", "icons").copy(main = "$main-- a")
        }
        assertEquals("$main-- ab" to "$main-- a", files.main.value.text to files.main.saved)
    }

    /** While a file is added, renamed or deleted no text changes, so none is found changed elsewhere after it. What is stored still comes in. */
    @Test
    fun nothingIsTypedWhileTheFilesChange() {
        files.type(null, "$main-- a")
        files.saved(files.toSave(), done("forecast", "icons").copy(main = "$main-- a"))
        files.locked = true
        files.type(null, "$main-- ab")
        files.type("icons", "return 3")
        files.main.insert("x")
        files.main.undo()
        assertEquals(emptyList<String>(), files.unsaved)
        files.main.edit(files.main.value.copy(selection = TextRange(3)))
        assertEquals("the cursor moves", TextRange(3), files.main.value.selection)
        val code = "-- @modules forecast, icons, days\nlog(1)-- a"
        files.changing = true
        files.stored(code, mapOf("forecast" to "return 1", "icons" to "return 2", "days" to ""))
        assertEquals(code, files.main.value.text)
        files.changing = false
        files.locked = false
        files.type(null, "$code-- b")
        files.type("days", "return 4")
        assertEquals(listOf(null, "days"), files.unsaved)
        assertNull(files.said())
    }

    /** The editor's own rename: the file keeps its undo steps and stays open, whichever of the answer and the read comes first. */
    @Test
    fun aRenamedFileIsTheSameOne() {
        files.open("forecast")
        val state = files.current
        files.changing = true
        files.renaming = "forecast" to "days"
        val after = mapOf("days" to "return 1", "icons" to "return 2")
        repeat(2) { files.stored("-- @modules days, icons\nlog(1)", after) }
        assertEquals("days", files.open)
        assertSame(state, files.current)
        assertEquals(listOf("days", "icons"), files.names)
        assertNull("its own change", files.said())
        assertEquals("-- @modules days, icons\nlog(1)", files.main.value.text)
    }

    /** Deletes [name] as the editor does. */
    private fun EditorFiles.delete(name: String) {
        val had = this[name]
        val undo = ModuleUndo.ofDelete(plugin(), name, had!!.saved, names)
        deleting = name
        changing = true
        stored("-- @modules ${(names - name).joinToString()}\nlog(1)", (names - name).associateWith { this[it]!!.saved })
        changing = false
        deleting = null
        deleted(DeletedFile(name, undo, had))
    }

    private fun plugin() = plugin

    /** A file that was deleted here can come back as long as no other has its name, with the text that wasn't saved. */
    @Test
    fun aDeletedFileCanComeBack() {
        files.type("forecast", "too large")
        files.delete("forecast")
        files.delete("icons")
        assertEquals("gone, unsaved text or not", emptyList<String>(), files.names)
        assertNull("its own change", files.said())
        assertEquals(listOf("forecast", "icons"), files.restorable.map { it.name })

        val forecast = files.restorable.first()
        assertEquals("forecast" to "return 1", forecast.undo.deleted)
        files.stored("-- @modules forecast\nlog(1)", mapOf("forecast" to "return 1"))
        assertEquals("another file has the name", listOf("icons"), files.restorable.map { it.name })
        files.restored(forecast)
        assertEquals("too large", files["forecast"]!!.value.text)
        assertEquals(listOf("forecast"), files.unsaved)
        assertSame(forecast.state, files["forecast"])
        files.delete("forecast")
        assertEquals(listOf("icons", "forecast"), files.restorable.map { it.name })
    }

    /** So can one that was deleted before Android ended the process, however large it is. */
    @Test
    fun aDeletedFileCanComeBackLater() {
        val large = "x".repeat(EditorFiles.KEPT_MAX + 1)
        val s = plugin.copy(modules = plugin.modules + ("forecast" to large))
        val files = of(s)
        files.delete("forecast")
        files.delete("icons")
        val kept = files.kept()
        assertTrue(size(kept) < 1_000)
        val back = back(kept, s.copy(code = "log(1)", modules = emptyMap()))
        assertEquals(listOf("forecast" to large, "icons" to "return 2"), back.restorable.map { it.undo.deleted })
        assertEquals(listOf(listOf("forecast", "icons"), listOf("icons")), back.restorable.map { it.undo.names })
        assertNull(back.said())
    }

    private fun EditorFiles.kept(): Any {
        val saver = EditorFiles.saver(this@EditorFilesTest.plugin, drafts)
        return with(saver) { SaverScope { true }.save(this@kept)!! }
    }

    private fun back(kept: Any, s: Script = plugin) = EditorFiles.saver(s, drafts).restore(kept)!!

    /** The characters in what Android gets to keep. */
    private fun size(kept: Any?): Int = when (kept) {
        is String -> kept.length
        is List<*> -> kept.sumOf(::size)
        else -> 1
    }

    @Test
    fun unsavedTextComesBack() {
        files.type("icons", "mine")
        files.open("icons")
        files.current.findOpen = true
        val back = back(files.kept())
        assertEquals("icons", back.open)
        assertEquals(files.current.value, back.current.value)
        assertEquals("return 2", back.current.saved)
        assertTrue(back.current.findOpen)
        assertEquals(main, back.main.value.text)
        assertEquals(listOf("icons"), back.unsaved)
        // Saved on the way out, after this was kept: nothing is unsaved.
        assertEquals(emptyList<String>(), back(files.kept(), plugin.copy(modules = plugin.modules + ("icons" to "mine"))).unsaved)
    }

    /** Changed or deleted elsewhere while the window was closed: the text is here, and saving asks. */
    @Test
    fun aChangeWhileItWasClosedIsFound() {
        files.type("icons", "mine")
        val kept = files.kept()
        for (now in listOf(mapOf("icons" to "theirs"), emptyMap())) {
            val back = back(kept, plugin.copy(modules = now))
            assertEquals("mine", back["icons"]!!.value.text)
            assertFalse(back.toSave().others.getValue("icons").base == now["icons"])
            assertTrue("icons" in back.names)
        }
    }

    /** With no space for a long text while the window was closed, the file shows as it is stored, and the loss is said. */
    @Test
    fun aTextThatCouldNotBeKeptIsSaidToBeLost() {
        files.type("icons", "x".repeat(EditorFiles.KEPT_MAX + 1))
        files.type(null, "$main-- a")
        val kept = files.kept()
        drafts.clear()
        val back = back(kept)
        assertEquals("The unsaved text of icons.lua is lost: the phone had no space to keep it", back.said())
        assertEquals("return 2", back["icons"]!!.value.text)
        assertEquals("the others are there, and what is stored isn't unsaved", listOf<String?>(null), back.unsaved)
    }

    /** Nine files, all as large as they can be and none saved: what Android keeps stays small, and all of it comes back. */
    @Test
    fun nineLargeFilesFitAndComeBack() {
        val names = (1..8).map { "m$it" }
        val s = plugin.copy(code = "-- @modules ${names.joinToString()}", modules = names.associateWith { "return $it" })
        val large = of(s)
        for (name in names) large.type(name, name.repeat(32_000))
        large.type(null, s.code + "\n" + "x".repeat(150_000))
        val kept = large.kept()
        assertTrue("${size(kept)}", size(kept) < EditorFiles.KEPT_MAX + 2_000)
        val back = back(kept, s)
        for (name in listOf(null) + names) assertEquals(large[name]!!.value.text, back[name]!!.value.text)
        assertEquals(large.unsaved, back.unsaved)
        // Saved text takes no room.
        assertTrue(size(of(s.copy(code = "y".repeat(500_000))).kept()) < 1_000)
        // A draft that was cut short isn't taken for the text.
        val draft = folder.root.resolve("drafts/1").listFiles()!!.first()
        val whole = draft.readText()
        assertEquals(whole, drafts.read(draft.name))
        draft.writeText(whole.dropLast(1))
        assertNull(drafts.read(draft.name))
        drafts.clear()
        assertFalse(folder.root.resolve("drafts/1").exists())
    }

    private val lesson = plugin.copy(
        code = "-- @modules quiz\n-- @web lesson.html, quiz.js",
        modules = mapOf("quiz" to "return 1"),
        web = mapOf("lesson.html" to "<p>1</p>", "quiz.js" to "let n = 1"),
    )

    /** The menu's order: the main file, the modules, the web files. A web file reads as it is called, but for one that a code file is called as. */
    @Test
    fun webFilesComeAfterTheModules() {
        val lua = of(lesson)
        assertEquals(listOf("weather.lua", "quiz.lua", "lesson.html", "quiz.js"), (listOf(null) + lua.names).map(lua::label))
        assertEquals(listOf("quiz"), lua.modules)
        val js = of(lesson.copy(lang = ScriptLang.JS))
        assertEquals(listOf("weather.js", "quiz.js", "lesson.html", "web/quiz.js"), (listOf(null) + js.names).map(js::label))
        val same = of(lesson.copy(name = "quiz", lang = ScriptLang.JS, modules = emptyMap()))
        assertEquals(listOf("quiz.js", "lesson.html", "web/quiz.js"), (listOf(null) + same.names).map(same::label))
        assertNull(lua.openWeb)
        lua.open("quiz")
        assertNull("a module is the plugin's code", lua.openWeb)
        lua.open("lesson.html")
        assertEquals("lesson.html", lua.openWeb)
        assertEquals("the page's own colors", listOf(Syntax.JS, null, null, null), listOf("quiz.js", "lesson.html", "a.css", "a.svg").map(EditorLogic::syntaxFor))
    }

    /** All that a module has: its own text and undo steps, the save, the change made elsewhere, and the text that was kept. */
    @Test
    fun aWebFileIsAFileLikeAnyOther() {
        val files = of(lesson)
        files.type("lesson.html", "<p>2</p>")
        files.open("lesson.html")
        assertEquals(listOf("lesson.html"), files.unsaved)
        val sent = files.toSave()
        assertEquals(mapOf("lesson.html" to SaveRequest("<p>2</p>", "<p>1</p>")), sent.others)
        assertEquals("Saved, but not lesson.html: it is over 64 KB", files.held(mapOf("lesson.html" to "it is over 64 KB"), saved = true))

        val saver = EditorFiles.saver(lesson, drafts)
        val back = saver.restore(with(saver) { SaverScope { true }.save(files)!! })!!
        assertEquals("lesson.html", back.open)
        assertEquals("<p>2</p>" to "<p>1</p>", back.current.value.text to back.current.saved)
        val kept = EditorFiles.opened(lesson, null, sent)
        assertEquals("Your unsaved text of lesson.html is here · tap to open it", kept.said())

        files.stored(lesson.code, lesson.others + ("quiz.js" to "let n = 2"))
        assertEquals("let n = 2", files["quiz.js"]!!.value.text)
        files.stored(lesson.code, lesson.others + mapOf("quiz.js" to "let n = 2", "lesson.html" to "<p>theirs</p>"))
        assertEquals("<p>2</p>", files.current.value.text)
        assertTrue(files.said()!!, files.said()!!.startsWith("lesson.html changed elsewhere"))
        files.current.undo()
        assertEquals("<p>1</p>", files.current.value.text)
    }

    /** Its name was taken out of the @web line by hand and saved: it leaves the editor, and is there again once the line names it. */
    @Test
    fun aWebFileThatTheSavedMainFileDoesntNameLeaves() {
        val files = of(lesson)
        val code = "-- @modules quiz\n-- @web quiz.js"
        files.type("lesson.html", "<p>2</p>")
        files.type(null, code)
        files.open("lesson.html")
        val sent = files.toSave()
        files.saved(sent, done("quiz", "quiz.js").copy(main = code))
        assertEquals(listOf("quiz", "quiz.js"), files.names)
        assertNull(files.open)
        files.stored(lesson.code, lesson.others + ("lesson.html" to "<p>2</p>"))
        assertEquals(listOf("quiz", "lesson.html", "quiz.js"), files.names)
        assertEquals("<p>2</p>", files["lesson.html"]!!.value.text)
    }

    @Test
    fun severalUnsavedTextsAreCopiedUnderTheirNames() {
        files.type("icons", "b")
        assertEquals("b", files.unsavedText("--"))
        files.type(null, "a")
        assertEquals("-- weather.lua\na\n\n-- icons.lua\nb", files.unsavedText("--"))
    }

    @Test
    fun aRunsStatusSaysItsFile() {
        assertEquals(EditorLogic.Failure(CodePlace("forecast", 12), "bad value"), EditorLogic.failure("error: bad value (forecast:12)"))
        assertEquals(EditorLogic.Failure(CodePlace("weather", 2), "x"), EditorLogic.failure("error: x (modules/weather:2)"))
        assertEquals(EditorLogic.Failure(CodePlace(null, 7), "bad value"), EditorLogic.failure("error: bad value (line 7)"))
        assertEquals("bad value", EditorLogic.failure("error: weather:7: bad value (line 7)")?.said)
        for (none in listOf(null, "ok in 12ms", "timeout", "error: bad value", "stopped: internet off")) assertNull(none, EditorLogic.failure(none))
    }
}
