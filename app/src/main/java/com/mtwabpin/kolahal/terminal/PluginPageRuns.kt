// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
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
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetTap

/**
 * A plugin's page as the pages' window shows it ([Screen.PLUGIN_PAGE]): the plugin [script], the
 * [args] of the run that showed it, and the [page]: null while its first run loads. [busy]: a run
 * that the page started is on.
 */
data class PluginPageState(
    val script: String,
    val args: String,
    val page: PluginPage?,
    val busy: Boolean = false,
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

        /** Whether one of Kolahal's windows is on screen: home or the pages' window. */
        fun inFront(): Boolean
        fun openUrl(url: String)
        fun openForm(request: FormRequest)
    }

    private val config = Config.get(context)
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    /** The plugins whose page you left while a run of it was on: that run's page doesn't open ([left]). */
    private val dropped = HashSet<String>()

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
     */
    fun open(script: String, args: String) {
        if (!on()) return
        dropped -= script
        val kept = ready.remove(script)
        if (kept != null && args.isEmpty()) {
            navigation.openPluginPage(kept)
            return
        }
        navigation.openPluginPage(PluginPageState(script, args, page = null, busy = true))
        run(script, args, event = null, pageLine = true)
    }

    /**
     * The plugin page shows a page loading for [script]: a tap with `page = "plugin"` opened it ([open]);
     * its run starts elsewhere. Returns false, and opens nothing, while plugin pages are off.
     */
    fun loading(script: String, args: String): Boolean {
        if (!on()) return false
        dropped -= script
        ready -= script
        navigation.openPluginPage(PluginPageState(script, args, page = null, busy = true))
        return true
    }

    /**
     * Back on the plugin page of [state]. A run it waits for goes on, but its page doesn't open
     * afterwards: you left it.
     */
    fun left(state: PluginPageState) {
        if (state.busy) dropped += state.script
        navigation.closeScreen()
    }

    /** A run of [script] with [args] that could open its page ended, with the page it showed as [json], or none. */
    fun ended(script: String, args: String, json: String?) {
        if (!on()) return
        if (dropped.remove(script)) return
        val page = PageJson.decode(json)
        // The plugin's page is the pages' window's open page, with that window in front or behind home.
        val own = navigation.pluginPage.value?.takeIf { it.script == script && navigation.onPluginPage() }
        val action = PageEnds.decide(
            page = page != null,
            own = own != null,
            loading = own?.page == null,
            pagesInFront = navigation.front.value == Navigation.Window.PAGES,
            onScreen = host.inFront(),
        )
        when (action) {
            PageEnds.Action.NOTHING -> Unit
            PageEnds.Action.STOP -> if (own != null) navigation.pluginPage.value = own.copy(busy = false)
            // A page still loading has nothing to show: it closes, and the log has what the run wrote.
            PageEnds.Action.CLOSE -> navigation.dropPluginPage()
            PageEnds.Action.CHANGE -> if (page != null) {
                ready -= script
                navigation.pluginPage.value = PluginPageState(script, args, page)
            }

            PageEnds.Action.OPEN -> if (page != null) {
                ready -= script
                navigation.openPluginPage(PluginPageState(script, args, page))
            }

            PageEnds.Action.LINE -> if (page != null) {
                val state = PluginPageState(script, args, page)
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
    }

    /** A tap on the page of [state]: a button, a card, a row or a menu action. A tap with nothing to do does nothing. */
    fun tap(state: PluginPageState, tap: WidgetTap) {
        val url = tap.url
        val args = tap.args ?: return run { if (url != null) host.openUrl(url) }
        val form = tap.form
        if (form != null) {
            host.openForm(FormRequest(state.script, args, tap.label, form, tap.danger, event = PluginPages.event(tap.label), page = true))
            return
        }
        if (!taps.allow("page:${state.script}:$args")) return
        dropped -= state.script
        ready -= state.script
        navigation.pluginPage.value?.takeIf { it.script == state.script }?.let { navigation.pluginPage.value = it.copy(busy = true) }
        run(state.script, args, PluginPages.event(tap.label))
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
    private fun notRun(script: String) = host.onMain { ended(script, "", null) }

    companion object {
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

        /** The plugin's open page stays as it is: the run it waited for showed none. */
        STOP,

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
     * - [page]: the run showed a page.
     * - [own]: the pages' window's open page is the plugin's, in front or behind home; [loading]: it
     *   still waits for its first page.
     * - [pagesInFront]: the pages' window is in front of home ([Navigation.front]). A page behind home
     *   is not showing: a Home press leaves it there.
     * - [onScreen]: one of Kolahal's windows is on screen.
     *
     * A page comes up by itself only over home. The run may end a minute after the tap: by then the
     * pages' window may show Settings or another plugin's page, and a page that slid in there would
     * take a tap meant for them.
     */
    fun decide(page: Boolean, own: Boolean, loading: Boolean, pagesInFront: Boolean, onScreen: Boolean): Action = when {
        !page -> if (!own) Action.NOTHING else if (loading) Action.CLOSE else Action.STOP
        own && pagesInFront -> Action.CHANGE
        onScreen && !pagesInFront -> Action.OPEN
        else -> Action.LINE
    }
}
