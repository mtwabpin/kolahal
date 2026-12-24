// LAST_UPDATED: [2026-12-25 Fri 01:30]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.SharedSettings
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.ui.widgets.WidgetWords
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/**
 * What the engines share for `fmt.…`: the color a role names, rows read from a Lua table or a
 * JavaScript array, and times in the words the app's own screens use.
 */
class FmtTest {
    /** Text as Lua's engine gives it to [Fmt]: nothing is an empty cell. */
    private val fmt = Fmt { it?.toString() ?: "" }

    private val roles = "accent, link, info, muted, text, good, warn, bad"

    private fun refused(block: () -> Unit): String? =
        assertThrows(IllegalArgumentException::class.java) { block() }.message

    @Test
    fun aColorIsNamedByItsRole() {
        assertEquals(StyledText.ColorRole.GOOD, Fmt.color("fmt.color", "good"))
        assertEquals(StyledText.ColorRole.WARN, Fmt.color("fmt.color", " Warn "))
        assertEquals(StyledText.tag(StyledText.ColorRole.BAD, "down"), fmt.tag(listOf("bad", "down")))
    }

    /** No such role is an error for the script, the same in each call: it names the call and lists the roles. */
    @Test
    fun anUnknownColorListsTheRoles() {
        assertEquals(
            "fmt.color: no color 'pink'\nColors: $roles",
            refused { Fmt.color("fmt.color", "pink") })
        assertEquals(
            "fmt.tag: no color 'pink'\nColors: $roles",
            refused { fmt.tag(listOf("pink", "text")) })
        assertEquals(
            "fmt.bar: no color 'pink'\nColors: $roles",
            refused { fmt.bar(listOf(0.5, mapOf("color" to "pink"))) })
    }

    /** The error quotes what was passed. `fmt.color` quotes the engine's own word for nothing; the others show it as the script would. */
    @Test
    fun theErrorQuotesWhatWasPassed() {
        assertEquals(
            "fmt.color: no color 'null'\nColors: $roles",
            refused { Fmt.color("fmt.color", null) })
        assertEquals("fmt.tag: no color ''\nColors: $roles", refused { fmt.tag(listOf(null, "text")) })
        assertEquals(
            "fmt.bars: no color '7'\nColors: $roles",
            refused { fmt.bars(listOf(emptyList<Any?>(), mapOf("color" to 7))) })
    }

    /** An empty Lua table has no keys to tell a list from a map: as rows, or as one row, it is an empty list. */
    @Test
    fun anEmptyTableIsNoRows() {
        assertEquals(StyledText.stats(emptyList()), fmt.stats(listOf(emptyMap<String, Any?>())))
        assertEquals(StyledText.stats(emptyList()), fmt.stats(listOf(emptyList<Any?>())))
        assertEquals(
            StyledText.stats(listOf("" to "")),
            fmt.stats(listOf(listOf(emptyMap<String, Any?>())))
        )
        assertEquals(
            StyledText.stats(listOf("3" to "open")),
            fmt.stats(listOf(listOf(listOf(3, "open"))))
        )
    }

    @Test
    fun whatIsNotAListOfRowsIsAnError() {
        val bad = "fmt.stats expects a list of rows, each a list in this order: value, label"
        assertEquals(bad, refused { fmt.stats(listOf(mapOf("a" to 1))) })
        assertEquals(bad, refused { fmt.stats(listOf("text")) })
        assertEquals(bad, refused { fmt.stats(emptyList()) })
        assertEquals(bad, refused { fmt.stats(listOf(listOf(mapOf("a" to 1)))) })
        assertEquals(bad, refused { fmt.stats(listOf(listOf("not a row"))) })
    }

    // ---- times ----------------------------------------------------------------------------------

    private val london: ZoneId = ZoneId.of("Europe/London")

