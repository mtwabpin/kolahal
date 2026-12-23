// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.ScriptAccess.INTERNET
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The internet is an access as the others are: a plugin has it only with its `@uses` line, and only once you allowed it.
 * Its code decides nothing. How a plugin from before the line keeps it is KeptInternetTest's.
 */
class InternetAccessTest {
    private val request = "local r = http.get('https://example.com')\nlog('x', nil, { url = 'https://example.com' })"
    private val declared = "-- @uses internet\n$request"

    private fun plugin(code: String, access: Map<String, Boolean> = emptyMap(), enabled: Boolean = true) =
        Script(1, "news", ScriptLang.LUA, code, 0, enabled, false, null, null, access = access)

    private fun online(s: Script) = s.grants.allows(INTERNET)

    /** [s] with new code, as the script list stores it. */
    private fun Script.saved(code: String, byUser: Boolean) = ScriptAccess.saved(this, code, byUser)
        .let { copy(code = code, access = it.access, keepsInternet = it.keepsInternet) }

    @Test
    fun theLineIsAskedForThenAllowedOrSwitchedOff() {
        assertEquals(listOf(INTERNET), ScriptAccess.asksFor(declared))
        val fresh = plugin(declared)
        assertEquals(listOf(INTERNET), fresh.grants.undecided)
        assertFalse(online(fresh))
        // Turning it on allows it, with whatever else it declares.
        val on = fresh.copy(access = ScriptAccess.allowUndecided(declared, emptyMap()))
        assertEquals(mapOf(INTERNET to true), on.access)
        assertTrue(online(on))
        assertFalse(online(plugin(declared, mapOf(INTERNET to false))))
    }

    /** Whatever the code does, and whatever is stored: no line, no internet, and nothing to switch. */
    @Test
    fun withoutTheLineThereIsNone() {
        for (code in listOf(request, "local h = _G['ht' .. 'tp']\nh.get(u)", "web.open(u)", "launcher.run('g words')")) {
            assertEquals(code, emptyList<String>(), ScriptAccess.asksFor(code))
            assertEquals(code, emptyList<String>(), ScriptAccess.switchable(code))
            assertFalse(code, online(plugin(code, mapOf(INTERNET to true))))
            assertEquals(code, emptyMap<String, Boolean>(), ScriptAccess.allowUndecided(code, emptyMap()))
        }
    }

    /** It is read as every `@uses` name is: from a comment line of its own, wherever that is, and from nothing else. */
    @Test
    fun onlyACommentLineOfItsOwnCounts() {
        for (code in listOf(
            "log('-- @uses internet')", "local a = 1 -- @uses internet", "-- It needs `@uses internet`", "local uses = 'internet'",
            "-- @usesinternet", "log(\"@uses internet\")",
        )) assertFalse(code, INTERNET in ScriptMeta.uses(code))
        assertTrue(INTERNET in ScriptMeta.uses("log(1)\n  -- @uses internet\n"))
        assertTrue(INTERNET in ScriptMeta.uses("// @uses todos, INTERNET\n"))
    }

    /** `commands` and `termux` need the internet, so each brings it along: one word, two switches. */
    @Test
    fun commandsAndTermuxBringItAlong() {
        for (item in listOf("commands", "termux")) {
            val code = "-- @uses $item\nlog(1)"
            assertEquals(item, listOf(INTERNET, item), ScriptAccess.asksFor(code))
            assertFalse(item, online(plugin(code)))
            assertTrue(item, online(plugin(code, ScriptAccess.allowUndecided(code, emptyMap()))))
            val off = plugin(code, mapOf(INTERNET to false, item to true))
            assertFalse(item, online(off))
            assertTrue(item, off.grants.allows(item))
        }
        assertEquals(setOf("clipboard"), ScriptMeta.uses("-- @uses clipboard\n"))
    }

