// LAST_UPDATED: [2026-12-23 Wed 19:23]
// REVIEWED: no
package com.mtwabpin.kolahal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When crashes make home start plainly ([StartGuard]): quick ones in a row, and nothing else. */
class StartGuardTest {
    private val minute = 60_000L

    /** The crashes kept after one at each of [times], each at a normal start. */
    private fun crashesAt(vararg times: Long) =
        times.fold(emptyList<Long>()) { kept, at -> StartGuard.after(kept, at, plain = StartGuard.plain(kept)) }

    @Test
    fun twoQuickCrashesInARowMakeTheNextStartPlain() {
        assertFalse(StartGuard.plain(emptyList()))
        assertFalse(StartGuard.plain(crashesAt(1_000L)))
        assertTrue(StartGuard.plain(crashesAt(1_000L, 9_000L)))
        assertTrue(StartGuard.plain(crashesAt(1_000L, 1_000L + StartGuard.TOGETHER_MS)))
    }

    /** One crash in the morning and one in the evening are two things that happened, not a home that can't start. */
    @Test
    fun crashesFarApartDoNot() {
        val evening = 1_000L + 10 * 60 * minute
        assertEquals(listOf(evening), crashesAt(1_000L, evening))
        assertFalse(StartGuard.plain(crashesAt(1_000L, evening)))
        // The clock was set back between them: they aren't known to be close.
        assertEquals(listOf(5_000L), crashesAt(9_000_000L, 5_000L))
    }

    /** In a plain start, a crash makes the next one plain too, however long after the others. */
    @Test
    fun aCrashInAPlainStartKeepsItPlain() {
        val later = 1_000L + 60 * minute
        val kept = StartGuard.after(listOf(1_000L, 2_000L), later, plain = true)
        assertEquals(listOf(2_000L, later), kept)
        assertTrue(StartGuard.plain(kept))
    }

    @Test
    fun onlyACrashSoonAfterHomeCameUpCounts() {
        assertTrue(StartGuard.soon(sinceStart = 800, sinceHome = 300, homeInFront = true))
        assertFalse(StartGuard.soon(sinceStart = 5 * minute, sinceHome = StartGuard.STEADY_MS, homeInFront = true))
        // The process ran for hours before home was opened.
        assertTrue(StartGuard.soon(sinceStart = 300 * minute, sinceHome = 300, homeInFront = true))
        // Before any window: the start itself fails, or work in the background much later.
        assertTrue(StartGuard.soon(sinceStart = 200, sinceHome = null, homeInFront = null))
        assertFalse(StartGuard.soon(sinceStart = 300 * minute, sinceHome = null, homeInFront = null))
        // Another window in front, such as Notes: home isn't what stopped.
        assertFalse(StartGuard.soon(sinceStart = 800, sinceHome = 300, homeInFront = false))
        assertFalse(StartGuard.soon(sinceStart = 800, sinceHome = null, homeInFront = false))
    }

    @Test
    fun theTimesAreReadBackAndOddTextIsNoCrash() {
        assertEquals(listOf(1L, 23L), StartGuard.parse(StartGuard.text(listOf(1L, 23L))))
        assertEquals(emptyList<Long>(), StartGuard.parse(StartGuard.text(emptyList())))
        assertEquals(emptyList<Long>(), StartGuard.parse(null))
        assertEquals(emptyList<Long>(), StartGuard.parse("soon, later"))
    }

    @Test
    fun theLineNamesTheCardWhenOneWasDrawn() {
        val plain = StartGuard.line(null).lines()
        assertEquals("Kolahal kept stopping as it started", plain.first())
        assertEquals("Tap to restart with everything", plain.last())
        assertEquals(3, plain.size)
        assertEquals("It stopped while drawing the widget weather", StartGuard.line("the widget weather").lines()[2])
    }
}
