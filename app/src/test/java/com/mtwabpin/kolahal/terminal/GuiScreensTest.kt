package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.ui.FEATURE_TABS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The screens `gui <name>` opens: each named once and in the command's help. The ones only `gui`
 * opens are no tab of Settings; the others are a plain command that opens its screen.
 */
class GuiScreensTest {
    private val spec = CommandCatalog.COMMANDS.single { it.name == "gui" }
    private val processor = com.mtwabpin.kolahal.sourceFile("src/main/java/com/mtwabpin/kolahal/terminal/commands/CommandProcessor.kt").readText()

    @Test
    fun theListingIsInItsOrder() {
        assertEquals(
            listOf("notes", "todo", "usage", "settings", "scripts", "shaders", "feeds", "widgets", "setup", "tour"),
            GuiScreens.names
        )
        assertTrue(GuiScreens.ALL.all { it.what.isNotBlank() })
    }

    @Test
    fun eachScreenHasOneNameAndOneScreen() {
        assertEquals(GuiScreens.names, GuiScreens.names.distinct())
        val screens = GuiScreens.ALL.mapNotNull { it.screen }
        assertEquals(screens, screens.distinct())
        assertTrue(GuiScreens.names.all { it == it.lowercase() && ' ' !in it })
    }

    /** Every entry resolves: to its own screen, or to a command of the catalog that CommandProcessor runs. */
    @Test
    fun everyEntryResolves() {
        for (entry in GuiScreens.ALL) {
            assertEquals(entry, GuiScreens.named(entry.name))
            if (entry.screen != null) continue
            val command = CommandCatalog.COMMANDS.singleOrNull { it.name == entry.name }
            assertNotNull("${entry.name} is a command", command)
            assertFalse("${entry.name} opens without arguments", command!!.usage.startsWith("${entry.name} <"))
            assertTrue("${entry.name} has a branch in CommandProcessor", Regex("\"${entry.name}\"[^\\n]*->").containsMatchIn(processor))
        }
    }

    /** `gui settings` runs `settings` through CommandProcessor itself, so the two take the same path. */
    @Test
    fun aPlainWordRunsAsTyped() {
        val line = processor.lines().single { it.trimStart().startsWith("\"gui\" ->") }
        assertTrue(line, "execute(it, fromApp)" in line)
    }

    @Test
    fun theHelpNamesEveryScreen() {
        for (name in GuiScreens.names) assertTrue("$name in: ${spec.help}", name in spec.help)
        for (entry in GuiScreens.ALL.filter { it.screen != null }) {
            assertTrue("gui ${entry.name} in the uses", spec.uses.any { it.first == "gui ${entry.name}" })
        }
    }

    @Test
    fun noScreenOnlyGuiOpensIsATabOfSettings() {
        assertTrue(GuiScreens.ALL.none { it.screen != null && it.screen in FEATURE_TABS })
    }

    /** A plain word turned off (commands.off) isn't offered; the screens only `gui` opens always are. */
    @Test
    fun aWordTurnedOffIsNotOffered() {
        assertEquals(GuiScreens.names, GuiScreens.offered(emptySet()).map { it.name })
        val offered = GuiScreens.offered(setOf("scripts", "tour")).map { it.name }
        assertEquals(GuiScreens.names - setOf("scripts", "tour"), offered)
        assertTrue(GuiScreens.offered(setOf("notes", "todo", "usage")).map { it.name }.containsAll(listOf("notes", "todo", "usage")))
    }

    /** Each page runs without Enter as a whole `gui <page>` line: no page's name starts another's. */
    @Test
    fun everyPageRunsAsAWholeLine() {
        for (name in GuiScreens.names) {
            assertTrue(name, InstantRun.wholeLine("gui $name", CommandCatalog.COMMAND_USAGES, emptyMap(), GuiScreens.names))
        }
    }

    @Test
    fun aNameIsFoundWhateverItsCase() {
        assertEquals(Screen.NOTES, GuiScreens.named("notes")?.screen)
        assertEquals(Screen.NOTES, GuiScreens.named("Notes")?.screen)
        assertEquals(Screen.TODO, GuiScreens.named("todo")?.screen)
        assertEquals(Screen.TODO, GuiScreens.named("TODO")?.screen)
        assertEquals(Screen.USAGE, GuiScreens.named("usage")?.screen)
        assertEquals(Screen.USAGE, GuiScreens.named("Usage")?.screen)
        assertEquals("scripts", GuiScreens.named("Scripts")?.name)
        assertNull(GuiScreens.named("scripts")?.screen)
        assertNull(GuiScreens.named("matrix"))
    }
}
