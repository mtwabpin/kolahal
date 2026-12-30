// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.LabCommands
import com.mtwabpin.kolahal.ui.settings.FEEDS_CATEGORY
import com.mtwabpin.kolahal.ui.settings.LAB_CATEGORY
import com.mtwabpin.kolahal.withLab
import com.mtwabpin.kolahal.ui.settings.allCategories
import com.mtwabpin.kolahal.ui.settings.shownCategories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lab ([Lab]): one setting, off by default, and nothing of it shows while it is off. */
class LabTest {
    private val wallpaper = CommandCatalog.COMMANDS.single { it.name == "wallpaper" }
    private val plugin = CommandCatalog.COMMANDS.single { it.name == "plugin" }

    @Test
    fun itIsOneSettingOffByDefaultAndInBackups() {
        assertEquals("lab.on", Keys.LAB_ON.key)
        assertFalse(Keys.LAB_ON.default)
        // In Keys.ALL, so a backup has it once it is on, and `config set lab.on on` typed in full works.
        assertTrue(Keys.LAB_ON in Keys.ALL)
        assertSame(Keys.LAB_ON, Keys.byName("lab.on"))
        assertFalse(Keys.LAB_ON in Keys.CONFIG_ONLY)
        assertEquals("Lab", SettingTitles["lab.on"])
    }

    /** Whether `config` shows [key], with Lab [on] and the features [has]. */
    private fun shows(key: ConfigKey<*>, on: Boolean, vararg has: Lab.Feature) = Lab.shows(key, on) { it in has }

    @Test
    fun whileOffConfigAndCompletionLeaveItOut() {
        assertFalse(shows(Keys.LAB_ON, on = false))
        assertTrue(shows(Keys.LAB_ON, on = true))
        for (switch in Lab.SWITCHES) {
            assertFalse(switch.key.key, shows(switch.key, on = false))
            assertTrue(switch.key.key, shows(switch.key, on = true))
        }
        assertTrue(Keys.ALL.filter { shows(it, on = false) }.none { it.key.startsWith("lab.") })
    }

    /** A setting that belongs to a feature shows only while that feature is on. Every other one shows either way. */
    @Test
    fun aFeaturesSettingsShowOnlyWithIt() {
        val owned = Lab.Feature.entries.flatMap { f -> f.settings.map { it to f } }.toMap()
        for (key in Keys.ALL.filter { !it.key.startsWith("lab.") }) {
            val feature = owned[key.key]
            assertEquals(key.key, feature == null, shows(key, on = false))
            assertEquals(key.key, feature == null, shows(key, on = true))
            if (feature != null) assertTrue(key.key, shows(key, on = true, feature))
        }
        // Each is a setting there is.
        for (name in owned.keys) assertTrue(name, Keys.byName(name) != null)
    }

    /** What code without the settings asks: none is on until [Config] says so. */
    @Test
    fun aFeatureIsOnWhileItIsAmongTheOnesThatAre() {
        for (feature in Lab.Feature.entries) {
            assertFalse(feature.name, Lab.has(feature))
            withLab(feature) { assertEquals(listOf(feature), Lab.Feature.entries.filter(Lab::has)) }
            assertFalse(feature.name, Lab.has(feature))
        }
    }

    /** Each switch is a `lab.` setting of its own, off by default, with a title and a description. */
    @Test
    fun aSwitchIsASettingOffByDefault() {
        assertEquals(Lab.SWITCHES.size, Lab.SWITCHES.map { it.key.key }.toSet().size)
        for (switch in Lab.SWITCHES) {
            val key = switch.key
            assertTrue(key.key, Regex("lab\\.[a-z]+(-[a-z]+)*").matches(key.key))
            assertFalse(key.key, key.default)
            assertSame(key, Keys.byName(key.key))
            assertFalse(key.key, key in Keys.CONFIG_ONLY)
            assertEquals(switch.title, SettingTitles[key.key])
            assertTrue(key.key, key.help.isNotBlank() && switch.title.isNotBlank())
        }
    }

    @Test
    fun settingsHasItsPageLastAndOnlyWhileOn() {
        assertTrue(shownCategories(labOn = false).none { it.id == LAB_CATEGORY })
        assertEquals(LAB_CATEGORY, shownCategories(labOn = true).last().id)
        // The rest are as they were.
        assertEquals(shownCategories(labOn = false).map { it.id }, shownCategories(labOn = true).dropLast(1).map { it.id })
        assertEquals(listOf(Keys.LAB_ON) + Lab.SWITCHES.map { it.key }, allCategories().single { it.id == LAB_CATEGORY }.keys)
    }

