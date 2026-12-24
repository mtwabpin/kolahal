// LAST_UPDATED: [2026-12-25 Fri 00:57]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a full-screen screen that stands still says under its frame ([whyStill]). */
class WhyStillTest {
    @Test
    fun itSaysTheReasonThatHolds() {
        assertNull(whyStill(animations = true, hot = false))
        assertEquals("The phone is hot", whyStill(animations = true, hot = true))
        assertEquals("Animations are off", whyStill(animations = false, hot = false))
        // Cooler, it still wouldn't move.
        assertEquals("Animations are off", whyStill(animations = false, hot = true))
    }

    /** With large text a phone has about 20 columns: nothing of the hint is cut. */
    @Test
    fun theHintFitsTheColumns() {
        assertEquals(listOf("Animations are off · tap to close"), hintRows("Animations are off", 40))
        assertEquals(listOf("Animations are off · tap to close"), hintRows("Animations are off", 33))
        assertEquals(listOf("Animations are off", "tap to close"), hintRows("Animations are off", 32))
        assertEquals(listOf("The phone is hot", "tap to close"), hintRows("The phone is hot", 20))
        assertEquals(listOf("Animations", "are off", "tap to close"), hintRows("Animations are off", 12))
    }
}
