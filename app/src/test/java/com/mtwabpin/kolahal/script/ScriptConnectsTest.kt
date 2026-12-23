// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The `@connects`, `@service`, `@terms` and `@content` lines ([ScriptMeta.connects], [ScriptMeta.service]). */
class ScriptConnectsTest {
    private val fetch = "-- @uses internet\nlocal r = http.get('https://api.example.com/x')\n"

    @Test
    fun hostsComeFromEveryLineInLowercase() {
        val c = ScriptMeta.connects("-- @connects API.GitHub.com, *.Example.com\n-- @connects wttr.in\n$fetch")
        assertEquals(listOf("api.github.com", "*.example.com", "wttr.in"), c.hosts)
        assertTrue(c.declared)
    }

    @Test
    fun wordsThatArentHostsAreLeftOut() {
        val c = ScriptMeta.connects("// @connects https://x.com/ api.example.com:443 a.com/path good.org *\n")
        assertEquals(listOf("good.org", "*"), c.hosts)
    }

    @Test
    fun withoutALineItReachesAnyAddress() {
        assertEquals(ScriptMeta.Connects(listOf("*"), false), ScriptMeta.connects(fetch))
        assertEquals(ScriptMeta.Connects(listOf("*"), false), ScriptMeta.connects("log('x', nil, { image = 'https://a.com/p.png' })"))
        assertEquals(ScriptMeta.Connects(listOf("*"), false), ScriptMeta.connects("log('x', nil, { url = 'https://a.com' })"))
    }

    @Test
    fun aPlainHostIsThatHostAloneInAnyCase() {
        val hosts = listOf("api.github.com")
        assertTrue(ScriptMeta.hostAllowed(hosts, "api.github.com"))
        assertTrue(ScriptMeta.hostAllowed(hosts, "API.GitHub.COM"))
        assertTrue(ScriptMeta.hostAllowed(hosts, "api.github.com."))
        assertFalse(ScriptMeta.hostAllowed(hosts, "github.com"))
        assertFalse(ScriptMeta.hostAllowed(hosts, "x.api.github.com"))
        assertFalse(ScriptMeta.hostAllowed(hosts, "api.github.com.evil.com"))
    }

    @Test
    fun aWildcardIsEverySubdomainButNotTheDomain() {
        val hosts = listOf("*.example.com")
        assertTrue(ScriptMeta.hostAllowed(hosts, "a.example.com"))
        assertTrue(ScriptMeta.hostAllowed(hosts, "a.b.Example.com"))
        assertFalse(ScriptMeta.hostAllowed(hosts, "example.com"))
        assertFalse(ScriptMeta.hostAllowed(hosts, "badexample.com"))
    }

    @Test
    fun aStarIsAnyHost() {
        assertTrue(ScriptMeta.hostAllowed(listOf("*"), "192.168.1.1"))
        assertTrue(ScriptMeta.hostAllowed(listOf("*"), "anything.org"))
        assertFalse(ScriptMeta.hostAllowed(emptyList(), "anything.org"))
        assertFalse(ScriptMeta.hostAllowed(listOf("*"), ""))
    }

    @Test
    fun hostPatterns() {
        listOf("api.github.com", "*.example.com", "*", "localhost", "10.0.0.2", "A-B.org").forEach {
            assertTrue(it, ScriptMeta.isHostPattern(it))
        }
        listOf("https://x.com", "x.com/a", "x.com:80", "*x.com", "-a.com", "a..com", "*.*.com", "").forEach {
            assertFalse(it, ScriptMeta.isHostPattern(it))
        }
    }

    @Test
    fun theServiceLines() {
        val s = ScriptMeta.service(
            "-- @connects api.urbandictionary.com\n-- @service Urban Dictionary\n" +
                    "-- @terms https://www.urbandictionary.com/tos.php\n-- @content People\n"
        )
        assertEquals("Urban Dictionary", s.name)
        assertEquals("https://www.urbandictionary.com/tos.php", s.terms)
        assertEquals(ScriptMeta.Content.PEOPLE, s.content)
    }

    @Test
    fun withoutTheLinesTheContentIsDataAndTermsMustBeHttps() {
        val s = ScriptMeta.service("-- @connects a.com\n-- @terms http://a.com/tos\n")
        assertNull(s.name)
        assertNull(s.terms)
        assertEquals(ScriptMeta.Content.DATA, s.content)
        assertEquals(ScriptMeta.Content.DATA, ScriptMeta.service("-- @connects a.com\n-- @content poems\n").content)
    }

    @Test
    fun theFingerprintFollowsEachLineButNotTheHostsOrder() {
        fun fp(code: String) = ScriptMeta.service(code).fingerprint
        val base = fp("-- @connects a.com b.com\n-- @service A\n")
        assertEquals(base, fp("-- @connects b.com\n-- @connects A.com\n-- @service A\n"))
        assertNotEquals(base, fp("-- @connects a.com c.com\n-- @service A\n"))
        assertNotEquals(base, fp("-- @connects a.com b.com\n-- @service B\n"))
        assertNotEquals(base, fp("-- @connects a.com b.com\n-- @service A\n-- @content ai\n"))
        assertNotEquals(base, fp("-- @connects a.com b.com\n-- @service A\n-- @terms https://a.com/t\n"))
        // `data` is the default, so writing it out changes nothing.
        assertEquals(base, fp("-- @connects a.com b.com\n-- @service A\n-- @content data\n"))
        assertNull(fp(fetch))
    }

    @Test
    fun theEditorNamesWrongLinesButNotAMissingConnects() {
        fun lua(code: String) = ScriptCheck.check(code, ScriptLang.LUA).map { it.text }
        assertEquals(emptyList<String>(), lua(fetch))
        assertEquals(emptyList<String>(), lua("-- @connects api.example.com\n$fetch"))
        assertEquals(emptyList<String>(), lua("-- @uses internet\nlog('x', nil, { url = 'https://a.com' })"))
        assertEquals(
            listOf("@connects https://a.com isn't a host: no scheme, path or port, such as api.example.com"),
            lua("-- @connects https://a.com\n"),
        )
        assertEquals(
            listOf("@connects needs a host: api.example.com, *.example.com, or * for any address"),
            lua("-- @connects\n$fetch"),
        )
        assertEquals(
            listOf("@terms needs an https address of the service's terms", "@content poems isn't a kind: ai, people, data", "Only the first @service line counts"),
            lua("-- @connects a.com\n-- @service A\n-- @terms a.com/tos\n-- @content poems\n-- @service B\n"),
        )
    }
}
