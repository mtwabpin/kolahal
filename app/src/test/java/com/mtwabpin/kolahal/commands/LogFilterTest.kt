// LAST_UPDATED: [2026-12-25 Fri 00:26]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.commands.LogFilter.Kind
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.logEntry
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogFilterTest {
    private fun line(kind: LogKind, source: String? = null, vararg ctx: Pair<String, String>) =
        logEntry(kind, "a line", source, LogContext(ctx.toMap()))

    private val typed = line(LogKind.COMMAND, null, LogContext.COMMAND to "xkcd random")
    private val printed = line(LogKind.OUTPUT, null, LogContext.FROM to "7")
    private val oldOutput = line(LogKind.OUTPUT)
    private val timerComic = line(LogKind.SCRIPT, "xkcd", LogContext.SCRIPT to "xkcd")
    private val askedComic =
        line(LogKind.SCRIPT, "xkcd", LogContext.SCRIPT to "xkcd", LogContext.FROM to "7")
    private val scriptError = line(LogKind.ERROR, "xkcd", LogContext.SCRIPT to "xkcd")
    private val story =
        line(LogKind.SCRIPT, "Hacker News", com.mtwabpin.kolahal.feeds.FeedWorker.CTX_FEED to "3")
    private val message = line(
        LogKind.SCRIPT,
        "WhatsApp",
        com.mtwabpin.kolahal.notifications.KolahalNotificationListener.CTX_KEY to "k"
    )
    private val install = line(LogKind.INFO, "apps")
    private val call = line(LogKind.INFO, "calls")
    private val reminder = line(LogKind.SCRIPT, "remind")

    @Test
    fun eachLineHasItsKinds() {
        assertEquals(setOf(Kind.COMMANDS), LogFilter.kindsOf(typed))
        assertEquals(setOf(Kind.COMMANDS), LogFilter.kindsOf(printed))
        assertEquals(setOf(Kind.COMMANDS), LogFilter.kindsOf(oldOutput))
        assertEquals(setOf(Kind.SCRIPTS), LogFilter.kindsOf(timerComic))
        // What a command's script logged is the script's and the command's.
        assertEquals(setOf(Kind.SCRIPTS, Kind.COMMANDS), LogFilter.kindsOf(askedComic))
        assertEquals(setOf(Kind.SCRIPTS), LogFilter.kindsOf(scriptError))
        assertEquals(setOf(Kind.FEEDS), LogFilter.kindsOf(story))
        assertEquals(setOf(Kind.NOTIFICATIONS), LogFilter.kindsOf(message))
        assertEquals(setOf(Kind.APPS), LogFilter.kindsOf(install))
        assertEquals(setOf(Kind.CALLS), LogFilter.kindsOf(call))
        assertEquals(setOf(Kind.REMINDERS), LogFilter.kindsOf(reminder))
    }

    @Test
    fun aKindsWordIsTheKindAnythingElseAName() {
        assertEquals(LogFilter.OfKind(Kind.FEEDS), LogFilter.parse("@feeds"))
        assertEquals(LogFilter.OfKind(Kind.NOTIFICATIONS), LogFilter.parse("Notifications"))
        assertEquals(LogFilter.Named("Hacker News"), LogFilter.parse(" Hacker News "))
        assertNull(LogFilter.parse("@"))
        assertNull(LogFilter.parse("  "))
    }

    @Test
    fun aNameMatchesAnyCaseWithoutSpaces() {
        assertTrue(LogFilter.Named("hackernews").matches(story))
        assertTrue(LogFilter.Named("HACKER news").matches(story))
        assertFalse(LogFilter.Named("hacker").matches(story))
        // A script's lines, its errors and what it logged for a command alike.
        val xkcd = LogFilter.parse("xkcd")!!
        assertEquals(
            listOf(true, true, true, false),
            listOf(timerComic, askedComic, scriptError, typed).map(xkcd::matches)
        )
        assertTrue(LogFilter.OfKind(Kind.COMMANDS).matches(askedComic))
        assertFalse(LogFilter.OfKind(Kind.COMMANDS).matches(timerComic))
    }

    /** `@starred`: the lines you starred, whatever they are; starring doesn't change what a line is. */
    @Test
    fun starredIsEveryStarredLine() {
        val starred = LogFilter.parse("@starred")!!
        assertEquals(LogFilter.OfKind(Kind.STARRED), starred)
        assertEquals(
            listOf(true, true, false),
            listOf(timerComic.copy(starred = true), typed.copy(starred = true), timerComic).map(
                starred::matches
            )
        )
        assertEquals(setOf(Kind.SCRIPTS), LogFilter.kindsOf(timerComic.copy(starred = true)))
        assertEquals(LogFilter.Named("xkcd"), LogFilter.forLine(timerComic.copy(starred = true)))
        assertEquals(
            listOf("starred"),
            LogFilter.suggestions("@s", emptyList()).map { it.word })
    }

    /** Without Lab's search by day and kind, `links` is a name like another, and no list has it. */
    @Test
    fun withoutLabLinksIsAName() {
        assertEquals(LogFilter.Named("links"), LogFilter.parse("@links"))
        assertEquals(emptyList<LogFilter>(), LogFilter.suggestions("@lin", emptyList()))
        assertEquals(Kind.entries.size - 1, LogFilter.suggestions("@", emptyList()).size)
        withLab(Lab.Feature.LOG_SEARCH) { assertEquals(Kind.entries.size, LogFilter.suggestions("@", emptyList()).size) }
    }

    /** `log only links`, kept over a restart, isn't a source of that name once Lab's switch is off: it goes. A name somebody typed stays one. */
    @Test
    fun aKeptLinksFilterGoesWithItsSwitch() {
        val kept = withLab(Lab.Feature.LOG_SEARCH) {
            LogFilter.OfKind(Kind.LINKS).kept.also { assertEquals(LogFilter.OfKind(Kind.LINKS), LogFilter.restored(it)) }
        }
        assertNull(LogFilter.restored(kept))
        assertEquals("links", LogFilter.Named("links").kept)
        assertEquals(LogFilter.Named("links"), LogFilter.restored("links"))
        for (kind in Kind.entries - Kind.LINKS) assertEquals(kind.word, LogFilter.OfKind(kind).kept)
        for (filter in listOf(LogFilter.OfKind(Kind.FEEDS), LogFilter.OfKind(Kind.SCRIPTS), LogFilter.Named("Hacker News"))) {
            assertEquals(filter, LogFilter.restored(filter.kept))
        }
        assertEquals(LogFilter.OfKind(Kind.SCRIPTS), LogFilter.restored("scripts"))
    }

    /** `@links`: what opens a link, and what has a web address in its text or its body. */
    @Test
    fun linksIsEveryLineWithALink() = withLab(Lab.Feature.LOG_SEARCH) {
        val links = LogFilter.parse("@links")!!
        assertEquals(LogFilter.OfKind(Kind.LINKS), links)
        assertTrue(links.matches(line(LogKind.SCRIPT, "hn", LogContext.URL to "https://example.com")))
        assertTrue(links.matches(logEntry(LogKind.SCRIPT, "see HTTPS://example.com/a")))
        assertTrue(links.matches(line(LogKind.SCRIPT, "s", LogContext.BODY to "more at http://example.com")))
        assertFalse(links.matches(typed))
        assertFalse(links.matches(line(LogKind.SCRIPT, "s", LogContext.ICON to "https://example.com/i.png")))
        assertEquals(setOf(Kind.SCRIPTS), LogFilter.kindsOf(line(LogKind.SCRIPT, "s", LogContext.URL to "https://example.com")))
    }

    /** The plugins' kind is `plugins`; `scripts`, its word before, still gives it, but isn't offered. */
    @Test
    fun pluginsIsTheKindAndScriptsStillGivesIt() {
        assertEquals(LogFilter.OfKind(Kind.SCRIPTS), LogFilter.parse("plugins"))
        assertEquals(LogFilter.OfKind(Kind.SCRIPTS), LogFilter.parse("@scripts"))
        assertEquals("plugins", LogFilter.OfKind(Kind.SCRIPTS).word)
        assertEquals(listOf("plugins"), LogFilter.suggestions("@p", emptyList()).map { it.word })
        assertEquals(emptyList<String>(), LogFilter.suggestions("@sc", emptyList()).map { it.word })
    }

    @Test
    fun longPressOffersTheLinesNameElseItsKind() {
        assertEquals(LogFilter.Named("xkcd"), LogFilter.forLine(askedComic))
        assertEquals(LogFilter.Named("Hacker News"), LogFilter.forLine(story))
        assertEquals(LogFilter.Named("WhatsApp"), LogFilter.forLine(message))
        assertEquals(LogFilter.OfKind(Kind.APPS), LogFilter.forLine(install))
        assertEquals(LogFilter.OfKind(Kind.REMINDERS), LogFilter.forLine(reminder))
        assertEquals(LogFilter.OfKind(Kind.COMMANDS), LogFilter.forLine(typed))
        assertEquals(LogFilter.OfKind(Kind.COMMANDS), LogFilter.forLine(printed))
    }

    /** Turkish's capital İ is an i to [LogFilter.matches], but not to the database: its pattern takes any letter there. */
    @Test
    fun aNameWithATurkishIIsLetThroughByTheDatabase() {
        val filter = LogFilter.forLine(line(LogKind.SCRIPT, "İnternet", LogContext.SCRIPT to "İnternet"))!!
        assertTrue(filter.matches(line(LogKind.SCRIPT, "İnternet")))
        assertEquals("internet", filter.word)
        assertEquals("%_%n%t%e%r%n%e%t%", filter.sql!!.args.first())
    }

    @Test
    fun suggestionsAreKindsThenNames() {
        val names = listOf("releases", "Hacker News", "apps", "xkcd", "Releases")
        assertEquals(
            listOf("reminders", "releases"),
            LogFilter.suggestions("@re", names).map { it.word })
        assertEquals(listOf("hackernews"), LogFilter.suggestions("hack", names).map { it.word })
        val all = LogFilter.suggestions("", names).map { it.word }
        assertEquals((Kind.entries - Kind.LINKS).map { it.word } + listOf("releases", "hackernews", "xkcd"), all)
    }
}
