// LAST_UPDATED: [2026-12-28 Mon 18:22]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.ScriptMeta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update

/**
 * What a script's widget has to show.
 * - [spec]: the description, or null when there is none or it can't be read.
 * - [hasContent]: something is stored. With a null [spec], the stored text can't be read ("widget unavailable").
 * - [setAt]: when `widget.show` last set it. [triedAt]: when a run last ended. Both in milliseconds; 0 for never.
 * - [error]: the last failed run's error, already masked. Null after a run that worked.
 * - [switchOff]: a switch that is off for the script stopped that failed run. Only with an [error].
 * - [outdated]: the script's code was replaced since (an update, [WidgetStates.markOutdated]), so what
 *   it shows came from the old code. The page runs it the next time it shows the card, as for old
 *   content ([com.mtwabpin.kolahal.terminal.WidgetAge.due]). The end of a run of the new code clears it.
 * - [step]: what a run that goes on shows meanwhile, over all this. Everything else here is as the last
 *   run left it, so nothing that asks how old the content is, or whether a run ended, sees a step.
 *   [drawn] is the state to draw.
 */
data class WidgetState(
    val spec: WidgetSpec?,
    val hasContent: Boolean,
    val setAt: Long = 0,
    val triedAt: Long = 0,
    val error: String? = null,
    val switchOff: Boolean = false,
    val outdated: Boolean = false,
    val step: WidgetStep? = null,
) {
    /**
     * This state as its card draws it: with the [step]'s content and its time in place of the stored
     * ones, while there is one. A cleared widget keeps its time, as after `widget.clear`. The last
     * run's error stays until this run ends, so "Failed 10:42" doesn't come and go.
     */
    val drawn: WidgetState
        get() = step?.let {
            copy(spec = it.spec, hasContent = it.hasContent, setAt = if (it.hasContent) it.at else setAt, step = null)
        } ?: this
}

/**
 * What a run that goes on shows on its card before it ends ([WidgetStates.step]): [spec] and
 * [hasContent] as in [WidgetState], and [at], when the plugin set it. Without content the run cleared the widget.
 */
data class WidgetStep(val spec: WidgetSpec?, val hasContent: Boolean, val at: Long)

/**
 * The store of what script widgets show, in two key-value scopes:
 * - [Stores.WIDGET]: the description as JSON ([WidgetJson]).
 * - [Stores.WIDGET_META]: `{"set":ms,"tried":ms,"error":"…","off":true,"outdated":true}`. Kolahal writes it, never the script.
 *
 * Each widget is kept by its key ([WidgetRef.key]). That is the `name` every function here takes:
 * the script's name for its first widget (`weather`), and the name with an id for a further one
 * (`weather#2`). Only [forgetScript] and [placedIds] take a script's name, and say so.
 *
 * Both processes use it. The :script process writes while a script runs, and tells the main process
 * with a message ([ACTION_CHANGED]) of its own, not the log's: the log's would make home read the
 * log again. The main process raises the widget's number in [versions], and its card reads its state again.
 *
 * A run stores when it ends, and sends one message for everything it changed: [putEncoded], [clear]
 * and [ran] tell no card, and the run calls [ended] once. The main process's writes ([forget],
 * [forgetScript]) tell the cards themselves.
 *
 * What a run sets while it goes on is a step ([step]): a message carries it to the main process, which
 * keeps it in memory only, over what is stored. The run's end takes it away, and so does the end of
 * the :script process, when Android or a plugin's watchdog kills it in the middle of a run. So a card
 * never stays on a step.
 *
 * It is a cache: it stays on this phone and out of backups. Nothing here throws.
 */
object WidgetStates {
    /** Sent inside the app when a widget's state changed in the :script process. LauncherApp receives it. */
    const val ACTION_CHANGED = "com.mtwabpin.kolahal.WIDGETS_CHANGED"

    /** The longest error kept. A script can make its error text as long as it likes. */
    const val MAX_ERROR = 300

    private const val SET = "set"
    private const val TRIED = "tried"
    private const val ERROR = "error"
    private const val OFF = "off"
    private const val OUTDATED = "outdated"

    /** The name of the widget that changed, in [ACTION_CHANGED]. Absent: any of them may have changed. */
    const val EXTRA_NAME = "name"

