// LAST_UPDATED: [2026-12-25 Fri 00:53]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import com.mtwabpin.kolahal.productivity.TimeSpec
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * What `mute <app> [<time>]` says ([com.mtwabpin.kolahal.data.Lab.Feature.MUTE_FOR]): `whatsapp 1h`, `google maps until fri`,
 * `signal tomorrow 9:00`. The time is written as `remind` takes it ([TimeSpec.parseWhen]), so a day alone is its 9:00. Pure.
 */
object MuteTime {
    /** The words that name the app, its profile's flag among them, and when the mute ends, in milliseconds: null for one that stays. */
    data class Read(val app: List<String>, val until: Long?)

    /** Words that may stand before the time: `for 1h`, `until fri`. */
    private val BEFORE = setOf("for", "until", "till")

    /**
     * Reads [args] at [now]. The time is the longest end of the line that is one as a whole, and the first word is always the
     * app's: an app called Today can be muted. Words that are no time, or one that is past, belong to the name.
     */
    fun read(args: List<String>, now: Long, zone: ZoneId): Read {
        val (flags, words) = args.partition { it.startsWith("-") }
        for (i in 1 until words.size) {
            val time = words.drop(if (words[i].lowercase() in BEFORE) i + 1 else i)
            return Read(words.take(i) + flags, end(time, now, zone) ?: continue)
        }
        return Read(args, null)
    }

    private fun end(time: List<String>, now: Long, zone: ZoneId): Long? {
        if (time.isEmpty()) return null
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        val read = TimeSpec.parseWhen(time, local)?.takeIf { it.consumed == time.size } ?: return null
        // A span is counted in real time: over a clock change, the time of day would be an hour off.
        return TimeSpec.relativeSeconds(time)?.let { now + it * 1_000 } ?: read.at.atZone(zone).toInstant().toEpochMilli()
    }
}
