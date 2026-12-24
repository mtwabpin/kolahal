// LAST_UPDATED: [2026-12-24 Thu 14:27]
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
 * The plugins from before the internet had to be declared ([KeptInternet]): which of them had it, that they keep it until
 * their code changes, and that a restore from an old backup does the same. The database's step is BackupAndLibraryTest's.
 */
class KeptInternetTest {
    private val request = "-- @uses clipboard\nlocal r = http.get('https://example.com')"

    /** A plugin from before the line, as the update leaves it. */
    private fun carried(code: String, access: Map<String, Boolean> = emptyMap(), enabled: Boolean = true) = Script(
        1, "news", ScriptLang.LUA, code, 0, enabled, false, null, null,
        access = KeptInternet.access(code, enabled, access), keepsInternet = KeptInternet.keeps(code),
    )

    private fun online(s: Script) = s.grants.allows(INTERNET)

    private fun Script.saved(code: String, byUser: Boolean) = ScriptAccess.saved(this, code, byUser)
        .let { copy(code = code, access = it.access, keepsInternet = it.keepsInternet) }

    @Test
    fun aPluginThatHadItKeepsIt() {
        val s = carried(request, mapOf("clipboard" to true))
        assertTrue(online(s))
        assertEquals(listOf(INTERNET, "clipboard"), ScriptAccess.switchable(s))
        assertEquals(emptyList<String>(), s.grants.undecided)
        // It can be switched off as any other, and one that was off stays off.
        assertFalse(online(s.copy(access = s.access + (INTERNET to false))))
        assertFalse(online(carried(request, mapOf(INTERNET to false))))
        // It stays through a rename.
        assertTrue(online(s.copy(name = "headlines")))
    }

    /** A plugin that is off itself is asked for the internet when it is turned on, and has it then. */
    @Test
    fun onePluginThatIsOffIsAsked() {
        val s = carried(request, enabled = false)
        assertFalse(online(s))
        assertEquals(setOf(INTERNET, "clipboard"), s.grants.undecided.toSet())
        assertTrue(online(s.copy(access = ScriptAccess.allowUndecided(s.code, s.access, s.keepsInternet))))
    }

    @Test
    fun aPluginThatHadNoneGetsNone() {
        val s = carried("-- makes no http requests\nlog('see https://example.com')")
        assertFalse(s.keepsInternet)
        assertEquals(emptyMap<String, Boolean>(), s.access)
        assertEquals(emptyList<String>(), ScriptAccess.switchable(s))
    }

    /** One with the line, or with `commands` or `termux`, goes by its header at once, and stays allowed. */
    @Test
    fun aHeaderThatDeclaresItCounts() {
        for (code in listOf("-- @uses internet\nhttp.get(u)", "-- @uses commands\nlauncher.run('g x')", "-- @uses termux\ntermux.run('ls')")) {
            val s = carried(code)
            assertFalse(code, s.keepsInternet)
            assertTrue(code, online(s))
            assertFalse(code, online(carried(code, mapOf(INTERNET to false))))
        }
    }

    /** An update that only adds the line changes nothing for you: no question, and still on. Off stays off. */
    @Test
    fun anUpdateThatOnlyAddsTheLineDoesntAsk() {
        val update = request.replace("clipboard", "internet, clipboard")
        val s = carried(request, mapOf("clipboard" to true))
        assertEquals(emptyList<String>(), ScriptAccess.saved(s, update, byUser = false).asks)
        val after = s.saved(update, byUser = false)
        assertFalse(after.keepsInternet)
        assertTrue(online(after))
        val off = carried(request, mapOf(INTERNET to false))
        assertEquals(listOf<String>(), ScriptAccess.saved(off, update, byUser = false).asks)
        assertFalse(online(off.saved(update, byUser = false)))
    }

    /** Changed code without the line has no internet, from you and from elsewhere. Saved unchanged, it is as it was. */
    @Test
    fun changedCodeNeedsTheLine() {
        for (byUser in listOf(true, false)) {
            val after = carried(request).saved("$request\nlog(r.body)", byUser)
            assertFalse(after.keepsInternet)
            assertFalse(online(after))
            assertFalse(INTERNET in after.access)
            assertTrue(online(carried(request).saved(request, byUser)))
        }
        // You add the line that the error gave you: it is allowed as you save.
        val edited = carried(request).saved("$request\nlog(1)", byUser = true)
        assertTrue(online(edited.saved("-- @uses internet\n${edited.code}", byUser = true)))
        // An update that adds it later asks.
        assertEquals(listOf(INTERNET), ScriptAccess.saved(edited, "-- @uses internet\n$request", byUser = false).asks)
    }

    /** Undo after an update that took it away brings back the plugin as it was, with the internet it kept. */
    @Test
    fun undoBringsItBack() {
        val before = carried(request)
        assertFalse(online(before.saved("$request\nlog(1)", byUser = false)))
        assertTrue(online(before.copy(access = ScriptAccess.keepingWidget(before.access, emptyMap()))))
    }

    /** Other code under the same name doesn't inherit it. The same code does, and is asked for as all replaced code is. */
    @Test
    fun replacedCodeDoesntInheritIt() {
        val s = carried(request)
        assertFalse(ScriptAccess.replaced(s, "http.get('https://other.example')", keepsInternet = false).keepsInternet)
        val same = ScriptAccess.replaced(s, request, keepsInternet = false)
        assertTrue(same.keepsInternet)
        assertFalse(INTERNET in same.access)
    }

