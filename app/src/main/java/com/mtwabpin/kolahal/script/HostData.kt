// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.feeds.FeedItem
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.ShownEvent
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.tellHome
import com.mtwabpin.kolahal.usage.AppUsage
import com.mtwabpin.kolahal.usage.UsageLevels
import com.mtwabpin.kolahal.usage.UsageLimits
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.Instant
import java.time.ZoneId
import kotlin.math.floor

/**
 * What a script reads of your own lists: `todos`, `notes`, `reminders`, `calendar` and `feeds`;
 * and of your app usage: the `usage.*` calls, described where they start below.
 *
 *   todos.list()               -> [{ id, text, done, pinned, tags, description, due, allDay }]
 *   todos.setDone(id, done)    -> true when that todo changed
 *   notes.list(n?)             -> [{ id, text, created, pinned }]
 *   reminders.list()           -> [{ id, text, at, repeats }]
 *   calendar.events(days?)     -> [{ id, title, starts, ends, allDay }]
 *   feeds.unread(n?)           -> [{ id, feed, title, link, date, summary, image, author, duration, comments, time }]
 *
 * Each list is private data, behind the `@uses` item of its name ([ScriptMeta.USES]). [may] decides:
 * - The script does not declare the item: [may] throws an error that names the `@uses` line.
 * - You switched the item off, or did not allow it yet: [may] is false. The call gives an empty
 *   list, and `todos.setDone` gives false and changes nothing.
 * Nothing is read before [may] has said yes.
 *
 * What a row holds:
 * - Times are in seconds since 1970, as a widget takes them.
 * - Every text has its style marks removed ([StyledText.strip]) and is at most [MAX_TEXT] characters.
 * - Only text, numbers and true or false, and a todo's `tags`, a list of texts, so a row reaches Lua
 *   and JavaScript as a plain table or object, and its tags as a plain table or array.
 *
 * The engines make one for each run: `HostData(host.context, host::may, host::live, host::logError, host.eventChain, host.sample)`.
 * The argument checks and the rows are functions outside the class, below. They need no Android,
 * so JVM tests call them (HostDataTest).
 */
