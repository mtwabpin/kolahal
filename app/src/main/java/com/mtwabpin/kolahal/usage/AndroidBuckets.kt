// LAST_UPDATED: [2026-12-02 Wed 01:59]
// REVIEWED: no
package com.mtwabpin.kolahal.usage

import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.usage.UsageLevels.Level
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Android's usage buckets as Android gives them, for the Usage screen (`gui usage`): no local days,
 * no filling, no rounding. Pure, so JVM tests cover it (AndroidBucketsTest); [UsageLevels.query] reads
 * Android's rows into [Read], and the screen draws what this makes of them.
 * - A bucket is every row with one `firstTimeStamp`. It ends at the latest `lastTimeStamp`. The newest
 *   is still open: it ends where Android last saved.
 * - A package that comes more than once in a bucket is summed as `UsageStats.add` does: the times
 *   added, the "last" times the latest.
 * - An app whose fields are all zero in a bucket is left out of it; system apps, the launcher and
 *   the phone app stay.
 * - The phone's own numbers are Android's EventStats of the same interval, matched by
 *   `firstTimeStamp`: screen on (SCREEN_INTERACTIVE's total time and count), screen off
 *   (SCREEN_NON_INTERACTIVE's total time) and unlocks (KEYGUARD_HIDDEN's count).
 * - The chart has a bar a bucket ([bars]): its screen-on time, or where Android gives no EventStats
 *   for it, its apps' time in front added up ([Bucket.fromApps]).
 * - Every time is written in UTC ([Words]); a field Android 9 doesn't have, or a "last" time of 0
 *   (not known), is [NONE].
 *
 * Elsewhere Kolahal counts from local midnight (`usage`, the Screen time card); this is the one place
 * that shows Android's buckets as they are. Opens and the timeline come from Android's event log
 * ([BucketEvents]).
 */
object AndroidBuckets {
    /** Android's `UsageEvents.Event.SCREEN_INTERACTIVE`: the screen was on, for an EventStats' total time and count. */
    const val SCREEN_INTERACTIVE = 15

    /** Android's `UsageEvents.Event.SCREEN_NON_INTERACTIVE`: the screen was off, for an EventStats' total time. */
    const val SCREEN_NON_INTERACTIVE = 16

    /** Android's `UsageEvents.Event.KEYGUARD_HIDDEN`: an unlock, for an EventStats' count. */
    const val KEYGUARD_HIDDEN = 18

    /** How many apps the picked bucket shows before "All N apps" opens the rest in place. */
    const val TOP = 8

    /** What a field shows when Android doesn't have it, or doesn't know it. */
    const val NONE = "—"

    /**
     * One `UsageStats` as Android gave it. The fields of Android 10 (API 29) are null on Android 9.
     * A "last" time of 0 means Android doesn't know it.
     */
    data class AppStat(
        val pkg: String,
        val start: Long,
        val end: Long,
        val inFront: Long,
        val lastUsed: Long,
        val visible: Long? = null,
        val lastVisible: Long? = null,
        val service: Long? = null,
        val lastService: Long? = null,
    )

    /** One `EventStats` as Android gave it: its [type], its bucket's [start], its [count] and its [total] time. */
    data class EventStat(val type: Int, val start: Long, val count: Int, val total: Long)

    /** One interval's rows, as Android gave them, in its order. */
    data class Read(val apps: List<AppStat>, val events: List<EventStat>)

    /** One app in one bucket, its rows summed: [name] is Android's name for it, or its package. */
    data class App(
        val pkg: String,
        val name: String,
        val inFront: Long,
        val lastUsed: Long,
        val visible: Long?,
        val lastVisible: Long?,
        val service: Long?,
        val lastService: Long?,
    )

    /**
     * One of Android's buckets: [start] and [end] as Android has them, whether it is [open], its
     * [apps] the most in front first, and the phone's EventStats for it: [screenOn] time, [unlocks],
     * [screenOns] (times the screen came on) and [screenOff] time. Each is null when Android gives no
     * EventStats of that kind for it.
     */
    data class Bucket(
        val start: Long,
        val end: Long,
        val open: Boolean,
        val apps: List<App>,
        val screenOn: Long?,
        val unlocks: Int?,
        val screenOns: Int? = null,
        val screenOff: Long? = null,
    ) {
        /** The apps shown before "All N apps": the [TOP] most in front. */
        val top: List<App> get() = apps.take(TOP)

        /** Every app's time in front, added up. */
        val inFront: Long get() = apps.sumOf { it.inFront }

        /** True when Android gives no screen-on time for it, so its bar is its apps' time in front. */
        val fromApps: Boolean get() = screenOn == null

        /** Its bar's height: the screen-on time, or without it the apps' time in front. */
        val screenTime: Long get() = screenOn ?: inFront
    }

    /**
     * [read] as buckets, the newest first. [name] gives Android's name for a package (null: none, and
     * the package shows); each package is asked once.
     */
    fun buckets(read: Read, name: (String) -> String?): List<Bucket> {
        val newest = read.apps.maxOfOrNull { it.start } ?: return emptyList()
        val names = HashMap<String, String>()
        val events = read.events.groupBy { it.start }
        return read.apps.groupBy { it.start }.map { (start, rows) ->
            // Named after the zero ones are left out: Android gives many, and a name is a call to Android.
            val apps = rows.groupBy { it.pkg }.values.map { same -> same.reduce { a, b -> add(a, b) } }
                .filterNot { allZero(it) }
                .map { s ->
                    App(
                        s.pkg,
                        names.getOrPut(s.pkg) { name(s.pkg)?.takeIf { it.isNotBlank() } ?: s.pkg },
                        s.inFront, s.lastUsed, s.visible, s.lastVisible, s.service, s.lastService,
                    )
                }.sortedWith(ORDER)
            val own = events[start].orEmpty()
            fun of(type: Int) = own.filter { it.type == type }.takeIf { it.isNotEmpty() }
            Bucket(
                start = start,
                end = rows.maxOf { it.end },
                open = start == newest,
                apps = apps,
                screenOn = of(SCREEN_INTERACTIVE)?.sumOf { it.total },
                unlocks = of(KEYGUARD_HIDDEN)?.sumOf { it.count },
                screenOns = of(SCREEN_INTERACTIVE)?.sumOf { it.count },
                screenOff = of(SCREEN_NON_INTERACTIVE)?.sumOf { it.total },
            )
        }.sortedByDescending { it.start }
    }

    /** Two rows of one package in one bucket as one, as `UsageStats.add` does: times added, the latest "last" times. */
    fun add(a: AppStat, b: AppStat): AppStat = AppStat(
        pkg = a.pkg,
        start = minOf(a.start, b.start),
        end = maxOf(a.end, b.end),
        inFront = a.inFront + b.inFront,
        lastUsed = maxOf(a.lastUsed, b.lastUsed),
        visible = plus(a.visible, b.visible),
        lastVisible = latest(a.lastVisible, b.lastVisible),
        service = plus(a.service, b.service),
        lastService = latest(a.lastService, b.lastService),
    )

    private fun plus(a: Long?, b: Long?): Long? = if (a == null && b == null) null else (a ?: 0L) + (b ?: 0L)
    private fun latest(a: Long?, b: Long?): Long? = if (a == null && b == null) null else maxOf(a ?: 0L, b ?: 0L)

    /** Whether every field of [app] is zero (or missing): such an app isn't shown. */
    fun allZero(app: AppStat): Boolean =
        app.inFront == 0L && app.lastUsed == 0L &&
                (app.visible ?: 0L) == 0L && (app.lastVisible ?: 0L) == 0L &&
                (app.service ?: 0L) == 0L && (app.lastService ?: 0L) == 0L

    /** The most in front first; then the most visible, the most service time, the latest used, and the name. */
    private val ORDER: Comparator<App> = compareByDescending<App> { it.inFront }
        .thenByDescending { it.visible ?: 0L }
        .thenByDescending { it.service ?: 0L }
        .thenByDescending { it.lastUsed }
        .thenBy { it.name.lowercase() }

    /**
     * One bar of a chart: its bucket's [start], its [value] in milliseconds, its [height] from 0 to 1
     * (the tallest bar is 1), whether its bucket is [open], and whether the value is the apps' time in
     * front for want of Android's screen-on time ([fromApps]).
     */
    data class Bar(val start: Long, val value: Long, val height: Float, val open: Boolean, val fromApps: Boolean)

    /**
     * A bar for each of [buckets], the oldest first: [value] of each, the screen-on time unless said
     * otherwise. With every value 0, every bar is 0 high.
     */
    fun bars(buckets: List<Bucket>, value: (Bucket) -> Long = { it.screenTime }): List<Bar> {
        val oldestFirst = buckets.sortedBy { it.start }
        val values = oldestFirst.map { value(it).coerceAtLeast(0L) }
        val max = values.maxOrNull() ?: 0L
        return oldestFirst.mapIndexed { i, b ->
            Bar(
                start = b.start,
                value = values[i],
                height = if (max <= 0L) 0f else values[i].toFloat() / max,
                open = b.open,
                fromApps = b.fromApps,
            )
        }
    }

    /** One app's time in front in each of [buckets], as bars: the oldest first, 0 where it has none. */
    fun appBars(buckets: List<Bucket>, pkg: String): List<Bar> =
        bars(buckets) { b -> b.apps.firstOrNull { it.pkg == pkg }?.inFront ?: 0L }
            .map { it.copy(fromApps = false) }

    private const val MIN_MS = 60_000L
    private const val HOUR_MS = 3_600_000L

    /** Round times a chart's guide line can stand at, the smallest first. */
    private val GUIDES: List<Long> = (
        listOf(1L, 2L, 5L, 10L, 15L, 30L).map { it * MIN_MS } +
                listOf(1L, 2L, 3L, 4L, 6L, 8L, 12L).map { it * HOUR_MS } +
                generateSequence(10L) { it * 10 }.take(5).flatMap { sequenceOf(it, it * 2, it * 5) }
                    .map { it * HOUR_MS }.toList()
        ).sorted()

    /**
     * Where a chart whose tallest bar is [max] puts its one guide line: the largest round time no
     * higher than nine tenths of it, so it sits under the top. Null when no round time fits.
     */
    fun guide(max: Long): Long? = GUIDES.lastOrNull { it <= max * 0.9 }

    /** [app]'s share of its bucket's time in front, from 0 to 1: the thin bar under it. */
    fun share(app: App, b: Bucket): Float {
        val total = b.inFront
        return if (total <= 0L) 0f else (app.inFront.toFloat() / total).coerceIn(0f, 1f)
    }

    /**
     * The words the screen shows, in UTC: [clock24] the app's 24-hour setting, [now] when the buckets
     * were read (a year shows when it isn't this one).
     */
    class Words(private val clock24: Boolean, now: Long, private val locale: Locale = Locale.getDefault()) {
        private val clock = TimeFormats.clock(clock24)
        private val thisYear = utc(now).year
        private val day = DateTimeFormatter.ofPattern("d MMM", locale)
        private val dayYear = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
        private val dayOfMonth = DateTimeFormatter.ofPattern("d", locale)
        private val time = DateTimeFormatter.ofPattern(clock, locale)

        /** "Bucket 1 Dec 00:00 – 2 Dec 00:00 UTC", and "· open" after the newest. */
        fun header(b: Bucket): String {
            val from = utc(b.start)
            val to = utc(b.end)
            val year = from.year != thisYear || to.year != thisYear
            val open = if (b.open) " · open" else ""
            return "Bucket ${dayTime(from, year)} – ${dayTime(to, year)} UTC$open"
        }

        /** What the picked bucket's big time is: "Screen on", or "Apps in front" where Android gives no screen-on time. */
        fun screenLabel(b: Bucket): String = if (b.fromApps) "Apps in front" else "Screen on"

        /**
         * The chart's small caption: what its bars are. Where Android gives no screen-on time for some
         * [buckets], it says their bars add up the apps' time in front.
         */
        fun caption(buckets: List<Bucket>): String = when {
            buckets.none { it.fromApps } -> "Screen on, per bucket"
            buckets.all { it.fromApps } -> "Apps' time in front, per bucket: Android gives no screen-on time"
            else -> "Screen on, per bucket; apps' time in front where Android gives no screen-on time"
        }

        /**
         * The phone's numbers beside the big time, those Android gives: "58 unlocks", "30 screen-ons",
         * "17h 48m screen off".
         */
        fun facts(b: Bucket): List<String> = listOfNotNull(
            b.unlocks?.let { count(it, "unlock") },
            b.screenOns?.let { count(it, "screen-on") },
            b.screenOff?.let { "${span(it)} screen off" },
        )

        /** "1 unlock", "58 unlocks". */
        private fun count(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

        /** A time span: "1h 22m", "3m", "40s" under a minute, "<1s" under a second; [NONE] when Android doesn't have it. */
        fun span(ms: Long?): String = when {
            ms == null -> NONE
            ms in 1L until 1_000L -> "<1s"
            ms in 1_000L until 60_000L -> "${ms / 1000}s"
            else -> TimeFormats.duration(ms)
        }

        /** A time span for a screen reader: "6 hours 12 minutes", "1 hour", "under a minute", "no time". */
        fun spoken(ms: Long): String {
            if (ms <= 0L) return "no time"
            val minutes = ms / MIN_MS
            if (minutes == 0L) return "under a minute"
            val h = minutes / 60
            val m = minutes % 60
            return listOfNotNull(
                h.takeIf { it > 0 }?.let { if (it == 1L) "1 hour" else "$it hours" },
                m.takeIf { it > 0 }?.let { if (it == 1L) "1 minute" else "$it minutes" },
            ).joinToString(" ")
        }

        /**
         * When something last happened, in UTC, without the zone: "09:12" in a bucket within one day,
         * "1 Dec 09:12" otherwise (or when it falls on another day than the bucket's); [NONE] for 0 or
         * a field Android doesn't have.
         */
        fun at(b: Bucket, t: Long?): String {
            if (t == null || t <= 0) return NONE
            val z = utc(t)
            val first = utc(b.start).toLocalDate()
            val oneDay = utc(maxOf(b.start, b.end - 1)).toLocalDate() == first
            return if (oneDay && z.toLocalDate() == first) z.format(time) else dayTime(z, z.year != thisYear)
        }

        /** "opened 1 time", "opened 12 times". */
        fun opened(n: Int): String = if (n == 1) "opened 1 time" else "opened $n times"

        /**
         * The line under an app: "visible 1h 22m · opened 12 times", where Android's event log counts
         * its [opens]; without any, "visible 1h 22m · last used 09:12 UTC".
         */
        fun summary(b: Bucket, app: App, opens: Int? = null): String {
            val second = if (opens != null && opens > 0) opened(opens)
            else "last used " + at(b, app.lastUsed).let { if (it == NONE) it else "$it UTC" }
            return "visible ${span(app.visible)} · $second"
        }

        /** The row that shows the rest of a bucket's apps: "All 27 apps". */
        fun all(b: Bucket): String = if (b.apps.size == 1) "1 app" else "All ${b.apps.size} apps"

        /**
         * The fields of one app on its page: each name and its value, in Android's order; then, with
         * [use] from Android's event log, its opens and its longest session.
         */
        fun fields(b: Bucket, app: App, use: BucketEvents.Use? = null): List<Pair<String, String>> = listOf(
            "In front" to span(app.inFront),
            "Visible" to span(app.visible),
            "Service" to span(app.service),
            "Last used" to at(b, app.lastUsed),
            "Last visible" to at(b, app.lastVisible),
            "Last service" to at(b, app.lastService),
        ) + (use?.let { u ->
            listOf(
                "Opened" to (u.opens[app.pkg] ?: 0).let { if (it == 1) "1 time" else "$it times" },
                "Longest session" to (u.longest[app.pkg]?.let { span(it) } ?: NONE),
            )
        } ?: emptyList())

        /**
         * A bar's words under it, in UTC: the day of the month for a day bucket ("25"), the day and
         * month otherwise ("25 Nov"); the year under them when it isn't this one.
         */
        fun barLabel(start: Long, level: Level): String {
            val z = utc(start)
            val text = if (level == Level.DAYS) z.format(dayOfMonth) else z.format(day)
            return if (z.year != thisYear) "$text\n${z.year}" else text
        }

        /** A bar for a screen reader: "1 Dec, 6 hours 12 minutes, open". */
        fun barSpoken(bar: Bar): String {
            val z = utc(bar.start)
            return listOfNotNull(
                z.format(if (z.year != thisYear) dayYear else day),
                spoken(bar.value),
                "open".takeIf { bar.open },
            ).joinToString(", ")
        }

        /**
         * The line under the apps when Android's event log doesn't reach back over the bucket: where
         * it starts ([oldest]), or that it has nothing.
         */
        fun eventsNote(oldest: Long?): String =
            if (oldest == null) "Opens and the timeline come from Android's event log, which has nothing yet."
            else "Opens and the timeline come from Android's event log, which starts ${dayTime(utc(oldest), utc(oldest).year != thisYear)} UTC."

        /** An hour mark of the timeline: "06" with the 24-hour setting, "6 AM" without. */
        fun hour(h: Int): String = when {
            clock24 -> "%02d".format(Locale.ROOT, h)
            h == 0 -> "12 AM"
            h < 12 -> "$h AM"
            h == 12 -> "12 PM"
            else -> "${h - 12} PM"
        }

        /** A size in bytes, as Android writes one (units of 1000): "980 B", "4.5 MB", "1.2 GB". */
        fun bytes(n: Long?): String {
            if (n == null) return NONE
            var v = n.coerceAtLeast(0L).toDouble()
            var unit = 0
            while (v >= 999.5 && unit < UNITS.lastIndex) {
                v /= 1000
                unit++
            }
            val text = if (unit == 0 || v >= 9.95) Math.round(v).toString()
            else String.format(Locale.ROOT, "%.1f", v).removeSuffix(".0")
            return "$text ${UNITS[unit]}"
        }

        /**
         * The mobile data row's value: [bytes] when Android tells it, else why not: on Android 9 ([sdk]
         * 28) Android tells an app's mobile data only with the SIM's subscriber id, which Kolahal doesn't read.
         */
        fun mobile(bytes: Long?, sdk: Int): String = when {
            bytes != null -> bytes(bytes)
            sdk < 29 -> "Not available on Android 9"
            else -> "Not available"
        }

        /** The Wi-Fi row's value: [bytes], or "Not available" when Android doesn't tell. */
        fun wifi(bytes: Long?): String = if (bytes == null) "Not available" else bytes(bytes)

        private fun dayTime(z: ZonedDateTime, year: Boolean): String =
            "${z.format(if (year) dayYear else day)} ${z.format(time)}"
    }

    private val UNITS = listOf("B", "kB", "MB", "GB", "TB")

    internal fun utc(ms: Long): ZonedDateTime = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC)
}
