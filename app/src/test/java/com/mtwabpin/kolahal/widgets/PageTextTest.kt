// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.ui.widgets.WidgetWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/**
 * A plugin's page as one line of the log (`page.log`, [PageText]): the title and subtitle as the
 * line, each card in the log's forms under it, and the buttons that run the plugin as the line's.
 */
class PageTextTest {
    private val london: ZoneId = ZoneId.of("Europe/London")

    /** Saturday 12 Dec 2026, 15:00 in London. */
    private val noon: ZonedDateTime = ZonedDateTime.of(2026, 12, 12, 15, 0, 0, 0, london)

    private fun now(clock24: Boolean = true) =
        TimeFormats.Now(noon.toInstant().toEpochMilli(), london, Locale.US, clock24)

    private fun bold(text: String) = StyledText.wrap(StyledText.Style.BOLD, text)

    private fun page(vararg cards: WidgetSpec, buttons: List<WidgetSpec.Button> = emptyList()) =
        PluginPage(
            title = "Weight",
            subtitle = "The last 8 weeks",
            cards = cards.map { PageCard(it, WidgetSize.S4X2) },
            buttons = buttons,
        )

    /** The body of a page of [cards], one line each. */
    private fun body(vararg cards: WidgetSpec, clock24: Boolean = true): List<String>? =
        PageText.of(page(*cards), now(clock24)).body?.split('\n')

    @Test
    fun aPageIsOneLineWithItsCardsInTheLogsForms() {
        val line = PageText.of(
            page(
                WidgetSpec.Chart(WidgetBase(), listOf(79.2f, 78.4f), summary = "Weight from 79.2 to 78.4 kg"),
                WidgetSpec.Stat(WidgetBase(), "78.4", label = "Newest", unit = "kg", delta = "-0.8 kg", trend = "down"),
                WidgetSpec.Rows(
                    WidgetBase(title = "Entries", badge = "2"),
                    listOf(
                        WidgetSpec.Row("12 Dec", detail = "-0.2 kg", trailing = "78.4 kg"),
                        WidgetSpec.Row("10 Dec", trailing = "78.6 kg"),
                    ),
                ),
                buttons = listOf(
                    WidgetSpec.Button("A year", WidgetTap(args = "year")),
                    WidgetSpec.Button("Site", WidgetTap(url = "https://example.com")),
                ),
            ),
            now(),
        )
        assertEquals("Weight · The last 8 weeks", line.title)
        assertEquals(
            listOf(
                "Weight from 79.2 to 78.4 kg",
                StyledText.stats(listOf("78.4 kg" to "Newest", "↓ -0.8 kg" to "")),
                bold("Entries") + " · 2",
                StyledText.table(
                    listOf(listOf("12 Dec", "-0.2 kg", "78.4 kg"), listOf("10 Dec", "", "78.6 kg")),
                    header = false,
                    align = "llr",
                ),
            ).joinToString("\n"),
            line.body,
        )
        // A link has no place under a line: only the button that runs the plugin goes there.
        assertEquals(listOf("A year"), line.buttons.map { it.label })
    }

    /** Read from what a plugin passes, by the parser page.show uses: the same page, the same line. */
    @Test
    fun thePageIsReadAsPageShowReadsIt() {
        val raw = mapOf(
            "title" to "Habit", "subtitle" to "December",
            "cards" to listOf(
                mapOf("kind" to "stat", "value" to 12, "label" to "Days done", "more" to listOf(mapOf("value" to "31", "label" to "Days"))),
                mapOf("kind" to "list", "items" to listOf(mapOf("title" to "Run", "done" to true), mapOf("title" to "Read", "done" to false))),
            ),
            "buttons" to listOf(mapOf("label" to "November", "args" to "month 2026-11")),
        )
        val line = PageText.of(PageParser.parse(raw, { it }, { it }), now())
        assertEquals("Habit · December", line.title)
        assertEquals(
            listOf(
                StyledText.stats(listOf("12" to "Days done", "31" to "Days")),
                StyledText.table(listOf(listOf("[x] Run"), listOf("[ ] Read")), header = false, align = "l"),
            ).joinToString("\n"),
            line.body,
        )
        assertEquals(listOf("month 2026-11"), line.buttons.map { it.tap.args })
    }

