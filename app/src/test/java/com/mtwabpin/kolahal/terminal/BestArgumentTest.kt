// LAST_UPDATED: [2026-12-09 Wed 11:41]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The one value of a fixed list that what is typed can be: Enter runs it ([BestArgument]). */
class BestArgumentTest {
    private val screens = listOf("notes", "todo", "usage", "feeds", "settings", "scripts", "shaders", "widgets", "setup", "tour")

    @Test
    fun theOneValueThatStartsWithIt() {
        assertEquals("feeds", BestArgument.of("fe", screens))
        assertEquals("feeds", BestArgument.of("FE", screens))
        assertEquals("widgets", BestArgument.of("w", screens))
        assertEquals("rose-pine", BestArgument.of("ro", listOf("rose-pine", "green", "dracula")))
    }

    /** `gui s`: settings, scripts, shaders and setup. The lists aren't ordered by likelihood, so none is picked. */
    @Test
    fun severalPickNothing() {
        assertNull(BestArgument.of("s", screens))
        assertNull(BestArgument.of("t", screens))
        assertNull(BestArgument.of("o", listOf("on", "off")))
    }

    /** A whole value runs as typed, even with longer ones after it (`gruvbox`, `gruvbox-material`). */
    @Test
    fun aWholeValueStays() {
        assertNull(BestArgument.of("feeds", screens))
        assertNull(BestArgument.of("Feeds", screens))
        assertNull(BestArgument.of("gruvbox", listOf("gruvbox", "gruvbox-material", "nord")))
        // Another spelling the command takes as it is.
        assertNull(BestArgument.of("list", listOf("ls", "lib", "list-all"), isWhole = { it == "list" }))
    }

    @Test
    fun nothingTypedOrNothingStartsWithItPicksNothing() {
        assertNull(BestArgument.of("", screens))
        assertNull(BestArgument.of("  ", screens))
        assertNull(BestArgument.of("x", screens))
        assertNull(BestArgument.of("fe", emptyList()))
    }

    /** A number is a value of its own (`volume 5`, `usage 7`), and a flag (`-w`) isn't a value. */
    @Test
    fun numbersAndFlagsAreNeverGuessed() {
        assertNull(BestArgument.of("5", listOf("50", "up")))
        assertNull(BestArgument.of("1", listOf("15s", "30s")))
        assertNull(BestArgument.of("-r", listOf("--reset", "-raw")))
    }

    /** `gui 2` and `gui 2f`: where the values are names, a number starts one (`2fa`), as letters do. */
    @Test
    fun aNumberStartsANameWhereNamesTakeNone() {
        val gui = screens + listOf("totp", "2fa")
        assertEquals("2fa", BestArgument.of("2", gui, numbersStart = true))
        assertEquals("2fa", BestArgument.of("2f", gui, numbersStart = true))
        assertEquals("2fa", BestArgument.of("2f", gui))
        assertEquals("totp", BestArgument.of("tot", gui, numbersStart = true))
        assertNull(BestArgument.of("2", gui))
        assertNull(BestArgument.of("2fa", gui, numbersStart = true))
        assertNull(BestArgument.of("3", gui, numbersStart = true))
    }

    /** `script on we` with weather on already and webhook off: weather counts, so nothing is picked. */
    @Test
    fun onlyAnOfferedValueIsPicked() {
        val all = listOf("weather", "webhook", "news")
        assertNull(BestArgument.of("we", all, offered = listOf("webhook")))
        assertNull(BestArgument.of("ne", all, offered = listOf("webhook")))
        assertEquals("webhook", BestArgument.of("webh", all, offered = listOf("webhook")))
        // `feed re`: `refresh` and `remove` are spellings feed takes, never picked, but they count.
        val feed = listOf("read", "refresh", "remove", "rm")
        assertNull(BestArgument.of("re", feed, offered = listOf("read", "rm")))
        assertEquals("read", BestArgument.of("rea", feed, offered = listOf("read", "rm")))
        assertNull(BestArgument.of("ref", feed, offered = listOf("read", "rm")))
    }

    /** The same value twice, in two cases, is one value. */
    @Test
    fun aValueListedTwiceIsOne() {
        assertEquals("Feeds", BestArgument.of("fe", listOf("Feeds", "feeds")))
    }

    /** `allow notif`: a match by any part of the word, as `allow` offers them. */
    @Test
    fun anotherWayToMatch() {
        val accesses = listOf("send-notifications", "read-notifications", "contacts")
        val parts: (String, String) -> Boolean = { value, typed -> value.split('-').any { it.startsWith(typed, ignoreCase = true) } }
        assertNull(BestArgument.of("notif", accesses, starts = parts))
        assertEquals("read-notifications", BestArgument.of("read", accesses, starts = parts))
        assertEquals("contacts", BestArgument.of("con", accesses, starts = parts))
    }
}