internal class HostData(
    private val context: Context,
    /** [HostApi.may]: whether the script may use an `@uses` item, for a call. It throws when the item is not declared. */
    private val may: (item: String, call: String) -> Boolean,
    /** [HostApi.live]: throws when the run has ended. A write must not happen after that. */
    private val live: () -> Unit,
    /** [HostApi.logError]: an error line in the run's log. */
    private val logError: (String) -> Unit = {},
    /** [HostApi.eventChain]: the scripts that get no run for a todo this one finishes. */
    private val eventChain: Set<Long> = emptySet(),
    /** [HostApi.sample]: the run is for pictures only, and changes no todo. */
    private val sample: Boolean = false,
) {
    /** `todos.list()`: the todos in the list's order, the open ones (pinned first) then the done ones, as the `todo` command lists them. */
    fun todosList(): List<Map<String, Any?>> {
        if (!may(TODOS, "todos.list")) return emptyList()
        return TodoStore.get(context).all().take(MAX_TODOS).map { todoRow(it) }
    }

    /** `todos.setDone` calls in this run that were allowed and well formed. */
    private var todoChanges = 0

    /**
     * `todos.setDone(id, done)`: marks the todo [id] done, or open again. True when that todo changed.
     * False when no todo has the id, or when it is so already.
     * - It needs `@uses todos`, the same item as reading: who may read the list may tick it.
     * - It works in any run: a timer, an event, a tap on a widget.
     * - A run may call it [MAX_TODO_CHANGES] times. Later calls change nothing, and the first of them says so.
     * - In a run for the pictures of a plugin that a computer sent it changes nothing: the todos are yours, and the plugin goes after it.
     * - It never adds, edits or deletes a todo. `todos.add` adds one, with an item of its own ([PluginItems]).
     *
     * A script runs in the `:script` process, and home counts the todo store's writes in its own.
     * So a change made here is told to home with a message ([TodoStore.ACTION_CHANGED]). Home then
     * reads the list again, for the Todos widget and for the `todo` command's list.
     */
    fun todosSetDone(id: Any?, done: Any?): Boolean {
        live()
        if (!may(TODOS, "todos.setDone")) return false
        val todo = todoId(id)
        val to = todoDone(done)
        if (sample) return false
        if (++todoChanges > MAX_TODO_CHANGES) {
            if (todoChanges == MAX_TODO_CHANGES + 1) logError("todos.setDone: more than $MAX_TODO_CHANGES calls in one run\nThe rest change nothing")
            return false
        }
        val changed = TodoStore.get(context).mark(todo, to, eventChain)
        if (changed) tellHome(context, TodoStore.ACTION_CHANGED)
        return changed
    }

    /** `notes.list(n?)`: [n] notes ([listCount]), the pinned ones first, then the newest made. */
    fun notesList(n: Any?): List<Map<String, Any?>> {
        if (!may(NOTES, "notes.list")) return emptyList()
        val count = listCount("notes.list", "n", n, MAX_NOTES, DEFAULT_NOTES)
        return NoteStore.get(context).all(byCreated = true).take(count).map(::noteRow)
    }

    /** `reminders.list()`: the reminders that are set, the soonest first. */
    fun remindersList(): List<Map<String, Any?>> {
        if (!may(REMINDERS, "reminders.list")) return emptyList()
        return ReminderStore.get(context).all().take(MAX_REMINDERS).map(::reminderRow)
    }

    /**
     * `calendar.events(days?)`: the calendar's events of [days] days from today ([listCount]), as the
     * Agenda widget shows them ([Agenda.shown]): an event that has ended is left out.
     * - Without Android's calendar permission the list is empty. A script can't ask for the
     *   permission. The `agenda` command and the Agenda widget ask for it.
     * - A calendar that can't be read gives an empty list too, never an error.
     */
    fun calendarEvents(days: Any?): List<Map<String, Any?>> {
        if (!may(CALENDAR, "calendar.events")) return emptyList()
        val count =
            listCount("calendar.events", "days", days, MAX_CALENDAR_DAYS, DEFAULT_CALENDAR_DAYS)
        if (!runCatching { Agenda.hasPermission(context) }.getOrDefault(false)) return emptyList()
        // One moment and one zone for the read and for what is shown, so the two agree at midnight.
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val events =
            runCatching { Agenda.query(context, today, count, zone) }.getOrDefault(emptyList())
        return Agenda.shown(events, zone, now, count).take(MAX_EVENTS).map(::eventRow)
    }

    /**
     * `feeds.unread(n?)`: the newest [n] unread items of the feeds you follow, the newest first
     * ([listCount]).
     * - It reads what Kolahal has fetched already. It makes no request, so it needs no internet access.
     * - It marks nothing as read, and changes nothing else.
     *
     * The feed database is read here in the `:script` process. Only reads are safe there:
     * [FeedRepository.add] reads the settings, which only the main process can see.
     */
    fun feedsUnread(n: Any?): List<Map<String, Any?>> {
        if (!may(FEEDS, "feeds.unread")) return emptyList()
        val count = listCount("feeds.unread", "n", n, MAX_FEED_ITEMS, DEFAULT_FEED_ITEMS)
        val repo = FeedRepository.get(context)
        val names = repo.feeds().associate { it.id to feedName(it.title, it.url) }
        return repo.items(unreadOnly = true, limit = count)
            .map { feedRow(it, names[it.feedId].orEmpty()) }
    }

    // ---- usage (`@uses usage`): screen time, data and unused apps, from Android's usage data ----------
    //
    // Each call gives nil (null in JavaScript) when it can tell nothing: the script's "Your app usage"
    // switch is off, or Kolahal has no usage access. A widget then says so, instead of showing 0.

    /** Whether Kolahal has Usage Access: without it, Android tells nothing. */
    private fun usageAccess() =
        runCatching { com.mtwabpin.kolahal.usage.UsageAccess.granted(context) }.getOrDefault(false)

    /** Whether a `usage.*` call can tell anything: the item is allowed ([may]), and Kolahal has usage access. */
    private fun usageReady(call: String) = may(USAGE, call) && usageAccess()

    /** The personal profile's apps by package, with their names: as `apps.list` names them. */
    private val appNames by lazy {
        val la = context.getSystemService(android.content.pm.LauncherApps::class.java)
        runCatching { la.getActivityList(null, android.os.Process.myUserHandle()) }.getOrDefault(
            emptyList()
        )
            .associate {
                it.componentName.packageName to StyledText.strip(
                    it.label.toString()
                )
            }
    }

    private val zone get() = ZoneId.systemDefault()

    private fun startOf(day: java.time.LocalDate) =
        day.atStartOfDay(zone).toInstant().toEpochMilli()

    /**
     * `usage.today(n?)`: `{ total, apps }`. `total` is today's screen time in seconds since midnight
     * (every app, Kolahal too); `apps` the [n] apps used a minute or more, most first (10 by default,
     * up to [MAX_USAGE_APPS]), each `{ app, pkg, seconds }`: what `usage` shows. `limit` is the
     * daily screen time limit in seconds (`usage.screen-time-limit`, in minutes), nil with none; `color` the role
     * `total` takes against it ([com.mtwabpin.kolahal.usage.UsageLimits]): `"warn"` at or over it,
     * `"bad"` from one and a half times it, nil under it. Nil: see above.
     */
    fun usageToday(n: Any?): Map<String, Any?>? {
        val count = listCount("usage.today", "n", n, MAX_USAGE_APPS, DEFAULT_USAGE_APPS)
        if (!usageReady("usage.today")) return null
        val t = com.mtwabpin.kolahal.usage.AppUsage(context).today()
        val limit = com.mtwabpin.kolahal.data.SharedSettings.get(
            context,
            com.mtwabpin.kolahal.data.Keys.USAGE_SCREEN_TIME_LIMIT
        )
        return usageTodayRow(t, limit, count)
    }

    /**
     * `usage.days(n?)`: the screen time of each of the last [n] days (7 by default, up to 30), in
     * seconds, the oldest first, from one read of the events. One a day with no gap, from the first
     * day Android has data for ([com.mtwabpin.kolahal.usage.UsageHistory.days]) to today, so far, the
     * last: the list can be shorter than [n], and a day with no use is 0. So a plugin names each day
     * by counting back from the last. Nil: see above.
     */
    fun usageDays(n: Any?): List<Long>? {
        val count = listCount("usage.days", "n", n, MAX_USAGE_DAYS, DEFAULT_USAGE_DAYS)
        if (!usageReady("usage.days")) return null
        val days = com.mtwabpin.kolahal.usage.UsageHistory.days(context, count)
        return com.mtwabpin.kolahal.usage.AppUsage(context).perDay(days).map(::usageSeconds)
    }

    /**
     * `usage.data(since?)`: the mobile and Wi-Fi bytes used since [since].
     * - [since] is a time in seconds since 1970, by default midnight: `{ mobile, wifi }`.
     * - "month": the month of your data plan (`data.plan`, `data.start-day`), as `data month`
     *   counts it: `{ mobile, wifi, since, plan, pace, daysLeft }`. `plan` is in bytes, nil with no
     *   plan; `pace` is the mobile data the month comes to at the rate so far.
     * - `mobile` is nil on Android 9, which doesn't tell it. Nil for the whole: see above.
     */
    fun usageData(since: Any?): Map<String, Any?>? {
        val now = System.currentTimeMillis()
        val month = since == "month"
        val from = when {
            since == null -> startOf(java.time.LocalDate.now(zone))
            month -> null
            since is Number -> since.toDouble().takeIf { it.isFinite() }
                ?.let { (it * 1000).toLong() }
                ?.takeIf { it <= now }
                ?: throw IllegalArgumentException("usage.data: since must be a past time\nIn seconds since 1970, such as os.time()")

            else -> throw IllegalArgumentException("usage.data: since must be \"month\" or a time\nIn seconds since 1970, such as os.time()")
        }
        if (!usageReady("usage.data")) return null
        if (!month) {
            val s = com.mtwabpin.kolahal.usage.DataUsage(context).totals(from!!, now)
            return mapOf("mobile" to s.mobile, "wifi" to s.wifi)
        }
        val today = java.time.LocalDate.now(zone)
        val cycle = com.mtwabpin.kolahal.usage.DataCycle.of(
            today,
            com.mtwabpin.kolahal.data.SharedSettings.get(
                context,
                com.mtwabpin.kolahal.data.Keys.DATA_START_DAY
            )
        )
        val s = com.mtwabpin.kolahal.usage.DataUsage(context).totals(cycle.startMs(zone), now)
        val plan = com.mtwabpin.kolahal.usage.DataCycle.planBytes(
            com.mtwabpin.kolahal.data.SharedSettings.get(
                context,
                com.mtwabpin.kolahal.data.Keys.DATA_PLAN
            )
        )
        return mapOf(
            "mobile" to s.mobile, "wifi" to s.wifi,
            "since" to cycle.startMs(zone) / 1000,
            "plan" to plan,
            "pace" to s.mobile?.let { cycle.pace(it, now, zone) },
            "daysLeft" to cycle.daysLeft(today),
        )
    }

    /**
     * `usage.unused(days?)`: the apps not opened for [days] days or more (30 by default, 7 to 365),
     * each `{ app, pkg, days, bytes }`: what `storage` lists. [days] is nil for an app Android has no
     * use recorded for; `bytes` its size, nil when Android doesn't tell. Up to [MAX_UNUSED]; only
     * those are measured. Nil: see above.
     */
    fun usageUnused(days: Any?): List<Map<String, Any?>>? {
        val wanted = when (days) {
            null -> DEFAULT_UNUSED_DAYS
            is Number -> days.toDouble().takeIf { it.isFinite() }?.toLong()?.coerceIn(UNUSED_DAYS)
                ?: throw IllegalArgumentException("usage.unused: days must be a number from ${UNUSED_DAYS.first} to ${UNUSED_DAYS.last}")

            else -> throw IllegalArgumentException("usage.unused: days must be a number from ${UNUSED_DAYS.first} to ${UNUSED_DAYS.last}")
        }
        if (!usageReady("usage.unused")) return null
        val storage = com.mtwabpin.kolahal.usage.StorageUsage(context)
        val unused = storage.unused(appNames.keys, wanted) { appNames[it]?.lowercase() ?: it }
            .take(MAX_UNUSED)
        val sizes = storage.sizes(unused.map { it.pkg }).associate { it.pkg to it.size }
        return unused.map { u ->
            mapOf(
                "app" to StyledText.strip(appNames[u.pkg].orEmpty()).takeWhole(MAX_TEXT),
                "pkg" to u.pkg,
                "days" to u.days,
                "bytes" to sizes[u.pkg]
            )
        }
    }

    /**
     * `usage.summary(period, app?)`: screen time over Android's weeks, months or years, as
     * `usage week`, `month` and `year` show it ([com.mtwabpin.kolahal.usage.UsageLevels]). A year counts at least
     * what its months hold.
     * - [period]: "week", "month" or "year". [app]: a package, for that app alone; without it, all apps.
     * - `{ perDay, rows, top }`: `perDay` the seconds a day over the rows that count (as the `≈`
     *   number); `rows` oldest first, each `{ from, to, seconds, perDay, unlocks, current }`, with
     *   `from` and `to` its real dates, `unlocks` a day (nil for one app, or when Android has none);
     *   `top` the 5 apps with the most time, `{ app, pkg, seconds }`, without [app] only.
     * - Nil: see above.
     */
    fun usageSummary(period: Any?, app: Any?): Map<String, Any?>? {
        val level = when (period) {
            "week" -> com.mtwabpin.kolahal.usage.UsageLevels.Level.WEEKS
            "month" -> com.mtwabpin.kolahal.usage.UsageLevels.Level.MONTHS
            "year" -> com.mtwabpin.kolahal.usage.UsageLevels.Level.YEARS
            else -> throw IllegalArgumentException("usage.summary: period must be \"week\", \"month\" or \"year\"")
        }
        val pkg = when (app) {
            null -> null
            is String -> app.trim().takeIf { it.isNotEmpty() && it.length <= MAX_TEXT }
                ?: throw IllegalArgumentException("usage.summary: app must be a package name\nSuch as \"com.google.android.youtube\"")

            else -> throw IllegalArgumentException("usage.summary: app must be a package name\nSuch as \"com.google.android.youtube\"")
        }
        if (!usageReady("usage.summary")) return null
        val buckets = com.mtwabpin.kolahal.usage.UsageLevels(context).Reading().buckets(level)
        return usageSummaryRow(buckets, pkg) { p ->
            appNames[p] ?: com.mtwabpin.kolahal.apps.AppNames.android(context, p) ?: p
        }
    }

    companion object {
        /** `@uses usage`: screen time, data use and unused apps. */
        const val USAGE = "usage"

        /** `usage.today(n)`: n from 1 to [MAX_USAGE_APPS]; without it, [DEFAULT_USAGE_APPS]. */
        const val MAX_USAGE_APPS = 30
        const val DEFAULT_USAGE_APPS = 10

        /** `usage.days(n)`: n from 1 to [MAX_USAGE_DAYS]; without it, [DEFAULT_USAGE_DAYS]. */
        const val MAX_USAGE_DAYS = 30

        /** `usage.summary`: how many top apps it gives. */
        const val MAX_SUMMARY_TOP = 5
        const val DEFAULT_USAGE_DAYS = 7

        /** `usage.unused(days)`: days in [UNUSED_DAYS]; without it, [DEFAULT_UNUSED_DAYS]. Up to [MAX_UNUSED] apps. */
        val UNUSED_DAYS = 7L..365L
        const val DEFAULT_UNUSED_DAYS = 30L
        const val MAX_UNUSED = 50

        // The `@uses` items. Each is also the name of its namespace.
        const val TODOS = "todos"
        const val NOTES = "notes"
        const val REMINDERS = "reminders"
        const val CALENDAR = "calendar"
        const val FEEDS = "feeds"

        /** The most todos `todos.list` gives. */
        const val MAX_TODOS = 200

        /** The most `todos.setDone` calls that count in one run. */
        const val MAX_TODO_CHANGES = 20

        /** `notes.list(n)`: n is from 1 to [MAX_NOTES]. Without it, [DEFAULT_NOTES]. */
        const val MAX_NOTES = 50
        const val DEFAULT_NOTES = 10

        /** The most reminders `reminders.list` gives. */
        const val MAX_REMINDERS = 200

        /** `calendar.events(days)`: days is from 1 to [MAX_CALENDAR_DAYS]. Without it, [DEFAULT_CALENDAR_DAYS], as the Agenda widget shows. */
        const val MAX_CALENDAR_DAYS = 30
        const val DEFAULT_CALENDAR_DAYS = 3

        /** The most events `calendar.events` gives. */
        const val MAX_EVENTS = 100

        /** `feeds.unread(n)`: n is from 1 to [MAX_FEED_ITEMS]. Without it, [DEFAULT_FEED_ITEMS]. */
        const val MAX_FEED_ITEMS = 50
        const val DEFAULT_FEED_ITEMS = 10

        /** The longest text in a row, in characters. A longer one is cut and ends in "…". */
        const val MAX_TEXT = 4000
    }
}

