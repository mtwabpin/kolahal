// LAST_UPDATED: [2026-12-26 Sat 09:46]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.terminal.GuiScreens
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Lab's features do to the catalog ([LabCommands.catalog]), and that nothing of it is there while they are off. */
class LabCatalogTest {
    /** A feature that adds to a command changes its words in `help` while it is on, and no other's. */
    @Test
    fun aFeatureChangesTheWordsOfItsCommand() {
        fun help(name: String) = CommandCatalog.COMMANDS.single { it.name == name }.let { it.usage + it.help + it.args + it.uses }
        val plain = CommandCatalog.COMMANDS
        assertFalse("todos" in help("agenda"))
        val screen = GuiScreens.named("agenda")
        withLab(Lab.Feature.AGENDA) {
            assertTrue("reminders and todos" in help("agenda") && "events, reminders and todos" in help("gui"))
            assertEquals("Events, reminders and todos of the next 14 days", GuiScreens.named("agenda")!!.what)
            assertEquals(plain.filter { it.name != "agenda" && it.name != "gui" }, CommandCatalog.COMMANDS.filter { it.name != "agenda" && it.name != "gui" })
        }
        assertSame(screen, GuiScreens.named("agenda"))
        assertEquals("Your calendar's next 14 days", screen!!.what)
        assertSame(plain, CommandCatalog.COMMANDS)
    }
}
