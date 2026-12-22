// LAST_UPDATED: [2026-12-22 Tue 13:43]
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

    /** One tap on a quoted `--resume` would resume the profile, as Enter does: the quotes don't hide it. */
    @Test
    fun linesThatCouldDoHarmAreLeftOut() {
        val none = emptyMap<String, String>()
        for (line in listOf(
            "open mail -w --resume", "open mail -w \"--resume\"", "open mail -w '--resume'|head", "open \"phone:mom\"",
            "contacts --forget Mom", "plugin secret hn key", "echo hi && call mom", "clear | count",
        )) assertTrue(line, QuickMenu.harmful(line, none))
        for (line in listOf("open maps", "contacts mom", "help | grep clear", "torch on")) assertFalse(line, QuickMenu.harmful(line, none))
        assertTrue(QuickMenu.harmful("m '--resume'", mapOf("m" to "open mail -w")))
        val used = QuickMenu.commands(mapOf("open mail -w \"--resume\"" to 9), emptySet(), none, tty = true)
        assertFalse(used.toString(), used.any { "resume" in it })
    }
}
