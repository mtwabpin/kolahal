// LAST_UPDATED: [2026-12-23 Wed 13:37]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.os.SystemClock
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.script.PluginTaps
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptWorker
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetTap

/**
 * A plugin's page as the pages' window shows it ([Screen.PLUGIN_PAGE]): the plugin [script], the
 * [args] of the run that showed it, and the [page]: null while its first run loads. [busy]: a run
 * that the page waits for is on: its first, or one a tap on it or its form started. [widget]: the
 * id of the plugin's widget whose tap opened the page ([com.mtwabpin.kolahal.widgets.WidgetRef.id]),
 * "" for its first widget and for a page `gui` opened. The page's taps are for that widget: their
 * runs have its options, as its card's taps do. [failure]: what the run a loading page waited for
 * wrote to the log, when it ended without a page (empty when it wrote nothing): the page shows it in
 * place of the loading mark, with Try again ([PluginPageRuns.again]). Null otherwise. [shownAt]:
 * when the run that showed [page] ended, in milliseconds on the wall clock, so the page's age outlives
 * a restart ([PageAge]); 0 when it isn't known. [under]: the plugin's pages under this one, the first
 * page first, each with its cards and with nothing under it of its own: a tap with `page = "plugin"`
 * on the last opened this one over them, and Back returns to it ([PluginPageStack]). Empty for a
 * first page.
 */
data class PluginPageState(
    val script: String,
    val args: String,
    val page: PluginPage?,
    val busy: Boolean = false,
    val widget: String = "",
    val failure: List<String>? = null,
    val shownAt: Long = 0,
    val under: List<PluginPageState> = emptyList(),
)

