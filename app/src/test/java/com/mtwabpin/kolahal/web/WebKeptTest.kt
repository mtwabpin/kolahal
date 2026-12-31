// REVIEWED: no
package com.mtwabpin.kolahal.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which web cards' pages stay while they are away, and which are closed. */
class WebKeptTest {
    private val kept = WebKept<String>()

    @Test
    fun theOneAwayLongestGoesFirst() {
        for ((i, page) in listOf("a", "b", "c").withIndex()) kept.away(page, i * 10L)
        assertEquals(emptyList<String>(), kept.over(3))
        kept.away("d", 30)
        assertEquals(listOf("a"), kept.over(3))
        assertEquals(listOf("a", "b", "c"), kept.over(1))
        // It only says so.
        assertEquals(listOf("a", "b", "c", "d"), kept.pages)
    }

    /** One that comes back and goes again is the last to go. */
    @Test
    fun comingBackStartsItsTimeAgain() {
        kept.away("a", 0)
        kept.away("b", 10)
        assertTrue(kept.back("a"))
        assertFalse("it was back already", kept.back("a"))
        kept.away("a", 20)
        assertEquals(listOf("b"), kept.over(1))
        assertEquals(listOf("b"), kept.due(110, 100))
    }

    @Test
    fun itsTimeCountsFromTheFirstMomentAway() {
        kept.away("a", 0)
        kept.away("a", 50)
        assertEquals(emptyList<String>(), kept.due(99, 100))
        assertEquals(listOf("a"), kept.due(100, 100))
    }

    @Test
    fun theNextOneIsWaitedFor() {
        assertNull(kept.next(0, 100))
        kept.away("a", 0)
        kept.away("b", 40)
        assertEquals(70L, kept.next(30, 100))
        assertEquals("one that is late goes at once", 0L, kept.next(500, 100))
        kept.back("a")
        assertEquals(110L, kept.next(30, 100))
        kept.back("b")
        assertNull(kept.next(30, 100))
    }
}
