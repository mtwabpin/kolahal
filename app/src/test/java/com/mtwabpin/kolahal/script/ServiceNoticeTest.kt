// LAST_UPDATED: [2026-12-11 Fri 23:44]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What About this service says, and when it is due ([ServiceNotice]). */
class ServiceNoticeTest {
    private val urban = """
        -- @connects api.urbandictionary.com
        -- @service Urban Dictionary
        -- @terms https://www.urbandictionary.com/tos.php
        -- @content people
        local r = http.get("https://api.urbandictionary.com/v0/define?term=x")
    """.trimIndent()

    @Test
    fun theLinesAsDrawn() {
        val n = ServiceNotice.of("urban", urban)!!
        assertEquals("urban uses Urban Dictionary (api.urbandictionary.com)", n.subtitle)
        assertEquals(
            listOf(
                "Entries are written by people on the web and may be offensive.",
                "Kolahal isn't made by or connected to Urban Dictionary.",
                "What it shows comes from Urban Dictionary. It may be wrong or out of date: check anything important elsewhere.",
                "What you type into this plugin is sent to Urban Dictionary, under its terms and privacy policy.",
            ),
            n.lines.map { it.text },
        )
        assertEquals("Urban Dictionary terms", n.termsLabel)
        assertEquals("urbandictionary.com/tos.php", n.termsShown)
    }

    @Test
    fun withoutAServiceTheFirstHostNamesIt() {
        val n = ServiceNotice.of("weather", "-- @connects wttr.in\n")!!
        assertEquals("weather uses wttr.in", n.subtitle)
        assertEquals("Kolahal isn't made by or connected to wttr.in.", n.lines.first().text)
        assertNull(n.terms)
    }

    @Test
    fun anAiScriptOnAnyAddressReadsWell() {
        val n = ServiceNotice.of("ollama", "-- @connects *\n-- @content ai\n")!!
        assertEquals("ollama uses any website you give it", n.subtitle)
        assertEquals(ServiceNotice.Kind.AI, n.lines.first().kind)
        assertEquals("Answers are written by an AI and can be wrong.", n.lines.first().text)
        assertEquals(
            "What you type into this plugin is sent to the websites you give it, under their terms and privacy policy.",
            n.lines.last().text,
        )
    }

    /** A `@connects` line with no host reaches none: the notice says so, not "the websites you give it". */
    @Test
    fun anEmptyConnectsLineReachesNoWebsite() {
        val n = ServiceNotice.of("x", "-- @connects\nlocal r = http.get('https://a.com')")!!
        assertEquals("x uses no website", n.subtitle)
        assertEquals(listOf(ServiceNotice.LISTS_NONE), n.lines.map { it.text })
        // Words that aren't hosts are none either.
        assertEquals("x uses no website", ServiceNotice.of("x", "-- @connects https://a.com/\n")!!.subtitle)
        // What the answers are still shows.
        assertEquals(
            listOf("Answers are written by an AI and can be wrong.", ServiceNotice.LISTS_NONE),
            ServiceNotice.of("x", "-- @connects\n-- @content ai\n")!!.lines.map { it.text },
        )
        // Its terms are no website's: they are only "Terms", unless a @service names them.
        assertEquals("Terms", ServiceNotice.of("x", "-- @connects\n-- @terms https://a.com/tos\n")!!.termsLabel)
        assertEquals(
            "Acme terms",
            ServiceNotice.of("x", "-- @connects\n-- @service Acme\n-- @terms https://a.com/tos\n")!!.termsLabel,
        )
    }

    @Test
    fun noNoticeWithoutConnects() {
        assertNull(ServiceNotice.of("x", "local r = http.get('https://a.com')"))
        assertFalse(ServiceNotice.due("local r = http.get('https://a.com')", null))
    }

    @Test
    fun dueUntilReadAndAgainWhenTheLinesChange() {
        assertTrue(ServiceNotice.due(urban, null))
        val seen = ServiceNotice.of("urban", urban)!!.fingerprint
        assertFalse(ServiceNotice.due(urban, seen))
        assertFalse(ServiceNotice.due("$urban\n-- a comment", seen))
        assertTrue(ServiceNotice.due(urban.replace("@content people", "@content ai"), seen))
    }
}