/**
 * Plugin pages in the main process.
 * - [open]: `gui <plugin>` and a widget's tap or menu entry with `page = "plugin"` open the page at
 *   once, loading, and run the plugin; the run fills it.
 * - [ended]: a run that could open a page ended ([PluginPages.ended]). A page it showed takes the
 *   place of the plugin page that shows; else it opens while home is on screen; else it is kept,
 *   and a line in the log shows it with a tap (`gui <plugin>`), as nothing comes up unasked. A run
 *   that showed none hands over what it wrote to the log: a page still loading shows that, with Try
 *   again; a page with its cards keeps them, and the pages' window says the first line ([Host.say]).
 * - [tap]: a tap on the page's button, card or row with `args` runs the plugin again with them and
 *   `event.name` "page"; one with a form opens its sheet first, and one with a link opens it. The
 *   page's Refresh is such a tap ([PluginPage.refreshTap]); an old page runs it by itself ([PageAge.due]).
 *   A tap with `page = "plugin"` opens the run's page over this one, loading ([PluginPageStack]); with
 *   a form, once the form is saved ([formSaved]). A quick second tap waits and then runs, as a
 *   card's does ([TapGate.runOrWait]).
 * - [again]: Try again on a page whose run ended without one runs that again.
 * - [left]: Back on the page: the page under it shows again as it was, or the page closes. The runs
 *   it waits for go on, and their page doesn't open. A page still loading when the longest a run
 *   may take is over says so ([RUN_LIMIT_MS]).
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

        /**
         * Shows [text] on the pages' window as its notices show (a snackbar), without logging it: a
         * line that a run of the open page already wrote to the log.
         */
        fun say(text: String)
    }

    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    /** The runs the plugins' pages wait for. Back marks them, so that their pages don't open ([left]). */
    private val waits = PageWaits(RUN_LIMIT_MS) { SystemClock.elapsedRealtime() }

    /** The pages whose run ended while Kolahal wasn't in front, by plugin: the "is ready" line shows one ([open]). */
    private val ready = HashMap<String, PluginPageState>()

    /**
     * Opens [script]'s page, loading, and runs it with [args] so that it may fill the page; with no
     * [args], with its `@page` line's words. A plugin that isn't there or is off gets the line a
     * widget's tap gives ([PluginTaps.startable]), and its loading page shows that line, with Try again.
     * - With no [args], a page that is ready ([ready]) shows as it is, with no run: this is what a tap
     *   on its "is ready" line runs.
     * - `gui` calls it from the commands' thread: it moves to the main thread, where the pages' state
     *   changes, as the taps and the runs' ends change it there.
     */
    fun open(script: String, args: String) = host.onMain {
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
     * The plugin page shows a page loading for [script]: a tap or a menu's entry with `page = "plugin"`
     * on its widget [widget] opened it ([open]); its run starts elsewhere.
     */
    fun loading(script: String, args: String, widget: String) {
        ready -= script
        navigation.openPluginPage(PluginPageState(script, args, page = null, busy = true, widget = widget))
        started(script)
    }

    /**
     * Back on the plugin page of [state]. The runs it waits for go on, but their page doesn't open
     * afterwards: you left it. With a page under it ([PluginPageState.under]), that page shows again
     * as it was, with no run; an old one with a refresh runs it once, as a page whose window comes
     * back does ([PageAge.due]). Else the page closes. Back on a page that is going out (one opened
     * over it is coming in) does nothing: the page on top has its own Back.
     */
    fun left(state: PluginPageState) {
        val top = navigation.pluginPage.value
        if (top != null && top.script == state.script && !PluginPageStack.onTop(top, state)) return
        waits.left(state.script)
        val below = top?.takeIf { it.script == state.script }?.let(PluginPageStack::pop)
        if (below == null) {
            navigation.closeScreen()
            return
        }
        navigation.pluginPage.value = below
        if (PageAge.due(below, System.currentTimeMillis())) below.page?.refreshTap?.let { tap(below, it) }
    }

    /**
     * A run of [script] with [args] that could open its page ended, with the page it showed as [json], or none.
     * [widget] is the id of the widget whose options the run had: the page's taps are for it too.
     * The page shows only while the plugin and its page are on: either may have been switched off
     * while it ran. [said] is what a run that showed no page wrote to the log ([PluginPages.said]):
     * the plugin's page shows it.
     */
    fun ended(script: String, args: String, json: String?, widget: String, said: List<String> = emptyList()) {
        val left = !waits.ended(script)
        val page = PageJson.decode(json)?.takeIf { host.pageOn(script) }
        val now = System.currentTimeMillis()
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
            said = said.isNotEmpty(),
        )
        when (action) {
            PageEnds.Action.NOTHING -> Unit
            // A page still loading shows what the run wrote in place of the loading mark, and stays.
            PageEnds.Action.FAIL -> if (own != null) navigation.pluginPage.value = own.copy(failure = said)
            PageEnds.Action.SAY -> host.say(said.first().substringBefore('\n'))
            // In its place among the plugin's pages: the pages under it stay.
            PageEnds.Action.CHANGE -> if (page != null) {
                ready -= script
                navigation.pluginPage.value =
                    PluginPageState(script, args, page, widget = widget, shownAt = now, under = own?.under.orEmpty())
            }

            PageEnds.Action.OPEN -> if (page != null) {
                ready -= script
                // Over home, with the plugin's pages that were under it.
                navigation.openPluginPage(PluginPageState(script, args, page, widget = widget, shownAt = now, under = own?.under.orEmpty()))
            }

            PageEnds.Action.LINE -> if (page != null) {
                val state = PluginPageState(script, args, page, widget = widget, shownAt = now, under = own?.under.orEmpty())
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

    /**
     * A tap on the page of [state]: a button, a card, a row or a menu's entry. A tap with nothing to do
     * does nothing, and so does one on a page that is going out ([PluginPageStack.onTop]): a page
     * opened over it is coming in, or Back took it.
     */
    fun tap(state: PluginPageState, tap: WidgetTap) {
        if (!PluginPageStack.onTop(navigation.pluginPage.value, state)) return
        val url = tap.url
        val args = tap.args ?: return run { if (url != null) host.openUrl(url) }
        val form = tap.form
        if (form != null) {
            host.openForm(
                FormRequest(
                    state.script, args, tap.label, form, tap.danger,
                    event = PluginPages.event(tap.label, state.widget), page = true, toPage = tap.toPage,
                )
            )
            return
        }
        if (tap.toPage) return opened(state, args, tap.label)
        // Quick taps count, as a card's do: a second one within the gate's 2 seconds waits and runs when
        // they are over (two quick taps on a counter's Add one add two), and a third is dropped. A tap
        // that waited still runs if its page went meanwhile (Back, a page opened over it): it does what
        // it does, but its page doesn't show where you are now.
        taps.runOrWait("page:${state.script}:$args") {
            val here = navigation.onPluginPage() && PluginPageStack.onTop(navigation.pluginPage.value, state)
            ready -= state.script
            started(state.script, shows = here)
            run(state.script, args, PluginPages.event(tap.label, state.widget))
        }
    }

    /**
     * What a web card's page on the page of [state] asked for after a tap in it: a run, or a link to open. The page's
     * own code wrote the link, so no run checked it: one opens only for a plugin that has the internet, as any other link
     * of a plugin's. One that is gone by now has none.
     */
    fun webTap(state: PluginPageState, tap: WidgetTap) {
        if (tap.url == null) return tap(state, tap)
        host.io {
            val online = scripts.byName(state.script)?.let { ScriptAccess.grants(it.code, it.access).allows(ScriptAccess.INTERNET) } == true
            host.onMain { if (online) tap(state, tap) else host.say("${state.script} has no internet access, so its links don't open") }
        }
    }

    /**
     * A tap with `page = "plugin"` and [args], labeled [label], on the page of [state], the one on top:
     * the run's page opens over it at once, loading ([PluginPageStack.push]), and the plugin runs with
     * them. The runs the page under waited for are dropped, as Back drops them: their page would take
     * the place of the one over it. A quick second tap lands on the page over it, so no gate holds it.
     */
    private fun opened(state: PluginPageState, args: String, label: String?) {
        if (over(state.script, args)) run(state.script, args, PluginPages.event(label, state.widget))
    }

    /**
     * Opens a page of [script] loading over its page on top, for a run with [args] that starts now,
     * and waits for that run ([opened], [formSaved]). False when the page on top isn't [script]'s:
     * nothing opens.
     */
    private fun over(script: String, args: String): Boolean {
        val top = navigation.pluginPage.value?.takeIf { it.script == script } ?: return false
        waits.left(script)
        ready -= script
        navigation.pluginPage.value = PluginPageStack.push(top, args)
        started(script)
        return true
    }

    /**
     * Try again on the page of [state], whose run ended without a page ([PluginPageState.failure]):
     * it loads again, and the plugin runs with the page's args, or its `@page` line's words without
     * any, as a tap on the page runs it (`event.name` "page", for the page's widget).
     */
    fun again(state: PluginPageState) {
        if (!taps.allow("page:${state.script}:again")) return
        ready -= state.script
        val shown = navigation.pluginPage.value
        if (shown != null && shown.script == state.script) navigation.pluginPage.value = shown.copy(failure = null)
        started(state.script)
        run(state.script, state.args, PluginPages.event(null, state.widget), pageLine = true)
    }

    /**
     * [request]'s form was saved, and its run is about to start. A form on a plugin's page: the page
     * waits for that run, as for a button's ([tap]), so Back drops it too. With `page = "plugin"`
     * ([FormRequest.toPage]) the run's page opens over the page the form was asked from, loading, as
     * a tap without a form opens it ([opened]); Back returns to that page.
     */
    fun formSaved(request: FormRequest) {
        if (request.event["name"] != PluginPages.EVENT) return
        host.onMain { if (!request.toPage || !over(request.script, request.args)) started(request.script) }
    }

    /**
     * [request]'s run didn't start: its plugin is gone or off. A page that waits for it stops: one a
     * page's form waits on, or one a card's form with `page = "plugin"` opened loading
     * ([FormRequest.toPage]). The sheet said why.
     */
    fun formNotRun(request: FormRequest) {
        if (request.event["name"] == PluginPages.EVENT || request.toPage) notRun(request.script, emptyList())
    }

    /**
     * A card's tap or menu entry with `page = "plugin"` opened [script]'s page loading ([loading]), but
     * its run can't start: the plugin is gone or off. The page stops waiting and says [why], as after
     * a page's own tap ([run]).
     */
    fun cardNotRun(script: String, why: String?) = notRun(script, listOfNotNull(why))

    /**
     * A run of [script] that may show its page starts: its page waits for it. After the longest a run
     * may take, a run whose end never came (its process died, say) is waited for no more ([expired]).
     * Without [shows], its page was left before it started: it is counted, but its page doesn't open.
     */
    private fun started(script: String, shows: Boolean = true) {
        waits.started(script, left = !shows)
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
     * no run any more, a page still loading says the run stopped, as after a run that showed none.
     */
    private fun expired(script: String) {
        if (waits.count(script) > 0) return
        val own = navigation.pluginPage.value?.takeIf { it.script == script && navigation.onPluginPage() }
        if (own != null && own.page == null && own.failure == null) {
            navigation.pluginPage.value = own.copy(failure = listOf(stoppedLine(script)))
        }
        mark(script)
    }

    /**
     * Runs [script] with [args], as a run that may open its page. With [pageLine] and no [args], it
     * runs with its `@page` line's words, as `gui <plugin>` does.
     */
    private fun run(script: String, args: String, event: Map<String, Any?>?, pageLine: Boolean = false) = host.io {
        var why: String? = null
        val s = PluginTaps.startable(scripts, logs, script) { why = it } ?: return@io notRun(script, listOfNotNull(why))
        val words = if (pageLine && args.isEmpty()) ScriptMeta.page(s.code).orEmpty() else args
        ScriptScheduler.runNow(context, s, FormRuns.words(words), event, page = true)
    }

    /** Nothing ran for [script], for the reason [said] gives: its page says so, as after a run that showed none. */
    private fun notRun(script: String, said: List<String>) = host.onMain { ended(script, "", null, widget = "", said = said) }

    companion object {
        /**
         * How long a page waits for a run at most: the longest a run may take, and time for it to
         * start. Then a run whose end never came is waited for no more ([PageWaits]).
         */
        const val RUN_LIMIT_MS = ScriptWorker.MAX_TIMEOUT_MS + 30_000

        /** The line of a page whose run ended after you left Kolahal: a tap opens it ([command]). */
        fun readyLine(title: String): String = "$title is ready\nTap to open it"

        /**
         * What a loading page of [script] says when the end of the run it waited for never came (its
         * process stopped): after [RUN_LIMIT_MS], in place of the loading mark.
         */
        fun stoppedLine(script: String): String = "$script stopped before its page was ready"

        /**
         * What a tap on the "is ready" line of [ready] runs: `gui mood`, the plugin's name alone, which
         * shows the kept page ([open]). The page's args are the plugin's own text, so they never go
         * into the command: `&&` or `|` in them would run commands of their own.
         */
        fun command(ready: PluginPageState): String = "gui ${ready.script}"
    }
}

/**
 * A plugin's pages over one another ([PluginPageState.under]). A tap with `page = "plugin"` on a page
 * opens the run's page over it, and Back returns to the page under it as it was. Every page of one
 * stack is the same plugin's, for the same widget. Pure.
 * - [MAX_DEPTH] pages at most: a page opened from the last takes its place.
 * - A page opened from home (a widget's tap, `gui <plugin>`, the "is ready" line) starts again, with
 *   nothing under it: Back there leaves.
 * - The pages' window keeps the stack across a restart ([kept], [savedTop], [saved], [restoredTop],
 *   [restored]).
 */
internal object PluginPageStack {
    /** How many of a plugin's pages may lie one over another: the first, and three opened from it. */
    const val MAX_DEPTH = 4

    /**
     * The most the pages kept across a restart take in the window's saved state, the page that shows
     * and those under it together ([saved]): as much as one page of [PageParser.MAX_BYTES] may take
     * there. Android hands a window's saved state over in a buffer of 1 MB that the whole app shares.
     */
    const val SAVED_BYTES = PageParser.MAX_BYTES * 2

    /** What [text] takes in a saved state, where a string is kept in two bytes a character. */
    private fun savedBytes(text: String): Int = text.length * 2

    /**
     * The page that a tap with `page = "plugin"` and [args] on [top] opens over it: loading, for the
     * same plugin and widget. [top] goes under it as it shows, waiting for no run. At [MAX_DEPTH] the
     * new page takes [top]'s place instead.
     */
    fun push(top: PluginPageState, args: String): PluginPageState {
        val kept = top.copy(busy = false, under = emptyList())
        val under = if (top.under.size >= MAX_DEPTH - 1) top.under else top.under + kept
        return PluginPageState(top.script, args, page = null, busy = true, widget = top.widget, under = under)
    }

    /** The page under [top], with the pages under it, as Back shows it; null when [top] is the first. */
    fun pop(top: PluginPageState): PluginPageState? =
        top.under.lastOrNull()?.copy(under = top.under.dropLast(1))

    /**
     * Whether the page of [state] is [top], the page that shows: the same plugin's, as deep. A page
     * going out (one opened over it coming in, or one Back took) is not.
     */
    fun onTop(top: PluginPageState?, state: PluginPageState): Boolean =
        top != null && top.script == state.script && top.under.size == state.under.size

    /**
     * What the pages' window keeps of [state] across a restart: [state] when it shows its cards; one
     * still loading gives way to the page under it, and with none under it nothing is kept.
     */
    fun kept(state: PluginPageState?): PluginPageState? = when {
        state == null -> null
        state.page != null -> state
        else -> pop(state)
    }

    /**
     * The page [state] shows as words, for the pages' window to keep: its plugin, its args, its page
     * ([PageJson]) and its widget ([PluginPageState.widget]), whose options its taps' runs have. Null
     * while it loads ([kept] gives the page to keep). When it was shown and the pages under it are
     * kept apart ([saved]).
     */
    fun savedTop(state: PluginPageState): Array<String>? {
        val page = state.page ?: return null
        return arrayOf(state.script, state.args, PageJson.encode(page), state.widget)
    }

    /**
     * The page that [savedTop] wrote as [words], shown at [shownAt], with nothing under it yet
     * ([restored]). Null when the words can't be read.
     */
    fun restoredTop(words: Array<String>?, shownAt: Long): PluginPageState? {
        if (words == null || words.size != 4) return null
        val page = PageJson.decode(words[2]) ?: return null
        return PluginPageState(words[0], words[1], page, widget = words[3], shownAt = shownAt)
    }

    /**
     * The pages under [state] as words, for the pages' window to keep: three for each page, its args,
     * its page ([PageJson]) and when it was shown, the first page first. The pages nearest [state]
     * are kept while they and [state]'s own page take [SAVED_BYTES] at most in the saved state: a
     * page farther down is left out, with those under it, and Back on the last one kept leaves.
     */
    fun saved(state: PluginPageState): ArrayList<String> {
        var bytes = state.page?.let { savedBytes(PageJson.encode(it)) } ?: 0
        val pages = ArrayList<List<String>>()
        for (under in state.under.asReversed()) {
            val page = under.page ?: break
            val json = PageJson.encode(page)
            bytes += savedBytes(json)
            if (bytes > SAVED_BYTES) break
            pages.add(listOf(under.args, json, under.shownAt.toString()))
        }
        return pages.asReversed().flatMapTo(ArrayList()) { it }
    }

    /**
     * [top] with the pages under it that [saved] wrote, for [top]'s plugin and widget. A page that
     * can't be read is left out.
     */
    fun restored(top: PluginPageState, saved: List<String>?): PluginPageState {
        val under = saved.orEmpty().chunked(3).mapNotNull { words ->
            if (words.size < 3) return@mapNotNull null
            val page = PageJson.decode(words[1]) ?: return@mapNotNull null
            PluginPageState(top.script, words[0], page, widget = top.widget, shownAt = words[2].toLongOrNull() ?: 0)
        }
        return top.copy(under = under.takeLast(MAX_DEPTH - 1))
    }
}

/** What the end of a run that could open its plugin's page does ([PluginPageRuns.ended]). Pure. */
internal object PageEnds {
    enum class Action {
        /** Nothing changes. */
        NOTHING,

        /**
         * The plugin's page, still loading, shows what the run wrote to the log in place of the
         * loading mark, with Try again: the run showed no page. It stays open.
         */
        FAIL,

        /** The plugin's page in front keeps its cards, and the pages' window says the first line the run wrote. */
        SAY,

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
     * - [said]: a run that showed no page wrote to the log.
     *
     * A page comes up by itself only over home. The run may end a minute after the tap: by then the
     * pages' window may show Settings or another plugin's page, and a page that slid in there would
     * take a tap meant for them. A run that showed none speaks only on its own page: a loading one,
     * wherever it is, or one with its cards in front.
     */
    fun decide(
        page: Boolean,
        left: Boolean,
        own: Boolean,
        loading: Boolean,
        waiting: Boolean,
        pagesInFront: Boolean,
        onScreen: Boolean,
        said: Boolean = false,
    ): Action = when {
        left -> Action.NOTHING
        !page -> when {
            own && loading -> if (waiting) Action.NOTHING else Action.FAIL
            own && pagesInFront && said -> Action.SAY
            else -> Action.NOTHING
        }

        own && pagesInFront -> Action.CHANGE
        onScreen && !pagesInFront -> Action.OPEN
        else -> Action.LINE
    }
}

/**
 * How old a plugin's page is, and when it runs its refresh by itself. Pure. Times are in
 * milliseconds on the wall clock, as a widget's ([WidgetAge]): a page's age outlives a restart.
 */
internal object PageAge {
    /**
     * True when the page [state] shows was shown more than its `staleAfter` ago at [now], an hour
     * without one, as a widget's content counts as old ([WidgetAge.old]): the page then says its age.
     * A page whose time isn't known ([PluginPageState.shownAt] 0) is never old.
     */
    fun old(state: PluginPageState, now: Long): Boolean {
        val page = state.page ?: return false
        return state.shownAt > 0 && WidgetAge.old(state.shownAt, page.staleAfter, now)
    }

    /**
     * True when the page [state] shows should run its refresh once by itself as it comes back to the
     * front at [now] (its window returns, or a page over it closes): it has a refresh, it is [old],
     * and no run it waits for is on. It shows as it was meanwhile, as an old widget does.
     */
    fun due(state: PluginPageState, now: Long): Boolean =
        state.page?.refresh != null && !state.busy && old(state, now)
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

    /**
     * A run of [script] that may show its page started. With [left], its page was left before it
     * started (a quick tap that waited): it counts as the others do, but its page doesn't open.
     */
    fun started(script: String, left: Boolean = false) {
        of(script).addLast(Run(now()).also { it.left = left })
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
     * wasn't counted (a widget's tap without `page = "plugin"`) takes the place of the oldest.
     */
    fun ended(script: String): Boolean = of(script).removeFirstOrNull()?.left != true
}
