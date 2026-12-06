// LAST_UPDATED: [2026-12-03 Thu 23:22]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whether Kolahal is in front for the one-off overlay ([StartedScreens]): each screen counts by itself. */
class StartedScreensTest {
    /**
     * The editor came before home in this process, so its start wasn't counted. Home starts, then the editor stops,
     * as Android orders them: home is still in front.
     */
    @Test
    fun anUncountedStopLeavesHomeInFront() {
        val started = StartedScreens()
        val editor = Any()
        val home = Any()
        started.start(home)
        started.stop(editor)
        assertTrue(started.any)
        started.stop(home)
        assertFalse(started.any)
    }

    /** Home and the editor both started: Kolahal is in front until both have stopped, in either order. */
    @Test
    fun inFrontUntilEveryStartedOneStops() {
        val started = StartedScreens()
        val editor = Any()
        val home = Any()
        assertFalse(started.any)
        started.start(editor)
        started.start(home)
        started.stop(editor)
        assertTrue(started.any)
        started.stop(home)
        assertFalse(started.any)
    }
}
