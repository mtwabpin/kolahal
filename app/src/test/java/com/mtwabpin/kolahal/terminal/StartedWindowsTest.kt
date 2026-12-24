// LAST_UPDATED: [2026-12-25 Fri 03:21]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartedWindowsTest {
    private val windows = StartedWindows()

    /** Two windows that are equal are still two. */
    private data class Window(val name: String = "home")

    @Test
    fun oneWindowThatStopsIsTheLast() {
        val home = Window()
        repeat(2) {
            windows.start(home)
            assertTrue(windows.stop(home))
        }
    }

    @Test
    fun theFirstWindowStoppingAfterTheSecondShowsIsNotTheLast() {
        val opened = Window()
        val home = Window()
        windows.start(opened)
        windows.start(home)
        assertFalse(windows.stop(opened))
        assertTrue(windows.stop(home))
    }

    @Test
    fun aWindowThatIsNotStartedStopsNothing() {
        val home = Window()
        windows.start(home)
        assertFalse(windows.stop(Window()))
        assertTrue(windows.stop(home))
        assertFalse(windows.stop(home))
    }
}
