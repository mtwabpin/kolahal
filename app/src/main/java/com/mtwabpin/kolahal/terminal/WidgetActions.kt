// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import com.mtwabpin.kolahal.control.LastPlayer
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.PluginTaps
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.commands.reason
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.flow.StateFlow

/**
 * A script as the widget screens see it: the cards, and the picker's rows. It is read from the
 * script's code off the main thread ([WidgetScriptReader]), so nothing reads code while it is drawn.
 * - [title]: its `@title`, or null.
 * - [enabled]: the script is on.
 * - [widget]: its `@widget` line, or null when it has none.
 * - [hasOptions]: its code has an `@option` line. Then each of its widgets has options to set.
 * - [online]: it has a [widget] and its code goes online ([ScriptMeta.goesOnline]), so its runs wait for a
 *   network. A card whose first run is late says so while the phone is offline. False without a widget: no
 *   card asks then, and the first cards don't wait for the search of its code.
 * - [widgetOn], [pageOn]: its widget and its page are on ([com.mtwabpin.kolahal.script.PluginParts]).
 */
data class WidgetScript(
    val name: String,
    val title: String?,
    val enabled: Boolean,
    val widget: ScriptMeta.Widget?,
    val hasOptions: Boolean = false,
    val online: Boolean = false,
    val widgetOn: Boolean = true,
    val pageOn: Boolean = true,
    /** It has to be set up before anything of it runs ([com.mtwabpin.kolahal.script.PluginSetups.blocked]). */
    val notSetUp: Boolean = false,
)

/**
 * Makes [WidgetScript]s from the script list. The list changes at every run of a script, but code
 * changes rarely: each script's details are read once per code ([ScriptMeta.parse]). One thread at a
 * time uses it.
 */
internal class WidgetScriptReader {
    private var known: Map<String, WidgetScript> = emptyMap()

    /** [scripts] by name. A script that did not change keeps the object it had, so an equal list gives the same map's objects. [notSetUp]: whether one has to be set up first. */
    fun read(scripts: List<Script>, notSetUp: (Script) -> Boolean = { false }): Map<String, WidgetScript> = scripts.associate { s ->
        val p = s.parsed
        val fresh =
            WidgetScript(
                s.name, p.title, s.enabled, p.widget, hasOptions = p.options.isNotEmpty(),
                online = p.widget != null && p.goesOnline,
                widgetOn = s.widgetOn,
                pageOn = s.pageOn,
                notSetUp = notSetUp(s),
            )
        s.name to (known[s.name]?.takeIf { it == fresh } ?: fresh)
    }.also { known = it }
}

/**
 * What a card reads from the view model, so that no card reads the database for it.
 * - [scripts]: each script as the widget screens see it, by name. Null until the scripts are read.
 *   After that, a name that is not in it has no script.
 * - [own]: Kolahal's own data, for the built-in widgets ([OwnFeed]). Null for a feed made without it, in a test.
 */
class WidgetFeed(val scripts: StateFlow<Map<String, WidgetScript>?>, val own: OwnFeed? = null)

/**
 * What a card on the widgets page can ask for. The card calls these, and the view model answers with
 * [WidgetActions]. A card with no actions (the Widgets screen, while arranging) takes no taps.
 */
interface WidgetCardActions {
    /**
     * Runs the script of the widget [widget] again, quietly, to fill that one widget. [widget] is
     * the widget's key ([WidgetRef.key]): `weather`, or `weather#2` for a script's further widget.
     * The page asks for this, so the run is not the user's.
     */
    fun refresh(widget: String)

    /**
     * A tap on the card of the widget [widget] (its key, as for [refresh]), or on one of its rows.
     * A [tap] with no arguments and no link means "refresh".
     */
    fun tap(widget: String, tap: WidgetTap)

    /** The runs that taps on the cards started and that go on ([TapRuns]): a button shows its own. Null: none is shown. */
    val going: StateFlow<Map<TapRuns.Item, TapRuns.Going>>? get() = null

    /** A tap on the Battery and network card: opens Android's battery screen, as the header's battery does. */
    fun openBattery()

