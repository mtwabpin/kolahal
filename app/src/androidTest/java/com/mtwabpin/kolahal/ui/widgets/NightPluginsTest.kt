// LAST_UPDATED: [2026-12-24 Thu 16:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.multiprocess.RemoteListenableWorker
import androidx.work.multiprocess.RemoteWorkerService
import androidx.work.workDataOf
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.NotificationAccess
import com.mtwabpin.kolahal.PictureTool
import com.mtwabpin.kolahal.TableRows
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.data.shownText
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.notFirstStart
import com.mtwabpin.kolahal.script.FormAnswer
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.script.RunDb
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.script.ScriptRun
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptWorker
import com.mtwabpin.kolahal.script.TestFolder
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.tasksOf
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.WidgetActions
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetState
import com.mtwabpin.kolahal.widgets.WidgetStates
import com.mtwabpin.kolahal.widgets.WidgetTap
import com.mtwabpin.kolahal.withUsageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Tries plugins that aren't shared yet: runs each on the app's real engine, as each of its starts, and takes
 * pictures of its card and its pages. It is a tool: what went wrong is in its report, and the test
 * itself fails only when nothing could be drawn.
 *
 * Its input is a folder on the device that the shell can read (the `plugins` instrumentation argument, else
 * `/data/local/tmp/kolahal-night`), laid out as the scripts folder of kolahal-scripts: `<name>/<name>.lua` or `.js`,
 * with its `shaders`, `web` and `modules` folders. A `<name>/night.json` beside it says how to try it, every part optional:
 *
 *     {"options": {"goal": "8"}, "commands": ["add Floss"], "taps": 2, "pages": ["", "stats"], "skip": "why",
 *      "store": {"key": "text"}, "db": ["INSERT …"], "forms": [{"args": "new", "form": {"name": "Goa"}}]}
 *
 * - `options` are set first. `commands` are typed after its events and times, each the words after its name.
 * - `store`, `db` and `forms`, in this order, give it what only forms or weeks of use would. They come after its first
 *   typed run, which makes its tables, and before all its other runs. `store` has the values of `store.set`, `db` the
 *   statements of `db.exec`. Each of `forms` is a run as a saved form starts it: the words in `args`, the values of
 *   `form` in `event.values`, by field name.
 * - A key that isn't one of these, or doesn't hold what it should, is named in a `read` line and left out.
 * - `pages`: the words each page is opened with; `""` is a tap on its card, or its `@page` line. `taps`: how many
 *   further views or pages to follow from the first one ([TAPS] without it).
 *
 * Each plugin is installed as Get plugins installs it, with all it declares allowed, and runs in the `:script` process
 * through WorkManager. One with `files` has a folder of the test's own, which only this process sees, so it runs here.
 * No home is there to take what a run sends it: a command (`launcher.run`) and a link (`web.open`) go nowhere.
 *
 * It writes to `files/night-plugins`: `report.tsv`, a line for each start and drawing (plugin, start, `ok` or
 * `skipped: …` or what went wrong, the first log lines, milliseconds), and the pictures:
 * - `<name>-card-<size>-<dark|light|large>.png`, large at font size 1.5;
 * - `<name>-page[-<words>]-<dark|light|large>.png`, the whole page, and `…-screen.png`, its first screen. A page with
 *   a web card has pictures of the screen alone, `…-screen2.png` and on as it scrolls: the card is another process's surface.
 *
 *     adb push <folder>/. /data/local/tmp/kolahal-night
 *     adb pull /sdcard/Android/data/com.mtwabpin.kolahal.debug/files/night-plugins
 */
