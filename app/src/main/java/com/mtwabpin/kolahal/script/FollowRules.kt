// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.StatusLine

/**
 * What `follow` decides, without Android: how a status line reads as a notification ([parts], [chip]), how
 * often its plugin runs again ([every]) and when the following ends ([ended]). [LineFollower] does the rest.
 */
internal object FollowRules {
    /** Android's chip shows about this many characters; it cuts longer text. */
    const val CHIP_MAX = 7

    /** The fastest a followed plugin runs again, and the fastest while Battery Saver is on, in seconds. */
    const val MIN_EVERY = 60
    const val SAVER_EVERY = 300

    /** A line is followed for this long at most. */
    const val LONGEST_MS = 8 * 3_600_000L

    /**
     * The notification's title and text for the status line [text]. A line in two parts, with " · " or else
     * ", " between them, is split at the first: "ARS 2–1 CHE" and "67'". Any other is the title alone.
     */
    fun parts(text: String): Pair<String, String?> {
        for (between in listOf(" · ", ", ")) {
            val first = text.substringBefore(between, "").trim()
            val rest = text.substringAfter(between, "").trim()
            if (first.isNotEmpty() && rest.isNotEmpty()) return first to rest
        }
        return text.trim() to null
    }

    /** Runs and wickets, or a part of a whole: "214/3". Not a part of a date with a year. */
    private val RUNS = Regex("""(?<![\p{L}\p{N}/.,:–-])\d{1,3}/\d{1,2}(?![\p{L}\p{N}/%]|[.,]\d)""")

    /** The overs after a team's runs: "(8.5 ov)". */
    private val OVERS = Regex("""^ ?\((\d{1,3}(?:\.\d)?) ov""")

    /** Two numbers with a hyphen or a dash between them, spaces on both sides or on neither: "2–1", "½-½". Not a range of something. */
    private val SCORE = Regex(
        """(?<![\p{L}\p{N}/.,:+–-])(\d{1,3}|½)( ?)[–-]\2(\d{1,3}|½)""" +
                """(?![\p{L}\p{N}/:%°–-]|[.,]\d| ?[%°]| (?:days?|h|hours?|min|minutes?|am|pm|AM|PM)\b)""",
    )

    /** A clock time or a time left: "17:45". Not one that something started at: that says little alone. */
    private val TIME = Regex("""(?<![\p{L}\p{N}:.])(?<![Ss]ince )\d{1,2}:\d{2}(?::\d{2})?(?![\p{N}:]|[.,]\d)""")

    /** "42%", with the sign or the arrow before it. */
    private val PERCENT = Regex("""(?<![\p{L}\p{N}.,/:–-])(?:([▲▼+−-]) ?)?(\d{1,3}(?:[.,]\d+)?) ?%""")

    /** "25°C". */
    private val DEGREES = Regex("""(?<![\p{L}\p{N}.,/:–-])([+−-]?\d{1,3}(?:[.,]\d)?) ?(°[CF]?)""")

    /** "2 days", but not "2 days ago", nor the days after weeks or months. */
    private val DAYS = Regex("""(?<![\p{L}\p{N}.,/:–-])(?<!(?:week|month|year)s?,? )(\d{1,4}) days?\b(?! ago)""")

    /**
     * What the chip in Android's status bar shows for the status line [text]: a score, runs, a time, a percentage,
     * degrees or days left, [CHIP_MAX] characters at most. Null when the line has none that fits: the chip is the
     * icon alone then. A number is never cut short.
     */
    fun chip(text: String): String? = sequence<String?> {
        yield(runs(text))
        yield(SCORE.find(text)?.let { "${it.groupValues[1]}-${it.groupValues[3]}" })
        yield(TIME.find(text)?.value)
        // Of these, the one the line says first.
        val amounts = listOfNotNull(
            PERCENT.find(text)?.let { it.range.first to "${it.groupValues[1]}${it.groupValues[2]}%" },
            DEGREES.find(text)?.let { it.range.first to it.groupValues[1] + it.groupValues[2] },
            DAYS.find(text)?.let { it.range.first to "${it.groupValues[1]}d" },
        )
        yieldAll(amounts.sortedBy { it.first }.map { it.second })
        yield("today".takeIf { text.endsWith(": today") })
        yield("1d".takeIf { text.endsWith(": tomorrow") })
    }.filterNotNull().firstOrNull { it.length <= CHIP_MAX }

    /** The runs of the team that bats: of several with their overs, the one with the fewest, else the last. */
    private fun runs(text: String): String? {
        val all = RUNS.findAll(text).toList()
        val overs = all.mapNotNull { m -> OVERS.find(text.substring(m.range.last + 1))?.let { m to it.groupValues[1].toDouble() } }
        return (overs.minByOrNull { it.second }?.first ?: all.lastOrNull())?.value
    }

    /** How many seconds apart a followed plugin runs whose line asks for a run every [refresh] seconds, with Battery Saver ([saver]) on or off. */
    fun every(refresh: Int, saver: Boolean): Int = maxOf(refresh, if (saver) SAVER_EVERY else MIN_EVERY)

    /** How long until the next run, in ms, 0 when it is due: [seconds] after the [last] one, all in the same clock as [now]. Null [last]: none yet. */
    fun wait(last: Long?, seconds: Int, now: Long): Long =
        if (last == null) 0 else (last + seconds * 1000L - now).coerceAtLeast(0)

    /** "Refreshes every minute", "Refreshes every 10 minutes", "Refreshes every 90 seconds". */
    fun everyWords(seconds: Int): String = "Refreshes every " + when {
        seconds == 60 -> "minute"
        seconds == 3600 -> "hour"
        seconds % 60 == 0 -> "${seconds / 60} minutes"
        else -> "$seconds seconds"
    }

    /** Why the following ended by itself. */
    enum class End {
        /** The plugin cleared its line. */
        CLEARED,

        /** The line asked for refreshes, and was set again without: a match is over. */
        DONE,

        /** It was followed for [LONGEST_MS]. */
        TIME,

        /** The plugin was deleted, switched off, or changed so that it sets no line any more. */
        DELETED, OFF, NO_STATUS,
    }

    /** What there is of a followed plugin now. */
    data class Plugin(val on: Boolean, val setsStatus: Boolean)

    /**
     * Why it ends now, or null when it goes on. [plugin] is null when it was deleted, and [line] when it has no line.
     * [asked]: its line has asked for refreshes since it is followed. [followedMs]: for how long it is.
     */
    fun ended(plugin: Plugin?, line: StatusLine?, asked: Boolean, followedMs: Long): End? = when {
        plugin == null -> End.DELETED
        !plugin.on -> End.OFF
        line == null -> if (plugin.setsStatus) End.CLEARED else End.NO_STATUS
        asked && line.refresh == null -> End.DONE
        followedMs >= LONGEST_MS -> End.TIME
        else -> null
    }

    /** The log's line about [end] of the plugin [name], whose last line was [last]. */
    fun endText(end: End, name: String, last: String): String = when (end) {
        End.CLEARED, End.DONE -> "$name ended: $last\nStopped following"
        End.TIME -> "Stopped following $name\nIt was followed for 8 hours"
        End.DELETED -> "Stopped following $name\nThe plugin was deleted"
        End.OFF -> "Stopped following $name\nThe plugin is off"
        End.NO_STATUS -> "Stopped following $name\nIt no longer sets a status line"
    }
}