/**
 * How many rows a list call gives, for the argument [value] a script passed as [name]:
 * - nothing (`nil`, `null`, no argument): [default].
 * - a number: that many, from 1 to [max]. A fraction is dropped, and a number out of that range
 *   is held at its nearest end.
 * - anything else: an error that says what to pass.
 * The same rule as `device.unlocks(days)` ([unlockDays]).
 */
internal fun listCount(call: String, name: String, value: Any?, max: Int, default: Int): Int =
    when (value) {
        null -> default
        is Number -> value.toDouble()
            .let { if (it.isNaN()) 1 else it.coerceIn(1.0, max.toDouble()).toInt() }

        else -> throw IllegalArgumentException("$call: $name must be a number from 1 to $max")
    }

/**
 * The todo that `todos.setDone(id, …)` names: the `id` of a row from `todos.list()`.
 * - A whole number above 0. Lua passes every number as a double.
 * - The same as text of digits (`"12"`). A tap on a widget gives its arguments back as text, so a
 *   script can put the id in a row's tap and pass it on as it comes.
 * - Anything else is an error that says what to pass. It is never read as "the first todo".
 */
internal fun todoId(id: Any?): Long {
    val n = when (id) {
        is Number -> id.toDouble().takeIf { it in 1.0..MAX_ID && it == floor(it) }
            ?.toLong()

        is String -> id.trim().takeIf { it.length in 1..15 && it.all { c -> c in '0'..'9' } }
            ?.toLong()?.takeIf { it >= 1 }

        else -> null
    }
    return n
        ?: throw IllegalArgumentException("todos.setDone: id must be a todo's id\nAs todos.list() gives it")
}

