// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** When a safety copy is due, which ones stay, and what a person reads before one is brought back ([SafetyCopy]). */
class SafetyCopyTest {
    private val at = LocalDateTime.of(2026, 12, 20, 3, 15, 7)

    @Test
    fun aCopysNameSaysWhenItWasMade() {
        assertEquals("kolahal-20261220-031507.db", SafetyCopy.nameOf(at))
        assertEquals(at, SafetyCopy.timeOf(SafetyCopy.nameOf(at)))
        // One that isn't finished, what SQLite keeps beside one, and no date.
        for (other in listOf("part.db", "kolahal-20261220-031507.db-journal", "kolahal-20261340-031507.db", "kolahal-.db", "kolahal.db"))
            assertNull(other, SafetyCopy.timeOf(other))
    }

    /** The work comes once a day, a little earlier or later. */
    @Test
    fun oneIsDueEachWeek() {
        assertTrue(SafetyCopy.isDue(null, at))
        assertFalse(SafetyCopy.isDue(at, at))
        assertFalse(SafetyCopy.isDue(at, at.plusDays(6)))
        assertTrue(SafetyCopy.isDue(at, at.plusDays(7).minusHours(1)))
        assertTrue(SafetyCopy.isDue(at, at.plusDays(30)))
        // The clock was set back: no waiting until the time of the last one comes again.
        assertTrue(SafetyCopy.isDue(at, at.minusDays(1)))
    }

    /** The one just made and the one before it, and never more room than twice the database. */
    @Test
    fun theLastTwoStay() {
        assertEquals(0, SafetyCopy.kept(emptyList(), written = 10, most = 40))
        assertEquals(1, SafetyCopy.kept(listOf(10), written = 10, most = 40))
        assertEquals(1, SafetyCopy.kept(listOf(10, 10), written = 10, most = 40))
        assertEquals(1, SafetyCopy.kept(listOf(20), written = 20, most = 40))
        assertEquals(0, SafetyCopy.kept(listOf(31), written = 10, most = 40))
    }

    @Test
    fun theOfferSaysWhatComesBackAndWhatDoesnt() {
        assertEquals(
            "Safety copy of 20 Dec 2026\nComes back: 12 notes, 1 todo, 5 plugins\n" +
                    "Plugins come back with their options, secrets and what they stored\n" +
                    "Doesn't come back: the log, Assistant conversations, what changed after that day\nWhat you added since the damage stays",
            SafetyCopy.offer("20 Dec 2026", SafetyCopy.Contents(12, 1, 0, 5, emptyList()), feedsToo = false, assistant = true),
        )
        assertEquals(
            "Safety copy of 20 Dec 2026\nComes back: no notes, todos, reminders or plugins\n" +
                    "Doesn't come back: the log, feeds, what changed after that day\nWhat you added since the damage stays\n" +
                    "Already here again, and not replaced: hn, weather\nTo get back the old plugin of that name with its data, delete the one here first",
            SafetyCopy.offer("20 Dec 2026", SafetyCopy.Contents(0, 0, 0, 0, listOf("hn", "weather")), feedsToo = true, assistant = false),
        )
    }
}