    /** Saturday 12 Dec 2026, 15:00 in London: the moment the time words below are seen from. */
    private val now: ZonedDateTime = ZonedDateTime.of(2026, 12, 12, 15, 0, 0, 0, london)

    /** [Fmt] at [now], with the 24-hour setting on or off. */
    private fun at(clock24: Boolean) =
        Fmt(now = { TimeFormats.Now(now.toInstant().toEpochMilli(), london, Locale.US, clock24) }) {
            it?.toString() ?: ""
        }

    /** [t] in seconds, as a plugin passes a time: a Lua number is a Double. */
    private fun seconds(t: ZonedDateTime): Double = t.toEpochSecond().toDouble()

    @Test
    fun theClockFollowsThe24HourSetting() {
        val evening = seconds(now.withHour(22).withMinute(40))
        val morning = seconds(now.withHour(9).withMinute(5))
        assertEquals("22:40", at(clock24 = true).clock(listOf(evening)))
        assertEquals("09:05", at(clock24 = true).clock(listOf(morning)))
        assertEquals("10:40 PM", at(clock24 = false).clock(listOf(evening)))
        assertEquals("9:05 AM", at(clock24 = false).clock(listOf(morning)))
        // A whole number from JavaScript, and a time with a fraction of a second.
        assertEquals("22:40", at(clock24 = true).clock(listOf(evening.toLong())))
        assertEquals("22:40", at(clock24 = true).clock(listOf(evening + 0.5)))
    }

    /** Near days go by their names, in the phone's zone; others by the day, with the year when it isn't this one. */
    @Test
    fun aDayGoesByItsNameWhenItIsNear() {
        val fmt = at(clock24 = true)
        fun day(t: ZonedDateTime) = fmt.day(listOf(seconds(t)))
        assertEquals("Today", day(now))
        // Half past eleven at night in London is still today there.
        assertEquals("Today", day(now.withHour(23).withMinute(30)))
        assertEquals("Today", day(now.withHour(0)))
        assertEquals("Tomorrow", day(now.plusDays(1).withHour(0)))
        assertEquals("Yesterday", day(now.minusDays(1).withHour(23)))
        assertEquals("Sun 20 Dec", day(now.plusDays(8)))
        assertEquals("Fri 4 Dec", day(now.minusDays(8)))
        assertEquals("Sat 2 Jan 2027", day(now.plusDays(21)))
    }

    /** How long ago, as the Feeds page says it: a time still to come is now. */
    @Test
    fun agoStepsFromMinutesToTheDay() {
        val fmt = at(clock24 = true)
        fun ago(t: ZonedDateTime) = fmt.ago(listOf(seconds(t)))
        assertEquals("now", ago(now))
        assertEquals("now", ago(now.plusMinutes(5)))
        assertEquals("12 min", ago(now.minusMinutes(12)))
        assertEquals("2 h", ago(now.minusMinutes(150)))
        assertEquals("3 d", ago(now.minusDays(3)))
        assertEquals("3 Dec", ago(now.minusDays(9)))
        assertEquals("3 Dec 2025", ago(now.minusYears(1).minusDays(9)))
    }

    @Test
    fun aDurationIsHoursAndMinutes() {
        val fmt = at(clock24 = true)
        assertEquals("4h 12m", fmt.duration(listOf(15_120.0)))
        assertEquals("4h 12m", fmt.duration(listOf(15_120)))
        assertEquals("3h", fmt.duration(listOf(10_800.0)))
        assertEquals("38m", fmt.duration(listOf(2_280.0)))
        assertEquals("0m", fmt.duration(listOf(59.0)))
        assertEquals("0m", fmt.duration(listOf(0.0)))
        assertEquals("26h 5m", fmt.duration(listOf(93_900.0)))
        // A span below 0, such as a time already past: with a minus sign, but never "-0m".
        assertEquals("-38m", fmt.duration(listOf(-2_280.0)))
        assertEquals("0m", fmt.duration(listOf(-30.0)))
    }

