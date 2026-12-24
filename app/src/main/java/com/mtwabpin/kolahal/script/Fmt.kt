// LAST_UPDATED: [2026-12-25 Fri 01:30]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import java.time.Instant
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * `fmt.tag`, `fmt.link`, `fmt.bar`, `fmt.bars`, `fmt.ranges`, `fmt.stats` and the time words
 * (`fmt.clock`, `fmt.day`, `fmt.ago`, `fmt.duration`), for both engines. They pass their arguments
 * as Kotlin values (strings, numbers, lists and maps) and a way to turn a value into text as the
 * script would show it ([text]). A wrong argument is an error for the script that says what to pass.
 * [now] is the moment the time words are seen from, with the phone's zone, language and 24-hour
 * setting: the run's ([HostApi.now]).
 */
internal class Fmt(
    private val now: () -> TimeFormats.Now = { TimeFormats.Now.system(clock24 = false) },
    private val text: (Any?) -> String,
) {

    /** `fmt.tag(text)` in the accent color, or `fmt.tag(role, text)`. */
    fun tag(args: List<Any?>): String {
        if (args.size < 2) return StyledText.tag(StyledText.ColorRole.ACCENT, text(args.getOrNull(0)))
        return StyledText.tag(role("fmt.tag", args[0]), text(args[1]))
    }

    /** `fmt.link(text, url)`. The address is checked when the line is logged. */
    fun link(args: List<Any?>): String {
        val url = args.getOrNull(1) as? String
            ?: throw IllegalArgumentException("fmt.link expects (text, url)\nThe text it shows, then the link's address")
        return StyledText.link(url, text(args.getOrNull(0)))
    }

    /** `fmt.bar(value, { max, color })`. */
    fun bar(args: List<Any?>): String {
        val value = number("fmt.bar", args.getOrNull(0), "a value")
        val opts = options("fmt.bar", args.getOrNull(1), setOf("max", "color"))
        val max = opts["max"]?.let { number("fmt.bar", it, "max") } ?: 1.0
        return StyledText.bar(value, max, opts["color"]?.let { role("fmt.bar", it) })
    }

    /** `fmt.bars(rows, { max, color, unit })`: each row is a list, label, value and text? in this order. */
    fun bars(args: List<Any?>): String {
        val call = "fmt.bars"
        val opts = options(call, args.getOrNull(1), setOf("max", "color", "unit"))
        val rows = rows(call, args.getOrNull(0), "label, value, text?").map { r ->
            StyledText.BarRow(
                text(r.getOrNull(0)),
                number(call, r.getOrNull(1), "each row's value"),
                r.getOrNull(2)?.let(text)
            )
        }
        return StyledText.bars(
            rows,
            opts["max"]?.let { number(call, it, "max") },
            opts["color"]?.let { role(call, it) },
            opts["unit"]?.let(text).orEmpty()
        )
    }

    /** `fmt.ranges(rows, { min, max, color, unit })`: each row is a list, label, low, high, lowText? and highText? in this order. */
    fun ranges(args: List<Any?>): String {
        val call = "fmt.ranges"
        val opts = options(call, args.getOrNull(1), setOf("min", "max", "color", "unit"))
        val rows = rows(call, args.getOrNull(0), "label, low, high").map { r ->
            StyledText.RangeRow(
                text(r.getOrNull(0)),
                number(call, r.getOrNull(1), "each row's low"),
                number(call, r.getOrNull(2), "each row's high"),
                r.getOrNull(3)?.let(text),
                r.getOrNull(4)?.let(text),
            )
        }
        return StyledText.ranges(
            rows,
            opts["min"]?.let { number(call, it, "min") },
            opts["max"]?.let { number(call, it, "max") },
            opts["color"]?.let { role(call, it) },
            opts["unit"]?.let(text).orEmpty(),
        )
    }

    /** `fmt.stats(items)`: each item is a list, value and label in this order; the first is big. */
    fun stats(args: List<Any?>): String =
        StyledText.stats(
            rows(
                "fmt.stats",
                args.getOrNull(0),
                "value, label"
            ).map { r -> text(r.getOrNull(0)) to (r.getOrNull(1)?.let(text) ?: "") })

    /**
     * `fmt.clock(t)`: the time of day of [t], in seconds, as Kolahal writes it: `15:00`, or `3:00 PM`
     * without the 24-hour setting. The Agenda card and the header write a time so ([TimeFormats.clockFormat]).
     */
    fun clock(args: List<Any?>): String {
        val now = now()
        return TimeFormats.clockFormat(now.clock24, now.locale).format(at("fmt.clock", args.getOrNull(0), now))
    }

    /**
     * `fmt.day(t)`: the day of [t], in seconds, as the Agenda card heads it: `Today`, `Tomorrow`,
     * `Yesterday`, else `Tue 20 Oct`, with the year when it isn't this one ([TimeFormats.dayName]).
     */
    fun day(args: List<Any?>): String {
        val now = now()
        return TimeFormats.dayName(at("fmt.day", args.getOrNull(0), now).toLocalDate(), now.today, now.locale)
    }

    /**
     * `fmt.ago(t)`: how long ago [t], in seconds, was, as the Feeds page says it: `now`, `12 min`,
     * `2 h`, `3 d`, then the day ([TimeFormats.age]). A time still to come is `now`.
     */
    fun ago(args: List<Any?>): String {
        val now = now()
        return TimeFormats.age(millis("fmt.ago", args.getOrNull(0), "the time"), now.ms, now.zone, now.locale)
    }

    /**
     * `fmt.duration(s)`: a span of [s] seconds as `usage` writes screen time: `4h 12m`, `3h`, `38m`
     * ([TimeFormats.duration]). Under a minute is `0m`. A span below 0 starts with a minus sign.
     */
    fun duration(args: List<Any?>): String {
        val ms = millis("fmt.duration", args.getOrNull(0), "the span")
        val words = TimeFormats.duration(abs(ms))
        return if (ms < 0 && words != "0m") "-$words" else words
    }

    /** [value], a time in seconds, as a moment in [now]'s zone. */
    private fun at(call: String, value: Any?, now: TimeFormats.Now): ZonedDateTime =
        Instant.ofEpochMilli(millis(call, value, "the time")).atZone(now.zone)

    /**
     * [value], a number of seconds, in milliseconds. A number past [MAX_SECONDS] either way is an
     * error: it is most likely milliseconds (`Date.now()`), and a time that far off has no day.
     */
    private fun millis(call: String, value: Any?, what: String): Long =
        Companion.millis(call, number(call, value, what), what)

    private fun role(call: String, value: Any?): StyledText.ColorRole =
        color(call, value as? String, shown = text(value))

    private fun number(call: String, value: Any?, what: String): Double = when (value) {
        is Number -> value.toDouble()
        else -> throw IllegalArgumentException(
            "$call: $what must be a number, not ${
                if (value == null) "nothing" else "'${
                    text(
                        value
                    )
                }'"
            }"
        )
    }

    /** The options table, with only the keys [known]. Another key is an error, so a typo (`color`) doesn't pass unseen. */
    private fun options(call: String, value: Any?, known: Set<String>): Map<String, Any?> {
        if (value == null) return emptyMap()
        val map = value as? Map<*, *>
            ?: if (value is List<*> && value.isEmpty()) emptyMap<String, Any?>() else
                throw IllegalArgumentException("$call: its options must be a table/object\nOptions: ${known.joinToString()}")
        return map.entries.associate { (k, v) ->
            val key = k.toString()
            if (key !in known) throw IllegalArgumentException("$call: no option '$key'\nOptions: ${known.joinToString()}")
            key to v
        }
    }

    /** A list of rows, each a list. An empty table (Lua can't tell it from an empty map) is no rows. */
    private fun rows(call: String, value: Any?, row: String): List<List<Any?>> {
        val bad = "$call expects a list of rows, each a list in this order: $row"
        val list = Json.listOrNull(value) ?: throw IllegalArgumentException(bad)
        return list.map { r -> Json.rowOrNull(r, MAX_ROW) ?: throw IllegalArgumentException(bad) }
    }

    companion object {
        /** The most values a row of [rows] has: a range's. */
        private const val MAX_ROW = 5

        /**
         * The most seconds a time or a span may have either way: about the year 5138. Today in
         * milliseconds is more than ten times as much.
         */
        const val MAX_SECONDS = 100_000_000_000.0

        /** [seconds] in milliseconds, for [call]. NaN, and a number past [MAX_SECONDS] either way, are errors. */
        fun millis(call: String, seconds: Double, what: String): Long {
            if (seconds.isNaN()) throw IllegalArgumentException("$call: $what must be a number, not NaN")
            if (!(abs(seconds) < MAX_SECONDS)) throw IllegalArgumentException(
                "$call: $what must be in seconds, not milliseconds\nDivide Date.now() by 1000"
            )
            return (seconds * 1000).toLong()
        }

        /**
         * The color with the role [name], for [call] (`fmt.color`, `fmt.tag`, …). If there is no such
         * role, the script gets an error that lists the roles. [shown] is the name as the error quotes it.
         */
        fun color(call: String, name: String?, shown: String? = name): StyledText.ColorRole =
            name?.let(StyledText.ColorRole::named)
                ?: throw IllegalArgumentException("$call: no color '$shown'\nColors: ${StyledText.ColorRole.entries.joinToString { it.role }}")
    }
}