    @Test
    fun aFeatureIsOnOnlyWithLabOnAndAnAndroidNewEnough() {
        assertEquals(emptyList<Lab.Feature>(), Lab.features(on = false, sdk = 36))
        assertEquals(Lab.Feature.entries, Lab.features(on = true, sdk = 36))
        assertEquals(Lab.Feature.entries - Lab.Feature.PICTURE, Lab.features(on = true, sdk = 28))
        assertTrue(Lab.has(on = true, Lab.Feature.PICTURE, sdk = 33))
        assertFalse(Lab.has(on = true, Lab.Feature.PICTURE, sdk = 32))
        assertFalse(Lab.has(on = false, Lab.Feature.PICTURE, sdk = 36))
    }

    /** On the Lab page a feature has a switch of its own or a row that leads to it, never both. */
    @Test
    fun aFeatureHasASwitchOrARow() {
        for (feature in Lab.Feature.entries) assertTrue(feature.name, (feature.row == null) != (feature.switch == null))
        assertEquals("Card layouts", SettingTitles[Lab.Feature.CARD_LAYOUTS.switch!!.key.key])
    }

    @Test
    fun helpAndCompletionAreAsBeforeWhileOff() {
        assertSame(wallpaper, LabCommands.spec(wallpaper, Lab.features(on = false, sdk = 36)))
        assertEquals(emptyList<String>(), LabCommands.words("wallpaper", Lab.features(on = false, sdk = 36)))
        // Other commands never change.
        for (spec in CommandCatalog.COMMANDS.filter { it.name != "wallpaper" }) {
            assertSame(spec.name, spec, LabCommands.spec(spec, Lab.Feature.entries))
        }
    }

    /**
     * Plugin pages are no Lab feature: `plugin page` is in the catalog's `plugin`, its help and its list, and
     * `lab.plugin-pages` is no setting. A value saved for it is dropped, and `config` says where its job went.
     */
    @Test
    fun pluginPagesAreOutOfLab() {
        assertEquals("open its page, or write to the log", plugin.uses.toMap()["plugin page <name> on|off"])
        assertTrue("page" in plugin.args.split(" · "))
        assertTrue(Lab.Feature.entries.none { it.name == "PLUGIN_PAGES" })
        assertSame(plugin, LabCommands.spec(plugin, Lab.Feature.entries))
        assertEquals(emptyList<String>(), LabCommands.words("plugin", Lab.Feature.entries))
        assertNull(Keys.byName("lab.plugin-pages"))
        assertTrue("lab.plugin-pages" in Keys.REMOVED)
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.plugin-pages" to "on")))
    }

