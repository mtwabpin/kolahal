// LAST_UPDATED: [2026-12-25 Fri 00:30]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings' names and values: those that are gone, and those that take a list. */
class ConfigNamesTest {
    @Test
    fun aRemovedSettingIsDroppedAndNoSetting() {
        for (name in Keys.REMOVED.keys) {
            assertNull("$name is still a setting", Keys.byName(name))
            assertEquals(mapOf("theme.name" to "amber"), Keys.migrate(mapOf(name to "on", "theme.name" to "amber")))
        }
    }

    /** The bars' setting, and the words Settings shows for it. */
    @Test
    fun theBarsSettingSaysWhatItHides() {
        assertEquals("screen.hide-bars", Keys.SCREEN_HIDE_BARS.key)
        assertEquals(listOf("none", "status", "both"), Keys.SCREEN_HIDE_BARS.choices)
        assertEquals("Hide system bars", SettingTitles[Keys.SCREEN_HIDE_BARS.key])
    }

    /** A side is parts separated by commas or spaces, each once; none, or nothing, is an empty side. */
    @Test
    fun aSideIsAListOfParts() {
        assertEquals("time,date", Keys.HEADER_LEFT.parse("time, date"))
        assertEquals("battery,time", Keys.HEADER_RIGHT.parse(" Battery  TIME "))
        assertEquals("none", Keys.HEADER_LEFT.parse("none"))
        assertEquals("none", Keys.HEADER_LEFT.parse(""))
        assertNull(Keys.HEADER_LEFT.parse("time,clock"))
        assertNull(Keys.HEADER_LEFT.parse("time,date,time"))
        assertEquals(listOf("alarm", "todo", "battery"), headerSide(Keys.HEADER_RIGHT.default))
        assertEquals(emptyList<String>(), headerSide("none"))
    }

    /** The custom search address has a place for the query, and a scheme, which the phone needs to open it. */
    @Test
    fun aSearchAddressHasAPlaceForTheQuery() {
        assertEquals("https://search.example/?q=%s", Keys.SEARCH_URL.parse(" https://search.example/?q=%s "))
        assertEquals("https://search.example/?q=%s", Keys.SEARCH_URL.parse("search.example/?q=%s"))
        assertEquals("https://localhost:8080/?q=%s", Keys.SEARCH_URL.parse("localhost:8080/?q=%s"))
        assertEquals("http://10.0.0.2:8080/?q=%s", Keys.SEARCH_URL.parse("http://10.0.0.2:8080/?q=%s"))
        assertEquals("geo:0,0?q=%s", Keys.SEARCH_URL.parse("geo:0,0?q=%s"))
        assertNull(Keys.SEARCH_URL.parse("https://search.example/?q="))
        assertNull(Keys.SEARCH_URL.parse(""))
        assertEquals(Keys.SEARCH_URL.default, Keys.SEARCH_URL.parse(Keys.SEARCH_URL.default))
    }

    @Test
    fun noNameIsBothASettingAndAGroup() {
        val names = Keys.ALL.map { it.key }
        for (name in names) assertTrue(
            "$name is also a group",
            names.none { it.startsWith("$name.") })
    }
}
