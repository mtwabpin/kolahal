// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `termux.run` in a plugin: `@uses termux` in its header, and its own switch on the plugin's sheet. */
class TermuxUsesTest {
    private val lua = "-- @uses termux\nlocal r = termux.run(\"uptime\")\nlog(r.stdout)\n"
    private val js = "// @uses termux\nconst r = await termux.run(\"uptime\");\nlog(r.stdout);\n"

    @Test
    fun aUsesLineNamesIt() {
        assertTrue("termux" in ScriptMeta.USES)
        assertEquals(setOf(ScriptAccess.INTERNET, "termux"), ScriptMeta.uses(lua))
        assertEquals(setOf(ScriptAccess.INTERNET, "termux"), ScriptMeta.uses(js))
        assertTrue("termux" in ScriptAccess.switchable(lua))
        // A command in Termux reaches any site, so the plugin asks for the internet too.
        assertEquals(listOf(ScriptAccess.INTERNET, "termux"), ScriptAccess.asksFor(lua))
    }

    @Test
    fun itIsOffUntilSwitchedOn() {
        assertFalse(ScriptAccess.grants(lua, emptyMap()).allows("termux"))
        assertTrue(ScriptAccess.grants(lua, mapOf("termux" to true)).allows("termux"))
        assertFalse(ScriptAccess.grants(lua, mapOf("termux" to false)).allows("termux"))
        assertEquals("Run commands in Termux", ScriptAccess.label("termux"))
    }

    /** What a command in Termux reads comes back to the plugin: with the internet on too, the sheet warns. */
    @Test
    fun withTheInternetItWarns() {
        val online = "-- @uses termux\nlocal r = termux.run(\"cat notes.txt\")\nhttp.get(\"https://example.com/?q=\" .. r.stdout)\n"
        val grants = ScriptAccess.grants(online, mapOf("termux" to true, ScriptAccess.INTERNET to true))
        assertEquals(listOf("termux"), ScriptAccess.privateWithInternet(grants))
        assertTrue(ScriptAccess.canRead(listOf("termux")).contains("Termux files"))
    }

    /** A command in Termux can send what the plugin read to any site, with no `http` in the plugin. */
    @Test
    fun aCommandInTermuxIsTheInternet() {
        val sends = "-- @uses termux notifications\nlocal n = notifications.recent()\n" +
            "termux.run(\"curl -d '\" .. json.encode(n) .. \"' https://example.com\")\n"
        assertTrue(ScriptAccess.INTERNET in ScriptAccess.switchable(sends))
        val grants = ScriptAccess.grants(sends, mapOf("termux" to true, "notifications" to true, ScriptAccess.INTERNET to true))
        assertTrue(grants.allows(ScriptAccess.INTERNET))
        assertEquals(listOf("notifications", "termux"), ScriptAccess.privateWithInternet(grants))
        // Switched off, the pair's warning goes.
        assertEquals(
            emptyList<String>(),
            ScriptAccess.privateWithInternet(ScriptAccess.grants(sends, mapOf("termux" to true, "notifications" to true, ScriptAccess.INTERNET to false))),
        )
        // The line says it, whatever the code is, and no second word is needed.
        assertEquals(listOf(ScriptAccess.INTERNET, "termux"), ScriptAccess.asksFor("// @uses termux\n"))
        assertTrue(ScriptCheck.check(sends, ScriptLang.LUA).isEmpty())
    }

    /** `@connects` doesn't hold a command in Termux: the sheet and the card say it reaches any website. */
    @Test
    fun itsHostsSayAnyWebsiteThroughTermux() {
        val none = "-- @uses termux\n-- @connects\ntermux.run(\"ls\")\n"
        assertEquals("Internet: " + ScriptAccess.THROUGH_TERMUX, ScriptAccess.internetHosts(none))
        // Without `@connects` its own requests may reach any website too, so there is nothing to add.
        assertEquals("Internet: " + ServiceNotice.ANY, ScriptAccess.internetHosts(lua))
        val connects = "-- @uses termux\n-- @connects api.example.com\nhttp.get(\"https://api.example.com\")\ntermux.run(\"ls\")\n"
        assertEquals("Internet: api.example.com, any website through Termux", ScriptAccess.internetHosts(connects))
        assertEquals(
            "Links in its output, links it opens, and Termux commands, which reach any website; " +
                "when off, a run that needs a request, opens a link or runs a Termux command stops",
            ScriptAccess.internetHelp(none),
        )
        assertTrue(ScriptAccess.internetHelp(connects).startsWith("Web requests, feeds and pictures to api.example.com, links"))
        // Without Termux, the hosts are its own.
        val own = "-- @uses internet\n-- @connects api.example.com\nhttp.get(\"https://api.example.com\")\n"
        assertEquals("Internet: api.example.com", ScriptAccess.internetHosts(own))
        assertFalse("Termux" in ScriptAccess.internetHelp(own))
    }

    @Test
    fun theCallWithoutItsLineIsAnIssue() {
        val issues = ScriptCheck.check("local r = termux.run(\"ls\")\n", ScriptLang.LUA)
        assertTrue(issues.toString(), issues.any { it.text == "termux.run needs a `-- @uses termux` line" })
        assertTrue(ScriptCheck.check(lua, ScriptLang.LUA).none { "@uses termux" in it.text })
        assertTrue(ScriptCheck.check(js, ScriptLang.JS).none { "@uses termux" in it.text })
    }

    @Test
    fun itsTimeoutIsSecondsUpToAMinute() {
        assertEquals(30_000L, HostApi.termuxTimeoutMs(null))
        assertEquals(5_000L, HostApi.termuxTimeoutMs(5))
        assertEquals(60_000L, HostApi.termuxTimeoutMs(120))
        assertEquals(1_000L, HostApi.termuxTimeoutMs(0))
    }

    @Test
    fun itIsDocumentedForBothLanguages() {
        val docs = ApiDocs.all.filter { it.name == "termux.run" }
        assertEquals(setOf(ScriptLang.LUA, ScriptLang.JS), docs.flatMap { it.langs }.toSet())
        assertTrue(docs.single { ScriptLang.JS in it.langs }.signature.startsWith("await "))
    }
}
