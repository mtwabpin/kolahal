package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.ui.FEATURE_TABS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The screens `gui <name>` opens: each named once, in the command's help, and none a tab of Settings. */
class GuiScreensTest {
    private val spec = CommandCatalog.COMMANDS.single { it.name == "gui" }

    @Test
    fun eachScreenHasOneNameAndOneScreen() {
        assertEquals(GuiScreens.names, GuiScreens.names.distinct())
        assertEquals(GuiScreens.ALL.map { it.screen }, GuiScreens.ALL.map { it.screen }.distinct())
        assertTrue(GuiScreens.names.all { it == it.lowercase() && ' ' !in it })
    }

    @Test
    fun theHelpNamesEveryScreen() {
        for (name in GuiScreens.names) {
            assertTrue("$name in: ${spec.help}", name in spec.help)
            assertTrue("gui $name in the uses", spec.uses.any { it.first == "gui $name" })
        }
    }

    @Test
    fun noneIsATabOfSettings() {
        assertTrue(GuiScreens.ALL.none { it.screen in FEATURE_TABS })
    }

    @Test
    fun aNameIsFoundWhateverItsCase() {
        assertEquals(Screen.NOTES, GuiScreens.named("notes")?.screen)
        assertEquals(Screen.NOTES, GuiScreens.named("Notes")?.screen)
        assertEquals(Screen.TODO, GuiScreens.named("todo")?.screen)
        assertEquals(Screen.TODO, GuiScreens.named("TODO")?.screen)
        assertEquals(Screen.USAGE, GuiScreens.named("usage")?.screen)
        assertEquals(Screen.USAGE, GuiScreens.named("Usage")?.screen)
        assertNull(GuiScreens.named("matrix"))
    }
}
