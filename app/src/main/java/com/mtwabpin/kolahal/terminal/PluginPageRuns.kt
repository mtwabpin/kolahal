// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.os.SystemClock
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.script.PluginTaps
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptWorker
import com.mtwabpin.kolahal.web.WebData
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetTap
import java.util.UUID

/**
 * A plugin's page as its window shows it ([PluginWindows]): the plugin [script], the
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
 * first page. [turn]: how many times previous, next or a view has shown another page in this one's
 * place; any other run changes the page that shows, whatever its args. [opening]: a number of its own for each page that
 * opens, anew or over another: it starts at its top, and Back to it finds it as it was. [answered]: how many of the
 * runs it waited for have ended, also those that showed nothing. [setup]: the plugin has to be set up first, and the
 * page shows that in place of everything else ([PluginPageSetup]). Null otherwise. [id]: the plugin whose run showed [page],
 * which a name doesn't say for good: once it is deleted, another plugin may get its name ([WebData]). Null while the page loads.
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
    val turn: Int = 0,
    val opening: Int = 0,
    val answered: Int = 0,
    val setup: SetupShown? = null,
    val id: Long? = null,
)

/**
 * Plugin pages in the main process.
 * - Each plugin's page has a window of its own ([PluginWindows]): opening one leaves the others as they are.
 * - [open]: `gui <plugin>` and a widget's tap or menu entry with `page = "plugin"` open the page at
 *   once, loading, and run the plugin; the run fills it. Open already, its window comes to the front
 *   and starts again.
 * - [ended]: a run that could open a page ended ([PluginPages.ended]). A page it showed takes the
 *   place of the plugin's page on screen; else it opens while home is in front; else it is kept,
 *   and a line in the log shows it with a tap (`gui <plugin>`), as nothing comes up unasked. A run
 *   that showed none hands over what it wrote to the log: a page still loading shows that, with Try
 *   again; a page with its cards keeps them, and its window says the first line ([Host.say]).
 * - [tap]: a tap on the page's button, card or row with `args` runs the plugin again with them and
 *   `event.name` "page"; one with a form opens its sheet first, and one with a link opens it. The
 *   page's Refresh is such a tap ([PluginPage.refreshTap]); an old page runs it by itself ([PageAge.due]).
 *   A tap with `page = "plugin"` opens the run's page over this one, loading ([PluginPageStack]); with
 *   a form, once the form is saved ([formSaved]). A quick second tap waits and then runs, as a
 *   card's does ([TapGate.runOrWait]); one on previous, next or a view is dropped ([PageWaits.turning]).
 *   What a run started on a page that has been turned since shows is dropped too ([PageWaits.Run.gone]).
 * - A plugin that was never set up shows its setup first ([PluginPageSetup], [setUp], [cancelSetUp]); once that has ended
 *   well, its page opens as it would have.
 * - [again]: Try again on a page whose run ended without one runs that again.
 * - [left]: Back on the page: the page under it shows again as it was, or its window closes. The runs
 *   it waits for go on, and their page doesn't open. A page still loading when the longest a run
 *   may take is over says so ([RUN_LIMIT_MS]).
 * - [created], [closed]: the window reports itself, also one that Android builds again from its card in Recents.
 */