    /** Times are written as the app writes them, at the moment given and with the 24-hour setting. */
    @Test
    fun timesAreTheAppsWords() {
        fun at(day: Int, hour: Int, minute: Int = 0) = noon.withDayOfMonth(day).withHour(hour).withMinute(minute).toEpochSecond()
        assertEquals(
            listOf("Christmas, Fri 25 Dec"),
            body(WidgetSpec.Countdown(WidgetBase(), to = at(25, 0), label = "Christmas")),
        )
        assertEquals(
            listOf("Kick-off, Tomorrow 6:30 PM"),
            body(WidgetSpec.Countdown(WidgetBase(), to = at(13, 18, 30), label = "Kick-off"), clock24 = false),
        )
        assertEquals(
            listOf("Sale, Over"),
            body(WidgetSpec.Countdown(WidgetBase(), to = at(1, 9), label = "Sale", reached = "Over")),
        )
        assertEquals(
            listOf("Sunrise 08:01, sunset 15:51"),
            body(WidgetSpec.Sky(WidgetBase(), rises = at(12, 8, 1), sets = at(12, 15, 51))),
        )
        // 15:00 in London is midnight in Tokyo. A zone the phone doesn't know is left out.
        assertEquals(
            StyledText.table(listOf(listOf("Tokyo", "00:00"), listOf("Home", "15:00")), header = false, align = "lr").split('\n'),
            body(
                WidgetSpec.Clock(
                    WidgetBase(),
                    listOf(WidgetSpec.Zone("Asia/Tokyo"), WidgetSpec.Zone("Europe/London", "Home"), WidgetSpec.Zone("Mars/Base")),
                )
            ),
        )
    }

    /** An agenda: the events still to come, by day, each day's name over its times and titles. */
    @Test
    fun anAgendaIsItsDaysAndTheirEvents() {
        fun at(day: Int, hour: Int, minute: Int = 0) = noon.withDayOfMonth(day).withHour(hour).withMinute(minute).toEpochSecond()
        val agenda = WidgetSpec.Agenda(
            WidgetBase(),
            listOf(
                WidgetSpec.Event("Gym", at(12, 18, 30), where = "Park Road"),
                // Over at 14:00: left out.
                WidgetSpec.Event("Lunch", at(12, 12), ends = at(12, 14)),
                WidgetSpec.Event("Holiday", at(13, 0), ends = at(14, 0), allDay = true),
                // Past the agenda's 3 days.
                WidgetSpec.Event("Dentist", at(20, 9)),
            ),
        )
        assertEquals(
            listOf(
                "Today",
                StyledText.table(listOf(listOf("18:30", "Gym", "Park Road")), header = false),
                "Tomorrow",
                StyledText.table(listOf(listOf("all day", "Holiday")), header = false),
            ),
            body(agenda),
        )
        assertEquals(listOf("Nothing today"), body(WidgetSpec.Agenda(WidgetBase(), emptyList(), empty = "Nothing today")))
        assertEquals(listOf(CardWords.NO_EVENTS), body(WidgetSpec.Agenda(WidgetBase(), emptyList())))
    }

