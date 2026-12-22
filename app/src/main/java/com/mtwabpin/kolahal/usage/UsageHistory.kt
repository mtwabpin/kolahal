// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.usage

import android.app.usage.UsageEvents
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import androidx.annotation.VisibleForTesting
import com.mtwabpin.kolahal.usage.UsageHistory.LOOK_BACK_DAYS
import java.time.LocalDate
import java.time.ZoneId

/**
 * Which days Android still has usage data for (Usage Access).
 * - Android keeps the events of the last days only: about 10 on many phones. A day before that has
 *   no data, and is not a day with 0 unlocks or no screen time.
 * - The oldest day with events is cut: its data starts in the middle of the day. So the first day
 *   that counts is the day after it ([firstDay]).
 * - The `unlocks` and `usage` commands, and `device.unlocks(days)`, leave out days with no data, and
 *   average over the days that have it.
 */
object UsageHistory {
    /** How far back to look for the oldest events. Android keeps far fewer days than this. */
    private const val LOOK_BACK_DAYS = 45L

    /**
     * [firstDay] as found, with the day and the time it was found. Found again after an hour: Android
     * drops its oldest day at an hour of its own (midnight UTC on many phones), not at local midnight.
     */
    @Volatile
    private var found: Triple<LocalDate, LocalDate, Long>? = null

    private const val FOUND_FOR_MS = 3_600_000L

    /** Tests set this: the first day with data, without asking Android. */
    @VisibleForTesting
    @Volatile
    var firstDayForTests: (() -> LocalDate?)? = null

    /**
     * The first whole day Android has usage events for, or null when it has none (no usage access,
     * or nothing recorded yet). Today has data from then on.
     */
    fun firstDay(context: Context, today: LocalDate = LocalDate.now()): LocalDate? {
        firstDayForTests?.let { return it() }
        val now = System.currentTimeMillis()
        found?.takeIf { it.first == today && now - it.third in 0 until FOUND_FOR_MS }
            ?.let { return it.second }
        val first = oldestDayWithEvents(context, today)?.plusDays(1)?.let { minOf(it, today) }
        // None found is not kept: usage access may be allowed in a moment.
        if (first != null) found = Triple(today, first, now)
        return first
    }

    /** Whether [day] has usage data: a day from [firstDay] to today. */
    fun hasData(context: Context, day: LocalDate, today: LocalDate = LocalDate.now()): Boolean {
        val first = firstDay(context, today) ?: return day == today
        return day in first..today
    }

    /** The days of the last [days] (up to today) that have data, the oldest first. Today is always there. */
    fun days(context: Context, days: Int, today: LocalDate = LocalDate.now()): List<LocalDate> =
        (days - 1 downTo 0).map { today.minusDays(it.toLong()) }
            .filter { it == today || hasData(context, it, today) }

    /** The oldest day, back to [LOOK_BACK_DAYS], that has any usage event. */
    private fun oldestDayWithEvents(context: Context, today: LocalDate): LocalDate? =
        oldestEvent(context, today)?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }

    /**
     * The time of Android's oldest usage event, back to [LOOK_BACK_DAYS] before [today], or null when it
     * has none (no usage access, or nothing recorded yet): where Android's event log starts. The Usage
     * screen counts opens only in buckets after it ([BucketEvents.covers]).
     */
    fun oldestEvent(context: Context, today: LocalDate = LocalDate.now()): Long? {
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val zone = ZoneId.systemDefault()
        for (back in LOOK_BACK_DAYS downTo 0) {
            val day = today.minusDays(back)
            val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val until = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            firstEvent(usage, from, until)?.let { return it }
        }
        return null
    }

    /** The time of Android's first event in [from, until), or null with none. From Android 15 it reads only the screen and lock events, and screens coming to the front. */
    private fun firstEvent(usage: UsageStatsManager, from: Long, until: Long): Long? =
        runCatching {
            val events = if (Build.VERSION.SDK_INT >= 35) {
                usage.queryEvents(
                    UsageEventsQuery.Builder(from, until).setEventTypes(
                        UsageEvents.Event.SCREEN_INTERACTIVE,
                        UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                        UsageEvents.Event.KEYGUARD_SHOWN,
                        UsageEvents.Event.KEYGUARD_HIDDEN,
                        UsageEvents.Event.ACTIVITY_RESUMED,
                    ).build(),
                )
            } else {
                usage.queryEvents(from, until)
            }
            if (events?.hasNextEvent() == true) UsageEvents.Event().also { events.getNextEvent(it) }.timeStamp
            else null
        }.getOrNull()
}