/** The largest whole number a double holds exactly (2^53). An id is far below it. */
private const val MAX_ID = 9_007_199_254_740_992.0

/**
 * The second argument of `todos.setDone`: true marks the todo done, false opens it again. Anything
 * else is an error. A missing value is not read as true: a mistyped variable would then tick a todo.
 */
internal fun todoDone(done: Any?): Boolean =
    done as? Boolean ?: throw IllegalArgumentException("todos.setDone: done must be true or false")

/**
 * The first [most] notifications of [mirror], the copy the app's own process writes
 * ([com.mtwabpin.kolahal.notifications.NotificationStore.recent]), as `notifications.recent()` gives them: `time` is in
 * whole seconds, and in milliseconds in the copy. A copy that can't be read has none.
 */
internal fun notificationRows(mirror: String, most: Int): List<Any?> =
    (runCatching { Json.parse(mirror) as? List<*> }.getOrNull() ?: emptyList<Any?>()).take(most).map { row ->
        val fields = row as? Map<*, *>
        val time = fields?.get("time") as? Number
        if (fields == null || time == null) row else fields + ("time" to time.toLong() / 1000)
    }

/** Screen time as every `usage` call gives it: whole seconds. Kolahal counts it in milliseconds. */
internal fun usageSeconds(ms: Long): Long = ms / 1000