class PluginPageRuns(
    private val context: Context,
    private val taps: TapGate,
    private val windows: PluginWindows,
    private val host: Host,
) {
    /** What plugin pages need from the view model. */
    interface Host {
        fun io(block: suspend () -> Unit)

        /** Runs [block] on the main thread, where the pages' state changes. */
        fun onMain(block: () -> Unit)

        /** Runs [block] on the main thread after [ms] milliseconds. */
        fun later(ms: Long, block: () -> Unit)

        /** Brings [script]'s window up, on the page it has now ([PluginWindows.page]). */
        fun showWindow(script: String)

        /** Whether home is on screen, with nothing of Kolahal's in front of it. */
        fun overHome(): Boolean

        /** Whether [script] is there and on, and its page is switched on ([WidgetScript.pageOn]). */
        fun pageOn(script: String): Boolean
        fun openUrl(url: String)
        fun openForm(request: FormRequest)

        /**
         * Shows [text] in [script]'s window as notices show (a snackbar), without logging it: a
         * line that a run of its page already wrote to the log.
         */
        fun say(script: String, text: String)

        /** A page that may have a web card is about to load: what such a card needs starts now. */
        fun webSoon()
    }

    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    /** The runs the plugins' pages wait for. Back marks them, so that their pages don't open ([left]). */
    private val waits = PageWaits(RUN_LIMIT_MS) { SystemClock.elapsedRealtime() }

    /** The pages whose run ended while Kolahal wasn't in front, by plugin: the "is ready" line shows one ([open]). */
    private val ready = HashMap<String, PluginPageState>()

    private val setup = PluginPageSetup(context, host, ::page, ::change) { state ->
        change(state.copy(page = null, busy = true, failure = null, setup = null))
        first(state.script, state.args)
    }

    /** Set up, or Try again after a setup that failed, on the plugin page of [state]. */
    fun setUp(state: PluginPageState) = setup.start(state.script)

    /** Download, Try again or Try now in the bar of the plugin page of [state] that says where its next data is. */
    fun nextData(state: PluginPageState) = setup.next(state.script)

    /**
     * The next data of the plugin of [state] is in use now: its page shows it, by its own refresh. One without a refresh is loaded again
     * only when it was opened without args, as another run with those could do something once more. Any other page shows the data from the next tap on.
     */
    fun dataCame(state: PluginPageState) {
        val now = page(state.script) ?: return
        val shown = now.page ?: return
        if (now.busy) return
        host.io {
            val s = scripts.byName(now.script)?.takeIf { it.enabled } ?: return@io
            // Opened by its `@page` line, it has that line's words.
            val plain = now.args.isEmpty() || now.args == ScriptMeta.page(s.code).orEmpty()
            host.onMain {
                if (page(now.script) != now) return@onMain
                val refresh = shown.refreshTap
                if (refresh != null) tap(now, refresh) else if (now.under.isEmpty() && plain) again(now.copy(args = ""))
            }
        }
    }

    /** Cancel on the plugin page of [state] while its setup goes on. */
    fun cancelSetUp(state: PluginPageState) = setup.cancel(state.script)

    /** The page [script]'s window shows, or null while it is closed. */
    private fun page(script: String): PluginPageState? = windows.page(script).value

    /** The last [PluginPageState.opening] given. */
    private var openings = 0

    private fun nextOpening(): Int = ++openings

    /** [state] takes the place of the page its plugin's window shows. */
    private fun change(state: PluginPageState) {
        windows.page(state.script).value = state
    }

    /** Shows [state], with the pages under it, in its plugin's window, and brings the window up. */
    private fun show(state: PluginPageState) {
        windows.open(state)
        host.showWindow(state.script)
    }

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
            show(kept)
            return@onMain
        }
        show(PluginPageState(script, args, page = null, busy = true, opening = nextOpening()))
        first(script, args)
    }

    /** The first run of [script]'s page, loading, with [args], or with its `@page` line's words without any. */
    private fun first(script: String, args: String) {
        val id = newRun()
        started(script, id)
        run(script, args, event = null, id, pageLine = true)
    }

    /**
     * The plugin's window shows a page loading for [script]: a tap or a menu's entry with `page = "plugin"`
     * on its widget [widget] opened it ([open]); its run starts elsewhere, with [id] ([newRun]).
     */
    fun loading(script: String, args: String, widget: String, id: String) {
        ready -= script
        show(PluginPageState(script, args, page = null, busy = true, widget = widget, opening = nextOpening()))
        started(script, id)
        host.io { warm(scripts.byName(script)) }
    }

    /**
     * [s] is about to run for a page that is still loading. When it brings web files (`@web`), the page likely has a web
     * card, whose process then starts beside the run and not after it.
     */
    private fun warm(s: Script?) {
        if (s != null && s.enabled && ScriptMeta.web(s.code).isNotEmpty()) host.onMain { host.webSoon() }
    }

    /**
     * [script]'s window was built. Asked for here, its page is there already. Built by Android in a new process, from
     * its card in Recents, it shows the page it [kept]; one that kept none (it was still loading, say) runs the
     * plugin, as `gui <plugin>` does.
     */
    fun created(script: String, kept: PluginPageState?) {
        if (page(script) != null) return
        if (kept != null) {
            // The pages that open from now on have numbers of their own.
            openings = maxOf(openings, kept.opening, kept.under.maxOfOrNull { it.opening } ?: 0)
            return change(kept)
        }
        change(PluginPageState(script, "", page = null, busy = true, opening = nextOpening()))
        first(script, "")
    }

    /**
     * [script]'s window that opened as number [opening] is closed for good ([PluginWindows.closed]), by Back, from
     * Recents or as the last of its pages was left: the runs its page waits for don't open it again. Returns whether
     * it was the plugin's last window: the page wasn't opened again while this one closed.
     */
    fun closed(script: String, opening: Int): Boolean {
        if (!windows.closed(script, opening)) return false
        waits.left(script)
        ready -= script
        return true
    }

    /** [script]'s window came on screen: a page that waited in it to be shown ([ready]) is seen, and `gui <plugin>` runs the plugin again. */
    fun seen(script: String) {
        ready -= script
    }

    /**
     * Back on the plugin page of [state]. The runs it waits for go on, but their page doesn't open
     * afterwards: you left it. With a page under it ([PluginPageState.under]), that page shows again
     * as it was, with no run; one with a `back` runs that ([PluginPage.backTap]), and an old one with a refresh runs it once, as a
     * page whose window comes back does ([PageAge.due]). That run finds what a web card's page saved just before Back ([WebData.order]).
     * Without a page under it, it returns true: the window is to close. Back on a page that is going out (one opened over it is coming
     * in) does nothing: the page on top has its own Back.
     */
    fun left(state: PluginPageState): Boolean {
        val top = page(state.script)
        if (top != null && !PluginPageStack.onTop(top, state)) return false
        waits.left(state.script)
        val below = top?.let(PluginPageStack::pop) ?: return true
        change(below)
        val shown = below.page
        val tap = shown?.backTap ?: shown?.refreshTap?.takeIf { PageAge.due(below, System.currentTimeMillis()) } ?: return false
        // With no gate, as Back is no quick second tap.
        WebData.order.after(state.script, SAVED_MS) { if (PluginPageStack.onTop(page(state.script), below)) start(below, tap) }
        return false
    }

    /**
     * A run of [script] with [args] that could open its page ended, with the page it showed as [json], or none.
     * [widget] is the id of the widget whose options the run had: the page's taps are for it too.
     * The page shows only while the plugin and its page are on: either may have been switched off
     * while it ran. [said] is what a run that showed no page wrote to the log ([PluginPages.said]):
     * the plugin's page shows it. [id] is the one the run was started with ([newRun]), null for one that
     * no page waits for. [plugin] is the id of the plugin that ran ([PluginPageState.id]).
     */
    fun ended(
        script: String,
        args: String,
        json: String?,
        widget: String,
        said: List<String> = emptyList(),
        id: String? = null,
        plugin: Long? = null,
    ) {
        val run = waits.ended(script, id)
        val page = PageJson.decode(json)?.takeIf { host.pageOn(script) }
        val now = System.currentTimeMillis()
        // The page the plugin's window shows, on screen or behind another window.
        val own = page(script)
        val action = PageEnds.decide(
            page = page != null,
            left = run.left,
            gone = own?.page != null && run.gone(own.turn),
            own = own != null,
            loading = own?.page == null,
            waiting = waits.count(script) > 0,
            shows = windows.shows(script),
            overHome = host.overHome(),
            said = said.isNotEmpty(),
        )
        // In its place among the plugin's pages: the pages under it stay.
        fun shown(page: PluginPage) = PluginPageState(
            script, args, page, widget = widget, shownAt = now, under = own?.under.orEmpty(),
            turn = (own?.turn ?: 0) + if (run.turns) 1 else 0, opening = own?.opening ?: nextOpening(), answered = own?.answered ?: 0,
            id = plugin,
        )
        when (action) {
            PageEnds.Action.NOTHING -> Unit
            // A page still loading shows what the run wrote in place of the loading mark, and stays.
            PageEnds.Action.FAIL -> if (own != null) change(own.copy(failure = said))
            PageEnds.Action.SAY -> host.say(script, said.first().substringBefore('\n'))
            PageEnds.Action.CHANGE -> if (page != null) {
                ready -= script
                change(shown(page))
            }

            PageEnds.Action.OPEN -> if (page != null) {
                ready -= script
                // Over home, with the plugin's pages that were under it.
                show(shown(page))
            }

            PageEnds.Action.LINE -> if (page != null) {
                val state = shown(page)
                // Kept, so that the line's tap shows this page and runs nothing again. The plugin's
                // window behind another takes it as well, so that it isn't left loading.
                ready[script] = state
                if (own != null) change(state)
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
        page(script)?.let { change(it.copy(busy = waits.count(script) > 0, answered = it.answered + 1)) }
    }

    /**
     * A tap on the page of [state]: a button, a card, a row or a menu's entry. A tap with nothing to do
     * does nothing, and so does one on a page that is going out ([PluginPageStack.onTop]): a page
     * opened over it is coming in, or Back took it. But a counter's number ([PluginPage.countsWith]) is
     * sent a moment after its last tap, so it runs then too, and its page doesn't show.
     */
    fun tap(state: PluginPageState, tap: WidgetTap) {
        val onTop = PluginPageStack.onTop(page(state.script), state)
        if (!onTop && state.page?.countsWith(tap) != true) return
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
        if (tap.toPage && onTop) return opened(state, args, tap.label)
        // Previous, next and views say where to go: a second tap while the first one's run is on asks for
        // the same page. Run later, it would bring that page back over the one you went on to.
        if (state.page?.turnsWith(tap) == true) {
            if (!waits.turning(state.script, args)) start(state, tap, to = args)
            return
        }
        // Quick taps count, as a card's do: a second one within the gate's 2 seconds waits and runs when
        // they are over (two quick taps on a counter's Add one add two), and a third is dropped. A tap
        // that waited still runs if its page went meanwhile (Back, a page opened over it): it does what
        // it does, but its page doesn't show where you are now.
        taps.runOrWait("page:${state.script}:$args") { start(state, tap) }
    }

    /** Starts the run of [tap] on the page of [state], which waits for it if it still shows. [to]: as [started] takes it. */
    private fun start(state: PluginPageState, tap: WidgetTap, to: String? = null) {
        val here = PluginPageStack.onTop(page(state.script), state)
        ready -= state.script
        val id = newRun()
        started(state.script, id, shows = here, turn = state.turn, to = to)
        run(state.script, tap.args.orEmpty(), PluginPages.event(tap.label, state.widget), id)
    }

    /**
     * What a web card's page on the page of [state] asked for after a tap in it: a run, or a link to open. The page's
     * own code wrote the link, so no run checked it: one opens only for a plugin that has the internet, as any other link
     * of a plugin's. One that is gone by now has none.
     */
    fun webTap(state: PluginPageState, tap: WidgetTap) {
        if (tap.url == null) return tap(state, tap)
        host.io {
            val online = scripts.byName(state.script)?.let { it.grants.allows(ScriptAccess.INTERNET) } == true
            host.onMain { if (online) tap(state, tap) else host.say(state.script, "${state.script} has no internet access, so its links don't open") }
        }
    }

    /**
     * A tap with `page = "plugin"` and [args], labeled [label], on the page of [state], the one on top:
     * the run's page opens over it at once, loading ([PluginPageStack.push]), and the plugin runs with
     * them. The runs the page under waited for are dropped, as Back drops them: their page would take
     * the place of the one over it. A quick second tap lands on the page over it, so no gate holds it.
     */
    private fun opened(state: PluginPageState, args: String, label: String?) {
        val id = newRun()
        if (over(state.script, args, id)) run(state.script, args, PluginPages.event(label, state.widget), id)
    }

    /**
     * Opens a page of [script] loading over its page on top, for a run with [args] that starts now,
     * and waits for that run, [id] ([opened], [formSaved]). False when [script]'s window is closed: nothing opens.
     */
    private fun over(script: String, args: String, id: String): Boolean {
        val top = page(script) ?: return false
        waits.left(script)
        ready -= script
        change(PluginPageStack.push(top, args, nextOpening()))
        started(script, id)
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
        page(state.script)?.let { change(it.copy(failure = null)) }
        val id = newRun()
        started(state.script, id)
        run(state.script, state.args, PluginPages.event(null, state.widget), id, pageLine = true)
    }

    /**
     * [request]'s form was saved, and its run is about to start, with [id] ([newRun]). A form on a plugin's page: the page
     * waits for that run, as for a button's ([tap]), so Back drops it too. With `page = "plugin"`
     * ([FormRequest.toPage]) the run's page opens over the page the form was asked from, loading, as
     * a tap without a form opens it ([opened]); Back returns to that page.
     */
    fun formSaved(request: FormRequest, id: String) {
        if (!request.onPage) return
        host.onMain {
            if (!request.toPage || !over(request.script, request.args, id)) started(request.script, id)
            else host.io { warm(scripts.byName(request.script)) }
        }
    }

    /**
     * [request]'s run, [id], didn't start: its plugin is gone or off, or can't be read. A page that waits for it stops: one a
     * page's form waits on, or one a card's form with `page = "plugin"` opened loading
     * ([FormRequest.toPage]). The sheet said why.
     */
    fun formNotRun(request: FormRequest, id: String) {
        if (request.onPage || request.toPage) notRun(request.script, emptyList(), id)
    }

    /**
     * A card's tap or menu entry with `page = "plugin"` opened [script]'s page loading ([loading]), but
     * its run, [id], can't start: the plugin is gone or off. The page stops waiting and says [why], as after
     * a page's own tap ([run]).
     */
    fun cardNotRun(script: String, why: String?, id: String) = notRun(script, listOfNotNull(why), id)

    /**
     * A run of [script] that may show its page starts: its page waits for it. After the longest a run
     * may take, a run whose end never came (its process died, say) is waited for no more ([expired]).
     * Without [shows], its page was left before it started, and doesn't open.
     * [turn] is that of the page it started on, the one that shows without it; [to]: the args of a tap
     * on previous, next or a view. [id]: what its end is known by ([newRun]).
     */
    private fun started(script: String, id: String, shows: Boolean = true, turn: Int? = null, to: String? = null) {
        val on = turn ?: page(script)?.turn ?: 0
        waits.started(script, left = !shows, turn = on, to = to, id = id)
        mark(script)
        host.later(RUN_LIMIT_MS) { expired(script) }
    }

    /** [script]'s open page shows a run going on ([PluginPageState.busy]) while it waits for one. */
    private fun mark(script: String) {
        val state = page(script) ?: return
        val busy = waits.count(script) > 0
        if (state.busy != busy) change(state.copy(busy = busy))
    }

    /**
     * The longest a run may take has passed since a run of [script] started. When the page waits for
     * no run any more, a page still loading says the run stopped, as after a run that showed none.
     */
    private fun expired(script: String) {
        if (waits.count(script) > 0) return
        val own = page(script)
        if (own != null && own.page == null && own.failure == null && own.setup == null) change(own.copy(failure = listOf(stoppedLine(script))))
        mark(script)
    }

    /**
     * Runs [script] with [args], as a run that may open its page. With [pageLine] and no [args], it
     * runs with its `@page` line's words, as `gui <plugin>` does. Its end comes with [id].
     */
    private fun run(script: String, args: String, event: Map<String, Any?>?, id: String, pageLine: Boolean = false) {
        val loads = page(script)?.page == null
        host.io {
            val first = scripts.byName(script)?.takeIf { it.enabled && scripts.notSetUp(it) }
            if (first != null) return@io host.onMain {
                // No run comes: the page waits for the setup.
                waits.ended(script, id)
                setup.begin(first)
            }
            var why: String? = null
            val s = PluginTaps.startable(scripts, logs, script) { why = it } ?: return@io notRun(script, listOfNotNull(why), id)
            if (loads) warm(s)
            val words = if (pageLine && args.isEmpty()) ScriptMeta.page(s.code).orEmpty() else args
            ScriptScheduler.runNow(context, s, FormRuns.words(words), event, page = true, pageRun = id)
        }
    }

    /** Nothing ran for [script], for the reason [said] gives: its page says so, as after a run that showed none. */
    private fun notRun(script: String, said: List<String>, id: String) =
        host.onMain { ended(script, "", null, widget = "", said = said, id = id) }

    companion object {
        /**
         * How long a page waits for a run at most: the longest a run may take, and time for it to
         * start. Then a run whose end never came is waited for no more ([PageWaits]).
         */
        const val RUN_LIMIT_MS = ScriptWorker.MAX_TIMEOUT_MS + 30_000

        /** How long the run of Back waits at most for what the plugin's web cards are saving. */
        private const val SAVED_MS = 1_000L

        /**
         * An id for a run that a page waits for, also one a card or a form starts. It is never used again, also after
         * a restart, when a run from before may still end.
         */
        fun newRun(): String = UUID.randomUUID().toString()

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
 * - The plugin's window keeps the stack across a restart ([kept], [savedTop], [saved], [restoredTop],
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
     * new page takes [top]'s place instead. [opening]: the new page's number ([PluginPageState.opening]).
     */
    fun push(top: PluginPageState, args: String, opening: Int = 0): PluginPageState {
        val kept = top.copy(busy = false, under = emptyList())
        val under = if (top.under.size >= MAX_DEPTH - 1) top.under else top.under + kept
        return PluginPageState(top.script, args, page = null, busy = true, widget = top.widget, under = under, opening = opening)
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
     * What the plugin's window keeps of [state] across a restart: [state] when it shows its cards; one
     * still loading gives way to the page under it, and with none under it nothing is kept.
     */
    fun kept(state: PluginPageState?): PluginPageState? = when {
        state == null -> null
        state.page != null -> state
        else -> pop(state)
    }

    /**
     * The page [state] shows as words, for its window to keep: its plugin, its args, its page
     * ([PageJson]), its widget ([PluginPageState.widget]), whose options its taps' runs have, its number
     * ([PluginPageState.opening]) and its plugin's id. Null while it loads ([kept] gives the page to keep).
     * When it was shown and the pages under it are kept apart ([saved]).
     */
    fun savedTop(state: PluginPageState): Array<String>? {
        val page = state.page ?: return null
        return arrayOf(state.script, state.args, PageJson.encode(page), state.widget, state.opening.toString(), state.id?.toString().orEmpty())
    }

    /**
     * The page that [savedTop] wrote as [words], shown at [shownAt], with nothing under it yet
     * ([restored]). Null when the words can't be read.
     */
    fun restoredTop(words: Array<String>?, shownAt: Long): PluginPageState? {
        if (words == null || words.size != 6) return null
        val page = PageJson.decode(words[2]) ?: return null
        return PluginPageState(
            words[0], words[1], page, widget = words[3], shownAt = shownAt, opening = words[4].toIntOrNull() ?: 0, id = words[5].toLongOrNull(),
        )
    }

    /**
     * The pages under [state] as words, for its window to keep: four for each page, its args,
     * its page ([PageJson]), when it was shown and its number, the first page first. The pages nearest [state]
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
            pages.add(listOf(under.args, json, under.shownAt.toString(), under.opening.toString()))
        }
        return pages.asReversed().flatMapTo(ArrayList()) { it }
    }

    /**
     * [top] with the pages under it that [saved] wrote, for [top]'s plugin and widget. A page that
     * can't be read is left out.
     */
    fun restored(top: PluginPageState, saved: List<String>?): PluginPageState {
        val under = saved.orEmpty().chunked(4).mapNotNull { words ->
            if (words.size < 4) return@mapNotNull null
            val page = PageJson.decode(words[1]) ?: return@mapNotNull null
            PluginPageState(
                top.script, words[0], page, widget = top.widget, shownAt = words[2].toLongOrNull() ?: 0, opening = words[3].toIntOrNull() ?: 0, id = top.id,
            )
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

        /** The plugin's page on screen keeps its cards, and its window says the first line the run wrote. */
        SAY,

        /** The plugin's window is on screen, and the new page takes its page's place. */
        CHANGE,

        /** The page comes up in the plugin's window, over home. */
        OPEN,

        /** The page is kept, and a line in the log says it is ready: nothing comes up unasked. */
        LINE,
    }

    /**
     * - [page]: the run showed a page, and the plugin and its page are still on.
     * - [left]: the plugin's page was left (Back) while the run was on: its page doesn't open.
     * - [gone]: the page the run started on was turned since ([PageWaits.Run.gone]): what it shows would
     *   bring that page back. One that showed none still says what it wrote.
     * - [own]: the plugin's window is open, on screen or behind another; [loading]: its page still
     *   waits for its first run.
     * - [waiting]: the plugin's page still waits for another run.
     * - [shows]: the plugin's window is on screen, alone or beside another one ([PluginWindows.shows]). One
     *   behind home is not: a Home press leaves it there.
     * - [overHome]: home is on screen and in front.
     * - [said]: a run that showed no page wrote to the log.
     *
     * A page comes up by itself only over home. The run may end a minute after the tap: by then
     * Settings or another plugin's page may be in front, and a page that came up there would
     * take a tap meant for them. A run that showed none speaks only on its own page: a loading one,
     * wherever it is, or one with its cards on screen.
     */
    fun decide(
        page: Boolean,
        left: Boolean,
        own: Boolean,
        loading: Boolean,
        waiting: Boolean,
        shows: Boolean,
        overHome: Boolean,
        said: Boolean = false,
        gone: Boolean = false,
    ): Action = when {
        left || (gone && page) -> Action.NOTHING
        !page -> when {
            own && loading -> if (waiting) Action.NOTHING else Action.FAIL
            own && shows && said -> Action.SAY
            else -> Action.NOTHING
        }

        own && shows -> Action.CHANGE
        overHome -> Action.OPEN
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
    /**
     * A run: when it started ([at]), and whether its page was [left] since. [turn]: the
     * [PluginPageState.turn] of the page it started on, null when that isn't known. [to]: the args of
     * the previous, next or view it was a tap on. [id]: what its end is known by ([PluginPageRuns.newRun]).
     */
    class Run(val at: Long, val turn: Int?, val to: String?, var left: Boolean, val id: String? = null) {
        /** Another run to the same place, asked for right before or after this one, has ended: that one turned the page. */
        var repeat = false

        /** Whether the page it shows is another one than the page it started on. */
        val turns: Boolean get() = to != null && !repeat

        /** Whether the page it started on was turned since: the page that shows has [turn] now. */
        fun gone(turn: Int): Boolean = !turns && this.turn != null && this.turn != turn
    }

    private val runs = HashMap<String, ArrayDeque<Run>>()

    /** [script]'s runs that are on, oldest first. */
    private fun of(script: String): ArrayDeque<Run> {
        val t = now()
        return runs.getOrPut(script) { ArrayDeque() }.apply { removeAll { t - it.at >= limitMs } }
    }

    /**
     * A run of [script] that may show its page started. With [left], its page was left before it
     * started (a quick tap that waited): its page doesn't open.
     * [turn], [to] and [id] as in [Run].
     */
    fun started(script: String, left: Boolean = false, turn: Int = 0, to: String? = null, id: String? = null) {
        of(script).addLast(Run(now(), turn, to, left, id))
    }

    /** [script]'s newest run to a previous, a next or a view that is on. */
    private fun lastTurn(script: String): Run? = of(script).lastOrNull { it.to != null && !it.left }

    /**
     * Whether [script]'s page is on its way to [to] already, so that another tap there does nothing. A run
     * that hasn't answered in [TURN_MS] may have died: then a tap runs again.
     */
    fun turning(script: String, to: String): Boolean =
        lastTurn(script)?.let { it.to == to && now() - it.at < TURN_MS } == true

    /**
     * How many of [script]'s runs that are on may still open or change its page: not those whose page was left.
     * One of them may have died with its process, and the page opened since doesn't wait for it.
     */
    fun count(script: String): Int = of(script).count { !it.left }

    /** [script]'s page was left: none of the runs that are on may open it. */
    fun left(script: String) {
        for (run in of(script)) run.left = true
    }

    /**
     * A run of [script] ended: which one.
     * - One with an [id] is that run, whatever order the ends come in: the end of a counter's run must not
     *   stand for the next page's. A run that never ends keeps its own place, and no other's.
     * - One without ends in the order it started, among those without. One that wasn't counted (a widget's tap
     *   without `page = "plugin"`) takes the place of the oldest of them.
     * - One that isn't on here is a run of its own.
     */
    fun ended(script: String, id: String? = null): Run {
        val on = of(script)
        val run = on.firstOrNull { it.id == id } ?: return Run(now(), turn = null, to = null, left = false)
        if (run.turns && !run.left) {
            // A second tap on next, once the first took too long: whichever ends first turns the page.
            val ways = on.filter { it.to != null && !it.left }
            val i = ways.indexOf(run)
            val same = ways.take(i).takeLastWhile { it.to == run.to } + ways.drop(i + 1).takeWhile { it.to == run.to }
            for (other in same) other.repeat = true
        }
        on.remove(run)
        return run
    }

    companion object {
        /** How long a previous, a next or a view waits for its page before a second tap runs it again, in milliseconds. */
        const val TURN_MS = 10_000L
    }
}
