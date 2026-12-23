// LAST_UPDATED: [2026-12-23 Wed 23:28]
// REVIEWED: no
package com.mtwabpin.kolahal.night

import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LogKept
import com.mtwabpin.kolahal.SharedPlugins
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.shownText
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.PluginWallpaper
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptRun
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptWorker
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.ui.widgets.LocalWidgetLook
import com.mtwabpin.kolahal.ui.widgets.PluginPageScreen
import com.mtwabpin.kolahal.ui.widgets.WidgetCard
import com.mtwabpin.kolahal.ui.widgets.WidgetWords
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Every plugin in the tests' copies of kolahal-scripts, saved and really run, with no internet: as a command, for its page
 * and for its card; with all its access refused; and twice at once. None may crash, run on for [LIMIT_MS], or fail with an
 * exception's name or an error of its own code (`attempt to index a nil value`, `TypeError`). A plugin that says it can't
 * reach a site is right. Then each page is checked as Kolahal's own are ([PageChecks]), and each card is drawn in every
 * size and look at font sizes 1 and 2.
 *
 *     --class com.mtwabpin.kolahal.night.PluginsHardConditionsTest [--arg only=weather]
 *
 * - The network is cut by Android for Kolahal's processes alone ([Offline]). So the page and card of a plugin that only
 *   shows what it fetched are its empty or failed ones.
 * - Left out: access that acts on the phone ([ON_THE_PHONE]: the wallpaper, Do Not Disturb, the work profile, Termux) is
 *   refused in every run. A plugin with a screen of its own (`tty-*`) runs without one, as from a worker that can't open it.
 */
@RunWith(AndroidJUnit4::class)
@NightTest
class PluginsHardConditionsTest {
    private val net = CrashNet()

    @get:Rule(order = -9) val crashes = net
    @get:Rule(order = -8) val phone = PhoneKept()
    @get:Rule(order = -7) val offline = Offline()
    @get:Rule(order = -6) val windows = NoOtherApps()
    @get:Rule(order = -5) val log = LogKept()
    @get:Rule(order = -4) val data = DataKept()
    @get:Rule(order = -2) val shaders = InstalledShaders()
    @get:Rule(order = -1) val config = ConfigReset()
    @get:Rule val vms = TestViewModels()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val logs = LogRepository.get(app)
    private val findings = Findings("plugins")

