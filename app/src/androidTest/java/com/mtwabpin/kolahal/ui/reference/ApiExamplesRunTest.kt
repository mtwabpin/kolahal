// LAST_UPDATED: [2026-12-24 Thu 13:03]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reference

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.shownText
import com.mtwabpin.kolahal.script.ApiExamples
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.ScriptEngine
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The reference's examples of functions and values ([ApiExamples]) run as they are, in Lua and in
 * JavaScript, and a tap on one gives its code. The examples that need the network, Termux, a second
 * app's data or access you give are not run: they are in [NOT_RUN], and only the editor's check
 * reads them (ApiExamplesTest).
 */
@RunWith(AndroidJUnit4::class)
class ApiExamplesRunTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val name = "apiex${System.nanoTime()}"
    private val scripts = ScriptRepository.get(context)

    /** A plugin that is there: `db` makes no database for one that was deleted. */
    private val id = scripts.create(name, ScriptLang.LUA, "return 1").id
    private val store = KvStore(context, ScriptRepository.scopeOf(id))

    private fun lines(): List<LogEntry> =
        logs.recent(limit = 200).filter { it.source == name }.sortedBy { it.id }

    private fun clean() {
        lines().forEach { logs.delete(it.id) }
        store.all().keys.forEach { store.set(it, null) }
    }

    @After
    fun tearDown() {
        clean()
        scripts.delete(id)
    }

    /** Runs [example]'s code in [lang] as a saved plugin's, with [args], and returns the lines it logs. */
    private fun run(example: String, lang: ScriptLang, args: List<String> = emptyList()): List<LogEntry> {
        val code = checkNotNull(ApiExamples.of(example, lang)) { "$example in $lang" }
        val before = lines().map { it.id }.toSet()
        val host = HostApi(
            context, name, scriptId = id, notifyEnabled = false,
            options = ScriptMeta.options(code).associate { it.name to it.default },
            widget = ScriptMeta.widget(code),
            gives = ScriptMeta.gives(code),
        )
        runBlocking { ScriptEngine.forLang(lang).run(code, name, host, 10_000, false, args, null) }
        host.flush()
        host.finish()
        return lines().filter { it.id !in before }
    }

    /** An example that fails throws here, with its name in the error. */
    @Test
    fun eachExampleRuns() {
        for (lang in ScriptLang.entries) for (example in ApiExamples.names - NOT_RUN) {
            if (ApiExamples.of(example, lang) == null) continue
            clean()
            val error = runCatching { run(example, lang) }.exceptionOrNull()
            if (error != null) throw AssertionError("$example in $lang: ${error.message}", error)
            if (example != "console.error") assertEquals(
                "$example in $lang logged an error",
                emptyList<String>(),
                lines().filter { it.kind == LogKind.ERROR }.map { it.text }
            )
        }
    }

    /** What some of them log, the same in both languages. */
    @Test
    fun theyLogWhatTheySay() {
        for (lang in ScriptLang.entries) {
            clean()
            assertEquals(listOf("bread", "eggs", "milk"), run("logs", lang).map { it.text })
            assertEquals(listOf("Walked\n2h 22m"), run("fmt.duration", lang).map { it.shownText })
            assertEquals(listOf("Run 1"), run("store.get", lang).map { it.text })
            assertEquals(listOf("Run 2"), run("store.get", lang).map { it.text })
            run("args", lang, listOf("add", "Paint", "the", "fence"))
            assertEquals("Paint the fence", store.get("idea"))
            assertEquals(listOf("Started"), run("sleep", lang).map { it.text })
            assertEquals(
                listOf("The weather in Oslo"),
                run("argline", lang, listOf("Oslo")).map { it.text })
        }
    }

    /** A tap on an entry's example gives the example; a tap on its signature gives the entry, as before. */
    @Test
    fun aTapOnTheExampleGivesItsCode() {
        val picked = ArrayList<String>()
        val examples = ArrayList<String>()
        compose.setContent {
            KolahalTheme {
                ReferencePage(
                    ScriptLang.LUA,
                    onBack = {},
                    onPick = { picked += it.name },
                    onDirective = {},
                    onIcon = {},
                    onExample = { examples += it },
                )
            }
        }
        compose.onNodeWithTag("reference-list").performScrollToNode(hasTestTag("api-example logs"))
        compose.onNodeWithTag("api-example logs").performClick()
        assertEquals(listOf(ApiExamples.of("logs", ScriptLang.LUA)), examples)
        assertEquals(emptyList<String>(), picked)
        compose.onNodeWithText("logs(titles)", useUnmergedTree = true).performClick()
        assertEquals(listOf("logs"), picked)
        assertEquals(1, examples.size)
    }

    private companion object {
        val NOT_RUN = setOf(
            // A second file, which an example alone doesn't have.
            "require",
            // The network, or a site that isn't there.
            "http.get", "http.cached", "http.request", "rss.fetch", "rss.fresh", "rss.parse",
            "secrets.get", "backup.text", "backup.zip", "backup.files", "http.base64",
            // Another app, or a page or screen over this one.
            "termux.run", "web.open", "launcher.run", "page.show", "page.log", "tty.screen",
            // Changes the phone or what you copied.
            "clipboard.get", "clipboard.set", "device.dnd", "device.setDnd", "device.work", "device.setWork",
            // Your own lists, access you give, and runs set for later.
            "notifications.recent", "todos.list", "todos.setDone", "notes.list", "reminders.list",
            "todos.add", "notes.add", "reminders.add",
            "calendar.events", "feeds.unread", "usage.today", "usage.days", "usage.data",
            "usage.unused", "usage.summary", "schedule.at", "schedule.list", "schedule.cancel",
            "files.list", "files.read", "files.write", "files.delete", "files.zip", "db.size", "db.export", "wallpaper.set",
            "widget.clear", "shader.play",
            // Leaves a status line or a shader value for the plugin, which is only this test's.
            "status", "allowed", "shader.give", "shader.redraw", "shader.picture",
        )
    }
}
