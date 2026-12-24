// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Commands found by what they do. */
class CommandSearchTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.ANSWERS)

    private val names = CommandCatalog.COMMANDS.map { it.name }
    private fun find(query: String) = CommandSearch.find(CommandCatalog.COMMANDS, query).map { it.name }
    private fun instead(line: String) = CommandSearch.instead(line, names)

    @Test
    fun oneWord() {
        assertEquals("torch", find("flashlight").first())
        assertEquals("agenda", find("calendar").first { it != "cal" })
        assertTrue("ring" in find("silent"))
        assertTrue("todo" in find("tasks"))
        assertTrue("wifi" in find("network"))
        assertEquals(emptyList<String>(), find("zzzzzz"))
        assertEquals(emptyList<String>(), find("?"))
    }

    /** The small words say nothing; the command that the most of the others are about comes first. */
    @Test
    fun aQuestion() {
        assertEquals("brightness", find("how do I change the screen brightness").first())
        assertEquals(listOf("wifi"), find("turn off wifi").take(1))
        assertEquals("alarm", find("set an alarm").first())
        assertEquals("uninstall", find("uninstall an app").first())
        assertTrue(find("screen").size in 2..6)
    }

    @Test
    fun anotherWordForACommand() {
        assertEquals("torch on", instead("flashlight on"))
        assertEquals("volume mute", instead("mute"))
        assertEquals("ring silent", instead("Silent mode"))
        assertEquals("= 5 km to mi", instead("convert 5 km to mi"))
        assertEquals("help todo", instead("man todo"))
        assertNull(instead("milk"))
        assertNull("turned off", CommandSearch.instead("flashlight", names - "torch"))
    }

    /** Every line that stands for another word runs a command there is, and no command has that word as its name. */
    @Test
    fun theOtherWordsAreNoCommands() {
        val field = CommandSearch::class.java.getDeclaredField("INSTEAD").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") val all = field.get(CommandSearch) as Map<String, String>
        val taken = CommandCatalog.COMMANDS.flatMap { it.aka + it.name }
        for ((word, line) in all) {
            assertTrue(line, line.substringBefore(' ') in names)
            assertFalse(word, word in taken)
        }
    }

    @Test
    fun everydayWords() {
        assertTrue(CommandSearch.knows("music", names))
        assertFalse(CommandSearch.knows("mus", names))
        assertFalse(CommandSearch.knows("milk", names))
        assertFalse(CommandSearch.knows("music", names - "media"))
    }
}