    /**
     * Code with modules needs the line, on an empty phone as on one that has another version of it. What was allowed without
     * the line doesn't stay to be used by a later version that has it.
     */
    @Test
    fun codeWithModulesNeverKeepsIt() {
        val code = "-- @modules feed\n$request"
        assertFalse(carried(code).keepsInternet)
        assertFalse(online(carried(code)))
        assertFalse(KeptInternet.fromBackup(mapOf("name" to "news"), code))
        assertFalse(KeptInternet.fromBackup(mapOf(KeptInternet.KEY to true), code))
        // However it came to have it.
        val has = carried(request).copy(code = code)
        assertTrue(has.keepsInternet)
        assertFalse(ScriptAccess.replaced(has, code, keepsInternet = true).keepsInternet)
        for (byUser in listOf(true, false)) {
            val after = has.saved(code, byUser)
            assertFalse(after.keepsInternet)
            assertFalse(INTERNET in after.access)
        }
        assertEquals(listOf(INTERNET), ScriptAccess.saved(has.saved(code, byUser = false), "-- @uses internet\n$code", byUser = false).asks)
        assertTrue("declared, it is as for all", online(carried("-- @uses internet\n$code")))
    }

    /** A backup of 1.15.0 or older says nothing about it, so its plugins are looked at as at the update. */
    @Test
    fun anOldBackupIsReadAsTheUpdateReads() {
        assertTrue(KeptInternet.fromBackup(mapOf("name" to "news"), request))
        assertFalse(KeptInternet.fromBackup(mapOf("name" to "news"), "log(1)"))
        assertFalse(KeptInternet.fromBackup(mapOf("name" to "news"), "-- @uses internet\nhttp.get(u)"))
        // A newer one says it: code without the line that was written since gets nothing.
        assertFalse(KeptInternet.fromBackup(mapOf(KeptInternet.KEY to false), request))
        assertTrue(KeptInternet.fromBackup(mapOf(KeptInternet.KEY to true), request))
        assertFalse(KeptInternet.fromBackup(mapOf(KeptInternet.KEY to true), "-- @uses internet\n$request"))
        // It is asked for when the plugin is turned on: nothing is allowed by a file.
        val back = Script(1, "news", ScriptLang.LUA, request, 0, false, false, null, null, keepsInternet = true)
        assertFalse(online(back))
        assertTrue(INTERNET in back.grants.undecided)
    }

    /** The names that gave a plugin the internet until 1.15.0, however it got at a call. */
    @Test
    fun theNamesThatCounted() {
        for (code in listOf(
            "local r = http.get(u)", "local h = http\nh.get(u)", "const f = await rss.fetch(u);",
            "log(t, nil, { url = link })", "log(t, \"\", { image: pic });", "log(row.image)", "web?.open(link);", "const { open } = web; open(u);",
            "-- @uses commands\nlauncher.run('yt ' .. args[1])", "const { run } = launcher; run(\"yt cats\");", "local l = launcher\nl.run('yt cats')",
            "launcher[\"run\"](\"yt cats\");", "launcher?.run(\"yt cats\");", "go(launcher)",
            "// @uses termux\nconst { run } = termux;\nawait run(\"ls\");\n", "-- @share link\nlog('Saved', { url = event.url })",
            "log(fmt.link('x', 'http://example.com'))", "-- a\nlog(fmt . link('x', a))", "-- a\nlog(fmt['link']('x', a))", "-- a\nlog(fmt[ [[link]] ]('x', a))",
            "// a\nlog(fmt?.link('x', a))", "// a\nlog(fmt?.['link']('x', a))", "// a\nlog(globalThis['fmt'].link('x', a))", "// a\nconst { tag, link: l } = fmt",
        )) assertTrue(code, KeptInternet.usedInternet(code))
        val prose = "http.get, rss, image, web, url, launcher.run, termux.run"
        for (code in listOf(
            "-- @uses dnd\ndevice.setDnd('on')\nlog('see https://example.com')", "-- $prose\nlog(\"$prose\")", "// $prose\nlog(`$prose`); /* $prose */",
            "-- Only the default launcher can pause the work profile\nlog('Kolahal must be the default launcher (type home)')",
            "-- Shows what Termux would say\nlog(\"hi\")\n", "const webby = /^x/; webby.test(s)",
            "-- @share image\nlog('x')", "-- @share link\nstore.set('last', event.url)", "// @share link\nstore.set('last', event?.url)",
            "-- fmt.link\nlog('the fmt.link call')", "local link = event.url\nlog(link)", "log(fmt.tag('link'))", "log('x', nil, { actions = { { label = 'Go', style = 'link' } } })",
            "// a\nconst { bar } = fmt, { link } = item", "-- a\nlog(fmt.links, t.link)",
        )) assertFalse(code, KeptInternet.usedInternet(code))
    }

    /** The names are looked for in one pass, also in text made to be slow: this runs as the database opens. */
    @Test(timeout = 20_000)
    fun oddTextIsSearchedInOnePass() {
        for (unit in listOf("fmt ", "fmt]", "fmt[ ", "{link ", "link ", "{ link } ", "{", "}= ", "launcher ")) {
            KeptInternet.usedInternet("-- a\n{" + unit.repeat(256 * 1024 / unit.length))
        }
    }
}
