// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which page each plugin's window shows, and which windows are on screen ([PluginWindows]). */
class PluginWindowsTest {
    private val windows = PluginWindows()

    private fun loading(script: String) = PluginPageState(script, "", page = null, busy = true)

    /** Opening a second plugin's page leaves the first one's as it is. */
    @Test
    fun eachPluginHasAPageOfItsOwn() {
        windows.open(loading("elements"))
        windows.open(loading("molecules"))
        windows.page("molecules").value = loading("molecules").copy(args = "water")
        assertEquals(loading("elements"), windows.page("elements").value)
        assertEquals("water", windows.page("molecules").value?.args)
        assertNull(windows.page("finance").value)
    }

    /** A window counts as on screen from the moment it is asked for, so a quick run finds its page there. */
    @Test
    fun aWindowOnItsWayCountsAsOnScreen() {
        assertFalse(windows.shows("elements"))
        windows.open(loading("elements"))
        assertTrue(windows.shows("elements"))
        assertFalse("none is up yet", windows.onScreen)
        val window = Any()
        windows.started("elements", window, true)
        assertTrue(windows.onScreen)
        windows.started("elements", window, false)
        assertFalse("behind another window", windows.shows("elements"))
        assertFalse(windows.onScreen)
        // Android refused to start it: once home is in front it isn't coming.
        windows.open(loading("elements"))
        windows.homeInFront()
        assertFalse(windows.shows("elements"))
    }

    /** Two windows of plugins side by side: one leaving the screen leaves the other there. */
    @Test
    fun twoWindowsAreOnScreenSideBySide() {
        val one = Any()
        val two = Any()
        windows.started("elements", one, true)
        windows.started("molecules", two, true)
        windows.started("elements", one, false)
        assertFalse(windows.shows("elements"))
        assertTrue(windows.shows("molecules"))
        assertTrue(windows.onScreen)
    }

    /** A window reports its close late. A page opened again meanwhile is the next window's, and stays, on screen too. */
    @Test
    fun aCloseReportedLateLeavesTheNextWindowsPage() {
        val old = Any()
        windows.open(loading("elements"))
        val first = windows.opened("elements")
        windows.started("elements", old, true)
        windows.open(loading("elements").copy(args = "again"))
        val next = windows.opened("elements")
        windows.started("elements", Any(), true)
        windows.started("elements", old, false)
        assertTrue("the next one is on screen", windows.shows("elements"))
        assertFalse(windows.closed("elements", first))
        assertEquals("again", windows.page("elements").value?.args)
        assertTrue(windows.closed("elements", next))
        assertNull(windows.page("elements").value)
    }

    /** What a window says is its own, and an old line doesn't show on a page opened later. */
    @Test
    fun aNoticeIsForOneWindow() {
        windows.open(loading("elements"))
        windows.say("elements", Notice("No network", 1))
        assertEquals("No network", windows.notice("elements").value?.text)
        assertNull(windows.notice("molecules").value)
        windows.open(loading("elements"))
        assertNull(windows.notice("elements").value)
    }
}