    /** The page each plugin showed last, by its name. */
    private val shown = ConcurrentHashMap<String, String>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val name = intent.getStringExtra(HostApi.EXTRA_SCRIPT) ?: return
            intent.getStringExtra(HostApi.EXTRA_PAGE)?.let { shown[name] = it }
        }
    }

    @Test
    fun everySharedPlugin() {
        val only = argument("only")
        val shared = SharedPlugins()
        val pages = LinkedHashMap<String, PluginPage>()
        val cards = LinkedHashMap<String, WidgetSpec>()
        ContextCompat.registerReceiver(app, receiver, IntentFilter(HostApi.ACTION_PAGE), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            // All runs first: a view model, which the drawing needs, would do what the plugins ask of home.
            for (p in shared.entries) {
                if (only != null && p.name != only) continue
                val code = shared.code(p)
                val name = PREFIX + p.name
                scripts.byName(name)?.let { scripts.delete(it.id) }
                val s = findings.watch("saving ${p.name}") { scripts.create(name, p.lang, code) } ?: continue
                scripts.setNotify(s.id, false)
                ON_THE_PHONE.forEach { scripts.setAccess(s.id, it, false) }
                val words = FormRuns.words(ScriptMeta.page(code).orEmpty()).toTypedArray()
                val hasPage = ScriptMeta.page(code) != null
                val hasCard = ScriptMeta.widget(code) != null
                if (hasCard) scripts.setWidgetPlaced(name, setOf(""))

                run(s, "${p.name} without internet")
                if (hasPage) {
                    run(s, "${p.name}, its page, without internet", page = true, words = words)
                    eventually(3_000) { shown.containsKey(name) }
                    shown[name]?.let { json ->
                        findings.watch("${p.name}, reading its page") { PageJson.decode(json) }?.let { pages[p.name] = it }
                    }
                }
                if (hasCard) {
                    run(s, "${p.name}, its card, without internet", widget = true)
                    findings.watch("${p.name}, reading its card") { WidgetStates.read(app, name).spec }?.let { cards[p.name] = it }
                }
                twice(s, p.name, hasPage, words)

                ScriptAccess.switchable(code).forEach { scripts.setAccess(s.id, it, false) }
                run(s, "${p.name}, all access refused")
                if (hasPage) run(s, "${p.name}, its page, all access refused", page = true, words = words)
                if (hasCard) run(s, "${p.name}, its card, all access refused", widget = true)
            }
        } finally {
            app.unregisterReceiver(receiver)
            app.getSystemService(NotificationManager::class.java).let { nm ->
                nm.activeNotifications.filter { it.tag?.startsWith(PREFIX) == true }.forEach { nm.cancel(it.tag, it.id) }
            }
        }
        for ((name, spec) in cards) card(name, spec)
        drawPages(pages)
        findings.assertNone()
    }

    /** One run in this process, as OfflinePluginsTest does it, and what it printed. */
    private fun run(s: Script, done: String, page: Boolean = false, widget: Boolean = false, words: Array<String> = emptyArray()) {
        val from = logs.maxId()
        start(s, done, page, widget, words).join(LIMIT_MS)
        said(s, done, from)
    }

    private fun twice(s: Script, name: String, page: Boolean, words: Array<String>) {
        val done = "$name twice at once"
        val from = logs.maxId()
        val both = List(2) { start(s, done, page, widget = false, words = words) }
        both.forEach { it.join(LIMIT_MS) }
        said(s, done, from)
    }

    private val running = CopyOnWriteArrayList<Thread>()

    private fun start(s: Script, done: String, page: Boolean, widget: Boolean, words: Array<String>): Thread {
        val event = if (widget) Json.stringify(ScriptScheduler.refreshEvent(ScriptScheduler.widgetKind())) else null
        val input = workDataOf(
            ScriptWorker.KEY_SCRIPT_ID to s.id,
            ScriptWorker.KEY_INTERACTIVE to !widget,
            ScriptWorker.KEY_SCHEDULED to widget,
            ScriptWorker.KEY_PAGE to page,
            ScriptWorker.KEY_ARGS to words,
            ScriptWorker.KEY_EVENT to event,
        )
        return thread(name = "night-plugin", isDaemon = true) {
            findings.watch(done) { runBlocking { ScriptRun.run(app, input) } }
        }.also { running += it }
    }

    private fun said(s: Script, done: String, from: Long) {
        for (t in running) if (t.isAlive) {
            val at = t.stackTrace.take(8).joinToString("\n") { "    at $it" }
            findings.add(done, "it still runs after ${LIMIT_MS / 1000} seconds\n$at")
            t.interrupt()
        }
        running.clear()
        net.into(findings, done)
        for (e in logs.recent(400, afterId = from)) {
            if (e.source != s.name) continue
            val text = e.shownText
            val bad = badWords(text) ?: OWN_FAULT.find(text)?.value?.takeIf { e.kind == LogKind.ERROR } ?: continue
            findings.add(done, "it prints '$bad': ${text.replace("\n", " / ").take(300)}")
        }
    }

    private fun drawPages(pages: Map<String, PluginPage>) {
        val vm = vms.terminal(app)
        val checks = PageChecks(findings, net)
        for ((name, page) in pages) for (look in Look.asked()) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                vm.pluginPage.value = PluginPageState(PREFIX + name, "", page, shownAt = System.currentTimeMillis())
            }
            checks.check("the page of $name", look) { PluginPageScreen(vm) }
        }
    }

    /** [name]'s card in all sizes and looks: together, and when that fails each alone, to say which. */
    private fun card(name: String, spec: WidgetSpec) {
        val looks = WidgetLook.offeredFor(WidgetJson.kindOf(spec)) - WidgetLook.ownOnly.toSet()
        val all = looks.flatMap { look -> WidgetSize.entries.map { look to it } }
        for (screen in listOf(Look(360, 640, 1f, dark = true, rtl = false), Look(360, 640, 2f, dark = false, rtl = true))) {
            val well = runCatching { draw(spec, all, screen) }.isSuccess && !net.any()
            if (well) continue
            net.take()
            for (one in all) {
                val done = "the card of $name, ${one.first.label}, ${one.second.id} ($screen)"
                findings.watch(done) { draw(spec, listOf(one), screen) }
                net.into(findings, done)
            }
        }
    }

    private fun draw(spec: WidgetSpec, cards: List<Pair<WidgetLook, WidgetSize>>, screen: Look) {
        val description = WidgetWords.description(spec.base.title, spec, System.currentTimeMillis() / 1000, ZoneId.systemDefault(), clock24 = true)
        onScreen(screen, {
            GuiTheme {
                // One over the other: only whether they are drawn counts.
                Box {
                    for ((look, size) in cards) CompositionLocalProvider(LocalWidgetLook provides look) {
                        Box(Modifier.width((size.cells * 84).dp)) {
                            WidgetCard(
                                title = spec.base.title ?: "Card",
                                height = WidgetSizes.pageHeightDp(size).dp,
                                spec = spec,
                                note = null,
                                description = description,
                                footer = WidgetWords.Footer("5 min ago", "Updated 5 minutes ago", failed = false),
                                onTap = {},
                            )
                        }
                    }
                }
            }
        }) { compose, _ -> compose.settle(300) }
    }

    private companion object {
        const val PREFIX = "zznight-"

        /** Longer than any run may take by its own limit. */
        const val LIMIT_MS = 150_000L

        val ON_THE_PHONE = listOf(PluginWallpaper.USES, "dnd", "work", "termux")

        /** What Lua and JavaScript say when a plugin's own code is wrong. */
        val OWN_FAULT = Regex(
            "attempt to (index|call|compare|perform|concatenate|get)\\b.*|bad argument #\\d+.*|TypeError.*|ReferenceError.*|RangeError.*|SyntaxError.*|is not a function|cannot read propert.*",
        )
    }
}
