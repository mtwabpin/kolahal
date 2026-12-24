// LAST_UPDATED: [2026-12-25 Fri 00:46]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * What the phone says of the time: its [clock], which anybody can set, in milliseconds since 1970, and how long it has
 * been [up], in milliseconds, since its start number [boot] (null when Android doesn't say).
 */
internal data class Clocks(val clock: Long, val up: Long, val boot: Int?)

/**
 * The last time a repeating reminder went off: the time it was set for ([at]), and what the phone said [then]. A clock
 * that was ahead and is set back shows by it: it said a later time than it does now. Pure.
 */
internal data class WentOff(val at: Long, val then: Clocks) {
    /**
     * Whether the reminder isn't to go off at [next]: it went off for that very time, and would do so again within an hour,
     * as when the clock is set back a few minutes. The hour is counted by the time since the phone's start, which a wrong
     * clock doesn't change. With anything unknown, as after a restart, it goes off: twice is better than not at all.
     */
    fun holdsBack(next: Long, now: Clocks): Boolean =
        next == at && now.boot != null && now.boot == then.boot && (now.up - then.up) + (next - now.clock) < HOUR_MS

    /** As it is stored, for [read]: when it was set for, the clock, the time since the start, and the start's number. */
    fun write(): String = "$at;${then.clock};${then.up};${then.boot ?: ""}"

    /** Where a reminder goes after the clock was set back: its next time ([at]), and the note to keep of it ([went]). */
    data class Back(val at: Long, val went: WentOff)

    companion object {
        private const val HOUR_MS = 3_600_000L

        /** What [write] wrote, or null for anything else. */
        fun read(text: String?): WentOff? = runCatching {
            val (at, clock, up, boot) = text!!.split(';')
            WentOff(at.toLong(), Clocks(clock.toLong(), up.toLong(), boot.toIntOrNull()))
        }.getOrNull()

        /**
         * Where [r] goes when the clock says less [now] than when it last [went] off; null when it doesn't.
         * Its next time was worked out from the later clock, so it can be a year away: it goes off at the first of its
         * times after [now] instead, but for one held back ([holdsBack]).
         *
         * One that isn't held back is done for this clock, and its note says so: a later day chosen for it since stays.
         * A clock set back in steps (the year, then the month) is less again at each, and moves it again.
         */
        fun afterClockBack(r: Reminder, went: WentOff?, now: Clocks, zone: ZoneId): Back? {
            val rule = r.repeat ?: return null
            if (went == null || went.then.clock <= now.clock || r.at <= now.clock) return null
            fun ms(at: LocalDateTime): Long = at.atZone(zone).toInstant().toEpochMilli()
            val time = ReminderScheduler.timeOf(r, Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime())
            val first = Repeat.next(rule, time, LocalDateTime.ofInstant(Instant.ofEpochMilli(now.clock), zone))
            return if (went.holdsBack(ms(first), now)) Back(minOf(ms(Repeat.next(rule, time, first)), r.at), went)
            else Back(minOf(ms(first), r.at), went.copy(then = went.then.copy(clock = now.clock)))
        }
    }
}
