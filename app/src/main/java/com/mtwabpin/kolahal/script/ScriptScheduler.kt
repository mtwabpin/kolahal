// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.multiprocess.RemoteListenableWorker
import androidx.work.multiprocess.RemoteWorkerService
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.WorkWatch
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.rules.RuleRun
import com.mtwabpin.kolahal.script.ScriptScheduler.RECHECK_MS
import com.mtwabpin.kolahal.script.ScriptScheduler.refresh
import com.mtwabpin.kolahal.widgets.WidgetRef
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

object ScriptScheduler {
    /** The minimum interval WorkManager allows for periodic work. */
    const val MIN_INTERVAL_MIN = 15
    private const val MAX_INLINE_CODE = 8_000
    private const val RECHECK_MS = 6 * 3_600_000L
    private const val KEY_SYNCED_AT = "synced_at"

    private fun uniqueName(id: Long) = "script-$id"

    /** Schedules or cancels the interval and daily runs for [script], and those it set for itself, based on its settings. Starts its setup when an update made it due. */
    fun sync(context: Context, script: Script) {
        val wm = WorkManager.getInstance(context)
        syncDaily(context, script)
        syncInterval(context, wm, script)
        PlannedRuns.sync(context, script)
        PluginSetups.sync(context, script)
    }

    private fun syncInterval(context: Context, wm: WorkManager, script: Script) {
        if (!script.enabled || script.intervalMin <= 0) {
            wm.cancelUniqueWork(uniqueName(script.id))
            return
        }
        val minutes = script.intervalMin.coerceAtLeast(MIN_INTERVAL_MIN).toLong()
        val request = PeriodicWorkRequestBuilder<ScriptWorker>(minutes, TimeUnit.MINUTES)
            // Only a script that goes online waits for a network. A battery log runs offline too.
            .apply { if (script.parsed.goesOnline) setConstraints(online()) }
            .setInputData(remoteData(context) {
                putLong(ScriptWorker.KEY_SCRIPT_ID, script.id)
                putBoolean(ScriptWorker.KEY_SCHEDULED, true)
                putString(ScriptWorker.KEY_EVENT, everyEvent())
            })
            .addTag("script")
            .build()
        wm.enqueueUniquePeriodicWork(
            uniqueName(script.id),
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /** Held while the daily times are read, changed and stored: an alarm may come while home sets them again. */
    private val dailyLock = Any()

    private fun dailyKey(scriptId: Long) = "script:$scriptId"

    /**
     * Daily times. Each time gets an alarm ([ScriptAlarms]) that runs the script and sets the next
     * day's alarm. The alarm is exact when Kolahal may set exact alarms; otherwise it is at most an
     * hour late. Alarms are set again on every sync, because they don't survive a reboot and the next
     * one moves with the clock. A time that is due and hasn't run stays due ([DueTimes]).
     */
    private fun syncDaily(context: Context, script: Script) = synchronized(dailyLock) {
        val prefs = Stores.DAILY_SCHEDULE.open(context)
        val key = dailyKey(script.id)
        val now = System.currentTimeMillis()
        val wanted = if (script.enabled) dailyTimes(script) else emptyList()
        val before = DueTimes.read(prefs.getString(key, null), now)
        val times = DueTimes.follow(before, wanted, now)
        (before.map { it.time } - wanted.toSet()).forEach { ScriptAlarms.cancel(context, script.id, it) }
        prefs.edit { putString(key, DueTimes.write(times)) }
        setDaily(context, script.id, times)
    }

    /**
     * An alarm for a daily time of [script] went off: returns the times to run, in the order they were due, and
     * sets the next alarms. They are stored as done before they start, so that a second alarm, or a run that
     * brings the process down, doesn't start them again. None for a script that is off, or a time it no longer has.
     */
    internal fun claimDaily(context: Context, script: Script): List<String> = synchronized(dailyLock) {
        val prefs = Stores.DAILY_SCHEDULE.open(context)
        val key = dailyKey(script.id)
        val now = System.currentTimeMillis()
        val wanted = if (script.enabled) dailyTimes(script) else emptyList()
        val (due, times) = DueTimes.claim(DueTimes.follow(DueTimes.read(prefs.getString(key, null), now), wanted, now), now, ZoneId.systemDefault())
        prefs.edit(commit = true) { putString(key, DueTimes.write(times)) }
        setDaily(context, script.id, times)
        due
    }

    private fun setDaily(context: Context, scriptId: Long, times: List<DailyTime>) {
        val zone = ZoneId.systemDefault()
        times.forEach { ScriptAlarms.set(context, scriptId, it.time, DueTimes.due(it, zone)) }
    }

    /** [script]'s daily times as its alarms are set: "HH:mm", each once, from the earliest. */
    fun dailyTimes(script: Script): List<String> =
        script.atTimes.mapNotNull(::normalizeTime).distinct().sorted()

    /**
     * The `event` of a run at daily [time]: `{ name = "at", time = "23:00", times = { "07:00", "23:00" } }`.
     * `time` is the time the run was set for, even when it runs late, so a script with two times can
     * tell them apart. `times` holds all of its daily times ([dailyTimes]), so a script can tell what
     * each is for without a copy of them in its code: night-dnd turns Do Not Disturb on at one and
     * off at the other, whatever you set them to.
     */
    fun atEvent(time: String, times: List<String>): String =
        Json.stringify(mapOf("name" to "at", "time" to time, "times" to times))

    /** The `event.name` of a run on the script's timer (`@every`). */
    const val EVERY = "every"

    /**
     * The `event` of a run on the script's timer: `{ name = "every" }`. A script can tell such a run
     * from one you typed (no event), and stay quiet on its timer when it has nothing new to say.
     */
    fun everyEvent(): String = Json.stringify(mapOf("name" to EVERY))

    /**
     * Queues a scheduled run when it can't run in the foreground: one at a daily time ([atEvent]), or one
     * the script set for itself ([PlannedRuns]). It gets [event] (JSON) and [args]. Like a timer's run, it
     * waits for a network only if the script goes online. Runs with the same [queue] go one after
     * another, in the order they were added.
     */
    fun runScheduled(context: Context, script: Script, event: String, args: List<String> = emptyList(), queue: String) {
        val request = OneTimeWorkRequestBuilder<ScriptWorker>()
            .apply {
                if (script.parsed.goesOnline) setConstraints(online())
            }
            .setInputData(remoteData(context) {
                putLong(ScriptWorker.KEY_SCRIPT_ID, script.id)
                putBoolean(ScriptWorker.KEY_SCHEDULED, true)
                putString(ScriptWorker.KEY_EVENT, event)
                if (args.isNotEmpty()) putStringArray(ScriptWorker.KEY_ARGS, args.toTypedArray())
            })
            .addTag("script")
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(queue, androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /**
     * The queue of a run at the daily [time] of the script [scriptId], when it can't run in the foreground. Each time has
     * its own, and the next day's run takes the place of one that still waits there. So a plugin that goes online runs once
     * for each of its times after days without a network, not once for each day.
     */
    internal fun dailyQueue(scriptId: Long, time: String) = "script-$scriptId-at-$time"

    private fun online() =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** "8:00" / "08:00" -> "08:00", for an `@at` line and for `script at`. Null for anything that isn't a valid clock time. */
    fun normalizeTime(raw: String): String? = runCatching {
        val parts = raw.trim().split(':').map { it.toInt() }
        if (parts.size == 2) LocalTime.of(parts[0], parts[1]).toString() else null
    }.getOrNull()

    /** Milliseconds from now until the next local [hhmm] ("HH:mm"). Handles DST. */
    fun millisUntil(hhmm: String, now: ZonedDateTime = ZonedDateTime.now()): Long {
        val time = LocalTime.parse(normalizeTime(hhmm) ?: hhmm)
        var next = now.toLocalDate().atTime(time).atZone(now.zone)
        if (!next.isAfter(now)) next = now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
        return Duration.between(now, next).toMillis()
    }

    /**
     * Runs [syncAll] if the last one was more than [RECHECK_MS] ago. It sets each script's timers
     * again, in case any were lost while the launcher ran for days.
     */
    fun syncAllIfDue(context: Context) {
        val last = Stores.DAILY_SCHEDULE.open(context).getLong(KEY_SYNCED_AT, 0L)
        if (System.currentTimeMillis() - last !in 0 until RECHECK_MS) {
            syncAll(context)
            // Each event run is added to its script's chain, and WorkManager reads the whole chain to add
            // the next one. Otherwise, finished runs are cleared only when home's process starts.
            WorkManager.getInstance(context).pruneWork()
        }
    }

    /** Syncs every script again. One bad script can't stop the rest, and its failure is logged once a day ([com.mtwabpin.kolahal.data.Quietly]). */
    fun syncAll(context: Context) {
        com.mtwabpin.kolahal.data.Quietly.run(context, "Removing timers of plugins with a screen") {
            ScriptRepository.get(context).dropScreenTimers()
        }
        com.mtwabpin.kolahal.data.Quietly.run(context, "Checking the plugins' files") {
            ScriptRepository.get(context).settleModules()
        }
        Stores.DAILY_SCHEDULE.open(context)
            .edit { putLong(KEY_SYNCED_AT, System.currentTimeMillis()) }
        val wm = WorkManager.getInstance(context)
        val version = ScriptRepository.version.get()
        val all = ScriptRepository.get(context).all()
        // The same read says which events to listen for: at a start this is where they are known.
        // A header it can't read must not keep the scripts from their timers.
        com.mtwabpin.kolahal.data.Quietly.run(context, "Reading the plugins' events") {
            TriggerDispatcher.get(context).scriptsRead(all, version)
        }
        all.forEach { s ->
            com.mtwabpin.kolahal.data.Quietly.run(context, "Scheduling ${s.name}") {
                syncDaily(context, s)
                syncInterval(context, wm, s)
                PluginSetups.sync(context, s)
            }
        }
        // Not in the loop: its table is read once, and few scripts are in it.
        PlannedRuns.syncAll(context)
    }

    fun cancel(context: Context, scriptId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueName(scriptId))
        synchronized(dailyLock) {
            val prefs = Stores.DAILY_SCHEDULE.open(context)
            DueTimes.read(prefs.getString(dailyKey(scriptId), null), 0)
                .forEach {
                    ScriptAlarms.cancel(context, scriptId, it.time)
                    WorkManager.getInstance(context).cancelUniqueWork(dailyQueue(scriptId, it.time))
                }
            prefs.edit { remove(dailyKey(scriptId)) }
        }
        PlannedRuns.forget(context, scriptId)
        PluginSetups.cancel(context, scriptId)
    }

    /**
     * Runs [script] now, as a run you started. With [page], it may open the plugin's page
     * ([HostApi.pageShow]): the caller says where the run comes from
     * (a widget's tap or menu, the page itself, or `gui <plugin>`). A typed command and a line's
     * button in the log run without it, so the plugin writes to the log. [pageRun]: what the page that
     * starts it knows the run by ([PluginPages.EXTRA_RUN]). [saver]: the run is the screensaver, by this name
     * ([ScriptWorker.KEY_SAVER]). Returns the work's id ([waitForEnd]).
     */
    fun runNow(
        context: Context,
        script: Script,
        args: List<String> = emptyList(),
        event: Map<String, Any?>? = null,
        page: Boolean = false,
        pageRun: String? = null,
        saver: String? = null,
    ): UUID {
        return ask(context, script) { nowRequest(context, script, args, event, page = page, pageRun = pageRun, saver = saver) }
    }

    /**
     * Waits until the work [id], queued just now, has ended: it worked, failed or was cancelled, or
     * its process died. Waits [limitMs] at most.
     */
    suspend fun waitForEnd(context: Context, id: UUID, limitMs: Long) {
        // WorkManager adds the work a moment after it was queued: none there before then is no end.
        var seen = false
        withTimeoutOrNull(limitMs) {
            WorkManager.getInstance(context).getWorkInfoByIdFlow(id).first { info ->
                if (info != null) seen = true
                if (info == null) seen else info.state.isFinished
            }
        }
    }

    /**
     * A form's run ([FormRuns]), queued as [runNow] queues a run: its `event` holds the form's values,
     * and its `form.error` refuses them ([ScriptWorker.KEY_FORM]). Returns the work's id: its output
     * is the run's answer ([FormAnswer]). [page] and [pageRun] as in [runNow].
     */
    internal fun runForm(
        context: Context,
        script: Script,
        args: List<String>,
        event: Map<String, Any?>,
        page: Boolean = false,
        pageRun: String? = null,
    ): UUID {
        return ask(context, script) { nowRequest(context, script, args, event, form = true, page = page, pageRun = pageRun) }
    }

    /**
     * A run you started where the plugin must still be on when it comes to it: a tap on a button of its
     * notification, or a share with it, whose content is under [share] ([PluginShare.handOver]).
     */
    internal fun runIfOn(context: Context, script: Script, args: List<String>, event: Map<String, Any?>, share: String? = null): UUID {
        return ask(context, script) { nowRequest(context, script, args, event, ifOn = true, share = share) }
    }

    /**
     * A run of [script] whose page, widget or lines become the plugin's pictures (`plugin pictures`): as [runNow], or with [form] as
     * [runForm], but with its times on the 24-hour clock, as every picture has them. [pageRun]: it may open its page, known by that.
     */
    internal fun runForPictures(
        context: Context,
        script: Script,
        args: List<String>,
        event: Map<String, Any?>? = null,
        form: Boolean = false,
        pageRun: String? = null,
    ): UUID {
        return ask(context, script) { nowRequest(context, script, args, event, form, page = pageRun != null, pageRun = pageRun, pictures = true) }
    }

    /** As [runForPictures], for a run that fills the widget: the one that the widgets page asks for ([refreshWidget]). */
    internal fun fillForPictures(context: Context, script: Script): UUID {
        val request = OneTimeWorkRequestBuilder<ScriptWorker>()
            .setInputData(remoteData(context) {
                putLong(ScriptWorker.KEY_SCRIPT_ID, script.id)
                putBoolean(ScriptWorker.KEY_SCHEDULED, true)
                putBoolean(ScriptWorker.KEY_PICTURES, true)
                putString(ScriptWorker.KEY_EVENT, Json.stringify(refreshEvent(WIDGET)))
            })
            .addTag("script")
            .build()
        WorkManager.getInstance(context).enqueue(request)
        return request.id
    }

    /** Held while a run you started gets its place and is queued, so that both happen in one order. */
    private val askLock = Any()

    /** The work of each script's newest run that you started, by the script's id, since this process started. */
    private val lastAsked = HashMap<Long, String>()
    private var lastTicket = 0L

    /**
     * Queues the run of [script] that [request] builds, in its place after the one asked for before it ([RunOrder]).
     * Returns its work's id. They aren't one chain of WorkManager's: there, a run that failed, or whose process
     * died, takes all that wait behind it along.
     */
    private fun ask(context: Context, script: Script, request: () -> OneTimeWorkRequest.Builder): UUID = synchronized(askLock) {
        // It goes up also when the clock is set back.
        lastTicket = maxOf(lastTicket + 1, System.currentTimeMillis())
        val work = request().addTag(WorkAhead.tag(script.id)).addTag(WorkAhead.ticketTag(lastTicket)).build()
        enqueueWatched(context, work)
        lastAsked[script.id] = work.id.toString()
        work.id
    }

    /** The work of a run you started, for [ask]: [runNow]'s, with [form] a form's ([runForm]), or with [ifOn] a [runIfOn]'s. */
    private fun nowRequest(
        context: Context,
        script: Script,
        args: List<String>,
        event: Map<String, Any?>?,
        form: Boolean = false,
        page: Boolean = false,
        ifOn: Boolean = false,
        share: String? = null,
        pageRun: String? = null,
        pictures: Boolean = false,
        saver: String? = null,
    ): OneTimeWorkRequest.Builder =
        OneTimeWorkRequestBuilder<ScriptWorker>()
            .setInputData(remoteData(context) {
                putLong(ScriptWorker.KEY_SCRIPT_ID, script.id)
                putBoolean(ScriptWorker.KEY_INTERACTIVE, true)
                saver?.let { putString(ScriptWorker.KEY_SAVER, it) }
                if (args.isNotEmpty()) putStringArray(
                    ScriptWorker.KEY_ARGS,
                    args.toTypedArray()
                )
                // A sample event, run from the editor.
                if (event != null) putString(ScriptWorker.KEY_EVENT, Json.stringify(event))
                if (form) putBoolean(ScriptWorker.KEY_FORM, true)
                if (page) putBoolean(ScriptWorker.KEY_PAGE, true)
                pageRun?.let { putString(ScriptWorker.KEY_PAGE_RUN, it) }
                if (ifOn) putBoolean(ScriptWorker.KEY_IF_ON, true)
                share?.let { putString(ScriptWorker.KEY_SHARE, it) }
                if (pictures) putBoolean(ScriptWorker.KEY_PICTURES, true)
                putLong(ScriptWorker.KEY_TICKET, lastTicket)
                lastAsked[script.id]?.let { putString(ScriptWorker.KEY_BEFORE, it) }
                fromCommand(context)
            })

    /** The `event` of a run that a pinned status line asks for with `refresh`. */
    const val REFRESH = "refresh"

    /**
     * Runs a pinned status line's script again (`status(text, { refresh = s })`). Home asks for this
     * while it shows the line. There are never two at once: while one waits (for a network, say) or
     * runs, the next one is dropped. It shares one queue with the widget's runs ([refresh]).
     */
    fun refreshPinned(context: Context, script: Script) = refresh(context, script, REFRESH)

    /** The `event` of a run the widgets page asks for: its widget was just placed, its content is old, or it set a `refresh`. */
    const val WIDGET = "widget"

    /**
     * The field of a widget run's `event` that says which further widget of the script the run
     * fills: `event.instance = "2"`. It is absent for the script's first widget. Only Kolahal sets
     * it: [refreshEvent] here, a tap on a card, and a tap on a page that the card's tap opened
     * ([PluginPages.event]).
     */
    const val INSTANCE = "instance"

    /**
     * Runs a placed widget's script again, so it calls `widget.show`. [widget] is the id of the
     * widget the run fills ([com.mtwabpin.kolahal.widgets.WidgetRef.id]): "" for the script's first
     * widget. Like [refreshPinned], there are never two at once for one widget: while one waits
     * (for a network, say) or runs, the next one is dropped. The run is not interactive, and its
     * `event.name` is [WIDGET]. It shares one queue with the script's other widgets' runs and the
     * pinned line's refreshes ([refresh]).
     *
     * [again]: something the run reads has just changed, one of the widget's options. A run of
     * this widget that is already there may have read the old value. So this one is not dropped:
     * it goes after that one ([queued]).
     */
    fun refreshWidget(
        context: Context,
        script: Script,
        widget: String = "",
        again: Boolean = false
    ) =
        refresh(context, script, widgetKind(widget), again)

    /**
     * The name of the one queue of a script's refresh runs (WorkManager's unique work): its pinned
     * line's ([REFRESH]) and each of its widgets' ([widgetKind]).
     */
    internal fun refreshQueue(scriptId: Long) = "script-$scriptId-refresh"

    /**
     * The kind of the quiet run that fills the widget [id] of a script: "widget" for its first
     * widget, "widget#2" for a further one. Each widget is a kind of its own, so a run for one
     * never stands for a run of another ([queued]).
     */
    internal fun widgetKind(id: String = ""): String =
        if (id.isEmpty()) WIDGET else WIDGET + WidgetRef.SEPARATOR + id

    /**
     * The `event` of a quiet run of [kind]: its name, [REFRESH] or [WIDGET]. A further widget's run
     * also says which widget it fills ([INSTANCE]).
     */
    internal fun refreshEvent(kind: String): Map<String, Any?> {
        val id = kind.substringAfter(WidgetRef.SEPARATOR, "")
        return mapOf("name" to kind.substringBefore(WidgetRef.SEPARATOR)) + if (id.isEmpty()) emptyMap() else mapOf(
            INSTANCE to id
        )
    }

    /** Where a request for a refresh run goes ([queued]). */
    internal enum class Queued { DROPPED, AFTER, ALONE }

    /**
     * Where a request for a refresh run of [kind] goes. [waiting] has the kinds of the runs in the
     * script's queue that wait or run now.
     * - One of its kind is there: the request is dropped. Home and the widgets page ask again and
     *   again while they show, and one run of a kind answers them all.
     * - Only other kinds are there: the run goes after them, not beside them. It is not dropped,
     *   because each kind has its own event and a script may do other things for each. Also a
     *   widget's card asks once for each state, so a dropped request would leave it waiting.
     * - Nothing is there: the run starts the queue.
     * - [again]: the request is never dropped. What its run reads has just changed, and the run of
     *   its kind that is there may have started before that. It goes after it.
     */
    internal fun queued(kind: String, waiting: Collection<String>, again: Boolean = false): Queued =
        when {
            waiting.isEmpty() -> Queued.ALONE
            kind in waiting && !again -> Queued.DROPPED
            else -> Queued.AFTER
        }

    /** What the tag of a queued refresh run starts with. Its kind follows. */
    private const val KIND_TAG = "refresh:"

    /** The tag that tells a queued refresh run's kind: `refresh:widget`, `refresh:widget#2`. */
    internal fun kindTag(kind: String) = KIND_TAG + kind

    /**
     * The kind of a queued refresh run, from its tags. A widget's run has its widget's id in the
     * tag. One queued before runs had this tag is a pinned line's.
     */
    internal fun kindOf(tags: Set<String>): String =
        tags.firstOrNull { it == kindTag(WIDGET) || it.startsWith(kindTag(WIDGET) + WidgetRef.SEPARATOR) }
            ?.removePrefix(KIND_TAG) ?: REFRESH

    /** One request at a time reads a refresh queue and adds to it ([refresh]). */
    private val refreshLock = Any()

    /** The longest [refresh] waits for WorkManager to read a queue, in seconds. */
    private const val QUEUE_READ_S = 5L

    /**
     * Queues a quiet run of [script] of the kind [kind]: [REFRESH], or a widget's ([widgetKind]).
     *
     * A script can have a pinned line and widgets, and all can ask for runs while home shows them.
     * They share one queue ([refreshQueue]), and the next starts when the one before has ended
     * ([queued]). Each run keeps what it is for: its own event ([refreshEvent]), and a widget's run
     * notes its end for its card.
     *
     * Call it off the main thread: it waits for WorkManager to read the queue.
     */
    private fun refresh(context: Context, script: Script, kind: String, again: Boolean = false) {
        // A script with a screen of its own runs only when you start it.
        if (ScriptMeta.isScreen(script.code)) return
        val wm = WorkManager.getInstance(context)
        val queue = refreshQueue(script.id)
        val request = OneTimeWorkRequestBuilder<ScriptWorker>()
            .apply { if (script.parsed.goesOnline) setConstraints(online()) }
            .setInputData(remoteData(context) {
                putLong(ScriptWorker.KEY_SCRIPT_ID, script.id)
                putBoolean(ScriptWorker.KEY_SCHEDULED, true)
                putString(ScriptWorker.KEY_EVENT, Json.stringify(refreshEvent(kind)))
            })
            .addTag("script")
            .addTag(kindTag(kind))
            .build()
        // Reading the queue and adding to it are two steps. Under one lock, and because WorkManager
        // does what it is asked in order, the next request sees this one in the queue.
        synchronized(refreshLock) {
            val waiting = runCatching {
                wm.getWorkInfosForUniqueWork(queue).get(QUEUE_READ_S, TimeUnit.SECONDS)
            }.getOrNull()
                ?.filter { !it.state.isFinished }?.map { kindOf(it.tags) }
            val policy =
                when (if (waiting == null) Queued.ALONE else queued(kind, waiting, again)) {
                    Queued.DROPPED -> return
                    Queued.AFTER -> androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE
                    // KEEP never stops a run. If the queue couldn't be read and a run is there, this request is dropped.
                    // With nothing waiting, it also clears the queue's finished runs.
                    Queued.ALONE -> androidx.work.ExistingWorkPolicy.KEEP
                }
            wm.enqueueUniqueWork(queue, policy, request)
        }
    }

    /**
     * One non-interactive run started by a device event (`@on`). [payload] becomes the script's
     * `event` global. The worker skips the run if the script was disabled in the meantime.
     * [chain]: the scripts whose event runs led to the event ([EventCauses]). Returns WorkManager's word that the run is stored,
     * or null when there is none, as the payload is too big.
     */
    fun runForEvent(context: Context, scriptId: Long, payload: Map<String, Any?>, chain: Set<Long> = emptySet()): Operation? {
        // If the payload is too big for WorkManager's data (a long notification in a script with many bytes
        // per character), its texts are cut shorter until it fits. The run is not dropped.
        var trimmed = payload
        var json = Json.stringify(trimmed)
        var cap = 2000
        while (storedSize(json) > MAX_INLINE_CODE && cap >= 125) {
            cap /= 2
            trimmed =
                trimmed.mapValues { (_, v) -> if (v is String && v.length > cap) v.takeWhole(cap) + "…" else v }
            json = Json.stringify(trimmed)
        }
        if (storedSize(json) > MAX_INLINE_CODE) return null
        // One script's event runs happen one after another, never side by side with itself (its store,
        // rss.fresh's seen items). A burst of events queues instead of piling up runs.
        return WorkManager.getInstance(context).enqueueUniqueWork(
            "script-$scriptId-events",
            androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<ScriptWorker>()
                .setInputData(remoteData(context) {
                    putLong(ScriptWorker.KEY_SCRIPT_ID, scriptId)
                    putBoolean(ScriptWorker.KEY_SCHEDULED, true)
                    putString(ScriptWorker.KEY_EVENT, json)
                    if (chain.isNotEmpty()) putLongArray(ScriptWorker.KEY_CHAIN, chain.toLongArray())
                })
                .addTag("script")
                .build(),
        )
    }

    /**
     * The size of [text] as WorkManager stores it, which is what its 10 KB cap counts. WorkManager uses
     * Java's modified UTF-8: a character outside the basic plane takes two units of 3 bytes each, so
     * an emoji takes 6. Plain UTF-8 counts too few bytes.
     */
    internal fun storedSize(text: String): Int = text.sumOf { c ->
        when (c.code) {
            in 0x01..0x7f -> 1
            0, in 0x80..0x7ff -> 2
            else -> 3
        }
    }

    /** Evaluates a one-liner typed at the prompt (`lua ...` / `js ...`). */
    fun eval(context: Context, lang: ScriptLang, code: String, name: String? = null): Boolean {
        // WorkManager Data is capped at 10 KB of serialized bytes, not characters.
        if (code.toByteArray().size > MAX_INLINE_CODE) return false
        enqueueWatched(
            context,
            OneTimeWorkRequestBuilder<ScriptWorker>()
                .setInputData(remoteData(context) {
                    putString(ScriptWorker.KEY_LANG, lang.ext)
                    putString(ScriptWorker.KEY_CODE, code)
                    name?.let { putString(ScriptWorker.KEY_NAME, it) }
                    fromCommand(context)
                })
                .build()
        )
        return true
    }

    /** Queues [request]. A command of a `&&` line that started it waits for it ([WorkWatch]). */
    private fun enqueueWatched(context: Context, request: OneTimeWorkRequest) {
        WorkManager.getInstance(context).enqueue(request)
        WorkWatch.now?.workQueued(request.id)
    }

    /** Set on the thread that runs a command a script sent with launcher.run ([sentByScript]). */
    private val byScript = ThreadLocal<Boolean>()

    /**
     * Runs [block], a command that a script sent with launcher.run. The runs it starts are marked
     * ([ScriptWorker.KEY_BY_SCRIPT]) and may not send commands themselves.
     */
    fun <T> sentByScript(block: () -> T): T {
        val previous = byScript.get()
        byScript.set(true)
        try {
            return block()
        } finally {
            byScript.set(previous)
        }
    }

    /** Whether this thread is running a command a script sent ([sentByScript]). */
    internal val runningSentCommand: Boolean get() = byScript.get() == true

    /** Marks a run that a typed command starts. Its lines are that command's output ([com.mtwabpin.kolahal.data.LogContext.FROM]). */
    private fun Data.Builder.fromCommand(context: Context) {
        LogRepository.get(context).currentCause?.let { putLong(ScriptWorker.KEY_FROM, it) }
    }

    internal fun remoteData(context: Context, block: Data.Builder.() -> Unit): Data =
        Data.Builder()
            .putString(RemoteListenableWorker.ARGUMENT_PACKAGE_NAME, context.packageName)
            .putString(
                RemoteListenableWorker.ARGUMENT_CLASS_NAME,
                RemoteWorkerService::class.java.name
            )
            .apply {
                if (runningSentCommand) putBoolean(ScriptWorker.KEY_BY_SCRIPT, true)
                if (RuleRun.running) putLongArray(ScriptWorker.KEY_CHAIN, longArrayOf(EventCauses.A_RULE))
            }
            .apply(block)
            .build()
}
