// LAST_UPDATED: [2026-12-02 Wed 01:59]
// REVIEWED: no
package com.mtwabpin.kolahal.usage

import com.mtwabpin.kolahal.usage.AndroidBuckets.Bucket
import com.mtwabpin.kolahal.usage.AppSessions.Companion.Event
import com.mtwabpin.kolahal.usage.AppSessions.Companion.Session

/**
 * What the Usage screen (`gui usage`) takes from Android's event log for one of Android's buckets:
 * each app's opens and longest session, and the Day bucket's timeline. Pure, so JVM tests cover it
 * (BucketEventsTest).
 * - The sessions are [AppSessions]', as `usage` finds them: an app opens when it comes to the front
 *   after another app, after the screen was off, or after a while away. Here they are cut to the
 *   bucket's own start and end, in UTC as Android has them, not to local days.
 * - Android keeps its event log for some days only. A bucket counts only when the log reaches back
 *   over all of it ([covers]); elsewhere the screen shows no opens and no timeline.
 * - The events are read from [AppSessions.LOOK_BEFORE_MS] before the bucket ([readFrom]), so an app
 *   already in front at its start has its time from there; it wasn't opened in the bucket.
 */
object BucketEvents {
    /** A Day bucket's timeline is this long: a day from its start. */
    const val DAY_MS = 86_400_000L

    /** How many apps the timeline colours; the rest are "Other". */
    const val TIMELINE_APPS = 5

    /** Whether Android's event log, whose oldest event is at [oldest] (null: none), reaches back over all of [b]. */
    fun covers(oldest: Long?, b: Bucket): Boolean = oldest != null && oldest <= b.start

    /** Where the events for [b] are read from: a while before it, for the app already in front at its start. */
    fun readFrom(b: Bucket): Long = b.start - AppSessions.LOOK_BEFORE_MS

    /**
     * One bucket's use from the event log: its [start] (the bucket's), and every app's [sessions] in it,
     * cut to it, in time order.
     */
    class Use(val start: Long, val sessions: List<Session>) {
        /** How often each app was opened in the bucket, by package. An app not opened isn't in it. */
        val opens: Map<String, Int> = sessions.filter { it.opened }.groupingBy { it.pkg }.eachCount()

        /** Each app's longest session in the bucket, by package. */
        val longest: Map<String, Long> =
            sessions.groupBy { it.pkg }.mapValues { (_, s) -> s.maxOf { it.end - it.start } }
    }

    /** [b]'s use from [events], read from [readFrom] to its end, in time order. */
    fun use(events: List<Event>, b: Bucket): Use {
        val from = readFrom(b)
        val (all, _) = AppSessions.sessions(events, from, b.end)
        return Use(b.start, AppSessions.clip(all, b.start, b.end))
    }

    /** One stretch of the timeline: the app [pkg] (null: one of the others), from [from] to [to], each 0 to 1 along it. */
    data class Segment(val pkg: String?, val from: Float, val to: Float)

    /** An hour mark under the timeline: [at], 0 to 1 along it, for the UTC hour [hour]. */
    data class Tick(val at: Float, val hour: Int)

    /**
     * A day's timeline: [apps] are the coloured apps, the most in front first; [other] is whether any
     * session belongs to the rest; [segments] the sessions, cut to the day; [ticks] the hour marks.
     */
    data class Timeline(
        val from: Long,
        val until: Long,
        val apps: List<String>,
        val other: Boolean,
        val segments: List<Segment>,
        val ticks: List<Tick>,
    )

    /**
     * The timeline of [use] over a day from [from]: each session a segment, cut at the day's edges.
     * The [TIMELINE_APPS] apps of [order] (packages, the most in front first) that have a session
     * keep their own colour; every other session is "Other". The screen-off gaps have no segment.
     * The hour marks are at 00, 06, 12 and 18 UTC.
     */
    fun timeline(use: Use, order: List<String>, from: Long): Timeline {
        val until = from + DAY_MS
        val inDay = AppSessions.clip(use.sessions, from, until)
        val seen = inDay.mapTo(HashSet()) { it.pkg }
        val apps = order.filter { it in seen }.take(TIMELINE_APPS)
        val coloured = apps.toSet()
        fun along(t: Long) = ((t - from).toFloat() / DAY_MS).coerceIn(0f, 1f)
        val segments = inDay.map { s ->
            Segment(s.pkg.takeIf { it in coloured }, along(s.start), along(s.end))
        }
        return Timeline(
            from = from,
            until = until,
            apps = apps,
            other = inDay.any { it.pkg !in coloured },
            segments = segments,
            ticks = ticks(from, until),
        )
    }

    /** The marks at 00, 06, 12 and 18 UTC in [from, until), each with its place along it. */
    fun ticks(from: Long, until: Long): List<Tick> {
        val six = 6 * 3_600_000L
        val first = Math.floorDiv(from + six - 1, six) * six
        return generateSequence(first) { it + six }.takeWhile { it < until }.map { t ->
            Tick(((t - from).toFloat() / (until - from)), AndroidBuckets.utc(t).hour)
        }.toList()
    }
}