@RunWith(AndroidJUnit4::class)
class NightPluginsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val logLines = LogLinesSince()

    @get:Rule
    val notifications = NotificationAccess()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val app = context.applicationContext as Application
    private val input = InstrumentationRegistry.getArguments().getString("plugins") ?: "/data/local/tmp/kolahal-night"
    private val config = Config.get(context)
    private val logs = LogRepository.get(context)
    private val scripts = ScriptRepository.get(context)
    private val host = WidgetHost.get(context)
    private val work = WorkManager.getInstance(context)
    private val nm = context.getSystemService(NotificationManager::class.java)
    private val paletteBefore = Term.palette
    private val out by lazy { checkNotNull(context.getExternalFilesDir("night-plugins")) { "no external files" } }

    /** The plugin being tried, by its name: one a run that died left behind is taken away by the next. */
    private val now = File(context.filesDir, "night-plugin-now")

    /** The widgets page's width inside its margins. */
    private val pageDp = (context.resources.configuration.screenWidthDp - 2 * WidgetLayout.GAP_DP).coerceAtLeast(120)

    /** How a run that could open a page ended: the page as JSON, or what it wrote to the log. */
    private class Ended(val json: String?, val said: List<String>)

    private val ended = ConcurrentHashMap<String, Ended>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val run = intent.getStringExtra(PluginPages.EXTRA_RUN) ?: return
            ended[run] = Ended(intent.getStringExtra(HostApi.EXTRA_PAGE), intent.getStringArrayListExtra(PluginPages.EXTRA_SAID).orEmpty())
        }
    }

    /** A form of night.json: the words of the tap that opened it, and what was filled in. */
    private class Filled(val args: String, val values: Map<String, Any?>)

    /** A plugin of the input folder. [files]: what it brings, text by name as [PluginPack] has them. */
    private class Plugin(val name: String, val lang: ScriptLang, val code: String, val files: Map<String, String>, private val night: Map<*, *>) {
        /** What is wrong in its night.json. */
        val wrong = (night.keys - KEYS).map { "night.json has no key '$it'; use ${KEYS.joinToString()}" }.toMutableList()
        val options = words("options")
        val commands = list("commands").orEmpty().map(::word)
        val pages = list("pages")?.map(::word)
        val taps = (night["taps"] as? Number)?.toInt() ?: TAPS.also { if (night["taps"] != null) wrong += "night.json: taps is a number" }
        val skip = night["skip"]?.let(::word)
        val stored = words("store")
        val statements = list("db").orEmpty().map(::word)
        val forms = list("forms").orEmpty().mapIndexedNotNull { i, form -> filled(i + 1, form) }

        private fun words(key: String): Map<String, String> = map(key).entries.associate { it.key.toString() to word(it.value) }

        private fun map(key: String): Map<*, *> {
            val value = night[key] ?: return emptyMap<Any, Any>()
            return value as? Map<*, *> ?: emptyMap<Any, Any>().also { wrong += "night.json: $key is an object, {\"name\": …}" }
        }

        private fun list(key: String): List<Any?>? {
            val value = night[key] ?: return null
            // An empty object counts as an empty list too.
            return Json.listOrNull(value) ?: null.also { wrong += "night.json: $key is a list, […]" }
        }

        private fun filled(number: Int, raw: Any?): Filled? {
            val form = raw as? Map<*, *>
            val unknown = form?.keys.orEmpty() - FORM_KEYS
            val values = form?.get("form") as? Map<*, *>
            val args = form?.get("args")
            if (unknown.isEmpty() && args is String && values != null) return Filled(args, values.entries.associate { it.key.toString() to it.value })
            wrong += "night.json: form $number is {\"args\": \"words\", \"form\": {\"field\": value}}" +
                    if (unknown.isEmpty()) "" else ", without ${unknown.joinToString { "'$it'" }}"
            return null
        }

        private companion object {
            val KEYS = setOf("options", "store", "db", "forms", "commands", "taps", "pages", "skip")
            val FORM_KEYS = setOf("args", "form")

            fun word(v: Any?): String = v as? String ?: Json.stringify(v)
        }
    }

    private enum class Variant(val id: String, val dark: Boolean, val font: Float) {
        DARK("dark", true, 1f), LIGHT("light", false, 1f), LARGE("large", true, 1.5f)
    }

    /** One drawing: a card, or a page [heightDp] tall (null: the window's). Two of the same are two drawings. */
    private sealed interface Shot {
        val variant: Variant

        class Card(
            val plugin: String, val title: String, val state: WidgetState, val spec: WidgetSpec, val look: WidgetLook, val size: WidgetSize,
            override val variant: Variant,
        ) : Shot

        class Page(val state: PluginPageState, val vm: TerminalViewModel, override val variant: Variant, val heightDp: Float?) : Shot
    }

    private var shown by mutableStateOf<Shot?>(null)
    private var layer: GraphicsLayer? = null
    private var graphics: GraphicsContext? = null
    private var navigationPx = 0

    private var pictures = 0

    @Before
    fun setUp() {
        config.preview(Keys.CLOCK_24H, "on")
        ContextCompat.registerReceiver(context, receiver, IntentFilter(HostApi.ACTION_PAGE), ContextCompat.RECEIVER_NOT_EXPORTED)
        compose.runOnUiThread { compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        // What a plugin's own switches can't give: Android's side of it. These two stay given.
        val asked = listOfNotNull(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 })
        asked.forEach { runCatching { instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it) } }
        notFirstStart(context)
    }

    @After
    fun tearDown() {
        Term.palette = paletteBefore
        config.preview(Keys.CLOCK_24H, null)
        runCatching { context.unregisterReceiver(receiver) }
    }

    @Test
    @PictureTool
    fun everyPluginIsTriedAndDrawn() {
        out.listFiles()?.forEach { it.deleteRecursively() }
        report.writeText("plugin\tstart\tresult\tlog\tms\n")
        if (now.exists()) {
            val left = now.readText()
            scripts.byName(left)?.let { takeAway(it) }
            now.delete()
        }
        // Scenes, waves and loading marks move for as long as they are drawn: the test moves the clock itself.
        compose.mainClock.autoAdvance = false
        compose.setContent { shown?.let { key(it) { Drawn(it) } } }
        val paths = shell("find $input -type f").lines().map { it.trim().removePrefix("$input/") }.filter { '/' in it }
        val folders = paths.groupBy { it.substringBefore('/') }.toSortedMap()
        assertTrue("no plugins in $input", folders.isNotEmpty())
        withUsageAccess("allow") {
            for ((name, files) in folders) {
                val plugin = try {
                    read(name, files)
                } catch (e: Throwable) {
                    row(name, "read", "$e")
                    continue
                }
                if (plugin.wrong.isNotEmpty()) row(name, "read", plugin.wrong.joinToString(" | "))
                if (plugin.skip != null) row(name, "all", "skipped: ${plugin.skip}")
                else runCatching { Try(plugin).all() }.onFailure { row(name, "all", "the test stopped: $it") }
            }
        }
        assertTrue("nothing could be drawn: see report.tsv", pictures > 0)
    }

    // ---- the report ----------------------------------------------------------------------------

    private val report get() = File(out, "report.tsv")

    /** Written line by line, so that a run that dies leaves what it found. */
    private fun row(plugin: String, start: String, result: String, log: String = "", ms: Long = 0) =
        report.appendText(listOf(plugin, start, result, log, "$ms").joinToString("\t") { it.replace(Regex("[\\t\\r\\n]+"), " / ").take(600) } + "\n")

    // ---- the input -----------------------------------------------------------------------------

    private fun read(name: String, paths: List<String>): Plugin {
        fun text(path: String) = shell("cat $input/$path")
        val main = paths.singleOrNull { it == "$name/$name.lua" || it == "$name/$name.js" } ?: error("needs one file $name.lua or $name.js")
        val brought = paths.mapNotNull { path ->
            val file = path.substringAfterLast('/')
            when (path) {
                "$name/shaders/$file" -> file.removeSuffix(".agsl") to text(path)
                "$name/web/$file" -> file to text(path)
                "$name/${PluginPack.MODULES}$file" -> PluginPack.MODULES + file to text(path)
                else -> null
            }
        }.toMap()
        check(PluginPack.fits(brought.mapValues { it.value.toByteArray().size.toLong() })) { "its files are too many, too large or badly named" }
        val night = if ("$name/night.json" in paths) Json.decode(text("$name/night.json")) as? Map<*, *> ?: error("night.json isn't an object") else emptyMap<Any, Any>()
        return Plugin(name, ScriptLang.of(main.substringAfterLast('.'))!!, text(main), brought, night)
    }

    /** Installs [p] as Get plugins does, from an entry such as its list would have. */
    private fun install(p: Plugin): Script {
        fun file(name: String, text: String) = ScriptCatalog.PackFile(name, name, text.toByteArray().size.toLong(), sha256Hex(text.toByteArray()))
        val (modules, others) = p.files.entries.partition { PluginPack.isModule(it.key) }
        val (web, shaders) = others.partition { PluginPack.isWeb(it.key) }
        val uses = ScriptMeta.uses(p.code)
        val entry = ScriptCatalog.Entry(
            name = p.name, lang = p.lang, path = "scripts/${p.name}/${p.name}.${p.lang.ext}",
            title = ScriptMeta.title(p.code) ?: p.name, desc = ScriptMeta.description(p.code).orEmpty(),
            author = ScriptMeta.author(p.code).orEmpty(), version = ScriptMeta.version(p.code).orEmpty(), tags = emptyList(),
            uses = uses.toList(), on = ScriptMeta.events(p.code), command = ScriptMeta.isCommand(p.code),
            every = ScriptMeta.every(p.code), at = ScriptMeta.at(p.code), requires = ScriptMeta.requires(p.code),
            sha256 = sha256Hex(p.code.toByteArray()),
            shaders = shaders.map { file(it.key, it.value) }, web = web.map { file(it.key, it.value) },
            modules = modules.map { file(it.key, it.value) },
        )
        val s = ScriptCatalog(context).install(
            entry, p.code, uses.associateWith { true }, serviceSeen = ScriptMeta.service(p.code).fingerprint, files = p.files,
        )
        // Its own timers would run it beside the test's starts.
        ScriptScheduler.cancel(context, s.id)
        return s
    }

    /** Takes away [s] and all that is its own: its widget, timers, stored data, files and its record as installed. */
    private fun takeAway(s: Script) {
        work.cancelUniqueWork(ScriptScheduler.refreshQueue(s.id)).result.get()
        host.widgets.value.filter { WidgetSource.scriptRef(it.source)?.script == s.name }.forEach { host.remove(it.key) }
        host.settle()
        while (host.takeMessage() != null) { // none is left to be shown
        }
        // Written before the process can end, as TestScriptWidgets does.
        Stores.WIDGETS.open(context).edit().commit()
        scripts.delete(s.id)
        ScriptCatalog(context).forget(s.name)
    }

    // ---- one plugin ----------------------------------------------------------------------------

    /** One plugin's turn: installed, run as each of its starts, drawn, and taken away. */
    private inner class Try(private val p: Plugin) {
        private lateinit var script: Script
        private var folder: TestFolder? = null
        private var stopped = 0

        /** What the last run answered its form ([FormAnswer]): empty for any other run. */
        private var answer = Data.EMPTY
        private val names = HashSet<String>()
        private val store = ViewModelStore()

        fun all() {
            if (scripts.byName(p.name) != null) return row(p.name, "install", "skipped: a plugin named ${p.name} is there already")
            val from = logs.maxId()
            val db = Db.get(context).writableDatabase
            // What a plugin may add to or change, of Kolahal's own.
            val tables = listOf("todos", "notes", "reminders").associateWith { TableRows.take(db, it) }
            val posted = nm.activeNotifications.map { it.key }.toSet()
            now.writeText(p.name)
            try {
                step("install") {
                    script = install(p)
                    p.options.forEach { (option, value) -> ScriptOptions(context).set(p.name, option, value) }
                    val unknown = p.options.keys - ScriptMeta.options(p.code).map { it.name }.toSet()
                    if (unknown.isEmpty()) emptyList() else listOf("night.json sets no option of its: ${unknown.joinToString()}")
                }
                if (!::script.isInitialized) return
                if (ScriptMeta.isScreen(p.code)) return row(p.name, "all", "skipped: it draws a full screen of its own")
                starts()
                draw()
            } finally {
                compose.runOnUiThread { shown = null }
                runCatching { pump(100) }
                instrumentation.runOnMainSync { store.clear() }
                scripts.byName(p.name)?.let { takeAway(it) }
                folder?.dir?.deleteRecursively()
                nm.activeNotifications.filter { it.key !in posted }.forEach { nm.cancel(it.tag, it.id) }
                db.beginTransaction()
                try {
                    tables.forEach { (table, rows) ->
                        db.delete(table, null, null)
                        rows.putBack()
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                logs.recent(100_000, afterId = from).forEach { logs.delete(it.id) }
                now.delete()
            }
        }

        /**
         * Does [block], which returns what went wrong, and writes its line: that, and each error logged meanwhile.
         * Without [counts] what went wrong is only shown as logged.
         */
        private fun step(start: String, counts: Boolean = true, block: () -> List<String>) {
            val from = logs.maxId()
            val began = SystemClock.elapsedRealtime()
            val found = runCatching(block).getOrElse { listOf("the test stopped: $it") }
            val ms = SystemClock.elapsedRealtime() - began
            val (errors, lines) = logs.recent(400, afterId = from).reversed().filter { it.kind != LogKind.COMMAND }.partition { it.kind == LogKind.ERROR }
            val said = errors.map { it.shownText }
            // A card and a page's end repeat the error that the run logged.
            val wrong = said + found.filter { f -> said.none { f in it || it.lines().first() in f } }
            val shownLines = (if (counts) lines.map { it.shownText } else wrong + lines.map { it.shownText }).take(3)
            row(p.name, start, if (wrong.isEmpty() || !counts) "ok" else wrong.joinToString(" | "), shownLines.joinToString(" | "), ms)
        }

        private fun starts() {
            val widget = ScriptMeta.widget(p.code)
            val needsFolder = PluginFolders.USES in ScriptMeta.uses(p.code)
            if (widget != null) step(if (needsFolder) "placed, no folder yet" else "placed", counts = !needsFolder) {
                check(host.placeScript(script, widget.size)) { "its widget can't be placed" }
                host.settle()
                val queue = ScriptScheduler.refreshQueue(script.id)
                val done = eventually(LIMIT_MS) { work.getWorkInfosForUniqueWork(queue).get().let { all -> all.isNotEmpty() && all.all { it.state.isFinished } } }
                if (!done) {
                    work.cancelUniqueWork(queue).result.get()
                    stopped++
                }
                (if (done) emptyList<String>() else listOf(STOPPED)) + card()
            }
            if (needsFolder && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val made = TestFolder(context, File(context.cacheDir, "night-folder/${p.name}").apply { deleteRecursively(); mkdirs() })
                folder = made
                scripts.setAccess(script.id, PluginFolders.USES, true)
                PluginFolders.remember(context, script.id, made.tree)
            }
            if ("notifications" in ScriptMeta.uses(p.code)) notifications.set(true)
            start("typed")
            seed()
            if (widget != null) widgetRun("widget")
            for (event in ScriptMeta.events(p.code)) {
                start("on $event", event = ScriptMeta.sampleEvent(event, apps = ScriptMeta.notificationApps(p.code)), scheduled = true)
            }
            val times = ScriptMeta.at(p.code)
            for (time in times) start("at $time", event = mapOf("name" to "at", "time" to time, "times" to times), scheduled = true)
            if (ScriptMeta.every(p.code) != null) start("every", event = mapOf("name" to ScriptScheduler.EVERY), scheduled = true)
            for (words in p.commands) start("typed $words", words)
            // What the card shows after all of them is what is drawn.
            if (widget != null) widgetRun("widget again")
        }

        /** Gives it what night.json has for its store, its database and its forms. */
        private fun seed() {
            if (p.stored.isNotEmpty()) step("seed store") {
                val kept = KvStore(context, ScriptRepository.scopeOf(script.id))
                p.stored.entries.mapNotNull { (key, value) -> runCatching { kept.set(key, value) }.exceptionOrNull()?.let { "store '$key': ${it.message}" } }
            }
            if (p.statements.isNotEmpty()) step("seed db") {
                val own = RunDb(context, script.id, exists = { true }, remaining = { LIMIT_MS })
                try {
                    p.statements.mapIndexedNotNull { i, sql ->
                        runCatching { own.exec(sql, emptyList(), pad = false) }.exceptionOrNull()?.let { "statement ${i + 1} (${sql.take(60)}): ${it.message}" }
                    }
                } finally {
                    own.close()
                }
            }
            p.forms.forEachIndexed { i, form ->
                // As the plugin's page starts it, or its card for a plugin without one.
                val event = if (ScriptMeta.hasPage(p.code)) PluginPages.event(null) else WidgetActions.event(null)
                val id = "night-form-${SystemClock.elapsedRealtimeNanos()}"
                start("seed form ${i + 1} ${form.args}".trim(), form.args, event + (FormRuns.VALUES to form.values), page = id, form = true) {
                    ended.remove(id)
                    // form.error writes nothing to the log: only the sheet would say it.
                    val refused = answer.getString(FormRuns.OUT_REFUSED) ?: return@start emptyList()
                    val field = answer.getString(FormRuns.OUT_FIELD)
                    listOf("form.error: $refused" + if (field == null) "" else " (field $field)")
                }
            }
        }

        private fun widgetRun(what: String) =
            start(what, event = ScriptScheduler.refreshEvent(ScriptScheduler.WIDGET), scheduled = true, quiet = true) { card() }

        /** What is wrong with the card as it is stored now. */
        private fun card(): List<String> = WidgetStates.read(context, p.name).let { s ->
            listOfNotNull(s.error?.let { "card: $it" }, if (s.spec == null) "card: nothing to show is stored" else null)
        }

        /**
         * One run, and what [after] finds wrong once it ended. [scheduled]: Kolahal starts it, not you. [quiet]: its end isn't always
         * recorded. [page]: it may open the plugin's page, and [ended] has it under this id. [form]: a form's run, with its [answer].
         */
        private fun start(
            what: String, words: String = "", event: Map<String, Any?>? = null, scheduled: Boolean = false, quiet: Boolean = false,
            page: String? = null, form: Boolean = false, after: () -> List<String> = { emptyList() },
        ) {
            if (stopped >= MOST_STOPPED) return row(p.name, what, "skipped: $stopped runs didn't end")
            step(what) {
                val before = scripts.byId(script.id)?.lastRun
                val args = FormRuns.words(words)
                val data = workDataOf(
                    *listOfNotNull(
                        RemoteListenableWorker.ARGUMENT_PACKAGE_NAME to context.packageName,
                        RemoteListenableWorker.ARGUMENT_CLASS_NAME to RemoteWorkerService::class.java.name,
                        ScriptWorker.KEY_SCRIPT_ID to script.id,
                        (if (scheduled) ScriptWorker.KEY_SCHEDULED else ScriptWorker.KEY_INTERACTIVE) to true,
                        if (args.isEmpty()) null else ScriptWorker.KEY_ARGS to args.toTypedArray(),
                        event?.let { ScriptWorker.KEY_EVENT to Json.stringify(it) },
                        page?.let { ScriptWorker.KEY_PAGE to true },
                        page?.let { ScriptWorker.KEY_PAGE_RUN to it },
                        if (form) ScriptWorker.KEY_FORM to true else null,
                    ).toTypedArray()
                )
                if (!ends(data)) {
                    stopped++
                    return@step listOf(STOPPED)
                }
                val now = scripts.byId(script.id)
                val problems: List<String> = when {
                    quiet -> emptyList()
                    now?.lastRun == before -> listOf("it didn't run")
                    now?.lastStatus?.startsWith("ok") == true -> emptyList()
                    else -> listOf("ended as ${now?.lastStatus}")
                }
                problems + after()
            }
        }

        /** Runs [data] to its end, [LIMIT_MS] at most, and keeps its [answer]. False when it had to be stopped. */
        private fun ends(data: Data): Boolean {
            // The folder's provider is this process's own.
            folder?.let { f ->
                val said = FormAnswer()
                val done = runBlocking {
                    withTimeoutOrNull(LIMIT_MS) { withContext(Dispatchers.Default) { ScriptRun.run(f.context, data, answer = said) }; true } ?: false
                }
                answer = said.data()
                return done
            }
            val request = OneTimeWorkRequestBuilder<ScriptWorker>().setInputData(data).addTag("script").build()
            work.enqueue(request).result.get()
            runBlocking { ScriptScheduler.waitForEnd(context, request.id, LIMIT_MS) }
            val info = work.getWorkInfoById(request.id).get()
            answer = info?.outputData ?: Data.EMPTY
            if (info?.state?.isFinished != false) return true
            work.cancelWorkById(request.id).result.get()
            return false
        }

        // ---- its pages -------------------------------------------------------------------------

        /** Runs the plugin so that it may open its page, and returns the page it showed. */
        private fun open(what: String, words: String, event: Map<String, Any?>?): PluginPage? {
            val id = "night-${SystemClock.elapsedRealtimeNanos()}"
            var page: PluginPage? = null
            start(what, words, event, page = id) {
                // Its message comes a moment after the run's end.
                eventually(3_000) { ended.containsKey(id) }
                val end = ended.remove(id)
                page = PageJson.decode(end?.json)
                when {
                    page != null -> emptyList()
                    end?.json != null -> listOf("the page it showed can't be read")
                    else -> listOf("it showed no page" + end?.said.orEmpty().joinToString("") { ": $it" })
                }
            }
            return page
        }

        /** The taps of a card that run the plugin: the card's own, its button's and its parts'. */
        private fun taps(spec: WidgetSpec?): List<WidgetTap> = if (spec == null) emptyList() else
            listOfNotNull(spec.base.tap, spec.base.button?.tap) + when (spec) {
                is WidgetSpec.Rows -> spec.items.mapNotNull { it.tap }
                is WidgetSpec.Buttons -> spec.items.map { it.tap }
                is WidgetSpec.Tiles -> spec.items.mapNotNull { it.tap }
                is WidgetSpec.Agenda -> spec.events.mapNotNull { it.tap }
                else -> emptyList()
            }

        private fun opens(tap: WidgetTap) = tap.toPage && tap.args != null && tap.form == null

        /** Where [page] leads: its other views, the next page (or the one before), and what opens a page over it. */
        private fun further(page: PluginPage): List<WidgetTap> =
            page.views.filter { !it.on }.map { it.tap } + listOfNotNull((page.next ?: page.previous)?.tap) +
                    (page.cards.flatMap { taps(it.spec) } + page.buttons.map { it.tap }).filter(::opens)

        private fun draw() {
            val state = WidgetStates.read(context, p.name)
            ScriptMeta.widget(p.code)?.let { drawCards(it, state) }
            if (p.pages == null && !ScriptMeta.hasPage(p.code)) return
            val seen = HashSet<String>()
            val ahead = ArrayDeque<WidgetTap>()
            for ((i, words) in (p.pages ?: listOf("")).withIndex()) {
                val tap = if (words.isEmpty()) taps(state.spec).firstOrNull(::opens) else null
                val args = tap?.args ?: words.ifEmpty { ScriptMeta.page(p.code).orEmpty() }
                seen += args
                val page = open("page $words".trim(), args, tap?.let { WidgetActions.event(it.label) }) ?: continue
                drawPage(page, args, words)
                if (i == 0) ahead += further(page)
            }
            var left = p.taps
            while (left > 0 && ahead.isNotEmpty()) {
                val tap = ahead.removeFirst()
                val args = tap.args ?: continue
                if (!seen.add(args)) continue
                left--
                val page = open("page, tap ${tap.label ?: args} ($args)", args, PluginPages.event(tap.label)) ?: continue
                drawPage(page, args, tap.label ?: args)
                ahead += further(page)
            }
        }

        // ---- its pictures ----------------------------------------------------------------------

        private fun drawCards(widget: ScriptMeta.Widget, state: WidgetState) {
            val spec = state.spec ?: return
            val look = host.widgets.value.firstOrNull { it.source == WidgetSource.script(p.name) }?.look ?: WidgetLook.PLAIN
            val title = spec.base.title ?: ScriptMeta.title(p.code) ?: p.name
            val sizes = listOf(widget.size) + listOf(WidgetSize.S2X2, WidgetSize.S4X2).filter { it in widget.kind.sizes }
            for (size in sizes.distinct()) step("draw card ${size.id}") {
                Variant.entries.flatMap { variant ->
                    show(Shot.Card(p.name, title, state, spec, look, size, variant))
                    val wrong = ready(listOf(spec), 10_000, look)
                    save("${p.name}-card-${size.id}-${variant.id}", compose.onNodeWithTag(SHOT).captureToImage().asAndroidBitmap())
                    wrong.map { "${variant.id}: $it" }
                }
            }
        }

        private fun drawPage(page: PluginPage, args: String, words: String) {
            val slug = words.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30)
            val base = "${p.name}-page" + if (slug.isEmpty()) "" else "-$slug"
            val name = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }.first(names::add)
            step("draw ${name.removePrefix("${p.name}-")}") {
                val vm = model()
                val specs = page.cards.map { it.spec }
                Variant.entries.flatMap { variant ->
                    fun shot(heightDp: Float?) = Shot.Page(PluginPageState(p.name, args, page, shownAt = System.currentTimeMillis()), vm, variant, heightDp)
                    val file = "$name-${variant.id}"
                    val wrong = if (specs.any { it is WidgetSpec.Web }) {
                        show(shot(null))
                        webReady().also { screens(file) }
                    } else {
                        // Drawn tall first, to find where its cards end, then as tall as they need.
                        show(shot(TALL_DP))
                        ready(specs, 10_000).also {
                            show(shot(neededDp(page)))
                            ready(specs, 3_000)
                            save(file, whole())
                            show(shot(null))
                            // Some may be under the first screen: no longer than a moment for those.
                            ready(specs, 1_000)
                            save("$file-screen", whole())
                        }
                    }
                    wrong.map { "${variant.id}: $it" }
                }
            }
        }

        /** The view model that the page's screen reads: made after the runs, so that it takes nothing they sent. It knows the plugin's title. */
        private fun model(): TerminalViewModel {
            lateinit var vm: TerminalViewModel
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = TerminalViewModel(app, SavedStateHandle()) as T
            }
            instrumentation.runOnMainSync { vm = ViewModelProvider(store, factory)["night", TerminalViewModel::class.java] }
            eventually(5_000) { vm.widgetScripts.value?.containsKey(p.name) == true }
            return vm
        }
    }

    // ---- drawing -------------------------------------------------------------------------------

    @Composable
    private fun Drawn(shot: Shot) {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides if (shot.variant.font == 1f) base else fontOf(shot.variant.font)) {
            KolahalTheme {
                when (shot) {
                    is Shot.Card -> DrawnCard(shot)
                    is Shot.Page -> {
                        navigationPx = WindowInsets.navigationBars.getBottom(base)
                        graphics = LocalGraphicsContext.current
                        val drawn = rememberGraphicsLayer()
                        layer = drawn
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .then(
                                    shot.heightDp?.let { Modifier.wrapContentHeight(Alignment.Top, unbounded = true).requiredHeight(it.dp) }
                                        ?: Modifier.fillMaxHeight()
                                )
                                .drawWithContent {
                                    drawn.record { this@drawWithContent.drawContent() }
                                    drawLayer(drawn)
                                }
                                .background(Term.bg)
                        ) { PluginPageScreen(shot.vm) }
                    }
                }
            }
        }
    }

    /** A card at its size on this screen's widgets page, with the page's color around its corners. */
    @Composable
    private fun DrawnCard(shot: Shot.Card) = GuiTheme {
        CompositionLocalProvider(
            LocalWidgetsShown provides true,
            LocalPictureScript provides shot.plugin,
            LocalWidgetLook provides shot.look,
            LocalContentSetAt provides shot.state.setAt,
        ) {
            Box(
                Modifier
                    .testTag(SHOT)
                    .background(Term.bg)
                    .padding(4.dp)
            ) {
                Box(Modifier.width(WidgetLayout.widthDp(pageDp, shot.size.span).dp)) {
                    WidgetCard(
                        title = shot.title,
                        height = WidgetSizes.heightDp(shot.size, pageDp).dp,
                        spec = shot.spec,
                        note = null,
                        description = WidgetWords.description(shot.title, shot.spec, System.currentTimeMillis() / 1000, ZoneId.systemDefault(), clock24 = true),
                    )
                }
            }
        }
    }

    /** A density at font size [scale], with Android's own scaling of large text. */
    private fun fontOf(scale: Float): Density {
        val c = Configuration(context.resources.configuration).apply { fontScale = scale }
        return Density(context.createConfigurationContext(c))
    }

    private fun show(shot: Shot) {
        // Something a run opened may have come in front: a window behind it draws nothing.
        if (!eventually(1_000) { compose.activity.hasWindowFocus() }) tasksOf(ComponentActivity::class.java).forEach { it.moveToFront() }
        compose.runOnUiThread {
            Term.palette = Palettes.named(Keys.THEME.default, dark = shot.variant.dark)
            if (shot is Shot.Page) shot.vm.pluginPage.value = shot.state
            shown = shot
        }
        // Long enough for a wave to grow and a card to fade in.
        pump(400)
    }

    /** Lets [ms] pass, on the test's clock and at least that long in fact: files are read and shaders compiled meanwhile. */
    private fun pump(ms: Long) {
        val until = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < until) {
            compose.mainClock.advanceTimeBy(48)
            Thread.sleep(16)
        }
        compose.waitForIdle()
    }

    private fun count(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    /** Waits up to [ms] until the scenes and pictures of [specs] are drawn. What isn't, in words. */
    private fun ready(specs: List<WidgetSpec>, ms: Long, look: WidgetLook = WidgetLook.PLAIN): List<String> {
        val shaders = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val scenes = if (shaders) specs.count { it is WidgetSpec.Shader } else 0
        // Other looks draw no scene behind a stat.
        val grounds = if (shaders && look == WidgetLook.PLAIN) specs.count { it is WidgetSpec.Stat && it.scene != null } else 0
        val images = specs.count { it is WidgetSpec.Image }
        fun missing() = listOfNotNull(
            "a shader isn't drawn".takeIf { count(SCENE_TAG) < scenes || count(STAT_SCENE_TAG) < grounds },
            "a picture isn't drawn".takeIf { count(PICTURE_TAG) < images },
        )
        val until = SystemClock.uptimeMillis() + ms
        while (missing().isNotEmpty() && SystemClock.uptimeMillis() < until) pump(100)
        // The frame that has them.
        pump(100)
        return missing()
    }

    /** Waits until a web card's page has said how tall it is, and a moment more for it to draw. One under the first screen has no page yet. */
    private fun webReady(): List<String> {
        val start = WebArea.START_DP * context.resources.displayMetrics.density
        fun said() = compose.onAllNodes(hasTestTag(WEB_TAG), useUnmergedTree = true).fetchSemanticsNodes().any { kotlin.math.abs(it.size.height - start) > 2 }
        val began = SystemClock.uptimeMillis()
        val until = began + 15_000
        while (!said() && (count(WEB_TAG) > 0 || SystemClock.uptimeMillis() < began + 2_000) && count(WEB_AGAIN_TAG) == 0 && SystemClock.uptimeMillis() < until) pump(200)
        val wrong: List<String> = when {
            count(WEB_AGAIN_TAG) > 0 -> listOf("the web page stopped")
            count(WEB_TAG) > 0 && !said() -> listOf("the web page said no height of its own in 15 seconds")
            else -> emptyList()
        }
        pump(1_500)
        return wrong
    }

    /**
     * How tall [page] needs its window to be to show every card, from the drawing at [TALL_DP]: where its last card
     * ends, the room under the cards, and the row of buttons (or the navigation bar). As in [PluginPagesGalleryTest].
     */
    private fun neededDp(page: PluginPage): Float {
        fun bounds(tag: String) = compose.onNode(hasTestTag(tag), useUnmergedTree = true).getUnclippedBoundsInRoot()
        // A page taller than that is cut there.
        val rows = (page.cards.last().spec as? WidgetSpec.Rows)?.items?.size ?: 0
        val end = compose.pageEndDp(page.cards.size - 1, rows, compose.density) ?: return TALL_DP
        val button = (0..2).map(::pageButtonTag).firstOrNull { count(it) > 0 }
        val bar = if (button != null) bounds(button).top.value - ROW_PADDING_DP else TALL_DP - navigationPx / context.resources.displayMetrics.density
        return min(TALL_DP, end + BELOW_CARDS_DP + (TALL_DP - bar))
    }

    /** What the page's layer drew, in strips the GPU can make, put together here. */
    private fun whole(): Bitmap {
        val full = checkNotNull(layer)
        val made = checkNotNull(graphics)
        val size = full.size
        val picture = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        for (top in 0 until size.height step STRIP_PX) {
            val strip = runBlocking {
                withContext(Dispatchers.Main) {
                    val part = made.createGraphicsLayer()
                    try {
                        part.record(Density(1f), LayoutDirection.Ltr, IntSize(size.width, min(STRIP_PX, size.height - top))) {
                            translate(top = -top.toFloat()) { drawLayer(full) }
                        }
                        part.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
                    } finally {
                        made.releaseGraphicsLayer(part)
                    }
                }
            }
            canvas.drawBitmap(strip, 0f, top.toFloat(), null)
            strip.recycle()
        }
        return picture
    }

    /** The screen as a person sees it, a web card's surface too, and again further down the page: [MOST_SCREENS] at most. */
    private fun screens(name: String) {
        for (i in 1..MOST_SCREENS) {
            save("$name-screen" + if (i == 1) "" else "$i", checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "no picture of the screen" })
            val list = compose.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)[0]
            val node = list.fetchSemanticsNode()
            val range = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: return
            if (range.value() >= range.maxValue()) return
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, node.size.height * 0.6f) }
            pump(1_500)
        }
    }

    private fun save(name: String, picture: Bitmap) {
        val file = File(out, "$name.png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        picture.recycle()
        check(file.length() > 0) { "${file.name} is empty" }
        pictures++
    }

    private companion object {
        const val SHOT = "night-shot"

        /** The tag of a picture card's picture once it is there. */
        const val PICTURE_TAG = "widget-picture"

        /** The longest a run may take here. */
        const val LIMIT_MS = 20_000L
        const val STOPPED = "it didn't end in 20 seconds and was stopped"

        /** After this many runs that didn't end, a plugin isn't run again. */
        const val MOST_STOPPED = 2

        /** How many views or pages are followed when night.json doesn't say. */
        const val TAPS = 3
        const val MOST_SCREENS = 4

        /** The height a page is first drawn at, and [PluginPagesGalleryTest]'s other measures. */
        const val TALL_DP = 6000f
        const val BELOW_CARDS_DP = 16f
        const val ROW_PADDING_DP = 12f
        const val STRIP_PX = 4096
    }
}
