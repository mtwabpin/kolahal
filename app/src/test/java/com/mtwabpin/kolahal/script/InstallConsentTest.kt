// LAST_UPDATED: [2026-12-23 Wed 21:31]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** What is asked before a shared plugin is installed, and when nothing is ([InstallConsent]). */
class InstallConsentTest {
    private fun entry(source: String = ScriptCatalog.SOURCE) = ScriptCatalog.Entry(
        "tide",
        ScriptLang.LUA,
        "scripts/tide/tide.lua",
        title = "Tide times",
        desc = "",
        author = "",
        version = "1.0",
        tags = emptyList(),
        uses = emptyList(),
        on = emptyList(),
        command = false,
        every = null,
        at = emptyList(),
        requires = null,
        sha256 = "a".repeat(64),
        source = source,
    )

    private fun of(code: String, source: String = ScriptCatalog.SOURCE) = InstallConsent.of(entry(source), code)

    /** A timer, a widget, a status line and an event are nothing to agree to: they only start runs, or show where you put them. */
    @Test
    fun onePluginOfKolahalsThatAsksForNothingIsInstalledAtOnce() {
        assertNull(of("log('hi')"))
        assertNull(of("-- @command\n-- @every 1h\n-- @on unlock\n-- @widget list\nstatus('ok')"))
    }

    /** Each `@uses` item is named, and agreeing allows each. The file decides: the list's entry here says it uses nothing. */
    @Test
    fun whatItUsesIsAsked() {
        val c = of("-- @uses clipboard, internet\nlog(1)")!!
        assertEquals(setOf("internet", "clipboard"), c.uses.toSet())
        assertEquals(mapOf("internet" to true, "clipboard" to true), c.allow)
        assertEquals("Allow and install", c.confirm)
        assertNull(c.notice)
        assertNull(c.source)
    }

    /** One with `@connects` has About this service on the sheet, also when it uses nothing else. */
    @Test
    fun aServiceIsAsked() {
        val c = of("-- @connects api.example.com\nlog(1)")!!
        assertNotNull(c.notice)
        assertEquals("Allow and install", c.confirm)
    }

    /** One from a source you added is always asked about, and the source is named. With nothing to allow, the button says Install. */
    @Test
    fun aSourceYouAddedIsAlwaysNamed() {
        val c = of("log('hi')", source = "owner/plugins")!!
        assertEquals("owner/plugins", c.source)
        assertEquals("Install", c.confirm)
        assertEquals(emptyMap<String, Boolean>(), c.allow)
        assertEquals("Allow and install", of("-- @uses clipboard\nlog(1)", source = "owner/plugins")!!.confirm)
    }
}
