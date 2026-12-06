// LAST_UPDATED: [2026-12-05 Sat 03:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** How far a list comes down at its top for one hand ([reachAfter]), on Feeds and in Settings. */
class ListReachTest {
    /** Down, the list comes down with the finger, as far as the middle and no further. */
    @Test
    fun downGrowsToTheMiddleAndStops() {
        assertEquals(30f, reachAfter(0f, 30f, 400f), 0f)
        assertEquals(400f, reachAfter(380f, 50f, 400f), 0f)
        assertEquals(400f, reachAfter(400f, 50f, 400f), 0f)
    }

    /** Up, the room goes first, down to none: what is left of the drag scrolls the list. */
    @Test
    fun upTakesTheRoomAway() {
        assertEquals(370f, reachAfter(400f, -30f, 400f), 0f)
        assertEquals(0f, reachAfter(20f, -50f, 400f), 0f)
        assertEquals(0f, reachAfter(0f, -50f, 400f), 0f)
    }

    /** With the middle above the list (before it is fitted), a drag down doesn't make it jump up; up it still goes. */
    @Test
    fun aShorterWindowDoesNotJump() {
        assertEquals(400f, reachAfter(400f, 30f, 300f), 0f)
        assertEquals(370f, reachAfter(400f, -30f, 300f), 0f)
        // A list not measured yet has no room to come down by.
        assertEquals(0f, reachAfter(0f, 30f, -24f), 0f)
    }

    /**
     * A list whose height changed ([reachFitted]): brought down past its new middle (the window
     * turned to landscape), it comes up to that middle; within it, it stays where it is.
     */
    @Test
    fun aShorterListComesUpToItsMiddle() {
        assertEquals(150f, reachFitted(400f, 150f), 0f)
        assertEquals(120f, reachFitted(120f, 150f), 0f)
        assertEquals(0f, reachFitted(0f, 150f), 0f)
        // Too short to come down at all: at the top.
        assertEquals(0f, reachFitted(400f, -24f), 0f)
    }
}
