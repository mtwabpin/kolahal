// LAST_UPDATED: [2026-12-12 Sat 09:26]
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
        assertEquals("Habit streak · December 2026", PluginOwner.subtitle("Habit streak", "Run", "December 2026"))
        assertEquals("Evil · Keys", PluginOwner.subtitle("Evil", "Settings", "Keys"))
        // No subtitle: the plugin's title alone.
        assertEquals("Habit streak", PluginOwner.subtitle("Habit streak", "Run", null))
        assertEquals("Habit streak", PluginOwner.subtitle("Habit streak", "Run", " "))
        // The plugin's title is said once.
        assertEquals("Weather", PluginOwner.subtitle("Weather", "Lisbon", "weather "))
        assertEquals("Lisbon", PluginOwner.subtitle("Weather", "Weather", "Lisbon"))
        assertEquals("December 2026", PluginOwner.subtitle("mood", "Mood", "December 2026"))
        // A page titled as its plugin, with no other subtitle, has no line under its title: it would repeat it.
        assertNull(PluginOwner.subtitle("Countdowns", "Countdowns", null))
        assertNull(PluginOwner.subtitle("Days since", "days since", "Days since"))
    }

    /** A form opened from a page or a widget names its plugin under its title, unless that title is the plugin's. */
    @Test
    fun aFormNamesItsPluginOnce() {
        assertEquals("Countdowns", PluginOwner.formLine("Countdowns", "Remove Haircut?"))
        assertNull(PluginOwner.formLine("Countdowns", "countdowns"))
    }
}
