// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.os.SystemClock
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptWorker
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetTap

/**
 * A plugin's page as the pages' window shows it ([Screen.PLUGIN_PAGE]): the plugin [script], the
 * [args] of the run that showed it, and the [page]: null while its first run loads. [busy]: a run
 * that the page waits for is on: its first, or one a tap on it or its form started. [widget]: the
 * id of the plugin's widget whose tap opened the page ([com.mtwabpin.kolahal.widgets.WidgetRef.id]),
 * "" for its first widget and for a page `gui` opened. The page's taps are for that widget: their
 * runs have its options, as its card's taps do.
 */
data class PluginPageState(
    val script: String,
    val args: String,
    val page: PluginPage?,
    val busy: Boolean = false,
    val widget: String = "",
)

/**
 * Plugin pages in the main process, while Lab's plugin pages are on ([Lab.pluginPages]).
 * - [open]: `gui <plugin>` and a widget's tap with `page = "plugin"` open the page at once, loading,
 *   and run the plugin; the run fills it.
 * - [ended]: a run that could open a page ended ([PluginPages.ended]). A page it showed takes the
 *   place of the plugin page that shows; else it opens while home is on screen; else it is kept,
 *   and a line in the log shows it with a tap (`gui <plugin>`), as nothing comes up unasked. A run
 *   that showed none leaves the page as it was, and closes one that was still loading.
 * - [tap]: a tap on the page's button, card or row with `args` runs the plugin again with them and
 *   `event.name` "page"; one with a form opens its sheet first, and one with a link opens it.
 * - [left]: Back on the page. The runs it waits for go on, and their page doesn't open. A page
 *   still loading when the longest a run may take is over closes ([RUN_LIMIT_MS]).
 */
