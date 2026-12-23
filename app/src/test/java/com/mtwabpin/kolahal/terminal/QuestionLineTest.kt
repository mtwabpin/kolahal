// LAST_UPDATED: [2026-12-23 Wed 23:24]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Questions that wait for the one that shows ([QuestionLine]). */
class QuestionLineTest {
    private class Question(val plugin: String)

    private val line = QuestionLine<Question> { it.plugin }

    @Test
    fun eachWaitsForTheOneBefore() {
        val all = listOf("a", "b", "c").map(::Question)
        all.forEach { assertNull(line.ask(it)) }
        for (q in all) {
            assertSame(q, line.first.value)
            assertTrue(line.answered(q))
        }
        assertNull(line.first.value)
    }

    /** Only the one that shows can be answered: a second tap on the same button isn't the answer to the next question. */
    @Test
    fun onlyTheOneThatShowsIsAnswered() {
        val (a, b) = listOf("a", "b").map(::Question)
        line.ask(a)
        line.ask(b)
        assertFalse(line.answered(b))
        assertTrue(line.answered(a))
        assertFalse(line.answered(a))
        assertSame(b, line.first.value)
    }

    @Test
    fun oneAboutTheSameTakesItsPlace() {
        val asked = listOf("a", "b", "a", "b").map(::Question)
        assertNull(line.ask(asked[0]))
        assertNull(line.ask(asked[1]))
        assertSame(asked[0], line.ask(asked[2]))
        assertSame(asked[1], line.ask(asked[3]))
        val shown = generateSequence { line.first.value?.also(line::answered) }.toList()
        assertEquals(asked.drop(2), shown)
    }

    @Test
    fun clearDropsThemAll() {
        listOf("a", "b").forEach { line.ask(Question(it)) }
        line.clear()
        assertNull(line.first.value)
        line.ask(Question("c"))
        assertEquals("c", line.first.value?.plugin)
    }
}