    /** In [ACTION_CHANGED], a run's step ([step]): when it was set, its description (absent: cleared), and the sender's [process]. */
    private const val EXTRA_STEP_AT = "step_at"
    private const val EXTRA_STEP = "step"
    private const val EXTRA_PROCESS = "process"

    /** In [ACTION_CHANGED]: a run of the widget ended ([ended]). */
    private const val EXTRA_ENDED = "ended"

    /**
     * The last state [read] gave for each widget, in this process. A card drawn again (home came back
     * to the widgets page) starts with it, so it shows its content in its look at once instead of
     * loading first. It is only a first value: the card reads the database again and takes what it finds.
     */
    private val lastRead = java.util.concurrent.ConcurrentHashMap<String, WidgetState>()

    /** [name]'s state as [read] last gave it in this process. Null before the first read, and after [forget]. */
    fun lastRead(name: String): WidgetState? = lastRead[name]?.copy(step = steps[name]?.step)

    /** A step, and the process that sent it: null for this one. The description is read when a card first asks. */
    private class Sent(json: String?, at: Long, val from: IBinder?) {
        val step by lazy { WidgetStep(WidgetJson.decode(json), json != null, at) }
    }

    /** The steps of the runs that go on, by the widget's key. Only the main process's cards read them. */
    private val steps = java.util.concurrent.ConcurrentHashMap<String, Sent>()

    /** This process, for another one that must know when it is gone ([follow]). */
    private val process by lazy { Binder() }

    /** The :script process that sent the last step. Only the main thread uses it ([heard]). */
    private var followed: IBinder? = null

    /** Moves when a change named no widget, so a card with no entry in [versions] yet reads again too. */
    private val everyone = MutableStateFlow(0)

    private val _versions = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** For each widget, by its key, a number that increases when its state changes. */
    val versions: StateFlow<Map<String, Int>> = _versions.asStateFlow()

    /** [name]'s number in [versions]: a card collects only its own, and reads again only when it moves. */
    fun versionOf(name: String): Flow<Int> =
        combine(versions, everyone) { all, any -> (all[name] ?: 0) + any }.distinctUntilChanged()

    /** [name]'s state changed; null when it isn't known which widget's did (then every widget's number moves). */
    fun bump(name: String? = null) {
        _versions.update { all ->
            if (name != null) all + (name to (all[name] ?: 0) + 1)
            else all.mapValues { it.value + 1 }
        }
        if (name == null) everyone.update { it + 1 }
    }

    /**
     * A run of [name] that goes on has set [json], a description encoded already, or null for
     * `widget.clear`, at the time [at]. The card shows it at once. Nothing is stored.
     */
    fun step(context: Context, name: String, json: String?, at: Long) {
        if (Singleton.inScriptProcess) send(context, name) {
            putExtra(EXTRA_STEP_AT, at)
            putExtra(EXTRA_STEP, json)
            putExtras(Bundle().apply { putBinder(EXTRA_PROCESS, process) })
        } else steps[name] = Sent(json, at, from = null)
        bump(name)
    }

    /** A run of [name] ended: its step goes, and the card reads what is stored. For everything the run changed, once. */
    fun ended(context: Context, name: String) {
        steps.remove(name)
        if (Singleton.inScriptProcess) send(context, name) { putExtra(EXTRA_ENDED, true) }
        bump(name)
    }

    /** The main process got [intent], an [ACTION_CHANGED] from the :script process. On the main thread. */
    fun heard(intent: Intent) {
        val name = intent.getStringExtra(EXTRA_NAME)
        if (name != null) {
            val from = intent.extras?.getBinder(EXTRA_PROCESS)
            if (intent.getBooleanExtra(EXTRA_ENDED, false)) steps.remove(name)
            else if (from != null && follow(from)) {
                steps[name] = Sent(intent.getStringExtra(EXTRA_STEP), intent.getLongExtra(EXTRA_STEP_AT, 0), from)
            }
        }
        bump(name)
    }

    /**
     * Takes the steps of the process [from] away when it is gone: a run killed with it never says that it
     * ended. False when it is gone already.
     */
    private fun follow(from: IBinder): Boolean {
        if (from == followed) return from.isBinderAlive
        return try {
            from.linkToDeath({
                val left = steps.filterValues { it.from == from }.keys
                steps.keys.removeAll(left)
                for (name in left) bump(name)
            }, 0)
            followed = from
            true
        } catch (_: RemoteException) {
            false
        }
    }

