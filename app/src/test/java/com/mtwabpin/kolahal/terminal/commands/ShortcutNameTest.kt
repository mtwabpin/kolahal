// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `open <app>:<shortcut>`: which of the app's shortcuts the words name. */
class ShortcutNameTest {
    private val labels = listOf(
        "Search" to "Search the web",
        "Voice" to "Start a voice search",
        "New tab" to "Open a new tab",
        "Private" to "Open a private tab",
        "" to "Downloads",
    )

    private fun named(wanted: String) = AppCommands.shortcutNamed(labels, wanted)?.let(labels::get)?.second

    @Test
    fun theWholeLabelWinsThenItsStartThenAPart() {
        assertEquals("Search the web", named("search"))
        assertEquals("Open a new tab", named("NEW"))
        assertEquals("Open a private tab", named("vate"))
        // Both long labels start with it: the first.
        assertEquals("Open a new tab", named("open a"))
    }

    /** `shortcuts <app>` prints the long label too, so its words find the shortcut. */
    @Test
    fun aWordOnlyInTheLongLabelFindsIt() {
        assertEquals("Start a voice search", named("start"))
        assertEquals("Open a private tab", named("private tab"))
        assertEquals("Downloads", named("downloads"))
        assertNull(named("history"))
    }
}
