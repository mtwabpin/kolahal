// LAST_UPDATED: [2026-12-25 Fri 01:03]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a command about an app says how it is used, as no app was named ([AppCommands.namesNoApp]). */
class AppCommandsUsageTest {
    private fun noApp(command: String, vararg args: String, openLast: Boolean = false) =
        AppCommands.namesNoApp(command, args.toList(), openLast)

    @Test
    fun aCommandAboutAnAppNeedsItsName() {
        for (command in listOf("open", "info", "hide", "unpin")) {
            assertTrue(command, noApp(command))
            assertTrue(command, noApp(command, "-w"))
            assertFalse(command, noApp(command, "maps", "-w"))
        }
        // These work without one.
        assertFalse(noApp("apps"))
        assertFalse(noApp("pin"))
        assertTrue(noApp("pin", "-w"))
    }

    /** `open -` names no app, but goes back to the last one while Lab has that. */
    @Test
    fun openWithADashGoesBackWhileLabHasIt() {
        assertFalse(noApp("open", "-", openLast = true))
        assertTrue(noApp("open", "-"))
        assertTrue(noApp("open", openLast = true))
        assertTrue(noApp("open", "-w", openLast = true))
        assertTrue(noApp("info", "-", openLast = true))
    }
}
