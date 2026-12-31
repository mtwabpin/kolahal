// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.logEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a screen reader says of a typed command's answer ([TypedAnswer]). */
class TypedAnswerTest {
    private val answer = TypedAnswer()
    private val said get() = answer.said.value

    private fun command(id: Long) = logEntry(LogKind.COMMAND, "echo", id = id)

    /** A line that the command [from] printed. */
    private fun printed(id: Long, text: String, from: Long, kind: LogKind = LogKind.OUTPUT): LogEntry =
        logEntry(kind, text, ctx = LogContext(mapOf(LogContext.FROM to "$from")), id = id)

    @Test
    fun theFirstLineIsSaid() {
        answer.ran(5)
        answer.look(listOf(command(5)))
        assertEquals("", said)
        answer.look(listOf(command(5), printed(6, "one\ntwo", from = 5), printed(7, "three", from = 5)))
        assertEquals("one", said)
    }

    /** An error is an answer too. */
    @Test
    fun anErrorIsSaid() {
        answer.ran(5)
        answer.look(listOf(command(5), printed(6, "No such app", from = 5, kind = LogKind.ERROR)))
        assertTrue(said, "No such app" in said)
    }

    /** Lines that come by themselves say nothing, before the answer and after it. */
    @Test
    fun otherLinesAreNotSaid() {
        val note = logEntry(LogKind.SCRIPT, "Mail", id = 6)
        val timer = logEntry(LogKind.SCRIPT, "from a timer", source = "timer", id = 7)
        val older = printed(8, "an older command's", from = 2)
        answer.ran(5)
        answer.look(listOf(command(5), note, timer, older))
        assertEquals("", said)
        val page = listOf(command(5), note, timer, older, printed(9, "mine", from = 5))
        answer.look(page)
        assertEquals("mine", said)
        answer.look(page + logEntry(LogKind.SCRIPT, "Mail again", id = 10) + printed(11, "more", from = 5))
        assertEquals("mine", said)
    }

    /** With no typed command waiting, nothing is said: the log as it is when home opens. */
    @Test
    fun theLogAtTheStartIsNotSaid() {
        answer.look(listOf(command(5), printed(6, "yesterday's", from = 5)))
        assertEquals("", said)
    }

    /** A line that isn't logged (`fresh`, one with a secret) leaves the command before it unanswered too. */
    @Test
    fun anUnloggedCommandSaysNothing() {
        answer.ran(5)
        answer.ran(null)
        answer.look(listOf(command(5), printed(6, "late", from = 5)))
        assertEquals("", said)
    }

    /** The same words again are another text, or a screen reader would hear no change. */
    @Test
    fun theSameAnswerAgainIsAChange() {
        val texts = (1L..3L).map { n ->
            answer.ran(n * 10)
            answer.look(listOf(command(n * 10), printed(n * 10 + 1, "done", from = n * 10)))
            said
        }
        assertEquals(listOf("done", "done", "done"), texts.map(String::trim))
        texts.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
    }

    /** A table's first row is words, not its markup, and a long line is cut. */
    @Test
    fun itIsPlainAndShort() {
        answer.ran(5)
        answer.look(listOf(command(5), printed(6, StyledText.table(listOf(listOf("Name", "Size"), listOf("a", "1")), header = true), from = 5)))
        assertTrue(said, said.startsWith("Name a"))
        answer.ran(7)
        answer.look(listOf(command(7), printed(8, "x".repeat(5_000), from = 7)))
        assertEquals(200, said.length)
    }
}