    /** Plugins with several files are no Lab feature either: a value saved for `lab.plugin-files`, here or in a backup, is dropped. */
    @Test
    fun pluginFilesAreOutOfLab() {
        assertNull(Keys.byName("lab.plugin-files"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.plugin-files" to "on")))
    }

    /** Learning the commands is a use of `help` for everyone: `help learn` is in the catalog, and a value saved for `lab.learn` is dropped. */
    @Test
    fun learningIsOutOfLab() {
        val help = CommandCatalog.COMMANDS.single { it.name == "help" }
        assertEquals("one command at a time, with a line to try", help.uses.toMap()["help learn [next|list|<command>]"])
        assertTrue("learn" in help.args.split(" · "))
        assertNull(Keys.byName("lab.learn"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.learn" to "on")))
    }

    /** New lines by app is gone: a value saved for `log.source-chips`, or for `lab.new-lines` from when it was in Lab, is dropped. */
    @Test
    fun newLinesByAppIsGone() {
        for (key in listOf("lab.new-lines", "log.source-chips")) {
            assertNull(key, Keys.byName(key))
            assertEquals(key, mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", key to "on")))
        }
    }

    /** Saving a typed line is gone: a value saved for `suggestions.save-line`, or for `lab.save-line` from when it was in Lab, is dropped. */
    @Test
    fun savingATypedLineIsGone() {
        for (key in listOf("lab.save-line", "suggestions.save-line")) {
            assertNull(key, Keys.byName(key))
            assertEquals(key, mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", key to "on")))
        }
    }

    /** `mute` and `unmute` are commands for everyone, after `notifs`, and no script may send them. A value saved for `lab.mute-for` is dropped. */
    @Test
    fun mutingIsOutOfLab() {
        assertEquals(listOf("notifs", "mute", "unmute"), CommandCatalog.HELP_SECTIONS.getValue("feeds").takeLast(3))
        assertTrue(InstantRun.isSensitive("mute maps 1h") && InstantRun.isSensitive("unmute maps"))
        assertTrue("notifs mute <app> 1h" in CommandCatalog.COMMANDS.single { it.name == "notifs" }.uses.toMap())
        assertNull(Keys.byName("lab.mute-for"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.mute-for" to "on")))
    }

    /** The feeds settings are on their page for everyone. A value saved for `lab.feeds-page` is dropped. */
    @Test
    fun theFeedsPageIsOutOfLab() {
        assertTrue(shownCategories(labOn = false).any { it.id == FEEDS_CATEGORY })
        assertNull(Keys.byName("lab.feeds-page"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.feeds-page" to "on")))
    }

    /** The suggestions have apps' shortcuts for everyone. A value saved for `lab.app-shortcuts` is dropped. */
    @Test
    fun appShortcutsAreOutOfLab() {
        assertNull(Keys.byName("lab.app-shortcuts"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.app-shortcuts" to "on")))
    }

    /** `undo` was tried in Lab and is gone: no command, and a value saved for `lab.undo` is dropped. */
    @Test
    fun undoIsGone() {
        withLab(*Lab.Feature.entries.toTypedArray()) { assertFalse("undo" in CommandCatalog.RESERVED_NAMES) }
        assertNull(Keys.byName("lab.undo"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.undo" to "on")))
    }

    /** `open -` was tried in Lab and is gone: `open` has no uses of its own in the help, and a value saved for `lab.open-last` is dropped. */
    @Test
    fun goingBackToTheLastAppIsGone() {
        withLab(*Lab.Feature.entries.toTypedArray()) { assertTrue(CommandCatalog.COMMANDS.single { it.name == "open" }.uses.isEmpty()) }
        assertNull(Keys.byName("lab.open-last"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.open-last" to "on")))
    }

    /** Starter sets were tried in Lab and are gone. A value saved for `lab.starter-sets` is dropped. */
    @Test
    fun starterSetsAreGone() {
        assertNull(Keys.byName("lab.starter-sets"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.starter-sets" to "on")))
    }

    /** `reply` was tried in Lab and is gone: no command, and a value saved for `lab.reply` is dropped. */
    @Test
    fun replyIsGone() {
        withLab(*Lab.Feature.entries.toTypedArray()) { assertFalse("reply" in CommandCatalog.RESERVED_NAMES) }
        assertNull(Keys.byName("lab.reply"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.reply" to "on")))
    }

    /** The quick menu was tried in Lab and is gone. A value saved for `lab.quick-menu` is dropped. */
    @Test
    fun theQuickMenuIsGone() {
        assertNull(Keys.byName("lab.quick-menu"))
        assertEquals(mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", "lab.quick-menu" to "on")))
    }

    /** What these tried in Lab is there for everyone, without a setting. A value saved for one, here or in a backup, is dropped. */
    @Test
    fun theseAreAlwaysThere() {
        for (key in listOf("lab.pick-lines", "lab.find-saved", "lab.safety-copy", "lab.log-search", "lab.remind-line", "lab.agenda", "lab.answers", "lab.log-days")) {
            assertNull(key, Keys.byName(key))
            assertTrue(key, key in Keys.REMOVED)
            assertEquals(key, mapOf("lab.on" to "on"), Keys.migrate(mapOf("lab.on" to "on", key to "on")))
        }
    }

    /** Two settings changed at once, on two threads: what was read first never stands over what was read after it. */
    @Test
    fun theLastChangeStands() {
        val before = Lab.now
        try {
            val setting = java.util.concurrent.atomic.AtomicReference(emptySet<Lab.Feature>())
            val read = java.util.concurrent.CountDownLatch(1)
            val slow = kotlin.concurrent.thread {
                Lab.follow {
                    val old = setting.get()
                    read.countDown()
                    Thread.sleep(100)
                    old
                }
            }
            read.await()
            setting.set(setOf(Lab.Feature.CARD_LAYOUTS))
            Lab.follow { setting.get() }
            slow.join()
            assertEquals(setOf(Lab.Feature.CARD_LAYOUTS), Lab.now)
        } finally {
            Lab.now = before
        }
    }

    @Test
    fun withPicturesOnWallpaperHasPicture() {
        val on = Lab.features(on = true, sdk = 36)
        val spec = LabCommands.spec(wallpaper, on)
        assertEquals("${wallpaper.args} · picture <name>", spec.args)
        assertEquals(wallpaper.uses, spec.uses.dropLast(1))
        assertEquals("wallpaper picture <name>", spec.uses.last().first)
        assertEquals(wallpaper.usage, spec.usage)
        assertEquals(listOf("picture"), LabCommands.words("wallpaper", on))
        assertEquals(emptyList<String>(), LabCommands.words("shader", on))
    }
}