    /** You write the line in the editor, once: a plugin that is on may go online as soon as it is saved. */
    @Test
    fun yourOwnLineIsAllowedAsYouSaveIt() {
        val before = plugin("log(1)")
        assertTrue(online(before.saved(declared, byUser = true)))
        assertTrue(online(before.saved("-- @uses commands\nlauncher.run('g x')", byUser = true)))
        // One that is off asks when it is turned on, and one you switched off stays off.
        val off = plugin("log(1)", enabled = false).saved(declared, byUser = true)
        assertEquals(listOf(INTERNET), off.grants.undecided)
        assertFalse(online(plugin("log(1)", mapOf(INTERNET to false)).saved(declared, byUser = true)))
        // Taken out and put back, it is new again.
        val without = plugin(declared, mapOf(INTERNET to true)).saved("log(1)", byUser = true)
        assertEquals(emptyMap<String, Boolean>(), without.access)
        assertTrue(online(without.saved(declared, byUser = true)))
    }

    /** An update from elsewhere that adds the line asks. Until you allow it, there is no internet. */
    @Test
    fun anUpdateThatAddsTheLineAsks() {
        val before = plugin("-- @uses clipboard\nlog(1)", mapOf("clipboard" to true))
        val code = "-- @uses clipboard, internet\n$request"
        assertEquals(listOf(INTERNET), ScriptAccess.saved(before, code, byUser = false).asks)
        val after = before.saved(code, byUser = false)
        assertFalse(online(after))
        assertEquals(listOf(INTERNET), after.grants.undecided)
        assertTrue(after.grants.allows("clipboard"))
        // Switched off before, it stays off, and nothing asks.
        val off = plugin("log(1)", mapOf(INTERNET to false))
        assertEquals(emptyList<String>(), ScriptAccess.saved(off, declared, byUser = false).asks)
        assertFalse(online(off.saved(declared, byUser = false)))
    }

    /** An update that takes the line away takes the internet too, and one that brings it back asks. */
    @Test
    fun anUpdateThatRemovesTheLineForgetsIt() {
        val after = plugin(declared, mapOf(INTERNET to true)).saved(request, byUser = false)
        assertEquals(emptyMap<String, Boolean>(), after.access)
        assertFalse(online(after))
        assertEquals(listOf(INTERNET), ScriptAccess.saved(after, declared, byUser = false).asks)
        assertFalse(online(after.saved(declared, byUser = false)))
    }

    /** Undo after an update puts the plugin back as it was, with the access it had. */
    @Test
    fun undoBringsBackWhatItHad() {
        val before = plugin(declared, mapOf(INTERNET to true))
        assertFalse(online(before.saved(request, byUser = false)))
        // What [com.mtwabpin.kolahal.data.ScriptRepository.putBack] stores of it: its access, and its widget's place as it is now.
        assertTrue(online(before.copy(access = ScriptAccess.keepingWidget(before.access, emptyMap()))))
    }

    /** Other code under the same name, from a file, a folder or a backup: it is asked for again. */
    @Test
    fun aReplacedPluginIsAskedAgain() {
        val change = ScriptAccess.replaced(plugin(declared, mapOf(INTERNET to true, "unlock" to false)), "$declared\nlog(2)", keepsInternet = false)
        assertEquals(mapOf("unlock" to false), change.access)
        assertFalse(change.keepsInternet)
        assertEquals(mapOf(INTERNET to false), ScriptAccess.replaced(plugin(declared, mapOf(INTERNET to false)), "log(2)", keepsInternet = false).access)
    }

    /** What a notification or the header's line may do is the switch's alone: no name in the code is asked for. */
    @Test
    fun pinningIsTheSwitchAlone() {
        val hidden = "local show = _G['sta' .. 'tus']\nshow('x')"
        assertFalse(ScriptMeta.setsStatus(hidden))
        assertTrue(ScriptAccess.grants(hidden, mapOf(ScriptAccess.HEADER to true)).allows(ScriptAccess.HEADER))
        assertFalse(ScriptAccess.grants("status('x')", emptyMap()).allows(ScriptAccess.HEADER))
    }
}
