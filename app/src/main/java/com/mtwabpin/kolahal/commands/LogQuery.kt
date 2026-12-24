// LAST_UPDATED: [2026-12-24 Thu 12:14]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogEntry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.Year
import java.time.ZoneId

/**
 * What a log search (`/words`) asks for, read from what is typed ([parse]):
 * - [words]: a line has every one of them;
 * - [sources]: it comes from any of these (`@xkcd @feeds`);
 * - [days]: it is from any of these days (`@today @fri`);
 * - [marks]: it is starred, or has a link, or both (`@starred @links`).
 *
 * So `/@notifications @links @yesterday` finds the links in yesterday's notifications. The days and the marks are Lab's
 * ([Lab.Feature.LOG_SEARCH]): without it a search has its words and its sources, and a starred line is one of those.
 */
data class LogQuery(
    val words: List<String> = emptyList(),
    val sources: List<LogFilter> = emptyList(),
    val days: List<LogFilter.OnDay> = emptyList(),
    val marks: List<LogFilter.OfKind> = emptyList(),
) {
    /** True when an `@` word leaves lines out. */
    val narrowed: Boolean get() = sources.isNotEmpty() || days.isNotEmpty() || marks.isNotEmpty()

    /** True when nothing is typed yet (or only `@`). */
    val isEmpty: Boolean get() = words.isEmpty() && !narrowed

    /** Whether [e] is one of the lines the `@` words ask for. The [words] are the search's to look for. */
    fun matches(e: LogEntry): Boolean = marks.all { it.matches(e) } &&
            (days.isEmpty() || days.any { it.matches(e) }) &&
            (sources.isEmpty() || sources.any { it.matches(e) })

    /** A condition every line that [matches] passes ([LogFilter.sql]), or null when nothing can be left out. */
    val sql: LogFilter.Sql?
        get() {
            val all = listOfNotNull(daysSql(), LogFilter.sqlOfAny(sources)) + marks.mapNotNull { it.sql }
            if (all.isEmpty()) return null
            return LogFilter.Sql(all.joinToString(" AND ") { "(${it.where})" }, all.flatMap { it.args })
        }

    /** The [days]. Several are first bound by one span of time, so the database finds them with its index of times. */
    private fun daysSql(): LogFilter.Sql? {
        val any = LogFilter.sqlOfAny(days) ?: return null
        if (days.size == 1) return any
        val span = listOf(days.minOf { it.start }.toString(), days.maxOf { it.end }.toString())
        return LogFilter.Sql("ts >= ? AND ts < ? AND ${any.where}", span + any.args)
    }

    /** A chip over the prompt while searching: [word] is what a tap adds after `@`. */
    data class Chip(val label: String, val word: String)

    companion object {
        private const val TODAY = "today"
        private const val YESTERDAY = "yesterday"

        private val SPACES = Regex("\\s+")
        private val ISO_DAY = Regex("\\d{4}-\\d{2}-\\d{2}")
        private val DAY_AND_MONTH = Regex("(\\d{1,2})([a-z]{3,})")

        /** 29 February comes again after eight years at most. */
        private const val LEAP_GAP = 8

        /** The chips, in the order they show: the days, what a line has, then where it is from. */
        val CHIPS: List<Chip> = listOf(Chip("Today", TODAY), Chip("Yesterday", YESTERDAY)) + listOf(
            LogFilter.Kind.LINKS, LogFilter.Kind.STARRED, LogFilter.Kind.NOTIFICATIONS, LogFilter.Kind.FEEDS,
            LogFilter.Kind.SCRIPTS, LogFilter.Kind.COMMANDS, LogFilter.Kind.REMINDERS, LogFilter.Kind.CALLS, LogFilter.Kind.APPS,
        ).map { Chip(it.word.replaceFirstChar(Char::uppercase), it.word) }

        /** The words typed in a search [text] (`/battery low`), or null when it is no search. */
        fun wordsOf(text: String): List<String>? =
            if (!text.startsWith("/")) null else text.substring(1).split(SPACES).filter { it.isNotEmpty() }

        /**
         * Reads the [typed] words, on the day [today] in [zone]. [names] are the sources the log knows,
         * as [LogFilter.key] writes them; they are asked for only when an `@` word may be one.
         * An `@` word that means nothing is looked for as text, and a lone `@` is left out.
         */
        fun parse(typed: List<String>, today: LocalDate, zone: ZoneId, names: () -> Set<String>): LogQuery {
            if (!Lab.has(Lab.Feature.LOG_SEARCH)) return plain(typed)
            val known by lazy(LazyThreadSafetyMode.NONE) { names() }
            val words = ArrayList<String>()
            val found = LinkedHashSet<LogFilter>()
            for (word in typed) {
                val filter = filterOf(word, today, zone) { known }
                if (filter != null) found += filter else if (word != "@") words += word
            }
            val days = found.filterIsInstance<LogFilter.OnDay>()
            val marks = found.filterIsInstance<LogFilter.OfKind>()
                .filter { it.kind == LogFilter.Kind.STARRED || it.kind == LogFilter.Kind.LINKS }
            return LogQuery(words, found.filter { it !in days && it !in marks }, days, marks)
        }

        /** [typed] as read without Lab's search by day and kind: every `@` word is a source, known or not, and any of them will do. */
        private fun plain(typed: List<String>): LogQuery {
            val (at, words) = typed.partition { it.startsWith("@") }
            return LogQuery(words, at.mapNotNull(LogFilter::parse))
        }

        /**
         * What the typed [word] narrows a search to, or null when it is text. Today, yesterday and the
         * kinds come first, then the log's own names, then the other days: `@sun` is a plugin named sun
         * when the log has one, and `@sunday` is the day.
         */
        fun filterOf(word: String, today: LocalDate, zone: ZoneId, names: () -> Set<String>): LogFilter? {
            if (!word.startsWith("@")) return null
            val name = word.substring(1)
            nearDay(name, today)?.let { return LogFilter.OnDay(it, zone) }
            val filter = LogFilter.parse(name) ?: return null
            if (filter is LogFilter.OfKind || filter.word in names()) return filter
            return day(name, today)?.let { LogFilter.OnDay(it, zone) }
        }

        private fun nearDay(name: String, today: LocalDate): LocalDate? = when (name.lowercase()) {
            TODAY -> today
            YESTERDAY -> today.minusDays(1)
            else -> null
        }

        /**
         * The day [name] means, seen from [today], or null when it is none:
         * - `today`, `yesterday`;
         * - `fri`, `friday`: the last one that has been, today if it is one;
         * - `12dec`, `12december`: the last one that has been;
         * - `2026-12-12`.
         */
        fun day(name: String, today: LocalDate): LocalDate? {
            val text = name.lowercase()
            nearDay(text, today)?.let { return it }
            if (ISO_DAY.matches(text)) return runCatching { LocalDate.parse(text) }.getOrNull()
            if (text.length >= 3) DayOfWeek.entries.firstOrNull { it.name.lowercase().startsWith(text) }
                ?.let { return today.minusDays(((today.dayOfWeek.value - it.value + 7) % 7).toLong()) }
            val (number, letters) = DAY_AND_MONTH.matchEntire(text)?.destructured ?: return null
            val month = Month.entries.firstOrNull { it.name.lowercase().startsWith(letters) } ?: return null
            val day = number.toInt()
            return (0..LEAP_GAP).map { today.year - it }
                .filter { day in 1..month.length(Year.isLeap(it.toLong())) }
                .map { LocalDate.of(it, month, day) }
                .firstOrNull { it <= today }
        }

        /** The words for days that start with [typed] (`@y`), to suggest. None before a letter is typed: the chips show the near days. */
        fun dayWords(typed: String): List<String> {
            val start = LogFilter.key(typed)
            if (start.isEmpty()) return emptyList()
            return (listOf(TODAY, YESTERDAY) + DayOfWeek.entries.map { it.name.lowercase() }).filter { it.startsWith(start) }
        }

        /**
         * The search [text] after a tap on the chip of [word]: without every word that means the same
         * (`@yesterday`, and a date that is yesterday), or with `@word` added. A half typed `@` word at
         * the end that starts the same (`@yes`) makes way for it. [meaning]: what a typed word narrows to ([filterOf]).
         */
        fun toggled(text: String, word: String, meaning: (String) -> LogFilter?): String {
            val typed = wordsOf(text) ?: return text
            val asked = meaning("@$word")
            val others = typed.filter { meaning(it) != asked }
            if (others.size < typed.size) return if (others.isEmpty()) "/" else others.joinToString(" ", "/", " ")
            val half = typed.lastOrNull()?.takeIf {
                !text.last().isWhitespace() && it.startsWith("@") && word.startsWith(it.substring(1).lowercase()) && meaning(it) == null
            }
            val kept = if (half == null) typed else typed.dropLast(1)
            return (kept + "@$word").joinToString(" ", "/", " ")
        }
    }
}