    /**
     * A tap on a card whose script can't fill it as it is: the script is switched off, or has lost
     * its `@widget` line. Opens the Scripts screen, where it is switched on or edited.
     */
    fun openScripts()

    /** A tap on a card whose plugin, [script], isn't set up yet: opens its page, which sets it up. */
    fun setUp(script: String) = openScripts()

    /** A long-press on a card: opens the screen to arrange widgets. */
    fun longPress()

    /**
     * A long-press on a part of the widget [widget] (its key, as for [refresh]) that has a menu: a
     * row, an event, or the card itself ([CardMenu]). Opens the menu, with Arrange widgets last.
     * Where no menu can show, it does what [longPress] does.
     */
    fun menu(widget: String, menu: CardMenu) = longPress()

    /**
     * A tap inside the card of the built-in widget [id] (`todos`, `media`). [what] is one of that
     * widget's few words ([OwnTaps]): `open`, `done #12`, `next`. Other words do nothing. A command
     * is never among them.
     */
    fun own(id: String, what: String) {}

    /**
     * The card of the built-in widget [id] came into view. What can be old is read again: the
     * calendar, at most once in a minute, and a list that something wrote past its store.
     */
    fun ownShown(id: String) {}
}

/**
 * A menu that a long-press opens: a card's ([com.mtwabpin.kolahal.widgets.WidgetBase.menu]), a
 * row's or an event's. [title] and [detail] are the words of what was pressed, shown on top: a
 * row's title and detail, an event's title and place, or the card's title. [entries] are its
 * actions, each with a label; a tap on one is a tap on the widget ([WidgetCardActions.tap]), so one
 * with a form opens its sheet. Arrange widgets comes after them.
 */
data class CardMenu(val title: String, val detail: String?, val entries: List<WidgetTap>)

/**
 * Which widgets are old, and so worth one quiet run when the page shows them. Pure, like
 * [PinnedTurns]. All times are in milliseconds, on the wall clock.
 */
internal object WidgetAge {
    /** How long content counts as current when its description has no `staleAfter`: one hour. */
    const val DEFAULT_STALE_S = 3600

    /** The last time anything happened to the widget: its content was set, or a run was tried. 0 means never. */
    fun last(setAt: Long, triedAt: Long): Long = maxOf(setAt, triedAt)

    private fun limit(staleAfter: Int?): Long =
        (staleAfter ?: DEFAULT_STALE_S).coerceAtLeast(1) * 1000L

    /** True when content set at [setAt] is older than [staleAfter] seconds at [now]. The card then says its age. */
    fun old(setAt: Long, staleAfter: Int?, now: Long): Boolean = now - setAt >= limit(staleAfter)

    /**
     * True when the card says the age of content set at [setAt] ("3 min ago"). That is when it is
     * [old], except for switches ([toggles]): they count as old after a minute, so the page asks for a
     * run each visit, but they say their age only after an hour. Else the line would come and go
     * on most visits, until the run lands a moment later.
     */
    fun saysAge(setAt: Long, staleAfter: Int?, toggles: Boolean, now: Long): Boolean =
        old(
            setAt,
            if (toggles) maxOf(staleAfter ?: DEFAULT_STALE_S, DEFAULT_STALE_S) else staleAfter,
            now
        )

    /**
     * True when the page should ask for one run at [now].
     * - A widget that nothing has filled or tried yet is due at once.
     * - After that, the last content or the last try must be [staleAfter] seconds old. So a run that
     *   failed, or that showed nothing, is not asked for again and again.
     * - A time in the future (the clock was set back) counts as old.
     * - Content from code that was replaced since ([outdated], an update) is due at once, whatever its age.
     */
    fun due(setAt: Long, triedAt: Long, staleAfter: Int?, now: Long, outdated: Boolean = false): Boolean {
        if (outdated) return true
        val age = now - last(setAt, triedAt)
        return age < 0 || age >= limit(staleAfter)
    }
}

