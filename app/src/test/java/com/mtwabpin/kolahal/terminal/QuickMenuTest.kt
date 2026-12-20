// LAST_UPDATED: [2026-12-20 Sun 09:56]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The quick menu's Commands: your most used lines are offered as the fill is, by the style and `commands.off`. */
class QuickMenuTest {
    private val counts = mapOf("clock" to 3, "tty matrix" to 3, "weather" to 4, "torch on" to 2, "rain" to 5)

    @Test
    fun theGuiStyleLeavesOutTtyOnlyLines() {
        val gui = QuickMenu.commands(counts, off = emptySet(), aliases = emptyMap(), tty = false, screens = setOf("Rain"))
        assertFalse(gui.toString(), "clock" in gui || "tty matrix" in gui || "rain" in gui)
        assertTrue(gui.toString(), "weather" in gui && "torch on" in gui)
        val tty = QuickMenu.commands(counts, off = emptySet(), aliases = emptyMap(), tty = true, screens = setOf("Rain"))
        assertEquals(listOf("rain", "weather", "clock", "tty matrix", "torch on"), tty.take(5))
    }

    /** Plugins comes first on the ring, so the menu opens on it; the pages `gui` opens come last. */
    @Test
    fun pluginsComeFirstAndScreensLast() {
        val sections = QuickMenu.sections(emptySet(), listOf("weather"), listOf("w"), listOf("rain"), emptySet(), tty = false)
        assertEquals(listOf("Plugins", "Commands", "Aliases", "Screens"), sections.map { it.label })
        assertEquals(listOf("rain"), sections.first().items.map { it.line })
        assertTrue(sections.last().items.all { it.line.orEmpty().startsWith("gui ") })
    }

    @Test
    fun aCommandTurnedOffIsLeftOut() {
        val lines = QuickMenu.commands(counts, off = setOf("weather", "torch"), aliases = emptyMap(), tty = true)
        assertFalse(lines.toString(), "weather" in lines || "torch on" in lines || "torch" in lines)
        assertTrue(lines.toString(), "clock" in lines)
    }
}