    /**
     * Stores [json], a spec encoded already ([WidgetJson.encode]), as [name]'s widget, for
     * `widget.show`. It encodes the spec once, to check its size.
     * - A description equal to the stored one is not written again.
     * - The content's time moves either way. The last error is cleared.
     * - [current]: the run has the script's code as it is now. Content from code replaced during the
     *   run is [WidgetState.outdated], so the page runs the new code when it next shows the card.
     * - [at]: when the plugin set it.
     * - The cards are not told: the run tells them once ([ended]).
     */
    fun putEncoded(context: Context, name: String, json: String, current: Boolean = true, at: Long = System.currentTimeMillis()) {
        runCatching {
            val content = KvStore(context, Stores.WIDGET)
            if (content.get(name) != json) content.set(name, json)
            writeMeta(
                context,
                name,
                meta(context, name).copy(set = at, error = null, off = false, outdated = !current)
            )
        }
    }

    /** Removes [name]'s content, for `widget.clear`. Its times and its error stay. The cards are not told, as with [putEncoded]. */
    fun clear(context: Context, name: String) {
        runCatching { KvStore(context, Stores.WIDGET).set(name, null) }
    }

    /**
     * Notes that a run of [name] just ended: with [error] when it failed, with null when it worked.
     * [switchOff]: a switch that is off for the script stopped the failed run.
     * [current]: the run had the script's code as it is now, so the widget isn't [WidgetState.outdated]
     * after it. One whose code was replaced meanwhile leaves the widget outdated.
     * The cards are not told, as with [putEncoded].
     */
    fun ran(context: Context, name: String, error: String?, switchOff: Boolean = false, current: Boolean = true) {
        runCatching {
            val kept = error?.takeWhole(MAX_ERROR)?.ifBlank { null }
            writeMeta(
                context,
                name,
                meta(context, name).copy(
                    tried = System.currentTimeMillis(),
                    error = kept,
                    off = switchOff && kept != null,
                    outdated = !current)
            )
        }
    }

    /** Removes everything kept for the one widget [name]: when it is taken off the page. */
    fun forget(context: Context, name: String) {
        lastRead.remove(name)
        steps.remove(name)
        runCatching { KvStore(context, Stores.WIDGET).set(name, null) }
        runCatching { KvStore(context, Stores.WIDGET_META).set(name, null) }
        announce(context, name)
    }

    /**
     * Removes everything kept for every widget of the script [script]: when the script is deleted,
     * switched on or off, or changed from outside. What they showed came from the script as it was.
     * The widgets stay on the page, and their options stay.
     */
    fun forgetScript(context: Context, script: String) {
        for (scope in listOf(Stores.WIDGET, Stores.WIDGET_META)) runCatching {
            val store = KvStore(context, scope)
            store.set(script, null)
            // Every further widget's key starts with the name and the separator. A longer name does not.
            store.deleteStartingWith(WidgetRef.further(script))
        }
        for (kept in listOf(lastRead.keys, steps.keys)) {
            kept.removeIf { it == script || it.startsWith(WidgetRef.further(script)) }
        }
        // It is not known here which widgets the script has, so every card looks again.
        announce(context, null)
    }

    /**
     * Marks what every widget of the script [script] keeps as [WidgetState.outdated]: its code was
     * just replaced by code from elsewhere (an update, [outdatedBy]). The content stays, and shows
     * until a run of the new code replaces it; the page asks for that run the next time it shows the
     * card. A widget with nothing kept is due anyway. The cards of the widgets marked look again.
     */
    fun markOutdated(context: Context, script: String) {
        val marked = runCatching {
            KvStore(context, Stores.WIDGET_META).all().keys
                .filter { it == script || it.startsWith(WidgetRef.further(script)) }
                .onEach { name -> writeMeta(context, name, meta(context, name).copy(outdated = true)) }
        }.getOrDefault(emptyList())
        marked.forEach { announce(context, it) }
    }