/**
 * Taps and refresh requests from the cards Kolahal draws on the widgets page. The view model holds
 * one as `widgetActions`.
 * - A refresh is a quiet run with the event "widget", for one widget. It is never two at once for one widget,
 *   and one script's runs go one after another.
 * - A tap with arguments runs the same script again, as a button under a log line does. It counts
 *   as a run the user started.
 * - A tap with a form ([WidgetTap.form]) opens the form's sheet instead ([Host.openForm]). The
 *   script runs on Save, with the values, and the sheet can't be saved twice, so the 2-second gate
 *   doesn't hold it.
 * - A tap with a link opens it, as a link in a log line does.
 * - A tap on the Battery and network card opens Android's battery screen.
 * - A tap inside a built-in card ([own]) does one of the few things in [OwnTaps]. None of them runs a script.
 *
 * [taps]: one item starts at most one run in 2 seconds. The header and the log's buttons share this gate.
 * A widget's button keeps one quick second tap waiting and runs it when the 2 seconds are over
 * ([TapGate.runOrWait]), so two quick taps on a counter's + add two.
 * [going]: the runs that taps started, each until its work has ended, however it ends, and for
 * [PluginPageRuns.RUN_LIMIT_MS] at most.
 * [ownData]: Kolahal's own data, which the built-in cards show and their taps change.
 */
