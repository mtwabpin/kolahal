// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PictureReachTest {
    private fun listed(vararg hosts: String) = ScriptMeta.Connects(hosts.toList(), true)

    private fun refused(url: String, httpsOnly: Boolean, connects: ScriptMeta.Connects?): Boolean = try {
        PictureReach.check(url.toHttpUrl(), httpsOnly, connects)
        false
    } catch (_: PictureReach.Refused) {
        true
    }

    @Test
    fun aHopGoesOnlyToAListedHost() {
        val c = listed("img.example.com", "*.cdn.net")
        assertEquals(false, refused("https://img.example.com/a.png", true, c))
        assertEquals(false, refused("https://IMG.example.com./a.png", true, c))
        assertEquals(false, refused("https://a.b.cdn.net/a.png", true, c))
        assertTrue(refused("https://cdn.net/a.png", true, c))
        assertTrue(refused("https://other.example.com/a.png", true, c))
        assertTrue(refused("http://localhost:8080/x", false, listed("127.0.0.1")))
    }

    @Test
    fun anyHostWithStarOrWithoutAScript() {
        assertEquals(false, refused("https://anything.org/a.png", true, listed("*")))
        assertEquals(false, refused("https://anything.org/a.png", true, null))
    }

    @Test
    fun httpsOnlyStopsPlainHttpAtAnyHop() {
        assertTrue(refused("http://img.example.com/a.png", true, listed("img.example.com")))
        assertTrue(refused("http://anything.org/a.png", true, null))
        assertEquals(false, refused("http://img.example.com/a.png", false, listed("img.example.com")))
    }

    @Test
    fun theCacheParsesOnceAndFollowsTheCode() {
        val code = mutableMapOf("pics" to "-- @connects img.example.com\nlog('x', nil, { image = u })")
        var reads = 0
        val cache = ConnectsCache { reads++; code[it] }
        val first = cache.of("pics")!!
        assertEquals(listOf("img.example.com"), first.hosts)
        // The same code: the same parse.
        assertSame(first, cache.of("pics"))
        assertEquals(2, reads)
        // New code: parsed again.
        code["pics"] = "-- @connects other.org\nlog('x', nil, { image = u })"
        assertEquals(listOf("other.org"), cache.of("pics")!!.hosts)
        // Deleted: nothing allowed.
        code.remove("pics")
        assertNull(cache.of("pics"))
    }

    /** A script that is off, or has its Internet off, gets no pictures fetched, as it makes no requests. */
    @Test
    fun aScriptOffOrWithoutTheInternetFetchesNone() {
        val code = "-- @uses internet\n-- @connects img.example.com\nlog('x', nil, { image = u })"
        val on = Script(1, "pics", ScriptLang.LUA, code, 0, true, false, null, null, access = mapOf(ScriptAccess.INTERNET to true))
        assertEquals(code, PictureReach.fetchableCode(on))
        assertNull(PictureReach.fetchableCode(on.copy(enabled = false)))
        assertNull(PictureReach.fetchableCode(on.copy(access = mapOf(ScriptAccess.INTERNET to false))))
        assertNull(PictureReach.fetchableCode(on.copy(access = emptyMap())))
        // Without the line there is no internet, whatever the access says. One from before the line keeps it.
        val old = on.copy(code = "log('x', nil, { image = u })")
        assertNull(PictureReach.fetchableCode(old))
        assertEquals(old.code, PictureReach.fetchableCode(old.copy(keepsInternet = true)))
        assertNull(PictureReach.fetchableCode(null))
    }

    @Test
    fun aScriptWithoutConnectsReachesAny() {
        val cache = ConnectsCache { "log('x', nil, { image = 'https://a.org/p.png' })" }
        val c = cache.of("old")!!
        assertTrue(c.any)
        try {
            PictureReach.check("https://a.org/p.png".toHttpUrl(), true, c)
        } catch (_: PictureReach.Refused) {
            fail("a script without @connects reaches any host")
        }
    }

    @Test
    fun theCacheKeepsAFewScripts() {
        val cache = ConnectsCache(size = 2) { "-- @connects $it.org" }
        for (n in listOf("a", "b", "c")) assertEquals(listOf("$n.org"), cache.of(n)!!.hosts)
        assertEquals(listOf("a.org"), cache.of("a")!!.hosts)
    }
}