    /** An event that goes on says "now", as its card does: one from yesterday evening isn't at 22:00 today. */
    @Test
    fun anEventThatGoesOnIsNow() {
        val night = WidgetSpec.Event("Night shift", noon.minusDays(1).withHour(22).toEpochSecond(), ends = noon.withHour(18).toEpochSecond())
        val walk = WidgetSpec.Event("Walk", noon.withHour(14).toEpochSecond(), ends = noon.withHour(16).toEpochSecond())
        val agenda = WidgetSpec.Agenda(WidgetBase(), listOf(night, walk))
        assertEquals(
            listOf("Today") + StyledText.table(listOf(listOf("now", "Night shift"), listOf("now", "Walk")), header = false).split('\n'),
            body(agenda),
        )
        val card = WidgetWords.agenda(agenda, noon.toEpochSecond(), london, clock24 = true, locale = Locale.US)
        assertEquals(listOf("now", "now"), card.single().lines.map { it.time })
    }

    /** An agenda's line heads its days as its card does: a day in the next year with its year, as `fmt.day` writes it. */
    @Test
    fun anAgendaHeadsItsDaysAsItsCardDoes() {
        val eve = ZonedDateTime.of(2026, 12, 30, 12, 0, 0, 0, london)
        val party = WidgetSpec.Event("Party", ZonedDateTime.of(2027, 1, 2, 20, 0, 0, 0, london).toEpochSecond())
        val agenda = WidgetSpec.Agenda(WidgetBase(), listOf(party), days = 7)
        val line = PageText.of(page(agenda), TimeFormats.Now(eve.toInstant().toEpochMilli(), london, Locale.US, true)).body?.split('\n')
        val card = WidgetWords.agenda(agenda, eve.toEpochSecond(), london, clock24 = true, locale = Locale.US)
        assertEquals(listOf("Sat 2 Jan 2027"), card.map { it.label })
        assertEquals(LocalDate.of(2027, 1, 2), card.single().date)
        assertEquals("Sat 2 Jan 2027", line?.first())
    }

    /** A versus card with clocks and no score, a game of chess: each side's clock is on the line. */
    @Test
    fun aSidesClockIsWritten() {
        assertEquals(
            listOf("Ana v Ben") +
                StyledText.table(listOf(listOf("Ana", "4:12", ""), listOf("Ben", "1:04:12", "")), header = false, align = "lrl").split('\n'),
            body(WidgetSpec.Versus(WidgetBase(), listOf(WidgetSpec.Side("Ana", clock = 252), WidgetSpec.Side("Ben", clock = 3852)))),
        )
    }

    @Test
    fun anEmptyListSaysSo() {
        assertEquals(
            listOf(bold("Entries"), "No entries yet"),
            body(WidgetSpec.Rows(WidgetBase(title = "Entries"), emptyList(), empty = "No entries yet")),
        )
        assertEquals(listOf(CardWords.NOTHING), body(WidgetSpec.Rows(WidgetBase(), emptyList())))
        // The words are the cards' own.
        assertEquals(WidgetWords.NOTHING, CardWords.NOTHING)
        assertEquals(WidgetWords.NO_EVENTS, CardWords.NO_EVENTS)
    }

    /** A stat's change has the arrow its card draws: a flat one too. */
    @Test
    fun aFlatChangeHasTheCardsArrow() {
        val flat = WidgetSpec.Stat(WidgetBase(), "78.4", label = "Newest", unit = "kg", delta = "0 kg", trend = "flat")
        assertEquals(StyledText.stats(listOf("78.4 kg" to "Newest", "→ 0 kg" to "")), body(flat)?.joinToString("\n"))
    }

    /**
     * A card of buttons has nothing to write, and is left out with its title. Two untitled lists
     * would join into one table: an empty line keeps them apart.
     */
    @Test
    fun aCardWithNothingToWriteIsLeftOut() {
        val buttons = WidgetSpec.Buttons(WidgetBase(title = "Controls"), listOf(WidgetSpec.Button("Start", WidgetTap(args = "start"))))
        assertNull(PageText.of(page(buttons), now()).body)
        fun list(title: String) = WidgetSpec.Rows(WidgetBase(), listOf(WidgetSpec.Row(title)))
        assertEquals(
            listOf(
                StyledText.table(listOf(listOf("Run")), header = false, align = "l"),
                "",
                StyledText.table(listOf(listOf("Read")), header = false, align = "l"),
            ),
            body(list("Run"), buttons, list("Read")),
        )
    }

