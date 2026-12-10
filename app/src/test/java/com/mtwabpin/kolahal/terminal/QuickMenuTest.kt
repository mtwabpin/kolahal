// LAST_UPDATED: [2026-12-10 Thu 17:01]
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

    @Test
    fun aCommandTurnedOffIsLeftOut() {
        val lines = QuickMenu.commands(counts, off = setOf("weather", "torch"), aliases = emptyMap(), tty = true)
        assertFalse(lines.toString(), "weather" in lines || "torch on" in lines || "torch" in lines)
        assertTrue(lines.toString(), "clock" in lines)
    }
}
