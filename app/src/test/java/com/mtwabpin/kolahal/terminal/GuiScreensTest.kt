// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.PluginWords
import com.mtwabpin.kolahal.commands.TtyCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The screens `gui <name>` opens: each named once and in the command's help. The ones only `gui`
 * opens are each a window of their own; the others are a plain command that opens its screen.
 */
class GuiScreensTest {
    private val spec = CommandCatalog.COMMANDS.single { it.name == "gui" }
    private val processor = com.mtwabpin.kolahal.sourceFile("src/main/java/com/mtwabpin/kolahal/terminal/commands/CommandProcessor.kt").readText()

    @Test
    fun theListingIsInItsOrder() {
        assertEquals(
            listOf("notes", "todo", "reminders", "usage", "feeds", "totp", "config", "alias", "agenda", "when", "settings", "plugins", "shaders", "widgets", "setup", "tour"),
            GuiScreens.names
        )
        assertTrue(GuiScreens.ALL.all { it.what.isNotBlank() })
    }

    @Test
    fun eachScreenHasOneNameAndOneWindow() {
        assertEquals(GuiScreens.names, GuiScreens.names.distinct())
        val windows = GuiScreens.ALL.mapNotNull { it.window }
        assertEquals(windows, windows.distinct())
        // Every window is one that `gui` opens.
        assertEquals(GuiWindow.entries.toSet(), windows.toSet())
        assertTrue(GuiScreens.names.all { it == it.lowercase() && ' ' !in it })
    }

    /** `gui <name>` with a screen's name is the screen, never a plugin of that name: a rename of the plugin leaves such a line alone. */
    @Test
    fun aScreensNameIsNoPlugins() {
        for (name in GuiScreens.ALL.flatMap { it.names }) {
            assertFalse(name, PluginWords(name, command = true, emptyMap(), TtyCommands.ALWAYS_RESERVED).isIn("gui $name"))
        }
        assertTrue(PluginWords("habits", command = true, emptyMap(), TtyCommands.ALWAYS_RESERVED).isIn("gui habits"))
    }

    /**
     * Each screen has an icon of its own, and none is the terminal's, which every other suggestion
     * without an icon gets: the screens are told apart at a glance.
     */
    @Test
    fun eachScreenHasItsOwnIcon() {
        val icons = GuiScreens.ALL.map { it.icon }
        assertEquals(icons, icons.distinct())
        assertFalse(com.mtwabpin.kolahal.R.drawable.ic_terminal in icons)
        // The completer passes it on: what `gui n` offers carries the screen's icon.
        val completer = com.mtwabpin.kolahal.sourceFile("src/main/java/com/mtwabpin/kolahal/terminal/Completer.kt").readText()
        assertTrue("icon = it.icon" in completer.substringAfter("\"gui\" -> GuiScreens.offered").substringBefore("\"tty\" ->"))
    }

    /**
     * Every entry resolves: to its own window, to a page of home only `gui` opens (`config`), or to a
     * command of the catalog that CommandProcessor runs. None is both a window and a page.
     */
    @Test
    fun everyEntryResolves() {
        for (entry in GuiScreens.ALL) {
            assertEquals(entry, GuiScreens.named(entry.name))
            assertFalse("${entry.name} is a window or a page, not both", entry.window != null && entry.screen != null)
            if (entry.window != null || entry.screen != null) continue
            val command = CommandCatalog.COMMANDS.singleOrNull { it.name == entry.name }
            assertNotNull("${entry.name} is a command", command)
            assertFalse("${entry.name} opens without arguments", command!!.usage.startsWith("${entry.name} <"))
            assertTrue("${entry.name} has a branch in CommandProcessor", Regex("\"${entry.name}\"[^\\n]*->").containsMatchIn(processor))
        }
    }

    /**
     * `gui config` opens the Config page of home, which only `gui` opens: the plain word `config`
     * stays the command that writes in the log, and SystemCommands opens the page itself.
     */
    @Test
    fun configIsAPageOnlyGuiOpens() {
        val config = GuiScreens.named("config")
        assertEquals(Screen.CONFIG, config?.screen)
        assertNull(config?.window)
        assertEquals(listOf(Screen.CONFIG, Screen.ALIASES), GuiScreens.ALL.mapNotNull { it.screen })
        // Offered even with the plain word turned off.
        assertTrue("config" in GuiScreens.offered(setOf("config")).map { it.name })
        val commands = com.mtwabpin.kolahal.sourceFile("src/main/java/com/mtwabpin/kolahal/terminal/commands/SystemCommands.kt").readText()
        assertTrue("ui.openScreen(screen)" in commands.substringAfter("fun gui(").substringBefore("fun screenName"))
    }

