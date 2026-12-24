// LAST_UPDATED: [2026-12-24 Thu 12:47]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.calls.CallEvents
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.logEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which sources wrote while you were away ([NewSources]), for the chips over the prompt. */
class NewSourcesTest {
    private fun line(id: Long, source: String?, kind: LogKind = LogKind.SCRIPT) = logEntry(kind, "line $id", source, id = id, ts = id)
    private fun command(id: Long) = line(id, null, LogKind.COMMAND)

    /** The sources and their counts, of the lines after [seen], up to [until]. */
    private fun of(vararg lines: com.mtwabpin.kolahal.data.LogEntry, seen: Long = 1, until: Long = 100) =
        NewSources.of(buildRows(lines.toList(), seen, until), seen to until).map { it.name to it.count }

    @Test
    fun aSourceEachWithItsCountTheNewestFirst() {
        assertEquals(
            listOf("Messages" to 2, "Weather" to 1),
            of(line(1, "Messages"), line(2, "Messages"), line(3, "Weather"), line(4, "Messages")),
        )
    }

    @Test
    fun oneSourceIsNothingToTellApart() {
        assertTrue(of(line(1, "Weather"), line(2, "Messages"), line(3, "Messages")).isEmpty())
    }

    @Test
    fun onlyLinesThatCameWhileAwayCount() {
        // 1 was seen before, and 5 came once home was back.
        assertEquals(
            listOf("Messages" to 1, "Weather" to 1),
            of(line(1, "Weather"), line(2, "Weather"), line(3, "Messages"), line(5, "Messages"), until = 3),
        )
        val rows = buildRows(listOf(line(1, "Weather"), line(2, "Messages")))
        assertTrue(NewSources.of(rows, null).isEmpty())
        // What the marks are before home was ever left.
        assertTrue(NewSources.of(rows, Long.MAX_VALUE to Long.MAX_VALUE).isEmpty())
    }

    @Test
    fun aCallCountsAndOutputDoesNot() {
        assertEquals(
            listOf("Calls" to 1, "Messages" to 1),
            of(line(2, "Messages"), line(3, CallEvents.SOURCE, LogKind.INFO), line(4, null, LogKind.OUTPUT), line(5, "apps", LogKind.INFO)),
        )
    }

    @Test
    fun theyGoWithTheNextCommand() {
        val new = arrayOf(line(2, "Messages"), line(3, "Weather"))
        assertEquals(2, of(command(1), *new).size)
        assertTrue(of(*new, command(4)).isEmpty())
    }

    @Test
    fun theyStayWhileOneOfThemIsShownAlone() {
        val shown = NewSources.Shown()
        val marks = 1L to 100L
        val messages = line(2, "Messages")
        val all = buildRows(listOf(messages, line(3, "Weather")), 1, 100)
        val found = shown.update(all, marks, null)
        assertEquals(2, found.size)
        val only = found.single { it.name == "Messages" }.filter
        val alone = buildRows(listOf(messages), 1, 100)
        // The filter is set before the log is read again, and cleared before it too: the chips never blink.
        assertEquals(found, shown.update(all, marks, only))
        assertEquals(found, shown.update(alone, marks, only))
        assertEquals(found, shown.update(alone, marks, null))
        assertEquals(found, shown.update(buildRows(listOf(messages, line(3, "Weather")), 1, 100), marks, null))
        // Another filter, from a line's sheet or typed, isn't one of theirs.
        assertTrue(shown.update(alone, marks, LogFilter.OfKind(LogFilter.Kind.LINKS)).isEmpty())
    }

    @Test
    fun awayAgainTheyAreForgotten() {
        val shown = NewSources.Shown()
        val marks = 1L to 100L
        val found = shown.update(buildRows(listOf(line(2, "Messages"), line(3, "Weather")), 1, 100), marks, null)
        shown.forget()
        assertTrue(shown.update(buildRows(listOf(line(2, "Messages")), 1, 100), marks, found.last().filter).isEmpty())
    }
}
