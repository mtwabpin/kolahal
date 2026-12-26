// LAST_UPDATED: [2026-12-26 Sat 09:45]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a command about an app says how it is used, as no app was named ([AppCommands.namesNoApp]). */
class AppCommandsUsageTest {
    private fun noApp(command: String, vararg args: String) = AppCommands.namesNoApp(command, args.toList())

    @Test
    fun aCommandAboutAnAppNeedsItsName() {
        for (command in listOf("open", "info", "hide", "unpin")) {
            assertTrue(command, noApp(command))
            assertTrue(command, noApp(command, "-w"))
            assertTrue(command, noApp(command, "-"))
            assertFalse(command, noApp(command, "maps", "-w"))
        }
        // These work without one.
        assertFalse(noApp("apps"))
        assertFalse(noApp("pin"))
        assertTrue(noApp("pin", "-w"))
    }
}