/** [t] as `usage.today()` gives it, with its first [count] apps. [limitMinutes] is the setting, 0 for no limit. */
internal fun usageTodayRow(t: AppUsage.Times, limitMinutes: Int, count: Int): Map<String, Any?> = mapOf(
    "total" to usageSeconds(t.total),
    "limit" to limitMinutes.takeIf { it > 0 }?.let { it * 60L },
    "color" to UsageLimits.role(UsageLimits.screenTime(t.total, limitMinutes))?.role,
    "apps" to t.apps.take(count).map { usageAppRow(it.pkg, it.label, it.ms) },
)

/** [buckets] as `usage.summary()` gives them, for [pkg] alone or, with null, for all apps. [nameOf] is an app's name by its package. */
internal fun usageSummaryRow(buckets: List<UsageLevels.Companion.Bucket>, pkg: String?, nameOf: (String) -> String): Map<String, Any?> = mapOf(
    "perDay" to UsageLevels.perDay(UsageLevels.counted(buckets), pkg)?.let(::usageSeconds),
    "rows" to buckets.map { b ->
        mapOf(
            "from" to b.start / 1000, "to" to b.end / 1000,
            "seconds" to usageSeconds(b.total(pkg)),
            "perDay" to usageSeconds(UsageLevels.perDay(listOf(b), pkg) ?: 0L),
            "unlocks" to if (pkg == null) UsageLevels.unlocksPerDay(listOf(b)) else null,
            "current" to b.current,
        )
    },
    "top" to if (pkg != null) null else UsageLevels.top(buckets, HostData.MAX_SUMMARY_TOP).map { (p, ms) -> usageAppRow(p, nameOf(p), ms) },
)

