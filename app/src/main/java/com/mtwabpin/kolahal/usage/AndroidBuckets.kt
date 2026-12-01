/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.usage

import com.mtwabpin.kolahal.data.TimeFormats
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
 * - The phone's own row is Android's EventStats of the same interval, matched by `firstTimeStamp`:
 *   screen on (SCREEN_INTERACTIVE's total time) and unlocks (KEYGUARD_HIDDEN's count).
 * - Every time is written in UTC ([Words]); a field Android 9 doesn't have, or a "last" time of 0
 *   (not known), is [NONE].
 *
 * Elsewhere Kolahal counts from local midnight (`usage`, the Screen time card); this is the one place
 * that shows Android's buckets as they are.
 */
object AndroidBuckets {
    /** Android's `UsageEvents.Event.SCREEN_INTERACTIVE`: the screen was on, for an EventStats' total time. */
    const val SCREEN_INTERACTIVE = 15

    /** Android's `UsageEvents.Event.KEYGUARD_HIDDEN`: an unlock, for an EventStats' count. */
    const val KEYGUARD_HIDDEN = 18

    /** How many apps a bucket shows on the list; "All N apps" has the rest. */
    const val TOP = 5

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
     * [apps] the most in front first, and the phone's [screenOn] time and [unlocks] (null when Android
     * gives no EventStats of that kind for it).
     */
    data class Bucket(
        val start: Long,
        val end: Long,
        val open: Boolean,
        val apps: List<App>,
        val screenOn: Long?,
        val unlocks: Int?,
    ) {
        /** The apps the list shows: the [TOP] most in front. */
        val top: List<App> get() = apps.take(TOP)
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
            Bucket(
                start = start,
                end = rows.maxOf { it.end },
                open = start == newest,
                apps = apps,
                screenOn = own.filter { it.type == SCREEN_INTERACTIVE }.takeIf { it.isNotEmpty() }?.sumOf { it.total },
                unlocks = own.filter { it.type == KEYGUARD_HIDDEN }.takeIf { it.isNotEmpty() }?.sumOf { it.count },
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
     * The words the screen shows, in UTC: [clock24] the app's 24-hour setting, [now] when the buckets
     * were read (a year shows when it isn't this one).
     */
    class Words(clock24: Boolean, now: Long, private val locale: Locale = Locale.getDefault()) {
        private val clock = TimeFormats.clock(clock24)
        private val thisYear = utc(now).year
        private val day = DateTimeFormatter.ofPattern("d MMM", locale)
        private val dayYear = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
        private val time = DateTimeFormatter.ofPattern(clock, locale)

        /** "Bucket 1 Dec 00:00 – 2 Dec 00:00 UTC", and "· open" after the newest. */
        fun header(b: Bucket): String {
            val from = utc(b.start)
            val to = utc(b.end)
            val year = from.year != thisYear || to.year != thisYear
            val open = if (b.open) " · open" else ""
            return "Bucket ${dayTime(from, year)} – ${dayTime(to, year)} UTC$open"
        }

        /** The phone's row: "Screen on 6h 12m · 58 unlocks", either alone; null when Android has neither. */
        fun phone(b: Bucket): String? = listOfNotNull(
            b.screenOn?.let { "Screen on ${span(it)}" },
            b.unlocks?.let { if (it == 1) "1 unlock" else "$it unlocks" },
        ).takeIf { it.isNotEmpty() }?.joinToString(" · ")

        /** A time span: "1h 22m", "3m", "40s" under a minute, "<1s" under a second; [NONE] when Android doesn't have it. */
        fun span(ms: Long?): String = when {
            ms == null -> NONE
            ms in 1L until 1_000L -> "<1s"
            ms in 1_000L until 60_000L -> "${ms / 1000}s"
            else -> TimeFormats.duration(ms)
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

        /** The line under an app on the list: "visible 1h 22m · service 3m · last used 09:12 UTC". No service time, no service. */
        fun summary(b: Bucket, app: App): String {
            val last = at(b, app.lastUsed).let { if (it == NONE) it else "$it UTC" }
            return listOfNotNull(
                "visible ${span(app.visible)}",
                if (app.service == 0L) null else "service ${span(app.service)}",
                "last used $last",
            ).joinToString(" · ")
        }

        /** The last row of a bucket: "All 27 apps", "1 app". */
        fun all(b: Bucket): String = if (b.apps.size == 1) "1 app" else "All ${b.apps.size} apps"

        /** The fields of one app on its bucket's page: each name and its value, in Android's order. */
        fun fields(b: Bucket, app: App): List<Pair<String, String>> = listOf(
            "In front" to span(app.inFront),
            "Visible" to span(app.visible),
            "Service" to span(app.service),
            "Last used" to at(b, app.lastUsed),
            "Last visible" to at(b, app.lastVisible),
            "Last service" to at(b, app.lastService),
        )

        private fun dayTime(z: ZonedDateTime, year: Boolean): String =
            "${z.format(if (year) dayYear else day)} ${z.format(time)}"
    }

    private fun utc(ms: Long): ZonedDateTime = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC)
}
