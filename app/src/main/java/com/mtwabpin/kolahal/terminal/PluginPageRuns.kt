// LAST_UPDATED: [2026-12-11 Fri 18:04]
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
 *   place of the plugin page that shows; else it opens while Kolahal is in front; else a line in the
 *   log opens it with a tap, as nothing comes up unasked. A run that showed none leaves the page as
 *   it was, and closes one that was still loading.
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

    /** Whether plugin pages are on now. */
    private fun on(): Boolean = Lab.pluginPages(config)

    /**
     * Opens [script]'s page, loading, and runs it with [args] so that it may fill the page. A plugin
     * that isn't there or is off gets the line a widget's tap gives, and no page.
     */
    fun open(script: String, args: String) {
        if (!on()) return
        dropped -= script
        navigation.openPluginPage(PluginPageState(script, args, page = null, busy = true))
        run(script, args, event = null)
    }

    /** The plugin page shows a page loading for [script]: a tap with `page = "plugin"` opened it ([open]); its run starts elsewhere. */
    fun loading(script: String, args: String) {
        if (!on()) return
        dropped -= script
        navigation.openPluginPage(PluginPageState(script, args, page = null, busy = true))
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
        val shown = navigation.pluginPage.value?.takeIf { it.script == script && navigation.onPluginPage() }
        if (page == null) {
            if (shown == null) return
            // A page still loading has nothing to show: it closes, and the log has what the run wrote.
            if (shown.page == null) navigation.closeScreen()
            else navigation.pluginPage.value = shown.copy(busy = false)
            return
        }
        val state = PluginPageState(script, args, page)
        when {
            shown != null -> navigation.pluginPage.value = state
            host.inFront() -> navigation.openPluginPage(state)
            else -> host.io {
                logs.add(
                    LogKind.INFO,
                    readyLine(page.title),
                    script,
                    LogContext.of(LogContext.RUN to command(script, args)),
                )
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
        navigation.pluginPage.value?.takeIf { it.script == state.script }?.let { navigation.pluginPage.value = it.copy(busy = true) }
        run(state.script, args, PluginPages.event(tap.label))
    }

    /** Runs [script] with [args], as a run that may open its page. */
    private fun run(script: String, args: String, event: Map<String, Any?>?) = host.io {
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

            else -> ScriptScheduler.runNow(context, s, FormRuns.words(args), event, page = true)
        }
    }

    /** Nothing ran for [script]: its page stops loading, as after a run that showed none. */
    private fun notRun(script: String) = host.onMain { ended(script, "", null) }

    companion object {
        /** The line of a page whose run ended after you left Kolahal: a tap opens it ([command]). */
        fun readyLine(title: String): String = "$title is ready\nTap to open it"

        /** The command that opens [script]'s page with [args]: `gui mood month`. */
        fun command(script: String, args: String): String = listOf("gui", script, args).filter { it.isNotEmpty() }.joinToString(" ")
    }
}