    /**
     * True when the widgets of a script whose code was [before] are [WidgetState.outdated] once its
     * code is [after]: the code changed, and the new code still has its `@widget` line (without it,
     * what the widgets kept goes, [forgetScript]). The same code installed again changes nothing.
     */
    fun outdatedBy(before: String, after: String): Boolean =
        before != after && ScriptMeta.widget(after) != null

    /**
     * The ids of [script]'s widgets on the widgets page, as the main process last copied them from
     * the placed list ([Stores.WIDGET_PLACED], [PlacedIds]). Null when the name has no row. The
     * `:script` process asks this, with [PlacedIds.holds], before it stores anything for a widget.
     */
    fun placedIds(context: Context, script: String): Set<String>? =
        PlacedIds.parse(runCatching {
            KvStore(
                context,
                Stores.WIDGET_PLACED
            ).get(script)
        }.getOrNull())

    /**
     * [name]'s state. It reads the database, so call it on an IO thread. The stored description is
     * checked again ([WidgetJson.decode]): one that can't be read gives a state with content and no spec.
     * With it comes the step of a run that goes on ([WidgetState.step]).
     */
    fun read(context: Context, name: String): WidgetState = runCatching {
        val raw = KvStore(context, Stores.WIDGET).get(name)
        val meta = meta(context, name)
        WidgetState(WidgetJson.decode(raw), raw != null, meta.set, meta.tried, meta.error, meta.off, meta.outdated)
    }.getOrDefault(WidgetState(null, false)).also { lastRead[name] = it }.copy(step = steps[name]?.step)

    /**
     * What [Stores.WIDGET_META] keeps for a widget: its times, its last error, [off] for
     * [WidgetState.switchOff] and [outdated] for [WidgetState.outdated].
     */
    internal data class Meta(
        val set: Long = 0,
        val tried: Long = 0,
        val error: String? = null,
        val off: Boolean = false,
        val outdated: Boolean = false,
    )

    private fun meta(context: Context, name: String): Meta =
        parseMeta(runCatching { KvStore(context, Stores.WIDGET_META).get(name) }.getOrNull())

    private fun writeMeta(context: Context, name: String, meta: Meta) =
        KvStore(context, Stores.WIDGET_META).set(
            name,
            encodeMeta(meta.set, meta.tried, meta.error, meta.off, meta.outdated)
        )

    /** The meta text for these values. [off] is kept only with an [error]. Internal for tests. */
    internal fun encodeMeta(
        set: Long,
        tried: Long,
        error: String?,
        off: Boolean = false,
        outdated: Boolean = false,
    ): String =
        Json.stringify(
            listOfNotNull(
                SET to set,
                TRIED to tried,
                error?.let { ERROR to it },
                (OFF to true).takeIf { off && error != null },
                (OUTDATED to true).takeIf { outdated }).toMap()
        )

    /** The values of a meta text ([encodeMeta]). Internal for tests. */
    internal fun parseMeta(text: String?): Meta {
        val map =
            text?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() } ?: return Meta()
        val error = (map[ERROR] as? String)?.takeWhole(MAX_ERROR)?.ifBlank { null }
        return Meta(
            set = (map[SET] as? Number)?.toLong()?.coerceAtLeast(0) ?: 0,
            tried = (map[TRIED] as? Number)?.toLong()?.coerceAtLeast(0) ?: 0,
            error = error,
            off = map[OFF] == true && error != null,
            outdated = map[OUTDATED] == true,
        )
    }

    /**
     * Tells the cards that [name]'s state changed; with null, that any widget's may have. From the
     * :script process a message goes to the main one, as the log's does
     * ([com.mtwabpin.kolahal.data.LogRepository.ACTION_LOGS_CHANGED]). This process's own counter rises too.
     *
     * [forget], [forgetScript] and [markOutdated] call it. A run that goes on isn't touched by it: its
     * step stays until [ended].
     */
    fun announce(context: Context, name: String?) {
        // Without the name, the main process moves every widget's number ([bump]).
        if (Singleton.inScriptProcess) send(context, name)
        bump(name)
    }

    /** Sends [ACTION_CHANGED] for [name], or for every widget with null, with what [more] puts in. */
    private fun send(context: Context, name: String?, more: Intent.() -> Unit = {}) {
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_CHANGED).setPackage(context.packageName)
                    .apply { if (name != null) putExtra(EXTRA_NAME, name) }
                    .apply(more))
        }
    }
}
