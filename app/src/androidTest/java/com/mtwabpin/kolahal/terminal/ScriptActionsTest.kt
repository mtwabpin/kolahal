// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.PlannedRun
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginSetups
import com.mtwabpin.kolahal.script.PluginUpdates
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.PluginTemplates
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.script.ScriptTemplates
import com.mtwabpin.kolahal.waitUntil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** What the Scripts screen and a script's sheet do: each switch, timer, name, file and install changes the script and says so. */
@RunWith(AndroidJUnit4::class)
class ScriptActionsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val status = KvStore(context, Stores.STATUS)
    @get:Rule
    val logLines = LogLinesSince()
    @get:Rule
    val shared = com.mtwabpin.kolahal.SharedPlugins()
    private val host = RecordingHost()
    private val scope = CoroutineScope(SupervisorJob())
    private val list = MutableStateFlow<List<Script>>(emptyList())
    private val actions = ScriptActions(context, scope, list, host)
    private val files = File(context.cacheDir, "script-actions-test")

    private val names = listOf(
        "sa-one",
        "sa-two",
        "sa-three",
        "sa-new",
        "sa-cmd",
        "sa-imp",
        "sa-upd",
        "sa-shared",
        "sa-asks"
    )

    /** Shared plugins a test installs; one that was there before the test is left alone. */
    private val copies = listOf("countdown", "charge-reminder").filter { repo.byName(it) == null }

    private val catalogFile = File(context.filesDir, "script-catalog.json")
    private val catalogPrefs = context.getSharedPreferences("script_catalog", Context.MODE_PRIVATE)
    private val catalogWas = catalogFile.takeIf { it.exists() }?.readText()
    private val fetchedWas = catalogPrefs.getLong("fetched", 0L)

    @After
    fun tearDown() {
        scope.cancel()
        for (name in names + copies) {
            repo.byName(name)?.let { ScriptScheduler.cancel(context, it.id); repo.delete(it.id) }
            status.set(name, null)
        }
        status.set("sa-gone", null)
        files.deleteRecursively()
        if (catalogWas != null) catalogFile.writeText(catalogWas) else catalogFile.delete()
        catalogPrefs.edit(commit = true) { putLong("fetched", fetchedWas) }
    }

    private fun create(name: String, code: String = "return 1", enabled: Boolean = true) =
        repo.create(name, ScriptLang.LUA, code, enabled)

    private fun now(s: Script) = repo.byId(s.id)!!

    private fun newLines(): List<LogEntry> = logs.recent(400).filter { it.id > logLines.start }

    private fun work(s: Script): List<WorkInfo.State> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork("script-${s.id}").get()
            .map { it.state }

    private fun file(name: String, text: String) =
        File(files.apply { mkdirs() }, name).apply { writeText(text) }

    /** Switched on, a script may use what it asks for, and a key it needs gets a line to set it; the list shows it on. */
    @Test
    fun theSwitchTurnsItOnAndAsksForItsKey() {
        val s = create(
            "sa-one",
            "-- @uses clipboard\n-- @secret KEY api.example.com Your key\nreturn 1",
            enabled = false
        )
        actions.setScriptEnabled(s, true)
        assertTrue(now(s).enabled)
        assertTrue(now(s).grants.allows("clipboard"))
        assertTrue(list.value.single { it.name == "sa-one" }.enabled)
        val ask = newLines().single { it.text == "sa-one needs KEY\nYour key\nTap to set it" }
        assertEquals("plugin secret sa-one KEY", ask.ctx.values[LogContext.RUN])

        actions.setScriptEnabled(now(s), false)
        assertFalse(now(s).enabled)
        assertFalse(list.value.single { it.name == "sa-one" }.enabled)
    }

    /** The dialog's answers are kept: what you switched off stays off, the rest is allowed. */
    @Test
    fun turningItOnKeepsTheDialogsAnswers() {
        val s = create("sa-one", "-- @uses clipboard, apps\nreturn 1", enabled = false)
        actions.enableScript(s, mapOf("clipboard" to false))
        val on = now(s)
        assertTrue(on.enabled)
        assertFalse(on.grants.allows("clipboard"))
        assertTrue(on.grants.allows("apps"))
        assertTrue(on.grants.undecided.isEmpty())
    }

    /**
     * Files turned on as a plugin is switched on wait for a folder: the picker opens for that plugin, and the
     * switch stays off when it is closed without one, or when the folder is refused, which says why.
     */
    @Test
    fun filesWaitForAFolder() {
        val s = create("sa-one", "-- @uses files, clipboard\nreturn 1", enabled = false)
        actions.enableScript(s, mapOf("files" to true, "clipboard" to true))
        assertEquals(listOf<UiEvent>(UiEvent.PickPluginFolder(s.id)), host.events.toList())
        assertTrue(now(s).enabled)
        assertTrue(now(s).grants.allows("clipboard"))
        assertFalse(now(s).grants.allows("files"))

        actions.onPluginFolderPicked(s.id, null)
        assertTrue(host.notices.isEmpty())
        assertFalse(now(s).grants.allows("files"))

        actions.onPluginFolderPicked(s.id, Uri.parse("content://com.mtwabpin.kolahal.gone/tree/files"))
        val refused = host.notices.last()
        assertTrue(refused.error)
        assertEquals(actions.folderRefused, refused.text)
        assertFalse(now(s).grants.allows("files"))
        assertEquals(null, PluginFolders.of(context, s.id))

        // The switch asks again.
        actions.setScriptAccess(now(s), "files", true)
        assertEquals(2, host.events.count { it == UiEvent.PickPluginFolder(s.id) })
        assertFalse(now(s).grants.allows("files"))
    }

    /** Files left off ask for no folder, and switching a plugin on never allows them by itself. */
    @Test
    fun filesAreNeverAllowedByThemselves() {
        actions.enableScript(create("sa-one", "-- @uses files\nreturn 1", enabled = false), mapOf("files" to false))
        val s = create("sa-two", "-- @uses files\nreturn 1", enabled = false)
        actions.setScriptEnabled(s, true)
        assertTrue(now(s).enabled)
        assertFalse(now(s).grants.allows("files"))
        assertTrue(host.events.isEmpty())
    }

    /** Pinning is a switch of its own, off until you pin; unpinned, the line stays, for its card and `status`. */
    @Test
    fun unpinningKeepsTheLine() {
        val s = create("sa-one", "-- @uses internet\nstatus('sa line')\nreturn http.get('https://example.com')")
        status.set("sa-one", "sa line")
        assertFalse(s.grants.allows(ScriptAccess.HEADER))
        actions.setScriptAccess(s, ScriptAccess.HEADER, true)
        assertTrue(now(s).grants.allows(ScriptAccess.HEADER))
        actions.setScriptAccess(now(s), ScriptAccess.INTERNET, false)
        assertFalse(now(s).grants.allows(ScriptAccess.INTERNET))
        assertTrue(now(s).grants.allows(ScriptAccess.HEADER))

        actions.setScriptAccess(now(s), ScriptAccess.HEADER, false)
        assertEquals("sa line", status.get("sa-one"))
        assertFalse(now(s).grants.allows(ScriptAccess.HEADER))
    }

    /** The switch on the plugins page pins without a word, but for a line that says so while the pinned header is off. */
    @Test
    fun pinningSaysWhenThePinnedHeaderIsOff() {
        val config = Config.get(context)
        val s = create("sa-one", "status('sa line')")
        actions.setScriptAccess(s, ScriptAccess.HEADER, true)
        assertTrue(host.notices.isEmpty())
        config.set(Keys.HEADER_PINNED, "off")
        try {
            actions.setScriptAccess(now(s), ScriptAccess.HEADER, false)
            assertTrue(host.notices.isEmpty())
            actions.setScriptAccess(now(s), ScriptAccess.HEADER, true)
            assertEquals("sa-one: pinned to the top" + ScriptAccess.PINNED_HIDDEN, host.notices.single().text)
            assertEquals("config set header.pinned on", host.copy)
            assertTrue(now(s).grants.allows(ScriptAccess.HEADER))
        } finally {
            config.reset(Keys.HEADER_PINNED)
        }
    }

    /** Long-press on a status line no script has any more offers only to clear it, and clearing it does. */
    @Test
    fun aLineWithNoScriptCanOnlyBeCleared() {
        status.set("sa-gone", "left behind")
        val offered = actions.statusActions("sa-gone")
        assertEquals(listOf("Clear this line"), offered.map { it.label })
        offered.single().run()
        assertNull(status.get("sa-gone"))
    }

    /** Long-press on a pinned script's line: run it, follow it, unpin it (saying how to pin it again), or edit it. */
    @Test
    fun aPinnedLineOffersRunFollowUnpinAndEdit() {
        val s = create("sa-one", "status('sa line')")
        status.set("sa-one", "sa line")
        actions.setScriptAccess(s, ScriptAccess.HEADER, true)
        val offered = actions.statusActions("sa-one")
        assertEquals(
            listOf("Run sa-one now", "Follow sa-one", "Unpin sa-one", "Edit sa-one.lua"),
            offered.map { it.label })

        offered.single { it.label == "Edit sa-one.lua" }.run()
        assertEquals(listOf(s.id), host.opened.map { it.id })

        // The command itself, so what it says is in the log.
        offered.single { it.label == "Follow sa-one" }.run()
        assertEquals(listOf("follow sa-one"), host.commands.toList())

        offered.single { it.label == "Unpin sa-one" }.run()
        assertEquals("sa line", status.get("sa-one"))
        assertFalse(now(s).grants.allows(ScriptAccess.HEADER))
        val said = newLines().single { it.text.startsWith("sa-one: unpinned") }
        assertEquals("sa-one: unpinned\n'plugin pin sa-one' pins it again", said.text)
        assertEquals("sa-one", said.ctx.values[LogContext.SCRIPT])
        assertEquals("plugin pin sa-one", said.ctx.values[LogContext.COPY])
    }

    /** Notifications on asks for Android's permission; off doesn't. */
    @Test
    fun notificationsOnAsksForThePermission() {
        val s = create("sa-one", "notify('t', 'b')")
        actions.setScriptNotify(s, true)
        assertTrue(now(s).notify)
        assertEquals(listOf<UiEvent>(UiEvent.RequestNotificationPermission), host.events.toList())

        actions.setScriptNotify(now(s), false)
        assertFalse(now(s).notify)
        assertEquals(1, host.events.size)
    }

    /**
     * A timer switches a script on, no shorter than 15 minutes, but allows nothing it asks for: a
     * line offers that. Timer off, its runs stop.
     */
    @Test
    fun aTimerSwitchesItOnButAllowsNothing() {
        // Code that logs nothing: the timer's first run starts at once, and may end after the test.
        val s = create("sa-one", "-- @uses clipboard\nlocal x = 1", enabled = false)
        actions.setScriptInterval(s, 5)
        val on = now(s)
        assertEquals(ScriptScheduler.MIN_INTERVAL_MIN, on.intervalMin)
        assertTrue(on.enabled)
        assertFalse(on.grants.allows("clipboard"))
        val ask = newLines().single { it.text == "sa-one requests clipboard\nTap to allow" }
        assertEquals("plugin allow sa-one clipboard", ask.ctx.values[LogContext.RUN])
        waitUntil("its timer is set") { work(s).any { !it.isFinished } }

        actions.setScriptInterval(now(s), 0)
        assertEquals(0, now(s).intervalMin)
        waitUntil("its timer is gone") { work(s).all { it.isFinished } }
    }

    /** Daily times typed twice count once, in order, and switch it on asking for the rest; none at all leaves it off. */
    @Test
    fun dailyTimesSwitchItOnAskingForTheRest() {
        val off = create("sa-two", enabled = false)
        assertTrue(actions.setScriptTimes(off, ""))
        assertFalse(now(off).enabled)
        assertTrue(now(off).atTimes.isEmpty())

        val s = create("sa-one", "-- @uses apps\nreturn 1", enabled = false)
        assertTrue(actions.setScriptTimes(s, "21:15 7:05, 21:15"))
        assertEquals(listOf("07:05", "21:15"), now(s).atTimes)
        assertTrue(now(s).enabled)
        assertFalse(now(s).grants.allows("apps"))
        assertTrue(newLines().any { it.text == "sa-one requests apps\nTap to allow" })
        // "off" takes them away, as `script at <name> off` does.
        assertTrue(actions.setScriptTimes(s, "off"))
        assertTrue(now(s).atTimes.isEmpty())
    }

    /** A time that isn't one refuses the lot: nothing is set, and the script stays off. */
    @Test
    fun aBadTimeSetsNothing() {
        val s = create("sa-one", enabled = false)
        assertFalse(actions.setScriptTimes(s, "7:05 soon"))
        assertFalse(actions.setScriptTimes(s, "25:00"))
        assertTrue(now(s).atTimes.isEmpty())
        assertFalse(now(s).enabled)
    }

    /** Run now says it is running, and the script's own line follows. */
    @Test
    fun runNowRunsItAndSaysSo() {
        val s = create("sa-one", "log('sa ran now')")
        actions.runScriptNow(s)
        assertEquals(RecordingHost.Notice("Running sa-one…", false), host.lastNotice())
        waitUntil(
            "the script's line",
            ms = 20_000
        ) { newLines().any { it.source == "sa-one" && StyledText.plain(it.text) == "sa ran now" } }
    }

    /** A rename says what it did and the list shows the new name; a bad, built-in or taken name is refused, saying why. */
    @Test
    fun renameSaysWhatItDidOrWhyNot() {
        val s = create("sa-one")
        create("sa-three")
        actions.renameScript(s, "sa-two")
        assertEquals(
            RecordingHost.Notice("Renamed sa-one.lua to sa-two.lua", false),
            host.lastNotice()
        )
        assertEquals(s.id, repo.byName("sa-two")?.id)
        assertEquals(
            listOf("sa-three", "sa-two"),
            list.value.map { it.name }.filter { it.startsWith("sa-") })

        val renamed = now(s)
        actions.renameScript(renamed, "Bad Name")
        assertEquals(
            RecordingHost.Notice(
                "Invalid plugin name\nUse lowercase letters, digits, - and _, up to 40",
                true
            ), host.lastNotice()
        )
        actions.renameScript(renamed, "help")
        assertEquals(RecordingHost.Notice("'help' is a built-in command\nPick another name", true), host.lastNotice())
        actions.renameScript(renamed, "sa-three")
        assertEquals(
            RecordingHost.Notice("Plugin 'sa-three' already exists", true),
            host.lastNotice()
        )
        assertEquals("sa-two", now(s).name)
    }

    /** Deleted, a script goes from the list with its status line and its timer, and that is said. */
    @Test
    fun deleteTakesItsLineAndTimerToo() {
        // Code that sets no line itself: the timer's first run starts at once, and could set it after the delete.
        val s = create("sa-one", "local x = 1")
        repo.setInterval(s.id, 60)
        ScriptScheduler.sync(context, now(s))
        waitUntil("its timer is set") { work(s).any { !it.isFinished } }
        status.set("sa-one", "its line")

        actions.deleteScript(s)
        assertNull(repo.byId(s.id))
        assertNull(status.get("sa-one"))
        assertTrue(list.value.none { it.name == "sa-one" })
        assertEquals(RecordingHost.Notice("Deleted sa-one", false), host.lastNotice())
        waitUntil("its timer is gone") { work(s).all { it.isFinished } }
    }

    /** Undo of a delete brings back the plugin with everything it had: its id, switches, timers, planned runs, options, data and line. */
    @Test
    fun undoOfADeleteBringsBackAllItHad() {
        val s = create("sa-one", "-- @uses schedule, clipboard\nlocal x = 1")
        actions.enableScript(s, mapOf("schedule" to true, "clipboard" to false))
        repo.setInterval(s.id, 60)
        val run = PlannedRun("later", System.currentTimeMillis() + 3_600_000, "a b")
        PlannedRuns.set(context, now(s), run)
        val kept = listOf(
            KvStore(context, ScriptRepository.scopeOf(s.id)) to "count",
            KvStore(context, ScriptOptions.scope("sa-one")) to "city",
        )
        kept.forEach { (store, key) -> store.set(key, "before") }
        status.set("sa-one", "its line")
        val file = PluginDb.file(context, s.id).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { it.execSQL("CREATE TABLE marks AS SELECT 7 AS n") }
        val before = now(s)

        actions.deleteScript(before)
        assertNull(repo.byId(s.id))
        assertTrue(PlannedRuns.of(context, s.id).isEmpty())
        assertFalse(file.exists())
        kept.forEach { (store, key) -> assertNull(store.get(key)) }

        host.undo!!.second()
        assertEquals(RecordingHost.Notice("sa-one.lua is as it was", false), host.lastNotice())
        // But for a run its timer may have started since.
        assertEquals(before, now(s).copy(lastRun = before.lastRun, lastStatus = before.lastStatus))
        assertTrue(list.value.any { it.name == "sa-one" })
        assertEquals(listOf(run), PlannedRuns.of(context, s.id))
        kept.forEach { (store, key) -> assertEquals("before", store.get(key)) }
        assertEquals("its line", status.get("sa-one"))
        val n = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT n FROM marks", null).use { it.moveToFirst(); it.getInt(0) }
        }
        assertEquals(7, n)
        waitUntil("its timer is set again") { work(s).any { !it.isFinished } }
    }

    /** A plugin that took the name meanwhile stays: Undo says so and changes nothing. */
    @Test
    fun undoOfADeleteLeavesAnotherPluginAlone() {
        actions.deleteScript(create("sa-one", "return 1"))
        val other = create("sa-one", "return 2")
        host.undo!!.second()
        assertEquals(RecordingHost.Notice("sa-one.lua can't come back\nAnother plugin has its name", true), host.lastNotice())
        assertEquals("return 2", repo.byName("sa-one")!!.code)
        assertEquals(other.id, repo.byName("sa-one")!!.id)
    }

    /** A new script, its name tidied, opens in the editor with the template for its kind. */
    @Test
    fun aNewScriptOpensInTheEditor() {
        actions.newScript("  Sa-New ", ScriptLang.LUA)
        val plain = repo.byName("sa-new")!!
        assertEquals(ScriptTemplates.forLang(ScriptLang.LUA, "sa-new"), plain.code)

        actions.newScript("sa-cmd", ScriptLang.JS, PluginTemplates.COMMAND)
        val command = repo.byName("sa-cmd")!!
        assertEquals(ScriptLang.JS, command.lang)
        assertTrue(command.code, ScriptMeta.isCommand(command.code))
        assertEquals(listOf("sa-new", "sa-cmd"), host.opened.map { it.name })
        assertTrue(list.value.any { it.name == "sa-cmd" })
    }

    /** A new script needs a name of its own: a bad name, a built-in's or one in use says why and opens nothing. */
    @Test
    fun aNewScriptNeedsAFreeName() {
        create("sa-one")
        actions.newScript("no way", ScriptLang.LUA)
        actions.newScript("help", ScriptLang.LUA)
        assertEquals(
            listOf(
                "Invalid plugin name\nUse lowercase letters, digits, - and _, up to 40",
                "'help' is a built-in command\nPick another name"
            ), host.shown.toList()
        )
        actions.newScript("sa-one", ScriptLang.LUA)
        assertEquals(
            RecordingHost.Notice("Plugin 'sa-one' already exists", true),
            host.lastNotice()
        )
        assertTrue(host.opened.isEmpty())
        assertNull(repo.byName("help"))
    }

    /** Files imported: what came in, off until turned on, and what was skipped and why; the command list is read again. */
    @Test
    fun importingFilesSaysWhatCameIn() {
        create("sa-upd", "return 1")
        actions.importScriptFiles(
            listOf(
                file("sa-imp.lua", "log('imported')"),
                file("sa-upd.lua", "return 2"),
                file("notes.txt", "not a script"),
                file("help.lua", "return 3"),
            ).map(Uri::fromFile),
        )
        assertEquals(
            RecordingHost.Notice(
                "Added sa-imp.lua\nUpdated sa-upd.lua\nOff until you turn them on with 'plugin on <name>'\n" +
                        "Skipped notes.txt (not .lua / .js), help.lua ('help' is a built-in command)",
                false,
            ),
            host.lastNotice(),
        )
        // Two came in, so no one command to copy.
        assertNull(host.copy)
        assertFalse(repo.byName("sa-imp")!!.enabled)
        assertEquals("return 2", repo.byName("sa-upd")!!.code)
        assertFalse(repo.byName("sa-upd")!!.enabled)
        assertTrue(host.commandList!!.any { it.name == "sa-imp" })
    }

    /** One file imported: the message speaks of one script, by its name, and Copy gives the command that turns it on. */
    @Test
    fun importingOneFileNamesItsScript() {
        actions.importScriptFiles(listOf(Uri.fromFile(file("sa-imp.lua", "log('imported')"))))
        assertEquals(
            RecordingHost.Notice(
                "Added sa-imp.lua\nOff until you turn it on with 'plugin on sa-imp'",
                false,
            ),
            host.lastNotice(),
        )
        assertEquals("plugin on sa-imp", host.copy)
        assertFalse(repo.byName("sa-imp")!!.enabled)
    }

    /** A shader imported with the scripts isn't in their list, so the message says where it is. */
    @Test
    fun anImportedShaderSaysWhereItIs() {
        try {
            actions.importScriptFiles(
                listOf(
                    Uri.fromFile(
                        file(
                            "sa-glow.agsl",
                            "uniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
                        )
                    )
                )
            )
            assertEquals(
                RecordingHost.Notice("Shaders sa-glow, in Shaders", false),
                host.lastNotice()
            )
        } finally {
            com.mtwabpin.kolahal.shader.Shaders.remove(context, "sa-glow")
        }
    }

    /** A file whose `@every` line changed brings its timer, as an edit does; the same line keeps the one set by hand. */
    @Test
    fun aFileWithANewEveryLineBringsItsTimer() {
        val s = create("sa-upd", "-- @every 1h\nreturn 1")
        repo.setInterval(s.id, 60)
        actions.importScriptFiles(
            listOf(
                Uri.fromFile(
                    file(
                        "sa-upd.lua",
                        "-- @every 2h\nreturn 2"
                    )
                )
            )
        )
        assertEquals(120, now(s).intervalMin)
        repo.setInterval(s.id, 30)
        actions.importScriptFiles(
            listOf(
                Uri.fromFile(
                    file(
                        "sa-upd.lua",
                        "-- @every 2h\nreturn 3"
                    )
                )
            )
        )
        assertEquals("return 3", now(s).code.lines().last())
        assertEquals(30, now(s).intervalMin)
    }

    /** Nothing that could be imported, or nothing new: it says so, as an error; no files at all does nothing. */
    @Test
    fun importingNothingNewSaysSo() {
        actions.importScriptFiles(emptyList())
        assertTrue(host.notices.isEmpty())

        actions.importScriptFiles(listOf(Uri.fromFile(file("notes.txt", "x"))))
        assertEquals(
            RecordingHost.Notice("Skipped notes.txt (not .lua / .js)", true),
            host.lastNotice()
        )

        create("sa-one", "return 1")
        actions.importScriptFiles(listOf(Uri.fromFile(file("sa-one.lua", "return 1"))))
        assertEquals(RecordingHost.Notice("Nothing imported", true), host.lastNotice())
    }

    /** Export writes the script's code to the file picked and says so; a picker closed with nothing picked writes nothing. */
    @Test
    fun exportWritesTheFilePicked() {
        val s = create("sa-one", "-- mine\nreturn 42")
        val out = File(files.apply { mkdirs() }, "sa-one.lua")
        actions.beginExportScript(s)
        actions.finishExportScript(Uri.fromFile(out))
        assertEquals("-- mine\nreturn 42", out.readText())
        assertEquals(RecordingHost.Notice("Exported sa-one.lua", false), host.lastNotice())

        out.delete()
        actions.beginExportScript(s)
        actions.finishExportScript(null)
        // The pick was dropped: a late answer writes nothing either.
        actions.finishExportScript(Uri.fromFile(out))
        assertFalse(out.exists())
        assertEquals(1, host.notices.size)
    }

    /** A script deleted while the picker was open: the export fails, saying so. */
    @Test
    fun exportOfADeletedScriptFails() {
        val s = create("sa-one")
        actions.beginExportScript(s)
        repo.delete(s.id)
        val out = File(files.apply { mkdirs() }, "sa-one.lua")
        actions.finishExportScript(Uri.fromFile(out))
        assertEquals(listOf("export" to "the plugin was deleted"), host.failures.toList())
        assertFalse(out.exists())
    }

    /**
     * A template that goes online shows About this service before the plugin is there, as an install does; one that doesn't
     * opens at once, with the timers it suggests.
     */
    @Test
    fun aTemplateMakesAPluginOfYourOwn() {
        actions.newScript("sa-new", ScriptLang.LUA, "page")
        val page = repo.byName("sa-new")!!
        assertEquals("Sa new", ScriptMeta.title(page.code))
        assertTrue(page.enabled)
        assertNull(ScriptCatalog(context).installedFrom("sa-new"))
        assertEquals(listOf("sa-new"), host.opened.map { it.name })

        actions.newScript("sa-cmd", ScriptLang.LUA, "timer")
        waitUntil("About this service shows") { ServiceAsks.ask.value?.notice?.script == "sa-cmd" }
        assertNull(repo.byName("sa-cmd"))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { ServiceAsks.answer(ServiceAsks.ask.value!!, agreed = true) }
        waitUntil("made") { host.opened.any { it.name == "sa-cmd" } }
        assertEquals(360, repo.byName("sa-cmd")!!.intervalMin)
    }

    /** A key set or cleared shows as set or not, and the log says which, never the value; Close takes the terminal's prompt for it away. */
    @Test
    fun aKeyIsLoggedWithoutItsValue() {
        val s = create("sa-one", "-- @secret KEY api.example.com Your key\nreturn 1")
        val key = ScriptMeta.secrets(s.code).single()
        assertTrue(actions.secretsSet(s).isEmpty())
        val version = actions.secretsVersion.value

        actions.setSecret("sa-one", key, "v4lue-1234")
        assertEquals(setOf("KEY"), actions.secretsSet(s))
        assertTrue(actions.secretsVersion.value > version)
        actions.setSecret("sa-one", key, null)
        assertTrue(actions.secretsSet(s).isEmpty())
        assertEquals(
            listOf("sa-one: KEY set", "sa-one: KEY cleared"),
            newLines().map { it.text }.filter { it.startsWith("sa-one: ") })
        assertTrue(newLines().none { "v4lue-1234" in it.text })

        actions.askSecret(s, "KEY")
        assertEquals(ScriptActions.SecretPrompt("sa-one", "KEY"), actions.secretPrompt.value)
        actions.closeSecretPrompt()
        assertNull(actions.secretPrompt.value)
    }

    /** An option shows its default until you set it, then yours, marked as yours; reset, the default again. Each change is a line. */
    @Test
    fun anOptionShowsYoursOrTheDefault() {
        val s = create("sa-one", "-- @option city London The city\nlog(options.city)")
        assertEquals(mapOf("city" to "London") to emptySet<String>(), actions.optionValues(s))
        val version = actions.optionsVersion.value

        actions.setOption("sa-one", "city", "Paris")
        assertEquals(mapOf("city" to "Paris") to setOf("city"), actions.optionValues(s))
        assertTrue(actions.optionsVersion.value > version)
        actions.setOption("sa-one", "city", null)
        assertEquals(mapOf("city" to "London") to emptySet<String>(), actions.optionValues(s))
        assertEquals(
            listOf("sa-one: city = Paris", "sa-one: city reset to default"),
            newLines().map { it.text }.filter { it.startsWith("sa-one: ") })
    }

    /** `script set` writes an option itself, then says so here: open sheets read the value again. */
    @Test
    fun anOptionSetByCommandMovesTheVersion() {
        create("sa-one", "-- @option city London The city\nlog(options.city)")
        val version = actions.optionsVersion.value
        ScriptActions.optionSet(context, "sa-one", "city")
        assertTrue(actions.optionsVersion.value > version)
    }

    /** Get plugins lists the copy of the list kept for the hour, without going online. */
    @Test
    fun getMoreScriptsListsTheCopyKept() {
        ScriptCatalog(context).keep(ScriptSources.DEFAULT, catalog("sa-shared", sha = "a".repeat(64)))
        actions.loadSharedScripts()
        waitUntil("the list is read") { !actions.sharedScripts.value.loading }
        val shared = actions.sharedScripts.value
        assertEquals(emptyList<Any>(), shared.failed)
        assertEquals(listOf("sa-shared"), shared.entries.map { it.name })
        assertEquals("Shared test", shared.entries.single().title)
    }

    private val added = (ScriptSources.parse("saowner/plugins") as ScriptSources.Parsed.Ok).source

    /** A source's list comes over the network, so adding one reads it off the queue the commands run on. */
    @Test
    fun aSourceIsReadOffTheCommandQueue() {
        val queued = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
        ScriptCatalog.reader = { queued += host.onQueue; catalog("sa-shared", sha = "a".repeat(64)).toByteArray() }
        try {
            actions.addSource(added)
            assertEquals(RecordingHost.Notice("Added saowner/plugins\n1 plugin", false), host.lastNotice())
            assertEquals(listOf(false), queued.toList())
            assertFalse(actions.sharedScripts.value.loading)
        } finally {
            ScriptCatalog.reader = null
            ScriptCatalog(context).remove(added.name)
        }
    }

    /** The sources change while a load waits for a slow site: when it ends, the removed one stays gone and the added one stays. */
    @Test
    fun aLateLoadKeepsTheSourcesOfNow() {
        val gone = (ScriptSources.parse("saowner/gone") as ScriptSources.Parsed.Ok).source
        val waiting = java.util.concurrent.CountDownLatch(1)
        val answer = java.util.concurrent.CountDownLatch(1)
        val late = catalog("sa-shared", sha = "a".repeat(64)).toByteArray()
        val quick = """{"format":1,"scripts":[]}""".toByteArray()
        ScriptCatalog(context).add(gone)
        ScriptCatalog.reader = { url ->
            if (url.startsWith(ScriptSources.DEFAULT.base)) {
                waiting.countDown()
                answer.await(20, java.util.concurrent.TimeUnit.SECONDS)
                late
            } else quick
        }
        try {
            actions.loadSharedScripts(refresh = true)
            assertTrue("the load reads the first source", waiting.await(10, java.util.concurrent.TimeUnit.SECONDS))
            actions.removeSource(gone)
            actions.addSource(added)
            answer.countDown()
            // The load's own list is there once it has ended.
            waitUntil("the load ends") { actions.sharedScripts.value.entries.any { it.name == "sa-shared" } }
            val shown = actions.sharedScripts.value.sources.map { it.source.name }
            assertTrue(shown.toString(), added.name in shown && gone.name !in shown)
        } finally {
            answer.countDown()
            ScriptCatalog.reader = null
            for (source in listOf(gone, added)) ScriptCatalog(context).run {
                // Added first: the late load kept the removed one's list, and removing it takes that too.
                add(source)
                remove(source.name)
            }
        }
    }

    /**
     * A shared script, its code already read for its sheet: installed it says how to run it; a newer
     * version says it updated it; one whose file doesn't declare what the list says isn't installed.
     */
    @Test
    fun aSharedScriptInstallsAndUpdates() {
        ScriptCatalog(context).keep(ScriptSources.DEFAULT, catalog("sa-shared", sha = "a".repeat(64)))
        val entry = ScriptCatalog(context).cached()!!.single()
        // What reading it for the sheet keeps, so no download is needed here.
        val read = actions.sharedCode
        read[entry.sha256] = "-- @command\nlog('v1')"
        kotlinx.coroutines.runBlocking {
            assertEquals(
                "-- @command\nlog('v1')",
                actions.sharedScriptCode(entry)
            )
        }

        actions.installSharedScript(entry)
        assertEquals(
            RecordingHost.Notice("Installed sa-shared.lua\nRun it as 'sa-shared'", false),
            host.lastNotice()
        )
        assertTrue(repo.byName("sa-shared")!!.enabled)
        // Undo takes it off again, but not once you changed its code.
        val takeBack = host.undo!!.second
        takeBack()
        assertTrue(repo.byName("sa-shared") == null)
        actions.installSharedScript(entry)
        val again = repo.byName("sa-shared")!!
        repo.saveCode(again.id, again.code + "\n-- mine", byUser = true)
        host.undo!!.second()
        assertTrue(repo.byName("sa-shared") != null)
        repo.saveCode(again.id, again.code, byUser = true)

        val newer = entry.copy(version = "1.1", sha256 = "b".repeat(64))
        read[newer.sha256] = "-- @command\nlog('v2')"
        actions.installSharedScript(newer)
        assertEquals(RecordingHost.Notice("Updated sa-shared.lua to 1.1", false), host.lastNotice())
        assertEquals("-- @command\nlog('v2')", repo.byName("sa-shared")!!.code)

        val wrong = entry.copy(version = "1.2", sha256 = "c".repeat(64), uses = listOf("clipboard"))
        read[wrong.sha256] = "-- @command\nlog('v3')"
        actions.installSharedScript(wrong)
        assertEquals(
            listOf("install" to "sa-shared doesn't match the plugin list; refresh it and try again"),
            host.failures.toList()
        )
        assertEquals("-- @command\nlog('v2')", repo.byName("sa-shared")!!.code)
    }

    /**
     * Reset brings the shared code back and says so, not "Installed"; its timers stay. Undo puts
     * the edited copy back with the text it was installed from, so it is edited again.
     */
    @Test
    fun aResetSaysSoAndUndoPutsTheEditsBack() {
        org.junit.Assume.assumeTrue("countdown is installed here already", "countdown" in copies)
        shared.listed("countdown")
        val countdown = shared.named("countdown")
        val s = shared.install(countdown)
        repo.saveCode(s.id, shared.code(countdown) + "\n-- mine", byUser = true)
        repo.setInterval(s.id, 60)
        val edited = now(s)
        actions.restore(listOf(ScriptActions.Restore(edited, entry("countdown"))))
        assertEquals(
            RecordingHost.Notice("countdown.lua is back to the shared version", false),
            host.lastNotice()
        )
        assertEquals(shared.code(countdown), now(s).code)
        assertEquals(60, now(s).intervalMin)
        assertEquals(ScriptCatalog.State.INSTALLED, shared.state(countdown))

        val (offered, undo) = host.undo!!
        assertEquals("countdown.lua is back to the shared version", offered.text)
        undo()
        assertEquals(RecordingHost.Notice("countdown.lua is as it was", false), host.lastNotice())
        assertEquals(edited.code, now(s).code)
        assertEquals(edited.changedAt, now(s).changedAt)
        assertEquals(ScriptCatalog.State.MODIFIED, shared.state(countdown))
        assertEquals(shared.code(countdown), shared.recorded("countdown"))
    }

    /** An older unedited copy is updated, and Undo makes it the older copy again, so it still offers the update. */
    @Test
    fun anUpdateSaysSoAndUndoMakesItOlderAgain() {
        org.junit.Assume.assumeTrue("countdown is installed here already", "countdown" in copies)
        shared.listed("countdown")
        val countdown = shared.named("countdown")
        val old = "-- @command\n-- @title Countdowns\nprint('older countdown')\n"
        val s = repo.create("countdown", ScriptLang.LUA, old)
        shared.record("countdown", old)
        assertEquals(ScriptCatalog.State.UPDATE_AVAILABLE, shared.state(countdown))
        actions.restore(listOf(ScriptActions.Restore(now(s), entry("countdown"))))
        assertEquals(RecordingHost.Notice("countdown.lua is updated", false), host.lastNotice())
        assertEquals(shared.code(countdown), now(s).code)
        // Nobody set a timer on it, so it has the one the new version suggests, until Undo.
        assertEquals(listOf("00:05"), now(s).atTimes)
        host.undo!!.second()
        assertEquals(emptyList<String>(), now(s).atTimes)
        assertEquals(old, now(s).code)
        assertEquals(old, shared.recorded("countdown"))
        assertEquals(ScriptCatalog.State.UPDATE_AVAILABLE, shared.state(countdown))
        // By hand it can come again. The daily check leaves it out.
        val due = PluginUpdates.toUpdate(listOf(now(s)), ScriptCatalog(context)::origin, listOf(entry("countdown")), BuildConfig.VERSION_NAME)
        assertEquals(emptyList<String>(), due.map { it.first.name })
    }

    /** Several at once say how many; one Undo puts all of them back. */
    @Test
    fun updatingSeveralCountsThemAndUndoesAll() {
        org.junit.Assume.assumeTrue("both plugins are installed here already", copies.size == 2)
        shared.listed(*copies.toTypedArray())
        val edited = copies.map { name ->
            val p = shared.named(name)
            val s = shared.install(p)
            repo.saveCode(s.id, shared.code(p) + "\n-- mine", byUser = true)
            ScriptActions.Restore(now(s), entry(name))
        }
        actions.restore(edited)
        assertEquals(RecordingHost.Notice("2 plugins updated", false), host.lastNotice())
        edited.forEach { assertEquals(shared.code(shared.named(it.script.name)), now(it.script).code) }
        host.undo!!.second()
        assertEquals(RecordingHost.Notice("2 plugins are as they were", false), host.lastNotice())
        edited.forEach { assertTrue(now(it.script).code.endsWith("-- mine")) }
    }

    /** kolahal-scripts' entry of [name] in the list kept. */
    private fun entry(name: String) = ScriptCatalog(context).cached()!!.single { it.name == name }

    /**
     * What Compare shows your copy against: what was installed, while the list has nothing newer or isn't kept, so it works
     * offline. A newer version is downloaded.
     */
    @Test
    fun aCopyIsComparedWithTheSharedVersion() {
        org.junit.Assume.assumeTrue("countdown is installed here already", "countdown" in copies)
        shared.listed("countdown")
        val countdown = shared.named("countdown")
        shared.install(countdown)
        shared.offline = true
        val mine = repo.byName("countdown")!!
        runBlocking {
            assertEquals(0, actions.compare(mine, entry("countdown"))!!.size)
            assertEquals(0, actions.compare(mine, null)!!.size)
            assertNull(actions.compare(mine.copy(name = "sa-one"), null))
            // Installed as an older version: the newer one has to be downloaded.
            shared.record("countdown", "-- older")
            assertEquals(listOf("countdown.${mine.lang.ext}"), actions.compare(mine, null)!!.map { it.file })
            assertTrue(runCatching { actions.compare(mine, entry("countdown")) }.isFailure)
            shared.offline = false
            assertEquals(0, actions.compare(mine, entry("countdown"))!!.size)
        }
    }

    /** A shared copy you edited gets the newer version from the list, and Undo brings your edits and its old origin back. */
    @Test
    fun aSharedUpdateIsUndone() {
        ScriptCatalog(context).keep(ScriptSources.DEFAULT, catalog("sa-shared", sha = "a".repeat(64)))
        val catalog = ScriptCatalog(context)
        val entry = catalog.cached()!!.single()
        val installed = catalog.install(entry, "-- @command\nlog('v1')")
        repo.saveCode(installed.id, "-- @command\nlog('mine')", byUser = true)
        val newer = entry.copy(version = "1.1", sha256 = "b".repeat(64))
        val read = actions.sharedCode
        read[newer.sha256] = "-- @command\nlog('v2')"
        val mine = now(installed)
        assertEquals(true, catalog.copy(mine, newer)?.let { it.edited && it.newer })
        actions.restore(listOf(ScriptActions.Restore(mine, shared = newer)))
        assertEquals(RecordingHost.Notice("sa-shared.lua is updated", false), host.lastNotice())
        assertEquals("-- @command\nlog('v2')", now(installed).code)
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(newer, repo.all()))
        host.undo!!.second()
        assertEquals("-- @command\nlog('mine')", now(installed).code)
        assertEquals(ScriptCatalog.State.MODIFIED, catalog.state(newer, repo.all()))
        assertEquals(true, catalog.copy(now(installed), newer)?.newer)
    }

    /** An update whose setup has ended, and Undo: the older version has the data it was set up with, and runs at once. */
    @Test
    fun undoOfAnUpdateBringsItsSetupBack() {
        ScriptCatalog(context).keep(ScriptSources.DEFAULT, catalog("sa-shared", sha = "a".repeat(64)))
        val catalog = ScriptCatalog(context)
        val entry = catalog.cached()!!.single()
        fun code(n: Int) = "-- @command\n-- @setup $n\nif event and event.name == 'setup' then db.exec('CREATE TABLE data.v AS SELECT $n AS n') end"
        val s = catalog.install(entry, code(1))
        fun state() = PluginDataFiles.state(context, s.id)
        fun data() = SQLiteDatabase.openDatabase(PluginDataFiles.database(context, s.id).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT n FROM v", null).use { it.moveToFirst(); it.getInt(0) }
        }
        PluginSetups.start(context, s, asked = true).result.get()
        waitUntil("it is set up", 60_000) { state().done != null }
        val was = state()
        assertEquals(1, data())

        val newer = entry.copy(version = "1.1", sha256 = "b".repeat(64))
        actions.sharedCode[newer.sha256] = code(2)
        actions.restore(listOf(ScriptActions.Restore(now(s), shared = newer)))
        waitUntil("the update is set up by itself", 60_000) { state().done != was.done }
        assertEquals(2, data())

        host.undo!!.second()
        assertEquals(code(1), now(s).code)
        assertEquals(was, state())
        assertEquals(1, data())
        assertFalse(repo.notSetUp(now(s)))
    }

    /** An update that stops partway never makes a copy you didn't touch count as edited, so it still updates by itself. */
    @Test
    fun aSharedUpdateCutShortIsNoEdit() {
        val catalog = ScriptCatalog(context)
        catalog.keep(ScriptSources.DEFAULT, catalog("sa-shared", sha = "a".repeat(64)))
        val entry = catalog.cached()!!.single()
        val newer = entry.copy(version = "1.1", sha256 = "b".repeat(64))
        val v2 = "-- @command\nlog('v2')"
        val s = catalog.install(entry, "-- @command\nlog('v1')")
        val first = catalog.recorded("sa-shared")
        val second = ScriptCatalog.Origin(newer.stamp, v2, newer.source)
        fun due() = PluginUpdates.toUpdate(listOf(now(s)), catalog::origin, listOf(newer), BuildConfig.VERSION_NAME).size

        // It fails before the code is stored: all is as it was.
        assertThrows(IOException::class.java) { catalog.changing("sa-shared", second) { throw IOException("full") } }
        assertEquals(first, catalog.recorded("sa-shared"))
        assertEquals(1, due())
        // Kolahal ends at that moment: the record is stored, the code isn't.
        catalog.record("sa-shared", second.text(before = catalog.origin("sa-shared")))
        assertEquals(ScriptCatalog.State.UPDATE_AVAILABLE, catalog.state(newer, repo.all()))
        assertEquals(1, due())
        // It ends just after the code is stored.
        repo.saveCode(s.id, v2)
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(newer, repo.all()))
        assertEquals(second.text(), catalog.recorded("sa-shared"))
        assertEquals(0, due())

        // A step after the code fails: it is the new version all the same.
        catalog.record("sa-shared", first)
        repo.saveCode(s.id, "-- @command\nlog('v1')")
        assertThrows(IOException::class.java) { catalog.changing("sa-shared", second) { repo.saveCode(s.id, v2); throw IOException("full") } }
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(newer, repo.all()))

        // A first install that fails leaves no record behind.
        repo.delete(s.id)
        assertThrows(IOException::class.java) { catalog.changing("sa-shared", second) { throw IOException("full") } }
        assertNull(catalog.recorded("sa-shared"))
    }

    /**
     * The daily check installs without switching on, should the copy have been deleted meanwhile: nothing it declares is
     * allowed, and no timer runs, until `script on` switches it on.
     */
    @Test
    fun aSharedScriptCanArriveOff() {
        ScriptCatalog(context).keep(ScriptSources.DEFAULT, catalog("sa-asks", sha = "c".repeat(64), uses = """"clipboard""""))
        val catalog = ScriptCatalog(context)
        val entry = catalog.cached()!!.single()
        val s =
            catalog.install(entry, "-- @uses clipboard\n-- @every 30m\nlog('hi')", switchOn = false)
        assertEquals(false, s.enabled)
        assertEquals(30, s.intervalMin)
        assertTrue(
            s.grants.toString(),
            "clipboard" in s.grants.undecided && !s.grants.allows("clipboard")
        )
        assertEquals(ScriptCatalog.State.INSTALLED, catalog.state(entry, repo.all()))
        repo.setEnabled(s.id, true, grant = true)
        assertTrue(now(s).grants.allows("clipboard"))
    }

    /** The scripts list is read again on request: one added elsewhere (`script new`) shows. */
    @Test
    fun theListIsReadAgain() {
        create("sa-one")
        assertTrue(list.value.isEmpty())
        actions.refreshScripts()
        assertTrue(list.value.any { it.name == "sa-one" })
    }

    private fun catalog(name: String, sha: String, uses: String = "") =
        """{"format":1,"scripts":[{"name":"$name","lang":"lua","path":"scripts/$name/$name.lua","title":"Shared test",""" +
                """"desc":"A test","author":"kolahal","version":"1.0","tags":[],"uses":[$uses],"on":[],"command":true,"sha256":"$sha"}]}"""
}
