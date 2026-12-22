// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The letters a person's picture shows when there's no photo. */
class AvatarsTest {
    @Test
    fun initialsFromTheFirstAndLastWords() {
        assertEquals("RK", initials("Ravi Kumar"))
        assertEquals("RK", initials("Ravi Prasad Kumar"))
        assertEquals("A", initials("asha"))
        assertEquals("AB", initials("  Asha   Bhat "))
    }

    @Test
    fun numbersAndNothing() {
        assertEquals("#", initials("+91 98765 43210"))
        assertEquals("#", initials("1234"))
        assertEquals("?", initials("?"))
        assertEquals("?", initials("   "))
        // Words that don't start with a letter are skipped; with none, the first character shows.
        assertEquals("M", initials("(Mom) Mom"))
        assertEquals("★", initials("★"))
    }

    /** A photo that couldn't be read is left alone for ten minutes, but tried at once when contacts may be read since. */
    @Test
    fun aPhotoIsTriedAgainLaterOrWithThePermission() {
        val at = 1_000_000L
        assertFalse(triesPhotoAgain(at, allowedThen = false, now = at + 60_000, allowedNow = false))
        assertFalse(triesPhotoAgain(at, allowedThen = true, now = at + 60_000, allowedNow = true))
        assertTrue(triesPhotoAgain(at, allowedThen = false, now = at + 1, allowedNow = true))
        assertTrue(triesPhotoAgain(at, allowedThen = true, now = at + PHOTO_RETRY_MS, allowedNow = true))
        // The phone's clock was set back.
        assertTrue(triesPhotoAgain(at, allowedThen = true, now = at - 1, allowedNow = true))
    }
}
