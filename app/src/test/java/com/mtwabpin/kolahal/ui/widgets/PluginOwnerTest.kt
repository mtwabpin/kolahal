// LAST_UPDATED: [2026-12-21 Mon 13:59]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.terminal.WidgetScript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The plugin's name in the frame of its page and its forms ([PluginOwner]): its `@title`, else its
 * name, before the page's subtitle, said once.
 */
class PluginOwnerTest {
    private val scripts = mapOf(
        "habit" to WidgetScript("habit", "Habit streak", enabled = true, widget = null),
        "mood" to WidgetScript("mood", null, enabled = true, widget = null),
        "blank" to WidgetScript("blank", "  ", enabled = true, widget = null),
    )

    /** The title the Plugins tab shows: its `@title`, else its name; also before the plugins are read. */
    @Test
    fun aPluginsTitleIsItsTitleLineElseItsName() {
        assertEquals("Habit streak", PluginOwner.title("habit", scripts))
        assertEquals("mood", PluginOwner.title("mood", scripts))
        assertEquals("blank", PluginOwner.title("blank", scripts))
        assertEquals("gone", PluginOwner.title("gone", scripts))
        assertEquals("habit", PluginOwner.title("habit", null))
    }

    /**
     * The line under a page's title starts with the plugin's title, which the page can't set: a page
     * titled "Settings" still says whose it is.
     */
    @Test
    fun theSubtitleLineNamesThePlugin() {
        assertEquals("Habit streak · December 2026", PluginOwner.subtitle("Habit streak", "Run", "December 2026", "habit"))
        assertEquals("Evil · Keys", PluginOwner.subtitle("Evil", "Settings", "Keys", "evil"))
        // No subtitle: the plugin's title alone.
        assertEquals("Habit streak", PluginOwner.subtitle("Habit streak", "Run", null, "habit"))
        assertEquals("Habit streak", PluginOwner.subtitle("Habit streak", "Run", " ", "habit"))
        // The plugin's title is said once.
        assertEquals("Weather", PluginOwner.subtitle("Weather", "Lisbon", "weather ", "weather"))
        assertEquals("Lisbon", PluginOwner.subtitle("Weather", "Weather", "Lisbon", "weather"))
        assertEquals("December 2026", PluginOwner.subtitle("mood", "Mood", "December 2026", "mood"))
        // A page titled as its plugin and its file, with no other subtitle, has no line under its title: it would repeat it.
        assertNull(PluginOwner.subtitle("Countdowns", "Countdowns", null, "countdowns"))
        assertNull(PluginOwner.subtitle("Days since", "days since", "Days since", "days since"))
    }

    /**
     * A plugin writes its `@title` itself: a page titled as that title, where it passes for one of
     * Kolahal's screens, is named by the plugin's file name, which can't be a built-in command's, so a
     * plugin titled "Settings" never shows a page "Settings" with nothing under it.
     */
    @Test
    fun aPageTitledAsItsPluginNamesItsFile() {
        assertEquals("fakesettings", PluginOwner.subtitle("Settings", "Settings", null, "fakesettings"))
        assertEquals("fakesettings", PluginOwner.subtitle("Settings", "settings ", "Settings", "fakesettings"))
        assertEquals("fakesettings · Display", PluginOwner.subtitle("Settings", "Settings", "Display", "fakesettings"))
        // A page titled as its plugin that passes for none of Kolahal's screens keeps the subtitle alone.
        assertEquals("December 2026", PluginOwner.subtitle("Habit streak", "Habit streak", "December 2026", "habit"))
        assertNull(PluginOwner.subtitle("Habit streak", "Habit streak", null, "habit"))
        assertEquals("fake2fa", PluginOwner.subtitle("2FA codes", "2FA codes", null, "fake2fa"))
        assertEquals("habit", PluginOwner.subtitle("Habit streak", "Habit streak", "habit", "habit"))
        // For every title of one of Kolahal's own screens, the line is never empty.
        for (screen in listOf("Settings", "Plugins", "Widgets", "Reminders"))
            assertEquals(screen, "plugin", PluginOwner.subtitle(screen, screen, null, "plugin"))
    }

    /**
     * A form opened from a page or a widget names its plugin under its title: not when that title is
     * the plugin's, unless it passes for one of Kolahal's screens, by its file name then.
     */
    @Test
    fun aFormNamesItsPluginOnce() {
        assertEquals("Countdowns", PluginOwner.formLine("Countdowns", "Remove Haircut?", "countdowns"))
        assertNull(PluginOwner.formLine("Countdowns", "countdowns", "countdowns"))
        assertNull(PluginOwner.formLine("Habit streak", "Habit streak", "habit"))
        assertEquals("fakesettings", PluginOwner.formLine("Settings", "Settings", "fakesettings"))
    }
}
