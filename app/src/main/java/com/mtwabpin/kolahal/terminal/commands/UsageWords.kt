// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.data.Lab

/**
 * What `usage` reads in the words after it ([of]):
 * - nothing, or a number: screen time for each app over that many days, 1 to 30;
 * - `summary`, `full`, `week`, `month` or `year`: Android's weeks, months and years
 *   ([UsageSummaryCommands]); `week`, `month` and `year` also with an app after them;
 * - `today` and `yesterday`: that day alone;
 * - anything else: one app, by its name. A level may also come after it (`youtube month`), and a number of days or a
 *   day beside it is left out: one app always shows its last 7 days.
 *
 * Without Lab's Answers `today` and `yesterday` are no words, a number stands first, and a level comes before the app.
 *
 * A word is the word only when it stands alone, or (week, month, year) before an app. So an app whose
 * name starts like a word keeps its name: `usage weekly` is the app Weekly, and `usage summary pro`
 * the app Summary Pro. `usage week` alone is Android's weeks.
 */
object UsageWords {
    /** The words before an app's name, with a few words on what each shows, in the order suggestions offer them. */
    val WORDS: Map<String, String> = linkedMapOf(
        "summary" to "each level: how far back, and the time a day",
        "week" to "a row a week",
        "month" to "a row a month",
        "year" to "a row a year",
        "full" to "the summary and every level",
    )

    /** The words that take an app after them: `usage month youtube`. */
    val LEVELS: Set<String> = setOf("week", "month", "year")

    /** What `usage` was asked for. */
    sealed interface Asked {
        /** Screen time for each app over [days] days. */
        data class Days(val days: Int) : Asked

        /** Screen time for each app yesterday. */
        data object Yesterday : Asked

        /** One of [WORDS], in lower case; with [args] after a level, one app's. [args] are the words as typed. */
        data class Summary(val word: String, val args: List<String>) : Asked

        /** One app, named by [words] (flags such as `-w` among them). */
        data class App(val words: List<String>) : Asked
    }

    /** Words for a day or a number of days: `7`, `7d`, `7 days`, `last 7 days`. */
    private val DAYS = Regex("^(?:last )?(\\d{1,4})(?: ?d| days?)?$")
    private val THIS_OR_LAST = setOf("this", "last")

    /** What [args], the words after `usage`, ask for. [isApp] says whether words are an app's whole name: then they mean the app. */
    fun of(args: List<String>, isApp: (List<String>) -> Boolean = { false }): Asked {
        val words = args.map { it.lowercase() }
        val first = words.firstOrNull() ?: return Asked.Days(1)
        if (!Lab.has(Lab.Feature.ANSWERS)) return when {
            first.toIntOrNull() != null -> Asked.Days(first.toInt().coerceIn(1, 30))
            first in WORDS && args.size == 1 || first in LEVELS -> Asked.Summary(first, args)
            else -> Asked.App(args)
        }
        DAYS.matchEntire(words.joinToString(" "))?.let { return Asked.Days(it.groupValues[1].toInt().coerceIn(1, 30)) }
        if (words == listOf("today")) return Asked.Days(1)
        if (words == listOf("yesterday")) return Asked.Yesterday
        if (first in WORDS && args.size == 1) return Asked.Summary(first, args)
        if (args.size > 1 && isApp(args)) return Asked.App(args)
        if (words.size == 2 && first in THIS_OR_LAST && words[1] in LEVELS) return Asked.Summary(words[1], listOf(words[1]))
        if (first in LEVELS) return Asked.Summary(first, args)
        if (args.size == 1) return Asked.App(args)
        // `youtube month`, `youtube this week`.
        if (words.last() in LEVELS) {
            val app = args.dropLast(if (words.size > 2 && words[words.size - 2] in THIS_OR_LAST) 2 else 1)
            return Asked.Summary(words.last(), listOf(words.last()) + app)
        }
        // One app shows its last 7 days, whatever the days beside it.
        val app = when {
            first.toIntOrNull() != null || first in DAY_WORDS -> args.drop(1)
            words.last().toIntOrNull() != null || words.last() in DAY_WORDS -> args.dropLast(1)
            else -> args
        }
        return Asked.App(app)
    }

    private val DAY_WORDS = setOf("today", "yesterday")
}