    /**
     * The Agenda card heads its days and writes its times as `fmt.day` and `fmt.clock` do, at the
     * same moment and with the same setting ([WidgetWords.agenda]).
     */
    @Test
    fun theWordsAreTheAgendaCards() {
        val events = listOf(
            now.withHour(18).withMinute(30),
            now.plusDays(1).withHour(9).withMinute(0),
            now.plusDays(3).withHour(20).withMinute(15),
        )
        for (clock24 in listOf(true, false)) {
            val spec = WidgetSpec.Agenda(
                WidgetBase(),
                events.mapIndexed { i, t -> WidgetSpec.Event("Event ${i + 1}", t.toEpochSecond()) },
                days = 7,
            )
            val days = WidgetWords.agenda(spec, now.toEpochSecond(), london, clock24, Locale.US)
            val fmt = at(clock24)
            assertEquals(
                days.map { it.label },
                events.map { fmt.day(listOf(seconds(it))) },
            )
            assertEquals(
                days.flatMap { d -> d.lines.map { it.time } },
                events.map { fmt.clock(listOf(seconds(it))) },
            )
        }
    }

    /** What isn't a time in seconds is an error that says so: a time in milliseconds is the likely mistake. */
    @Test
    fun aTimeThatIsNoNumberOfSecondsIsAnError() {
        val fmt = at(clock24 = true)
        assertEquals("fmt.clock: the time must be a number, not 'noon'", refused { fmt.clock(listOf("noon")) })
        assertEquals("fmt.day: the time must be a number, not nothing", refused { fmt.day(emptyList()) })
        assertEquals(
            "fmt.ago: the time must be in seconds, not milliseconds\nDivide Date.now() by 1000",
            refused { fmt.ago(listOf(seconds(now) * 1000)) })
        assertEquals("fmt.duration: the span must be a number, not NaN", refused { fmt.duration(listOf(Double.NaN)) })
        assertEquals(
            "fmt.duration: the span must be in seconds, not milliseconds\nDivide Date.now() by 1000",
            refused { fmt.duration(listOf(Double.POSITIVE_INFINITY)) })
    }

    /**
     * Both engines bind the time words, and see them from the run's moment ([HostApi.now]), which
     * reads the 24-hour setting the :script process is given (a setting not in
     * [SharedSettings.KEYS] would always be off there).
     */
    @Test
    fun bothEnginesBindTheTimeWords() {
        val lua = sourceFile("src/main/java/com/mtwabpin/kolahal/script/LuaEngine.kt").readText()
        val js = sourceFile("src/main/java/com/mtwabpin/kolahal/script/JsEngine.kt").readText()
        assertTrue(lua.contains("Fmt(now = host::now, text = ::cellText)"))
        assertTrue(js.contains("Fmt(now = host::now, text = ::render)"))
        for (name in listOf("clock", "day", "ago", "duration")) {
            assertTrue(name, lua.contains("\"$name\" to { l: Lua -> l.pushValue(fmt.$name(l.args())); 1 },"))
            assertTrue(name, js.contains("function(\"$name\") { args -> fmt.$name(args.toList()) }"))
        }
        assertTrue(Keys.CLOCK_24H in SharedSettings.KEYS)
    }

    /** A gap in a row is a text left out: Lua's `{ "Mon", 8, 14, nil, "warm" }` has no key 4. */
    @Test
    fun aRowOfRangesMayHaveAGap() {
        val all = listOf(listOf("Mon", 8.0, 14.0, null, "warm"))
        val gap = Json.normalizeLua(mapOf(1.0 to mapOf(1.0 to "Mon", 2.0 to 8.0, 3.0 to 14.0, 5.0 to "warm")))
        assertEquals(Fmt(text = { it.toString() }).ranges(listOf(all)), Fmt(text = { it.toString() }).ranges(listOf(gap)))
    }
}
