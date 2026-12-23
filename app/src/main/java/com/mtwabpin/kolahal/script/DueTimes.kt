// LAST_UPDATED: [2026-12-23 Wed 19:32]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * One daily time of a plugin, and how far it is done.
 * - [from]: every moment of [time] up to here is done. The next one after it is the one that is due.
 * - [ran]: whether a run brought [from] there. Otherwise it is when the time was set.
 * - [later]: set after the clock went back a long way: how far the time was done by the clock before. 0 otherwise.
 */
internal data class DailyTime(val time: String, val from: Long, val ran: Boolean = false, val later: Long = 0)

/**
 * Which daily times (`@at`) of a plugin are due. An alarm only says "look now": what runs is decided
 * here, from what is stored, so each due moment runs once, whatever happens to the alarm:
 *
 * | What happens                                   | The run at 07:00                                        |
 * |------------------------------------------------|---------------------------------------------------------|
 * | The alarm is exact, or up to an hour late      | One, when the alarm comes                               |
 * | Home is opened in between, alarms are set again | The alarm stays due, and Android sends it at once: one  |
 * | Two alarms come for it, or one during a sync   | The first claims the moment, the second finds none      |
 * | The phone was off at 07:00                     | One, late, after the start                              |
 * | It was off for days                            | One, not one for each day                               |
 * | It was off at 07:00 and at 23:00               | Both, one after the other, in the order they were due   |
 * | The clock goes forward past 07:00              | One, at once                                            |
 * | The clock goes back past 07:00, it ran         | None again: that moment is done                         |
 * | The clock goes back past 07:00, it hadn't run  | One, when the clock gets there                          |
 * | The clock is years wrong at a start, then right | None again for what ran before                          |
 * | The time zone moves east past 07:00            | One, at once                                            |
 * | The time zone moves west after it ran          | One at 07:00 there: that is another moment              |
 * | The clocks change for summer or winter         | One each day; 02:30 runs once, also if it comes twice   |
 * | The time is added after 07:00                  | The first one tomorrow                                  |
 * | Another time is added or removed               | It keeps its moment                                     |
 *
 * There is no Android and no clock here. The caller ([ScriptScheduler]) passes the time, keeps the list
 * and sets the alarms, all under one lock.
 */
internal object DueTimes {
    /** An alarm may come a moment before its time. */
    private const val EARLY_MS = 1_000L

    /** A clock set back by less than this keeps what ran as done. With more, waiting for it would leave out a day or years. */
    private const val BACK_MS = 23 * 3_600_000L

    /** Reads what [write] wrote. A bare "07:00", as Kolahal up to 1.15 kept it, starts at [now]. */
    fun read(text: String?, now: Long): List<DailyTime> =
        text.orEmpty().split(',').filter { it.isNotBlank() }.map { entry ->
            val parts = entry.split(' ')
            DailyTime(
                parts[0],
                parts.getOrNull(1)?.toLongOrNull() ?: now,
                parts.getOrNull(2) == "1",
                parts.getOrNull(3)?.toLongOrNull() ?: 0,
            )
        }

    fun write(times: List<DailyTime>): String =
        times.joinToString(",") { "${it.time} ${it.from} ${if (it.ran) 1 else 0} ${it.later}" }

    /** [times] once the plugin's daily times are [wanted]: one that stays keeps its moment, and an added one starts at [now]. */
    fun follow(times: List<DailyTime>, wanted: List<String>, now: Long): List<DailyTime> =
        wanted.map { time -> times.find { it.time == time }?.let { settle(it, now) } ?: DailyTime(time, now) }

    /** The moment [time] is due in [zone]: when its alarm goes off. It may have passed. */
    fun due(time: DailyTime, zone: ZoneId): Long {
        val from = Instant.ofEpochMilli(time.from).atZone(zone)
        return time.from + ScriptScheduler.millisUntil(time.time, from)
    }

    /**
     * Takes every time of [times] whose moment has come at [now]: the ones to run, in the order they were
     * due, and the list to keep. The caller stores the list before it starts a run, so nothing runs twice.
     */
    fun claim(times: List<DailyTime>, now: Long, zone: ZoneId): Pair<List<String>, List<DailyTime>> {
        val up = now + EARLY_MS
        val settled = times.map { settle(it, now) }
        val owed = settled.filter { due(it, zone) <= up }
        val kept = settled.map { if (it in owed) DailyTime(it.time, maxOf(now, last(it.time, up, zone)), ran = true) else it }
        return owed.map { it.time }.sortedBy { last(it, up, zone) } to kept
    }

    /** The last moment of [time] in [zone] that isn't after [now]. */
    private fun last(time: String, now: Long, zone: ZoneId): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val clock = LocalTime.parse(time)
        fun on(back: Long) = today.minusDays(back).atTime(clock).atZone(zone).toInstant().toEpochMilli()
        return on(0).takeIf { it <= now } ?: on(1)
    }

    /** [time] after the clock may have been set to another time, so that [DailyTime.from] fits [now]. */
    private fun settle(time: DailyTime, now: Long): DailyTime = when {
        // The clock is right again, after a start with a wrong one.
        time.later in 1..now -> DailyTime(time.time, maxOf(time.from, time.later), ran = true)
        time.from <= now -> time
        time.ran && time.from - now < BACK_MS -> time
        // Set back far, or before anything ran: it goes on from here.
        else -> DailyTime(time.time, now, later = maxOf(time.later, if (time.ran) time.from else 0))
    }
}
