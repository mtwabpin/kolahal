// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The days the log has lines of, and going to one: a tap on the line that names a day asks which ([ask]), and the log shows that day
 * from its first line ([goTo]). [com.mtwabpin.kolahal.data.Lab.Feature.LOG_DAYS].
 * - [locks]: the locked private spaces, whose lines don't show, so a day with nothing else isn't offered.
 * - [show] scrolls the log to a line, loading as far back as it is.
 */
class LogDays(
    private val logs: LogRepository,
    private val locks: () -> Set<Long>,
    private val io: (suspend () -> Unit) -> Unit,
    private val show: (LogEntry) -> Unit,
) {
    /** [tapped]: the day whose line was tapped. [first]: the first line of each day, by id. */
    class Asked(val tapped: LocalDate, val first: Map<LocalDate, Long>)

    private val _asked = MutableStateFlow<Asked?>(null)

    /** The question home shows, or null. */
    val asked: StateFlow<Asked?> = _asked.asStateFlow()

    fun ask(tapped: LocalDate) = io {
        // As far back as the log scrolls: an older day could be picked, but not shown.
        val first = firstLines(logs.times(LogPager.REACHED, locks()), ZoneId.systemDefault())
        if (first.isNotEmpty()) _asked.value = Asked(tapped, first)
    }

    /** The answer to [asked]. Null leaves the log where it is. */
    fun goTo(day: LocalDate?) {
        val id = day?.let { _asked.value?.first?.get(it) }
        _asked.value = null
        if (id != null) io { logs.byIds(listOf(id)).firstOrNull()?.let(show) }
    }

    companion object {
        /** The first line of each day of [lines], ids with their times, oldest first. The days only go forward, as in the log ([buildRows]). */
        internal fun firstLines(lines: List<Pair<Long, Long>>, zone: ZoneId): Map<LocalDate, Long> {
            val first = LinkedHashMap<LocalDate, Long>()
            var last: LocalDate? = null
            for ((id, ts) in lines) {
                val day = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
                if (last != null && day <= last) continue
                first[day] = id
                last = day
            }
            return first
        }
    }
}