private fun usageAppRow(pkg: String, name: String, ms: Long): Map<String, Any?> =
    mapOf("app" to StyledText.strip(name).takeWhole(HostData.MAX_TEXT), "pkg" to pkg, "seconds" to usageSeconds(ms))

/** A text as a row holds it: no style marks, and at most [HostData.MAX_TEXT] characters. */
internal fun rowText(text: String): String {
    val plain = StyledText.strip(text)
    return if (plain.length <= HostData.MAX_TEXT) plain else plain.takeWhole(HostData.MAX_TEXT - 1) + "…"
}

/**
 * A todo as `todos.list()` gives it. `pinned` and `tags` are always there; the others only when the todo has them:
 * - `tags`: its tags ([com.mtwabpin.kolahal.productivity.TodoTags]), lower case and without `#`, in the
 *   order they were given; an empty list for none;
 * - `description`: its more text, line breaks and all;
 * - `due`: when it is due, in seconds: midnight on the phone ([zone]) for a day alone, as an all-day
 *   event's `starts` is, or that day's time; `allDay` says which (true for a day alone).
 */
internal fun todoRow(t: Todo, zone: ZoneId = ZoneId.systemDefault()): Map<String, Any?> = buildMap {
    put("id", t.id)
    put("text", rowText(t.text))
    put("done", t.done)
    put("pinned", t.pinned)
    put("tags", t.tags.toList())
    t.description?.let { put("description", rowText(it)) }
    t.dueDay?.let { day ->
        put("due", TodoDue.seconds(day, t.dueTime, zone))
        put("allDay", t.dueTime == null)
    }
}

