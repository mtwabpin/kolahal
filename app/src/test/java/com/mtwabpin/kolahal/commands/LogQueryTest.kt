// LAST_UPDATED: [2026-12-24 Thu 12:14]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.commands.LogFilter.Kind
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.logEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** What a log search's words mean ([LogQuery]), on a Wednesday. */
class LogQueryTest {
    @get:Rule
    val lab = LabOn(Lab.Feature.LOG_SEARCH)

    private val today = LocalDate.of(2026, 12, 23)
    private val zone = ZoneId.of("Europe/Berlin")
    private val names = setOf("xkcd", "hackernews", "sun")

    private fun parse(text: String) = LogQuery.parse(LogQuery.wordsOf(text)!!, today, zone) { names }
    private fun on(day: LocalDate) = LogFilter.OnDay(day, zone)
    private fun kind(kind: Kind) = LogFilter.OfKind(kind)
    private fun day(name: String) = LogQuery.day(name, today)?.toString()
    private fun toggled(text: String, word: String) = LogQuery.toggled(text, word) { LogQuery.filterOf(it, today, zone) { names } }

    /** Without Lab's search by day and kind every `@` word is a source, and stars are one of them, as they were. */
    @Test
    fun withoutLabAtWordsAreSources() {
        Lab.now = emptySet()
        assertEquals(
            LogQuery(listOf("low"), listOf(LogFilter.Named("yesterday"), kind(Kind.STARRED), LogFilter.Named("links"))),
            parse("/@yesterday low @starred @links @"),
        )
        assertEquals("(starred = 1)", parse("/@starred").sql!!.where.removeSurrounding("(", ")").removeSurrounding("(", ")"))
        assertTrue(parse("/@").isEmpty)
    }

    @Test
    fun daysAreReadFromTheirNames() {
        assertEquals("2026-12-23", day("today"))
        assertEquals("2026-12-22", day("Yesterday"))
        // The last one that has been, and today is one.
        assertEquals("2026-12-18", day("fri"))
        assertEquals("2026-12-18", day("friday"))
        assertEquals("2026-12-23", day("wed"))
        assertEquals("2026-12-17", day("thu"))
        assertEquals("2026-12-22", day("tues"))
    }

    @Test
    fun aDateWithoutAYearIsTheLastOneThatHasBeen() {
        assertEquals("2026-12-12", day("12dec"))
        assertEquals("2026-12-12", day("12December"))
        assertEquals("2026-12-23", day("23dec"))
        assertEquals("2025-12-24", day("24dec"))
        assertEquals("2026-01-01", day("1jan"))
        assertEquals("2026-09-05", day("05sept"))
        assertEquals("2024-02-29", day("29feb"))
        assertEquals("2026-12-12", day("2026-12-12"))
        assertEquals("2024-02-29", day("2024-02-29"))
    }

    @Test
    fun whatIsNoDayIsNone() {
        for (name in listOf("", "fr", "frio", "12", "dec", "0dec", "31feb", "32dec", "12xyz", "12de", "2026-13-01", "2026-02-30", "2026-12-1"))
            assertNull(name, day(name))
    }

    @Test
    fun atWordsNarrowAndTheRestIsText() {
        assertEquals(
            LogQuery(
                words = listOf("parcel"),
                sources = listOf(LogFilter.Named("hackernews"), kind(Kind.FEEDS)),
                days = listOf(on(today.minusDays(1))),
                marks = listOf(kind(Kind.LINKS), kind(Kind.STARRED)),
            ),
            parse("/parcel @hackernews @links @yesterday @feeds @starred"),
        )
        assertEquals(LogQuery(), parse("/"))
        assertTrue(parse("/@").isEmpty)
        assertNull(LogQuery.wordsOf("parcel"))
    }

    /** An `@` word the log and the calendar don't know is text: an address, a handle. */
    @Test
    fun anUnknownAtWordIsText() {
        assertEquals(LogQuery(words = listOf("@nobody", "@31feb", "@!")), parse("/@nobody @31feb @!"))
        assertFalse(parse("/@nobody").narrowed)
    }

    /** A plugin named sun keeps `@sun`; the day has its whole name. Without the plugin, `@sun` is the day. */
    @Test
    fun aNameInTheLogComesBeforeADayOfTheWeek() {
        assertEquals(listOf(LogFilter.Named("sun")), parse("/@sun").sources)
        val sunday = listOf(on(LocalDate.of(2026, 12, 20)))
        assertEquals(sunday, parse("/@sunday").days)
        assertEquals(sunday, LogQuery.parse(listOf("@sun"), today, zone) { emptySet() }.days)
        // The near days are always days: their chips say so.
        assertEquals(listOf(on(today)), LogQuery.parse(listOf("@today"), today, zone) { setOf("today") }.days)
    }

    @Test
    fun theLogsNamesAreReadOnlyWhenAWordMayBeOne() {
        LogQuery.parse(listOf("parcel", "@yesterday", "@links", "@"), today, zone) { throw AssertionError("not needed") }
    }

