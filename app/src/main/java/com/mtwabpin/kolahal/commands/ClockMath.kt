// LAST_UPDATED: [2026-12-24 Thu 11:34]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs

/**
 * Sums with times of day and spans, for the `=` calculator: `18:00 - 9:30`, `9:30 + 1h45m`, `22:15 to 6:40`,
 * `1h45m + 50m`, `now + 90 min`. Pure.
 */
object ClockMath {
    private const val DAY = 24 * 3600L

    /** A time of day in seconds from midnight, or a span in seconds. */
    private class Term(val seconds: Long, val span: Boolean, val half: Boolean = false)

    private val CLOCK = Regex("(\\d{1,2})(?::(\\d{2}))?(?::(\\d{2}))?\\s*(am|pm)?(?![\\w:.])", RegexOption.IGNORE_CASE)
    private val SPAN_PART = Regex("(\\d+(?:\\.\\d+)?)\\s*(hours?|hrs?|h|minutes?|mins?|min|m|seconds?|secs?|s|days?|d)(?![a-z])\\s*", RegexOption.IGNORE_CASE)
    private val OPERATOR = Regex("\\s*([-+−–]|to(?=\\s)|until(?=\\s))\\s*", RegexOption.IGNORE_CASE)

    /**
     * The answer to [text] at [now], or null when it is no such sum. It is a time of day (`11:15`, or `11:15 am` when the
     * line writes one so) or a span (`8h 30m`). A time before the one taken from it is the next day's: `22:00 to 6:00` is 8h.
     */
    fun answer(text: String, now: LocalTime): String? {
        val line = text.trim()
        var at = 0
        var half = false

        fun term(): Term? {
            if (line.startsWith("now", at, ignoreCase = true) && line.getOrNull(at + 3)?.isLetterOrDigit() != true) {
                at += 3
                return Term(now.toSecondOfDay() / 60 * 60L, span = false)
            }
            var seconds = 0.0
            val start = at
            while (true) {
                val part = SPAN_PART.matchAt(line, at) ?: break
                seconds += part.groupValues[1].toDouble() * when (part.groupValues[2].lowercase(Locale.ROOT).first()) {
                    'd' -> DAY.toDouble()
                    'h' -> 3600.0
                    'm' -> 60.0
                    else -> 1.0
                }
                at = part.range.last + 1
            }
            if (at > start) return Term(seconds.toLong(), span = true).takeIf { seconds < 1e9 }
            val m = CLOCK.matchAt(line, at) ?: return null
            val (hourText, minute, second, ampm) = m.destructured
            if (minute.isEmpty() && ampm.isEmpty()) return null
            val hour = hourText.toInt()
            if (minute.isNotEmpty() && minute.toInt() > 59 || second.isNotEmpty() && second.toInt() > 59) return null
            if (if (ampm.isEmpty()) hour > 24 else hour !in 1..12) return null
            val of24 = if (ampm.isEmpty()) hour else hour % 12 + if (ampm.equals("pm", ignoreCase = true)) 12 else 0
            if (ampm.isNotEmpty()) half = true
            at = m.range.last + 1
            return Term(of24 * 3600L + (minute.toIntOrNull() ?: 0) * 60 + (second.toIntOrNull() ?: 0), span = false)
        }

        var total = term() ?: return null
        var sums = 0
        while (at < line.length) {
            val op = OPERATOR.matchAt(line, at) ?: return null
            at = op.range.last + 1
            val right = term() ?: return null
            sums++
            total = when (op.groupValues[1].lowercase(Locale.ROOT)) {
                // `5:30 + 2:15`: the second is a length of time.
                "+" -> Term(total.seconds + right.seconds, total.span && right.span)
                "to", "until" -> if (total.span || right.span) return null else Term(Math.floorMod(right.seconds - total.seconds, DAY), true)
                else -> when {
                    !total.span && !right.span -> Term(Math.floorMod(total.seconds - right.seconds, DAY), true)
                    total.span && !right.span -> return null
                    else -> Term(total.seconds - right.seconds, total.span)
                }
            }
        }
        if (sums == 0) return null
        return if (total.span) span(total.seconds) else clock(Math.floorMod(total.seconds, DAY), half)
    }

    private fun clock(seconds: Long, half: Boolean): String {
        val t = LocalTime.ofSecondOfDay(seconds)
        val rest = if (t.second == 0) "" else String.format(Locale.ROOT, ":%02d", t.second)
        if (!half) return String.format(Locale.ROOT, "%02d:%02d", t.hour, t.minute) + rest
        val hour = if (t.hour % 12 == 0) 12 else t.hour % 12
        return String.format(Locale.ROOT, "%d:%02d", hour, t.minute) + rest + if (t.hour < 12) " am" else " pm"
    }

    private fun span(seconds: Long): String {
        val s = abs(seconds)
        val parts = listOf(s / 3600 to "h", s % 3600 / 60 to "m", s % 60 to "s").filter { it.first > 0 }
        return (if (seconds < 0) "-" else "") + parts.joinToString(" ") { "${it.first}${it.second}" }.ifEmpty { "0m" }
    }
}