/** A note as `notes.list()` gives it. `created` is in seconds; `pinned` is whether it is pinned to the top of Notes. */
internal fun noteRow(n: Note): Map<String, Any?> =
    mapOf("id" to n.id, "text" to rowText(n.text), "created" to n.created / 1000, "pinned" to n.pinned)

/**
 * A reminder as `reminders.list()` gives it. `at` is when it is next due, in seconds.
 * `repeats` is there only for one that repeats: how, in words ("every day", "every Mon and Thu"),
 * as the `reminders` command says it. A rule that can't be read has no words, as on the Reminders
 * card: such a reminder fires once.
 */
internal fun reminderRow(r: Reminder): Map<String, Any?> {
    val repeats = r.repeat?.let { rule -> runCatching { Repeat.label(rule) }.getOrNull() }
    return listOfNotNull(
        "id" to r.id,
        "text" to rowText(r.text),
        "at" to r.at / 1000,
        repeats?.let { "repeats" to rowText(it) }).toMap()
}

/**
 * An event as `calendar.events()` gives it. `starts` and `ends` are in seconds, and an all-day
 * event starts and ends at midnights on the phone ([Agenda.shown]). So the list can be the `events`
 * of an `agenda` widget as it is.
 */
internal fun eventRow(e: ShownEvent): Map<String, Any?> =
    mapOf(
        "id" to e.id,
        "title" to rowText(e.title),
        "starts" to e.starts,
        "ends" to e.ends,
        "allDay" to e.allDay
    )

/**
 * An unread feed item as `feeds.unread()` gives it, with the fields of an item of `rss.fetch`:
 * - `id` is the item's guid, and `date` is the date as the feed wrote it; `time` is that date in
 *   seconds, nil when it can't be read.
 * - `feed` is the name of its feed ([feedName]).
 * - `image` (an https address), `author`, `duration` (seconds) and `comments` are what the feed
 *   gave of them.
 * - Each of them is nil when the feed gave none.
 * Kolahal's own row number, the fetch time and the item's read flag are left out.
 */
internal fun feedRow(item: FeedItem, feed: String): Map<String, Any?> = mapOf(
    "id" to rowText(item.guid),
    "feed" to rowText(feed),
    "title" to rowText(item.title),
    "link" to item.link?.let(::rowText),
    "date" to item.publishedText?.let(::rowText),
    "summary" to RssParser.shortSummary(item.summary)?.let(::rowText),
    "image" to item.image?.let(::rowText),
    "author" to item.author?.let(::rowText),
    "duration" to item.durationS,
    "comments" to item.comments,
    "time" to item.published?.let { it / 1000 },
)

/**
 * A feed's name for a script: its title, or else its host without `www.`. Never its address: you
 * may have typed a name and a password into it (`https://me:secret@example.com/feed`).
 */
internal fun feedName(title: String?, url: String): String =
    title?.trim()?.takeIf { it.isNotEmpty() } ?: url.toHttpUrlOrNull()?.host?.removePrefix("www.")
        .orEmpty()