    /** The phone's day, from midnight to midnight there; the clock change makes it an hour longer. */
    @Test
    fun aDayIsThePhonesDay() {
        fun at(time: String) = logEntry(LogKind.OUTPUT, ts = LocalDateTime.parse(time).atZone(zone).toInstant().toEpochMilli())
        val filter = on(LocalDate.of(2026, 12, 22))
        assertEquals(
            listOf(false, true, true, false),
            listOf("2026-12-21T23:59:59", "2026-12-22T00:00:00", "2026-12-22T23:59:59", "2026-12-23T00:00:00").map { filter.matches(at(it)) },
        )
        val longer = on(LocalDate.of(2026, 10, 25))
        assertEquals(25 * 3_600_000L, longer.end - longer.start)
        assertEquals(LogFilter.Sql("(ts >= ? AND ts < ?)", listOf("${longer.start}", "${longer.end}")), longer.sql)
    }

    /** Sources and days: any of each. Links and stars: both, and all of it together. */
    @Test
    fun eachKindOfWordNarrowsFurther() {
        fun line(source: String, days: Long, url: Boolean, starred: Boolean = false) = logEntry(
            LogKind.SCRIPT, "a line", source,
            if (url) LogContext.of(LogContext.URL to "https://example.com") else LogContext.EMPTY,
            ts = today.minusDays(days).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
        ).copy(starred = starred)

        val query = parse("/@xkcd @hackernews @links @today @yesterday")
        assertTrue(query.matches(line("xkcd", 0, url = true)))
        assertTrue(query.matches(line("Hacker News", 1, url = true)))
        assertFalse("another day", query.matches(line("xkcd", 2, url = true)))
        assertFalse("no link", query.matches(line("xkcd", 0, url = false)))
        assertFalse("another source", query.matches(line("weather", 0, url = true)))
        val both = parse("/@links @starred")
        assertTrue(both.matches(line("xkcd", 0, url = true, starred = true)))
        assertFalse(both.matches(line("xkcd", 0, url = true)))
        assertFalse(both.matches(line("xkcd", 0, url = false, starred = true)))
    }

    @Test
    fun theDatabaseGetsTheDaysAndTheRest() {
        assertNull(parse("/parcel").sql)
        // Most lines are commands': only the day narrows.
        assertEquals(parse("/@today").sql, parse("/@commands @today").sql)
        assertEquals(listOf("${on(today).start}", "${on(today).end}"), parse("/@today").sql!!.args)
        val two = parse("/@today @fri @starred").sql!!
        val friday = on(LocalDate.of(2026, 12, 18))
        val now = on(today)
        // Bound by one span first, which the index of times finds.
        assertTrue(two.where, two.where.startsWith("(ts >= ? AND ts < ? AND ("))
        assertTrue(two.where, two.where.endsWith(" AND (starred = 1)"))
        assertEquals(
            listOf(friday.start, now.end, now.start, now.end, friday.start, friday.end).map { "$it" },
            two.args,
        )
        assertEquals(two.args.size, two.where.count { it == '?' })
    }

    @Test
    fun aChipAddsItsWordAndTakesItAway() {
        assertEquals("/@yesterday ", toggled("/", "yesterday"))
        assertEquals("/parcel @yesterday ", toggled("/parcel", "yesterday"))
        assertEquals("/parcel @today @yesterday ", toggled("/parcel @today ", "yesterday"))
        assertEquals("/parcel ", toggled("/parcel @yesterday ", "yesterday"))
        assertEquals("/", toggled("/@Yesterday", "yesterday"))
        assertEquals("/parcel post ", toggled("/parcel @yesterday post", "yesterday"))
        // Another way to say the same day, or the same kind.
        assertEquals("/parcel ", toggled("/parcel @2026-12-22 @yesterday @tue", "yesterday"))
        assertEquals("/", toggled("/@scripts", "plugins"))
        assertEquals("todo milk", toggled("todo milk", "yesterday"))
    }

    /** `/@ye` and a tap on Yesterday: the half typed word becomes the chip's, one that is something else stays. */
    @Test
    fun aHalfTypedWordMakesWayForTheChip() {
        assertEquals("/parcel @yesterday ", toggled("/parcel @ye", "yesterday"))
        assertEquals("/@links ", toggled("/@", "links"))
        assertEquals("/@ye @links ", toggled("/@ye", "links"))
        assertEquals("/@ye @yesterday ", toggled("/@ye ", "yesterday"))
        assertEquals("/@xkcd @links ", toggled("/@xkcd", "links"))
    }

    @Test
    fun theDaysAreSuggestedOnceALetterIsTyped() {
        assertEquals(emptyList<String>(), LogQuery.dayWords("@"))
        assertEquals(listOf("yesterday"), LogQuery.dayWords("@Y"))
        assertEquals(listOf("today", "tuesday", "thursday"), LogQuery.dayWords("@t"))
        assertEquals(listOf("friday"), LogQuery.dayWords("@fri"))
    }

    @Test
    fun theChipsAreTheNearDaysAndEveryKind() {
        assertEquals(listOf("Today", "Yesterday", "Links", "Starred"), LogQuery.CHIPS.take(4).map { it.label })
        assertEquals(Kind.entries.map { it.word }.toSet(), LogQuery.CHIPS.drop(2).map { it.word }.toSet())
        assertEquals(LogQuery.CHIPS.size, LogQuery.CHIPS.distinctBy { it.word }.size)
    }
}