class PluginPageRuns(
    private val context: Context,
    private val taps: TapGate,
    private val navigation: Navigation,
    private val host: Host,
) {
    /** What plugin pages need from the view model. */
    interface Host {
        fun io(block: suspend () -> Unit)

        /** Runs [block] on the main thread, where the pages' state changes. */
        fun onMain(block: () -> Unit)

        /** Runs [block] on the main thread after [ms] milliseconds. */
        fun later(ms: Long, block: () -> Unit)

        /** Whether one of Kolahal's windows is on screen: home or the pages' window. */
        fun inFront(): Boolean

        /** Whether [script] is there and on, and its page is switched on ([WidgetScript.pageOn]). */
        fun pageOn(script: String): Boolean
        fun openUrl(url: String)
        fun openForm(request: FormRequest)
    }

    private val config = Config.get(context)
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    /** The runs the plugins' pages wait for. Back marks them, so that their pages don't open ([left]). */
    private val waits = PageWaits(RUN_LIMIT_MS) { SystemClock.elapsedRealtime() }

    /** The pages whose run ended while Kolahal wasn't in front, by plugin: the "is ready" line shows one ([open]). */
    private val ready = HashMap<String, PluginPageState>()

    /** Whether plugin pages are on now. */
    private fun on(): Boolean = Lab.pluginPages(config)

    /**
     * Opens [script]'s page, loading, and runs it with [args] so that it may fill the page; with no
     * [args], with its `@page` line's words. A plugin that isn't there or is off gets the line a
     * widget's tap gives, and no page.
     * - With no [args], a page that is ready ([ready]) shows as it is, with no run: this is what a tap
     *   on its "is ready" line runs.
     * - `gui` calls it from the commands' thread: it moves to the main thread, where the pages' state
     *   changes, as the taps and the runs' ends change it there.
     */
    fun open(script: String, args: String) = host.onMain {
        if (!on()) return@onMain
        val kept = ready.remove(script)
        if (kept != null && args.isEmpty()) {
            navigation.openPluginPage(kept)
            return@onMain
        }
        navigation.openPluginPage(PluginPageState(script, args, page = null, busy = true))
        started(script)
        run(script, args, event = null, pageLine = true)
    }

    /**
     * The plugin page shows a page loading for [script]: a tap with `page = "plugin"` on its widget
     * [widget] opened it ([open]); its run starts elsewhere. Returns false, and opens nothing, while
     * plugin pages are off.
     */
    fun loading(script: String, args: String, widget: String): Boolean {
        if (!on()) return false
        ready -= script
        navigation.openPluginPage(PluginPageState(script, args, page = null, busy = true, widget = widget))
        started(script)
        return true
    }

    /**
     * Back on the plugin page of [state]. The runs it waits for go on, but their page doesn't open
     * afterwards: you left it.
     */
    fun left(state: PluginPageState) {
        waits.left(state.script)
        navigation.closeScreen()
    }

    /**
     * A run of [script] with [args] that could open its page ended, with the page it showed as [json], or none.
     * [widget] is the id of the widget whose options the run had: the page's taps are for it too.
     * The page shows only while plugin pages are on, and the plugin and its page too: either may have
     * been switched off while it ran.
     */
    fun ended(script: String, args: String, json: String?, widget: String) {
        val left = !waits.ended(script)
        val page = PageJson.decode(json)?.takeIf { on() && host.pageOn(script) }
        // The plugin's page is the pages' window's open page, with that window in front or behind home.
        val own = navigation.pluginPage.value?.takeIf { it.script == script && navigation.onPluginPage() }
        val action = PageEnds.decide(
            page = page != null,
            left = left,
            own = own != null,
            loading = own?.page == null,
            waiting = waits.count(script) > 0,
            pagesInFront = navigation.front.value == Navigation.Window.PAGES,
            onScreen = host.inFront(),
        )
        when (action) {
            PageEnds.Action.NOTHING -> Unit
            // A page still loading has nothing to show: it closes, and the log has what the run wrote.
            PageEnds.Action.CLOSE -> navigation.dropPluginPage()
            PageEnds.Action.CHANGE -> if (page != null) {
                ready -= script
                navigation.pluginPage.value = PluginPageState(script, args, page, widget = widget)
            }

            PageEnds.Action.OPEN -> if (page != null) {
                ready -= script
                navigation.openPluginPage(PluginPageState(script, args, page, widget = widget))
            }

            PageEnds.Action.LINE -> if (page != null) {
                val state = PluginPageState(script, args, page, widget = widget)
                // Kept, so that the line's tap shows this page and runs nothing again. A page of the
                // plugin's behind home takes it as well, so that it isn't left loading.
                ready[script] = state
                if (own != null) navigation.pluginPage.value = state
                host.io {
                    logs.add(
                        LogKind.INFO,
                        readyLine(page.title),
                        script,
                        LogContext.of(LogContext.RUN to command(state)),
                    )
                }
            }
        }
        mark(script)
    }

    /** A tap on the page of [state]: a button, a card, a row or a menu action. A tap with nothing to do does nothing. */
    fun tap(state: PluginPageState, tap: WidgetTap) {
        val url = tap.url
        val args = tap.args ?: return run { if (url != null) host.openUrl(url) }
        val form = tap.form
        if (form != null) {
            host.openForm(
                FormRequest(state.script, args, tap.label, form, tap.danger, event = PluginPages.event(tap.label, state.widget), page = true)
            )
            return
        }
        if (!taps.allow("page:${state.script}:$args")) return
        ready -= state.script
        started(state.script)
        run(state.script, args, PluginPages.event(tap.label, state.widget))
    }

    /**
     * [request]'s form was saved, and its run is about to start. A form on a plugin's page: the page
     * waits for that run, as for a button's ([tap]), so Back drops it too.
     */
    fun formSaved(request: FormRequest) {
        if (request.event["name"] == PluginPages.EVENT) host.onMain { started(request.script) }
    }

    /** [request]'s run didn't start: its plugin is gone or off. A page that waits for it stops. */
    fun formNotRun(request: FormRequest) {
        if (request.event["name"] == PluginPages.EVENT) notRun(request.script)
    }

    /**
     * A run of [script] that may show its page starts: its page waits for it. After the longest a run
     * may take, a run whose end never came (its process died, say) is waited for no more ([expired]).
     */
    private fun started(script: String) {
        waits.started(script)
        mark(script)
        host.later(RUN_LIMIT_MS) { expired(script) }
    }

    /** [script]'s open page shows a run going on ([PluginPageState.busy]) while it waits for one. */
    private fun mark(script: String) {
        val state = navigation.pluginPage.value?.takeIf { it.script == script } ?: return
        val busy = waits.count(script) > 0
        if (state.busy != busy) navigation.pluginPage.value = state.copy(busy = busy)
    }

    /**
     * The longest a run may take has passed since a run of [script] started. When the page waits for
     * no run any more, a page still loading closes, as after a run that showed none.
     */
    private fun expired(script: String) {
        if (waits.count(script) > 0) return
        val own = navigation.pluginPage.value?.takeIf { it.script == script && navigation.onPluginPage() }
        if (own != null && own.page == null) navigation.dropPluginPage()
        mark(script)
    }

    /**
     * Runs [script] with [args], as a run that may open its page. With [pageLine] and no [args], it
     * runs with its `@page` line's words, as `gui <plugin>` does.
     */
    private fun run(script: String, args: String, event: Map<String, Any?>?, pageLine: Boolean = false) = host.io {
        val s = scripts.byName(script)
        when {
            s == null -> {
                logs.add(LogKind.ERROR, "No plugin named '$script'\n'plugin ls' lists them", ctx = LogContext.of(LogContext.COPY to "plugin ls"))
                notRun(script)
            }

            !s.enabled -> {
                logs.add(
                    LogKind.INFO,
                    "$script is off\n'plugin on $script' turns it on",
                    ctx = LogContext.of(LogContext.COMMAND to "plugin on $script", LogContext.COPY to "plugin on $script"),
                )
                notRun(script)
            }

            else -> {
                val words = if (pageLine && args.isEmpty()) ScriptMeta.page(s.code).orEmpty() else args
                ScriptScheduler.runNow(context, s, FormRuns.words(words), event, page = true)
            }
        }
    }

    /** Nothing ran for [script]: its page stops loading, as after a run that showed none. */
    private fun notRun(script: String) = host.onMain { ended(script, "", null, widget = "") }

    companion object {
        /**
         * How long a page waits for a run at most: the longest a run may take, and time for it to
         * start. Then a run whose end never came is waited for no more ([PageWaits]).
         */
        const val RUN_LIMIT_MS = ScriptWorker.MAX_TIMEOUT_MS + 30_000

        /** The line of a page whose run ended after you left Kolahal: a tap opens it ([command]). */
        fun readyLine(title: String): String = "$title is ready\nTap to open it"

        /**
         * What a tap on the "is ready" line of [ready] runs: `gui mood`, the plugin's name alone, which
         * shows the kept page ([open]). The page's args are the plugin's own text, so they never go
         * into the command: `&&` or `|` in them would run commands of their own.
         */
        fun command(ready: PluginPageState): String = "gui ${ready.script}"
    }
}

