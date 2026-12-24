// LAST_UPDATED: [2026-12-24 Thu 12:47]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.calls.CallEvents
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind

/** A source with new lines: the [filter] that shows only its lines, and how many of them are new ([count]). */
data class NewSource(val filter: LogFilter, val count: Int) {
    /** Its name on a chip: as on the ends of its lines, a kind's word with a capital letter ("Calls"). */
    val name: String
        get() = if (filter is LogFilter.OfKind) filter.label.replaceFirstChar(Char::uppercase) else filter.label
}

/**
 * Which sources wrote to the log while you were away, for the chips over the prompt (Lab's New lines by app,
 * [com.mtwabpin.kolahal.data.Lab.Feature.NEW_LINES]). Worked out from the rows home shows; nothing is stored. Pure.
 */
object NewSources {
    /**
     * The sources of the lines of [rows] that arrived while you were away, the one with the newest line first. [marks]
     * are the ones the rows were built with ([LogPager.rowsMarks]): a line after the first, up to the second, is new.
     * It counts what "N new since you left" counts, and calls, which aren't in that number.
     *
     * None with fewer than two sources, as there is nothing to tell apart, nor once a command was run after them.
     */
    fun of(rows: List<LogRow>, marks: Pair<Long, Long>?): List<NewSource> {
        val (seen, until) = marks ?: return emptyList()
        val lines = rows.mapNotNull { (it as? LogRow.Entry)?.entry }
        // Two comparisons: seen + 1 overflows while nothing is marked ([buildRows]).
        val new = lines.filter { it.id > seen && it.id <= until && arrives(it) }
        val last = new.lastOrNull()?.id ?: return emptyList()
        if (lines.any { it.kind == LogKind.COMMAND && it.id > last }) return emptyList()
        val filters = LinkedHashMap<String, LogFilter>()
        val counts = HashMap<String, Int>()
        for (line in new.asReversed()) {
            // A name with no letter or digit has nothing to filter by.
            val filter = LogFilter.forLine(line)?.takeIf { it.word.isNotEmpty() } ?: continue
            filters.getOrPut(filter.word) { filter }
            counts[filter.word] = (counts[filter.word] ?: 0) + 1
        }
        if (filters.size < 2) return emptyList()
        return filters.map { (word, filter) -> NewSource(filter, counts.getValue(word)) }
    }

    /** Whether [e] is a line that comes by itself: a notification, a feed's, a plugin's, or a call. */
    private fun arrives(e: LogEntry) = e.kind == LogKind.SCRIPT || e.source == CallEvents.SOURCE

    /**
     * The sources as home's chips show them. While `log only …` is on, the rows are that source's alone, so the ones
     * found before stay, as long as the filter is one of theirs.
     */
    class Shown {
        private var sources = emptyList<NewSource>()

        /** The last rows seen under a filter. They stay on screen for a moment after it is cleared, until the log is read again. */
        private var filtered: List<LogRow>? = null

        fun update(rows: List<LogRow>, marks: Pair<Long, Long>?, filter: LogFilter?): List<NewSource> {
            if (filter != null) {
                filtered = rows
                return if (sources.any { it.filter == filter }) sources else emptyList()
            }
            if (rows !== filtered) {
                filtered = null
                sources = of(rows, marks)
            }
            return sources
        }

        /** Home goes away: on return other lines are new, which rows under a filter can't tell. */
        fun forget() {
            sources = emptyList()
        }
    }
}