class WidgetActions internal constructor(
    private val context: Context,
    private val taps: TapGate,
    private val ownData: OwnData,
    private val host: Host,
) : WidgetCardActions {
    /** What these actions need from the view model. */
    interface Host {
        fun io(block: suspend () -> Unit)

        /** Opens a web link. Anything else is ignored. */
        fun openUrl(url: String)
        fun openScreen(screen: Screen)

        /** Opens the page of the plugin [script], as `gui <plugin>` does. */
        fun openPluginPage(script: String)

        /** Opens [window] beside home, as `gui todo` does: the Todos and Notes cards' tap. */
        fun openWindow(window: GuiWindow)

        /** Opens the Todo window on todo [id]'s page, as `gui todo #<id>` does: a tap on a todo's words on the Todos card. */
        fun openTodo(id: Long)

        /** Opens the Reminders window on reminder [id]'s Edit, as a tap on its row there does: a tap on a reminder on the Agenda card. */
        fun openReminder(id: Long)

        /** Turns home to the log page. */
        fun showLog()

        /**
         * Runs [command] as if you had typed it and pressed Enter, as a gesture runs the command you
         * set for it, and turns home to the log. So it may be a sensitive command. Only for a command
         * that you chose yourself (a Shortcuts button).
         */
        fun runTyped(command: String)

        /** Opens the Notes window on a new note, as its New note does: the Notes card's +. Home stays on the widgets page. */
        fun openNewNote()

        /**
         * Opens [window] (Todo or Reminders) with its composer ready to type, the keyboard up: an empty
         * card's Add todo or Add reminder. Home stays on the widgets page. Without it, the window as it was.
         */
        fun openComposer(window: GuiWindow) = openWindow(window)

        /** Asks Android for the calendar permission, as `allow calendar` does. */
        fun requestCalendar()

        /** Asks whether to open Android's Notification access screen, as `allow read-notifications` does. */
        fun requestNotificationAccess()

        /** Opens the sheet of [request]'s form over home. Nothing runs until it is saved. */
        fun openForm(request: FormRequest)

        /**
         * Opens [script]'s page in its window, loading, for a tap or a menu's entry with
         * `page = "plugin"` on the widget [widget] ([WidgetRef.id]); the run with [args] fills it, and the page's taps are for that
         * widget too. Nothing opens while the plugin's page is switched off ([WidgetScript.pageOn]):
         * the run then writes to the log. Returns whether the page opened.
         * Nothing runs here: the tap starts the run, with the id [run] ([PluginPageRuns.newRun]).
         */
        fun showPluginPageLoading(script: String, args: String, widget: String, run: String): Boolean

        /** The run [run] for a page [showPluginPageLoading] opened can't start, for the reason [why]: the page stops waiting. */
        fun pluginPageNotRun(script: String, why: String?, run: String)
    }

    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    private val runs = TapRuns()
    override val going: StateFlow<Map<TapRuns.Item, TapRuns.Going>> get() = runs.going

    override fun refresh(widget: String) {
        val ref = WidgetRef.parse(widget) ?: return
        host.io {
            // Without its `@widget` line a run stores nothing for the card, so there is nothing to run for.
            scripts.byName(ref.script)?.takeIf { it.enabled && ScriptMeta.widget(it.code) != null }
                ?.let { ScriptScheduler.refreshWidget(context, it, ref.id) }
        }
    }

    override fun tap(widget: String, tap: WidgetTap) {
        val ref = WidgetRef.parse(widget) ?: return
        val script = ref.script
        val url = tap.url
        val args = tap.args
        val form = tap.form
        when {
            url != null -> host.openUrl(url)
            // The values come first: the run starts on Save, with the same event a tap gives.
            args != null && form != null -> host.openForm(
                FormRequest(
                    script, args, tap.label, form, tap.danger, widget, event(tap.label, ref.id), page = true,
                    toPage = tap.toPage, toLog = tap.toLog,
                )
            )

            args != null -> {
                // The gate is by widget: the same button on two widgets of one script starts a run for each.
                // A quick second tap waits for the first one's 2 seconds, then runs: it is meant (a counter's +).
                // The log shows at the tap itself: a tap that waits must not turn home after you left the page.
                // The plugin's page opens at once, loading; the run fills it. Where no page can open, the
                // run writes to the log, so home turns to it, as for `page = "log"`.
                // A third quick tap is dropped, so it opens no page: the page would wait for a run that never comes.
                val item = "widget:$widget:$args"
                var opened = false
                // The page knows its run by this: the end of another one, or of none (its process died), isn't its.
                val pageRun = PluginPageRuns.newRun()
                if (turnsToLog(tap) { !taps.takes(item) || host.showPluginPageLoading(script, args, ref.id, pageRun).also { opened = it } }) host.showLog()
                taps.runOrWait(item) {
                    val button = TapRuns.Item(widget, tap).takeIf { TapRuns.shows(tap) }
                    if (button != null) runs.started(button)
                    host.io {
                        try {
                            var why: String? = null
                            val s = PluginTaps.startable(scripts, logs, script) { why = it }
                                ?: return@io run { if (opened) host.pluginPageNotRun(script, why, pageRun) }
                            val work = ScriptScheduler.runNow(
                                context,
                                s,
                                FormRuns.words(args),
                                event(tap.label, ref.id),
                                // The widgets page is GUI in both styles, so its taps may open the plugin's page.
                                page = true,
                                pageRun = pageRun,
                            )
                            // The wait suspends, so it holds up nothing else that asks for the queue.
                            if (button != null) ScriptScheduler.waitForEnd(context, work, PluginPageRuns.RUN_LIMIT_MS)
                        } finally {
                            if (button != null) runs.ended(button)
                        }
                    }
                }
            }
            // No action on the card: a tap refreshes it.
            else -> if (taps.allow("widget:$widget")) refresh(widget)
        }
    }

    /**
     * [request]'s form from a card was saved, and its run is about to start, with the id [run]: with `page = "log"` home
     * turns to the log, and with `page = "plugin"` the plugin's page opens, loading, as the same tap
     * without a form does at once ([formTurnsToLog]). A form from a page or a log line does nothing here.
     */
    fun formSaved(request: FormRequest, run: String) {
        val ref = WidgetRef.parse(request.widget) ?: return
        if (formTurnsToLog(request) { host.showPluginPageLoading(request.script, request.args, ref.id, run) }) host.showLog()
    }

    // Some phones have no such screen. Then the log says so, as for any screen that can't open.
    override fun openBattery() = start(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))

    /** Opens [intent] in its own task. When nothing can open it, the log says so. */
    private fun start(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { host.io { logs.add(LogKind.ERROR, "Can't open it\n${it.reason()}") } }
    }

    override fun openScripts() = host.openScreen(Screen.SCRIPTS)

    override fun setUp(script: String) = host.openPluginPage(script)

    override fun longPress() = host.openScreen(Screen.WIDGETS)

    override fun own(id: String, what: String) {
        when (val tap = OwnTaps.parse(id, what) ?: return) {
            // A checkbox and a media button answer every tap: no 2-second gate. Neither prints a line.
            is OwnTap.SetTodo -> ownData.setTodo(tap.id, tap.done)
            is OwnTap.Media -> ownData.media(tap.action)
            is OwnTap.Seek -> ownData.seek(tap.ms)
            // When Android can't hand Play to the last player, its app opens instead, where it can be played.
            OwnTap.Resume -> ownData.resume(::openPlayer)
            // A command prints in the log, so quick taps on one item run it once, as for a header item.
            is OwnTap.OpenWindow -> if (taps.allow("own:$id:$what")) host.openWindow(tap.window)
            is OwnTap.OpenTodo -> if (taps.allow("own:$id:$what")) host.openTodo(tap.id)
            is OwnTap.OpenReminder -> if (taps.allow("own:$id:$what")) host.openReminder(tap.id)
            OwnTap.NewNote -> if (taps.allow("own:$id:$what")) host.openNewNote()
            is OwnTap.Compose -> if (taps.allow("own:$id:$what")) host.openComposer(tap.window)
            is OwnTap.RunShortcut -> {
                // The command is looked up now, in your list: the card's description never holds it.
                val shortcut = ownData.shortcut(tap.index) ?: return
                if (taps.allow("own:$id:$what")) host.runTyped(shortcut.command)
            }

            OwnTap.EditShortcuts -> {
                // The Widgets screen is where the list is changed. It opens with the editor.
                ownData.askShortcutsEditor()
                host.openScreen(Screen.WIDGETS)
            }

            OwnTap.OpenPlayer -> openPlayer(ownData.player ?: return)
            OwnTap.AllowNotifications -> host.requestNotificationAccess()
            OwnTap.AllowCalendar -> host.requestCalendar()
            is OwnTap.OpenEvent -> start(eventIntent(tap.id, ownData.event(tap.id, tap.begin)))
        }
    }

    /** Opens [player]'s app. When it has no screen to open, the log says so. */
    private fun openPlayer(player: LastPlayer) {
        val intent = context.packageManager.getLaunchIntentForPackage(player.pkg)
        if (intent != null) start(intent) else host.io {
            logs.add(
                LogKind.ERROR,
                "Can't open ${player.app}"
            )
        }
    }

    override fun ownShown(id: String) = ownData.shown(id)

    companion object {
        /**
         * Whether a [tap] that runs the plugin turns home to the log: with `page = "log"`, and with
         * `page = "plugin"` when its page doesn't open. [openPage] opens the page, and says whether it did.
         */
        internal fun turnsToLog(tap: WidgetTap, openPage: () -> Boolean): Boolean =
            tap.toLog || (tap.toPage && !openPage())

        /**
         * Whether Save on [request]'s form turns home to the log, as [turnsToLog] for its tap: only
         * a card's form ([FormRequest.widget]) turns or opens the page; a page's form opens its page
         * itself ([PluginPageRuns.formSaved]). [openPage] opens the page, and says whether it did.
         */
        internal fun formTurnsToLog(request: FormRequest, openPage: () -> Boolean): Boolean =
            request.widget != null && (request.toLog || (request.toPage && !openPage()))

        /**
         * The `event` of a run that a tap on a widget starts: a line button's event, marked as a
         * widget's. [widget] is the id of the widget that was tapped ([WidgetRef.id]). A further
         * widget's event says which one it is ([ScriptScheduler.INSTANCE]), so the run fills that
         * widget with that widget's options. The first widget's event has no [ScriptScheduler.INSTANCE].
         */
        internal fun event(label: String?, widget: String = ""): Map<String, Any?> = buildMap {
            put("name", "action")
            if (label != null) put("label", label)
            put("widget", true)
            if (widget.isNotEmpty()) put(ScriptScheduler.INSTANCE, widget)
        }

        /**
         * Opens the calendar event [id] in the calendar app. [event] is the event as the Agenda card
         * last read it, or null. Its times say which time of a repeating event to show.
         */
        internal fun eventIntent(id: Long, event: AgendaEvent?): Intent =
            Intent(Intent.ACTION_VIEW, Agenda.eventUri(id)).apply {
                if (event != null) {
                    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
                    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)
                }
            }
    }
}
