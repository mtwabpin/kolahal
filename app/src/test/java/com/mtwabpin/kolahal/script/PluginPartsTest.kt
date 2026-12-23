// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.terminal.GuiScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A plugin's widget and page switches ([PluginParts]): on unless switched off, kept with its access. */
class PluginPartsTest {
    private fun script(name: String, code: String, access: Map<String, Boolean> = emptyMap()) =
        Script(1, name, ScriptLang.LUA, code, 0, enabled = true, notify = false, lastRun = null, lastStatus = null, access = access)

    @Test
    fun bothAreOnUntilSwitchedOff() {
        val s = script("mood", "-- @widget stat\n-- @page\n")
        assertTrue(s.widgetOn)
        assertTrue(s.pageOn)
        val off = PluginParts.set(s.access, PluginParts.WIDGET, false)
        assertEquals(mapOf(PluginParts.WIDGET to false), off)
        assertFalse(s.copy(access = off).widgetOn)
        assertTrue(s.copy(access = off).pageOn)
        // On again leaves no entry, as for a plugin that never had it off.
        assertEquals(emptyMap<String, Boolean>(), PluginParts.set(off, PluginParts.WIDGET, true))
    }

    /** The switches sit beside the access items and leave them as they are. */
    @Test
    fun accessItemsStayAsTheyAre() {
        val access = mapOf(ScriptAccess.INTERNET to false, "clipboard" to true)
        val off = PluginParts.set(access, PluginParts.PAGE, false)
        assertEquals(access + (PluginParts.PAGE to false), off)
        val grants = ScriptAccess.grants("-- @uses clipboard, internet\nhttp.get('x')", off)
        assertFalse(grants.allows(ScriptAccess.INTERNET))
        assertTrue(grants.allows("clipboard"))
    }

    @Test
    fun theSubcommandsNameTheirKeys() {
        assertEquals(PluginParts.WIDGET, PluginParts.key("widget"))
        assertEquals(PluginParts.PAGE, PluginParts.key("page"))
        assertNull(PluginParts.key("notify"))
    }

    /** A page is a `@page` line or a call of page.show; a name that only ends in it is none. */
    @Test
    fun aPageIsTheLineOrTheCall() {
        assertTrue(PluginParts.hasPage("-- @page month\nlog('x')"))
        assertTrue(PluginParts.hasPage("if not page.show{ title = 'Mood' } then log('x') end"))
        assertTrue(PluginParts.hasPage("// x\nconst shown = page.show({ title: 'Mood' })"))
        assertFalse(PluginParts.hasPage("mypage.show()"))
        assertFalse(PluginParts.hasPage("log('page')"))
        assertTrue(PluginParts.hasWidget("-- @widget stat\nwidget.show{}"))
        assertFalse(PluginParts.hasWidget("widget.show{}"))
    }

    /** `gui <name>` neither offers nor opens a page switched off: completion and the command read this list. */
    @Test
    fun guiLeavesOutAPageSwitchedOff() {
        val mood = script("mood", "-- @page\npage.show{ title = 'Mood' }")
        val off = script("habits", "-- @page\npage.show{ title = 'Habits' }", mapOf(PluginParts.PAGE to false))
        val offered = GuiScreens.offered(emptySet())
        assertEquals(listOf("mood"), GuiScreens.pagePlugins(listOf(mood, off), offered).map { it.name })
    }
}