    /** `feeds` alone still opens the Feeds tab; `gui feeds` opens the Feeds window instead. */
    @Test
    fun feedsAloneOpensTheTab() {
        assertTrue(processor.lines().any { "\"feeds\" -> if (args.isEmpty()) ui.openScreen(Screen.FEEDS)" in it })
        assertEquals(GuiWindow.FEEDS, GuiScreens.named("feeds")?.window)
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
        for (entry in GuiScreens.ALL.filter { it.window != null || it.screen != null }) {
            assertTrue("gui ${entry.name} in the uses", spec.uses.any { it.first == "gui ${entry.name}" })
        }
    }

    /** A plain word turned off (commands.off) isn't offered; the screens only `gui` opens always are. */
    @Test
    fun aWordTurnedOffIsNotOffered() {
        assertEquals(GuiScreens.names, GuiScreens.offered(emptySet()).map { it.name })
        val offered = GuiScreens.offered(setOf("plugins", "tour")).map { it.name }
        assertEquals(GuiScreens.names - setOf("plugins", "tour"), offered)
        assertTrue(GuiScreens.offered(setOf("notes", "todo", "reminders", "usage", "feeds")).map { it.name }.containsAll(listOf("notes", "todo", "reminders", "usage", "feeds")))
    }

    /** Each page runs without Enter as a whole `gui <page>` line: no page's name starts another's. */
    @Test
    fun everyPageRunsAsAWholeLine() {
        for (name in GuiScreens.names) {
            assertTrue(name, InstantRun.wholeLine("gui $name", CommandCatalog.COMMAND_USAGES, emptyMap(), GuiScreens.names))
        }
        // Other names too, as the view model offers them: `gui 2fa`.
        val every = GuiScreens.ALL.flatMap { it.names }
        for (name in every) {
            assertTrue(name, InstantRun.wholeLine("gui $name", CommandCatalog.COMMAND_USAGES, emptyMap(), every))
        }
    }

    /**
     * `2fa` is another name of `totp`: it opens the same window and is offered in completion, but the
     * listing has one row for the screen, under its name.
     */
    @Test
    fun twoFaIsAnotherNameOfTotp() {
        val totp = GuiScreens.ALL.single { it.window == GuiWindow.TOTP }
        assertEquals(listOf("totp", "2fa"), totp.names)
        assertFalse("2fa" in GuiScreens.names)
        val every = GuiScreens.ALL.flatMap { it.names }
        assertEquals(every, every.distinct())
        assertTrue(GuiScreens.offered(emptySet()).flatMap { it.names }.contains("2fa"))
        val commands = com.mtwabpin.kolahal.sourceFile("src/main/java/com/mtwabpin/kolahal/terminal/commands/SystemCommands.kt").readText()
        assertTrue("gui reads the other names", "it.aka" in commands.substringAfter("fun gui(").substringBefore("fun screenName"))
    }

    @Test
    fun aNameIsFoundWhateverItsCase() {
        assertEquals(GuiWindow.NOTES, GuiScreens.named("notes")?.window)
        assertEquals(GuiWindow.NOTES, GuiScreens.named("Notes")?.window)
        assertEquals(GuiWindow.TODO, GuiScreens.named("todo")?.window)
        assertEquals(GuiWindow.TODO, GuiScreens.named("TODO")?.window)
        assertEquals(GuiWindow.REMINDERS, GuiScreens.named("reminders")?.window)
        assertEquals(GuiWindow.REMINDERS, GuiScreens.named("Reminders")?.window)
        assertEquals(GuiWindow.USAGE, GuiScreens.named("usage")?.window)
        assertEquals(GuiWindow.USAGE, GuiScreens.named("Usage")?.window)
        assertEquals(GuiWindow.FEEDS, GuiScreens.named("feeds")?.window)
        assertEquals(GuiWindow.FEEDS, GuiScreens.named("Feeds")?.window)
        assertEquals(GuiWindow.TOTP, GuiScreens.named("totp")?.window)
        assertEquals(GuiWindow.TOTP, GuiScreens.named("2FA")?.window)
        assertEquals("plugins", GuiScreens.named("Plugins")?.name)
        assertNull(GuiScreens.named("plugins")?.window)
        assertNull(GuiScreens.named("decode"))
    }

    /**
     * `gui scripts` opens the plugins screen, as `scripts` is another name of `plugins`; it isn't a name of the
     * listing or of completion. A word that is no command's other name gives no screen.
     */
    @Test
    fun scriptsIsAnotherNameOfPlugins() {
        assertEquals("plugins", GuiScreens.named("scripts")?.name)
        assertEquals("plugins", GuiScreens.named("Scripts")?.name)
        assertEquals("plugins", GuiScreens.plainWord(GuiScreens.offered(emptySet()), "scripts")?.name)
        assertNull(GuiScreens.plainWord(GuiScreens.offered(emptySet()), "plugins"))
        assertNull(GuiScreens.plainWord(GuiScreens.offered(setOf("plugins")), "scripts"))
        assertFalse("scripts" in GuiScreens.ALL.flatMap { it.names })
    }
}