    @Test
    fun progressIsABarEach() {
        val p = WidgetSpec.Progress(
            WidgetBase(color = StyledText.ColorRole.GOOD),
            value = 0f,
            items = listOf(
                WidgetSpec.Bar("Water", 3f, 8f, null, null, unit = "of 8 glasses"),
                WidgetSpec.Bar("Steps", 6000f, 8000f, "6,000", StyledText.ColorRole.WARN),
            ),
        )
        assertEquals(
            listOf(
                StyledText.meter(0.0, 0.375, StyledText.ColorRole.GOOD, label = "Water", end = "3 of 8 glasses"),
                StyledText.meter(0.0, 0.75, StyledText.ColorRole.WARN, label = "Steps", end = "6,000"),
            ),
            body(p),
        )
        assertEquals(
            listOf(StyledText.meter(0.0, 0.25, null, label = "Battery", end = "25%")),
            body(WidgetSpec.Progress(WidgetBase(), value = 0.25f, label = "Battery")),
        )
        assertEquals(
            listOf("Shipped, 3 of 4"),
            body(WidgetSpec.Progress(WidgetBase(), value = 0f, stages = listOf("Ordered", "Packed", "Shipped", "Delivered"), stage = 3)),
        )
    }

    /** A table card is written as the log's table of the same rows. */
    @Test
    fun aTableIsTheLogsTable() {
        val rows = listOf(listOf("Habit", "Streak"), listOf("Floss", "4 days"), listOf("Read", "1 day"))
        assertEquals(
            StyledText.table(rows, header = true, align = "lr").split('\n'),
            body(WidgetSpec.Table(WidgetBase(), rows, header = true, align = "lr")),
        )
    }

    /** Each of the kinds that came with 1.12.0 has its words in the log's forms. */
    @Test
    fun theOtherKindsHaveTheirWords() {
        val base = WidgetBase()
        assertEquals(
            StyledText.table(listOf(listOf("Steps", "↑ 6,240"), listOf("Water", "2 l")), header = false, align = "lr").split('\n'),
            body(WidgetSpec.Tiles(base, listOf(WidgetSpec.Tile("Steps", "6,240", trend = "up"), WidgetSpec.Tile("Water", "2", "l")))),
        )
        // A part no column has makes no column of the table.
        assertEquals(
            StyledText.table(listOf(listOf("14:00", "21°"), listOf("15:00", "")), header = false).split('\n'),
            body(WidgetSpec.Columns(base, listOf(WidgetSpec.Moment("14:00", value = "21°"), WidgetSpec.Moment("15:00", level = 0.5f)))),
        )
        assertEquals(listOf("Library card", "KOLAHAL-1"), body(WidgetSpec.Code(base, "KOLAHAL-1", "code128", "Library card")))
        assertEquals(listOf("$ make", "  done"), body(WidgetSpec.Terminal(base, listOf("$ make", "  done"))))
        val tap = WidgetTap(args = "a")
        assertEquals(
            listOf("Car, 24 min", "Bike, selected"),
            body(WidgetSpec.Choice(base, listOf(WidgetSpec.Option("Car", tap, value = "24 min"), WidgetSpec.Option("Bike", tap)), selected = 2)),
        )
        assertEquals(
            listOf(StyledText.stats(listOf("1.5 of 3 l" to "Water"))),
            body(WidgetSpec.Counter(base, 1.5, goal = 3.0, unit = "l", label = "Water")),
        )
        assertEquals(
            listOf(StyledText.stats(listOf("€ 460 left" to "December"))) +
                    StyledText.table(listOf(listOf("Rent", "€ 800"), listOf("Food", "20%")), header = false, align = "lr").split('\n'),
            body(WidgetSpec.Share(base, listOf(WidgetSpec.Part("Rent", 800f, "€ 800"), WidgetSpec.Part("Food", 200f)), "€ 460", "left", "December")),
        )
        assertEquals(
            listOf("Which way?", "Left · A hint · The back"),
            body(WidgetSpec.Deck(base, listOf(WidgetSpec.DeckCard("Which way?"), WidgetSpec.DeckCard("Left", "A hint", "The back")))),
        )
        assertEquals(listOf("Fe", "Iron"), body(WidgetSpec.Shader(base, "shells", "Iron's shells", value = "Fe", label = "Iron")))
        assertEquals(listOf("Iron's shells"), body(WidgetSpec.Shader(base, "shells", "Iron's shells")))
        assertEquals(listOf("A question"), body(WidgetSpec.Web(base, "A question", html = "<p>Why?</p>")))
    }

