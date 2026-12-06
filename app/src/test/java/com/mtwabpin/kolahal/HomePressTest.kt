// LAST_UPDATED: [2026-12-04 Fri 15:29]
// REVIEWED: no
package com.mtwabpin.kolahal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which Home intents reset home ([isHomePress]): a press while home is in front, never a return from another app. */
class HomePressTest {
    @Test
    fun homeWithTheFocusIsAPress() {
        assertTrue(isHomePress(focused = true, broughtToFront = false, stopped = false, ownWindowOpen = false))
    }

    /** A sheet or dialog of home's own holds the focus in its window: the press still counts. */
    @Test
    fun aSheetOfHomesOwnHoldingTheFocusIsAPress() {
        assertTrue(isHomePress(focused = false, broughtToFront = false, stopped = false, ownWindowOpen = true))
    }

    /** Another window has the focus (the shade, another app's window over home): as before, no reset. */
    @Test
    fun noFocusAndNoSheetIsNoPress() {
        assertFalse(isHomePress(focused = false, broughtToFront = false, stopped = false, ownWindowOpen = false))
    }

    /** Home left with a sheet open, and Home pressed in another app: what was typed stays. */
    @Test
    fun aReturnFromAnotherAppIsNoPress() {
        assertFalse(isHomePress(focused = false, broughtToFront = true, stopped = true, ownWindowOpen = true))
        assertFalse(isHomePress(focused = false, broughtToFront = false, stopped = true, ownWindowOpen = true))
        assertFalse(isHomePress(focused = false, broughtToFront = true, stopped = false, ownWindowOpen = true))
        assertFalse(isHomePress(focused = true, broughtToFront = true, stopped = false, ownWindowOpen = false))
    }
}