/** What the end of a run that could open its plugin's page does ([PluginPageRuns.ended]). Pure. */
internal object PageEnds {
    enum class Action {
        /** Nothing changes. */
        NOTHING,

        /** The plugin's page, still loading, closes: the run showed none, and the log has what it wrote. */
        CLOSE,

        /** The plugin's open page, in front, takes the new page in its place. */
        CHANGE,

        /** The page comes up in the pages' window, over home. */
        OPEN,

        /** The page is kept, and a line in the log says it is ready: nothing comes up unasked. */
        LINE,
    }

    /**
     * - [page]: the run showed a page, and the plugin and its page are still on.
     * - [left]: the plugin's page was left (Back) while the run was on: its page doesn't open.
     * - [own]: the pages' window's open page is the plugin's, in front or behind home; [loading]: it
     *   still waits for its first page.
     * - [waiting]: the plugin's page still waits for another run.
     * - [pagesInFront]: the pages' window is in front of home ([Navigation.front]). A page behind home
     *   is not showing: a Home press leaves it there.
     * - [onScreen]: one of Kolahal's windows is on screen.
     *
     * A page comes up by itself only over home. The run may end a minute after the tap: by then the
     * pages' window may show Settings or another plugin's page, and a page that slid in there would
     * take a tap meant for them.
     */
    fun decide(
        page: Boolean,
        left: Boolean,
        own: Boolean,
        loading: Boolean,
        waiting: Boolean,
        pagesInFront: Boolean,
        onScreen: Boolean,
    ): Action = when {
        left -> Action.NOTHING
        !page -> if (own && loading && !waiting) Action.CLOSE else Action.NOTHING
        own && pagesInFront -> Action.CHANGE
        onScreen && !pagesInFront -> Action.OPEN
        else -> Action.LINE
    }
}

/**
 * The runs that plugin pages wait for, by plugin, in the main process ([PluginPageRuns]): a run that
 * may show its page counts from its start until its end comes. A run whose end never comes (its
 * process died) counts for [limitMs] at most, as no run lasts longer. [now] is a clock in
 * milliseconds. One thread uses it.
 */
internal class PageWaits(private val limitMs: Long, private val now: () -> Long) {
    /** A run that is on: when it started, and whether its page was left since. */
    private class Run(val at: Long) {
        var left = false
    }

    private val runs = HashMap<String, ArrayDeque<Run>>()

    /** [script]'s runs that are on, oldest first. */
    private fun of(script: String): ArrayDeque<Run> {
        val t = now()
        return runs.getOrPut(script) { ArrayDeque() }.apply { removeAll { t - it.at >= limitMs } }
    }

    /** A run of [script] that may show its page started. */
    fun started(script: String) {
        of(script).addLast(Run(now()))
    }

    /** How many of [script]'s runs are on. */
    fun count(script: String): Int = of(script).size

    /** [script]'s page was left: none of the runs that are on may open it. */
    fun left(script: String) {
        for (run in of(script)) run.left = true
    }

    /**
     * A run of [script] ended. False when its page was left while it ran, so that its page doesn't
     * open. The runs end in the order they started (one plugin's runs go one after another); one that
     * wasn't counted (a widget menu's) takes the place of the oldest.
     */
    fun ended(script: String): Boolean = of(script).removeFirstOrNull()?.left != true
}