    /** Each section is a line with its count, over a table of its items. More items than a table has rows are all there. */
    @Test
    fun aContentsCardIsATableForEachSection() {
        fun bold(s: String) = StyledText.wrap(StyledText.Style.BOLD, s)
        fun table(vararg rows: List<String>, align: String) = StyledText.table(rows.toList(), header = false, align = align).split('\n')
        val course = WidgetSpec.Contents(
            WidgetBase(),
            listOf(
                WidgetSpec.Section(
                    "Molecules", "3 lessons",
                    items = listOf(
                        WidgetSpec.SectionItem("Atoms", "Their parts", done = 1f),
                        WidgetSpec.SectionItem("Shells", done = 0.4f, now = true),
                        WidgetSpec.SectionItem("Ions"),
                    ),
                ),
                WidgetSpec.Section("Reactions", items = listOf(WidgetSpec.SectionItem("Rust"))),
            ),
        )
        assertEquals(
            listOf("${bold("Molecules")} · 3 lessons · 1 of 3") +
                    table(listOf("[x] Atoms", "Their parts", ""), listOf("[ ] Shells", "", "40%, now"), listOf("[ ] Ions", "", ""), align = "llr") +
                    "${bold("Reactions")} · 0 of 1" + table(listOf("[ ] Rust"), align = "l"),
            body(course),
        )
        // Without `done` there is nothing to count or tick.
        val recipes = WidgetSpec.Contents(WidgetBase(), listOf(WidgetSpec.Section("Soups", items = List(60) { WidgetSpec.SectionItem("Soup ${it + 1}") })))
        val lines = body(recipes)!!
        assertEquals(bold("Soups"), lines.first())
        assertEquals(61, lines.size)
        assertTrue(lines.last().endsWith("Soup 60"))
    }

    @Test
    fun aTripHasItsStopsWithTheirTimes() {
        val leaves = noon.toEpochSecond()
        assertEquals(
            listOf("Lisbon 15:00 to HND 17:30", "On time, 2h 30m") +
                    StyledText.table(listOf(listOf("Gate", "B22")), header = false, align = "lr").split('\n'),
            body(
                WidgetSpec.Trip(
                    WidgetBase(), WidgetSpec.Stop("Lisbon", "LIS", leaves), WidgetSpec.Stop(code = "HND", at = leaves + 9_000),
                    left = "2h 30m", status = "On time", facts = listOf(WidgetSpec.Fact("Gate", "B22")),
                )
            ),
        )
    }

    /** A countdown that counts up says the time that has passed, as its card does. */
    @Test
    fun aCountUpSaysTheTimePassed() {
        val now = noon.toEpochSecond()
        assertEquals(
            listOf("Without sugar, 12 days"),
            body(WidgetSpec.Countdown(WidgetBase(), to = now - 12 * 86_400 - 60, label = "Without sugar", up = true)),
        )
        assertEquals(listOf("1:24:07"), body(WidgetSpec.Countdown(WidgetBase(), to = now - 5_047, style = "clock", up = true)))
    }
}
