// LAST_UPDATED: [2026-12-20 Sun 17:06]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.LabCommands
import com.mtwabpin.kolahal.ui.settings.LAB_CATEGORY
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

    @Test
    fun whileOffConfigAndCompletionLeaveItOut() {
        assertFalse(Lab.shows(Keys.LAB_ON, on = false))
        assertTrue(Lab.shows(Keys.LAB_ON, on = true))
        assertFalse(Lab.shows(Keys.LAB_QUICK_MENU, on = false))
        assertFalse(Keys.LAB_QUICK_MENU.default)
        assertFalse(Lab.shows(Keys.LAB_APPS_PAGE, on = false))
        assertFalse(Lab.shows(Keys.LAB_APPS_LAYOUT, on = false))
        assertFalse(Keys.LAB_APPS_PAGE.default)
        // Every other setting shows either way.
        for (key in Keys.ALL.filter { !it.key.startsWith("lab.") }) {
            assertTrue(key.key, Lab.shows(key, on = false))
            assertTrue(key.key, Lab.shows(key, on = true))
        }
        assertTrue(Keys.ALL.filter { Lab.shows(it, on = false) }.none { it.key.startsWith("lab.") })
    }

    @Test
    fun settingsHasItsPageLastAndOnlyWhileOn() {
        assertTrue(shownCategories(labOn = false).none { it.id == LAB_CATEGORY })
        assertEquals(LAB_CATEGORY, shownCategories(labOn = true).last().id)
        // The rest are as they were.
        assertEquals(shownCategories(labOn = false).map { it.id }, shownCategories(labOn = true).dropLast(1).map { it.id })
        assertEquals(
            listOf(Keys.LAB_ON, Keys.LAB_QUICK_MENU, Keys.LAB_APPS_PAGE, Keys.LAB_APPS_LAYOUT),
            allCategories().single { it.id == LAB_CATEGORY }.keys,
        )
    }

    @Test
    fun aFeatureIsOnOnlyWithLabOnAndAnAndroidNewEnough() {
        assertEquals(emptyList<Lab.Feature>(), Lab.features(on = false, sdk = 36))
        assertEquals(
            listOf(Lab.Feature.PICTURE, Lab.Feature.HAPTICS, Lab.Feature.QUICK_MENU, Lab.Feature.APPS_PAGE),
            Lab.features(on = true, sdk = 36),
        )
        assertEquals(
            listOf(Lab.Feature.HAPTICS, Lab.Feature.QUICK_MENU, Lab.Feature.APPS_PAGE),
            Lab.features(on = true, sdk = 28),
        )
        assertTrue(Lab.has(on = true, Lab.Feature.PICTURE, sdk = 33))
        assertFalse(Lab.has(on = true, Lab.Feature.PICTURE, sdk = 32))
        assertFalse(Lab.has(on = false, Lab.Feature.PICTURE, sdk = 36))
    }

    /** Home has the Apps page only with Lab and its switch on, in the GUI style: in the TTY style it isn't there. */
    @Test
    fun theAppsPageIsOnlyInTheGuiStyleWithItsSwitchOn() {
        assertTrue(Lab.appsPage(on = true, switch = true, tty = false, sdk = 36))
        assertFalse(Lab.appsPage(on = true, switch = true, tty = true, sdk = 36))
        assertFalse(Lab.appsPage(on = true, switch = false, tty = false, sdk = 36))
        assertFalse(Lab.appsPage(on = false, switch = true, tty = false, sdk = 36))
        assertEquals("list", Keys.LAB_APPS_LAYOUT.default)
        assertEquals(listOf("list", "grid-letters", "grid"), Keys.LAB_APPS_LAYOUT.choices)
    }

    /**
     * A feature with a switch of its own on the Lab page has no row there, so no title of its own: its switch's are
     * its setting's. The others have a row.
     */
    @Test
    fun onlyAFeatureWithoutASwitchHasARow() {
        assertEquals(setOf(Lab.Feature.QUICK_MENU, Lab.Feature.APPS_PAGE), Lab.switched)
        for (feature in Lab.Feature.entries) assertEquals(feature.name, feature in Lab.switched, feature.row == null)
        assertEquals("Quick menu", SettingTitles[Keys.LAB_QUICK_MENU.key])
        assertEquals("Apps page", SettingTitles[Keys.LAB_APPS_PAGE.key])
        assertEquals("Apps page layout", SettingTitles[Keys.LAB_APPS_LAYOUT.key])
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
