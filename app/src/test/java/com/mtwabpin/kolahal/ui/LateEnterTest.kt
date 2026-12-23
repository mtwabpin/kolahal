// LAST_UPDATED: [2026-12-23 Wed 19:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** An Enter typed for home's prompt doesn't reach a page that opened in between ([isLateEnter]). */
class LateEnterTest {
    @Test
    fun anEnterRightAfterThePageOpenedIsHomes() {
        for (key in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            assertTrue(isLateEnter(key, downAt = 1_200, shownAt = 1_000))
            // Pressed before the page opened, and still held.
            assertTrue(isLateEnter(key, downAt = 900, shownAt = 1_000))
            assertFalse(isLateEnter(key, downAt = 1_000 + LATE_ENTER_MS, shownAt = 1_000))
        }
    }

    @Test
    fun otherKeysAreThePages() {
        assertFalse(isLateEnter(KeyEvent.KEYCODE_A, downAt = 1_100, shownAt = 1_000))
        assertFalse(isLateEnter(KeyEvent.KEYCODE_BACK, downAt = 1_100, shownAt = 1_000))
    }
}
