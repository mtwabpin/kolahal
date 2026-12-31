// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/**
 * A [PluginPage] as one line of the log (`page.log`), so that a plugin describes a view once: for
 * its page, and for a typed command, where no page opens. It reads the page as the parser left it
 * ([PageParser]). Pure, so JVM tests cover it.
 * - The line's title is the page's title, and its subtitle after a dot: "Weight · The last 8 weeks".
 * - The body has each card in turn, in the log's own forms. A card's title is a bold line, with
 *   its badge after a dot; then come what the card holds, its note and its footer:
 *   - stat: its value, its change and its smaller values as big numbers (`fmt.stats`), and its
 *     progress as a bar;
 *   - text: the text and its caption;
 *   - list: its lead as big numbers, and its rows as a table of title, detail and trailing
 *     (`fmt.table`), a row's checkbox as `[x]` or `[ ]`; with no rows, its empty text and its
 *     `emptyDetail` under it;
 *   - progress: a bar each, with its label and text; with stages, the stage it is at;
 *   - chart: its summary, else its value and label;
 *   - countdown, clock, agenda and sky: their times as the app writes them at [TimeFormats.Now]; a
 *     countdown that counts up: the time that has passed;
 *   - switches: each one on or off; a picture: what it shows (`alt`) and its caption; versus: the
 *     sides and the score, each side's own figures, and its last line;
 *   - table: its rows (`fmt.table`); tiles and columns: a table with a row for each;
 *   - code: its label and the text it holds; terminal: its lines;
 *   - choice: each option, the chosen one marked; counter: its number and its goal;
 *   - share: what it says of the whole, and its parts with their values;
 *   - trip: its stops with their times, its status and what is left, and its facts;
 *   - deck: every card, its text and its back;
 *   - contents: each section's name with its detail and how many of its items are done, over a table of its items: one
 *     that is done as `[x]`, how much of one is done as a percent, and "now" where the user is.
 *   - buttons: nothing, as a line's text has nothing to tap. Nor does a kind this file doesn't name.
 * - The words a card and this line both write come from one place ([CardWords]): an empty list's
 *   and an empty agenda's, a value with its unit, a change's arrow, and an agenda's days and times.
 * - A card that has nothing to write is left out, its title too.
 * - The page's buttons that run the plugin (with `args`) become the line's buttons ([Line.buttons]).
 *   One that opens a link has no place under a line.
 */
object PageText {
    /** The line: its [title], the [body] under it (null for none), and the page's [buttons] that run the plugin. */
    data class Line(val title: String, val body: String?, val buttons: List<WidgetSpec.Button>)

    /** [page] as a line of the log, with its times as they are at [now]. */
    fun of(page: PluginPage, now: TimeFormats.Now): Line {
        val body = ArrayList<String>()
        for (pageCard in page.cards) {
            val lines = card(pageCard.spec, now)
            if (lines.isEmpty()) continue
            // Two tables, or two runs of bars, on lines that follow each other would join into one: a
            // card with no title, which starts with one right after another card ends with one, is
            // kept apart by an empty line.
            if (body.isNotEmpty() && joins(body.last(), lines.first())) body += ""
            body += lines
        }
        return Line(
            title = listOfNotNull(page.title, page.subtitle).joinToString(" · "),
            body = body.joinToString("\n").takeIf { it.isNotEmpty() },
            buttons = page.buttons.filter { it.tap.args != null },
        )
    }

    /** One card: its title line, what it holds, its note and its footer. Empty when it holds nothing to write. */
    internal fun card(spec: WidgetSpec, now: TimeFormats.Now): List<String> {
        val content = content(spec, now) + listOfNotNull(spec.base.note, spec.base.footer)
        if (content.isEmpty()) return emptyList()
        val heading = spec.base.title?.let { title ->
            StyledText.wrap(StyledText.Style.BOLD, title) + (spec.cardBadge?.let { " · $it" } ?: "")
        }
        return listOfNotNull(heading) + content
    }

    /** What [spec] holds, in the log's forms. */
    private fun content(spec: WidgetSpec, now: TimeFormats.Now): List<String> = when (spec) {
        is WidgetSpec.Stat -> stat(spec)
        is WidgetSpec.Text -> listOfNotNull(spec.text, spec.caption)
        is WidgetSpec.Rows -> rows(spec)
        is WidgetSpec.Progress -> progress(spec)
        is WidgetSpec.Chart -> listOfNotNull(
            spec.summary ?: listOfNotNull(spec.value, spec.label).joinToString(" ").takeIf { it.isNotEmpty() }
        )
        is WidgetSpec.Countdown -> listOf(countdown(spec, now))
        is WidgetSpec.Toggles -> spec.items.map { listOfNotNull(it.label, it.value, if (it.on) "on" else "off").joinToString(", ") }
        is WidgetSpec.Clock -> clocks(spec, now)
        is WidgetSpec.Agenda -> agenda(spec, now)
        is WidgetSpec.Image -> listOfNotNull(spec.alt, spec.caption)
        is WidgetSpec.Versus -> versus(spec)
        is WidgetSpec.Sky -> listOf(sky(spec, now))
        is WidgetSpec.Table -> table(spec.rows, spec.header, spec.align.orEmpty())
        is WidgetSpec.Tiles -> table(
            spec.items.map { listOf(it.label, listOfNotNull(CardWords.arrow(it.trend), CardWords.joined(it.value, it.unit)).joinToString(" ")) },
            align = "lr",
        )
        is WidgetSpec.Columns -> columns(spec)
        is WidgetSpec.Code -> listOfNotNull(spec.label, spec.value)
        is WidgetSpec.Terminal -> spec.lines
        is WidgetSpec.Choice -> spec.items.mapIndexed { i, o ->
            listOfNotNull(o.label, o.value, "selected".takeIf { spec.selected == i + 1 }).joinToString(", ")
        }
        is WidgetSpec.Counter -> listOf(
            StyledText.stats(
                listOf(
                    CardWords.joined(
                        listOfNotNull(spec.value, spec.goal).joinToString(" of ") { StyledText.number(it) },
                        spec.unit,
                    ) to spec.label.orEmpty()
                )
            )
        )
        is WidgetSpec.Share -> share(spec)
        is WidgetSpec.Trip -> trip(spec, now)
        is WidgetSpec.Shader -> listOfNotNull(spec.value, spec.label, spec.caption).ifEmpty { listOf(spec.alt) }
        is WidgetSpec.Web -> listOf(spec.alt)
        is WidgetSpec.Contents -> contents(spec)
        is WidgetSpec.Deck -> spec.items.map { listOfNotNull(it.title, it.text, it.back).joinToString(" · ") }
        // Buttons are for a tap: the page's own buttons go under the line. A media card is Kolahal's only.
        is WidgetSpec.Buttons, is WidgetSpec.Media -> emptyList()
    }

    /** [rows] as a table of the log, or nothing when there are none. */
    private fun table(rows: List<List<String>>, header: Boolean = false, align: String = ""): List<String> =
        listOfNotNull(StyledText.table(rows, header, align).takeIf { it.isNotEmpty() })

    /** A row for each column: what names it, its value and its detail, where any column has one. */
    private fun columns(c: WidgetSpec.Columns): List<String> {
        val values = c.items.any { it.value != null }
        val details = c.items.any { it.detail != null }
        return table(
            c.items.map { m ->
                listOfNotNull(m.top, if (values) m.value.orEmpty() else null, if (details) m.detail.orEmpty() else null)
            }
        )
    }

    /** Each section's line, "Molecules · 6 lessons · 3 of 6", and its items as a table. A longer section is several tables, which join. */
    private fun contents(c: WidgetSpec.Contents): List<String> {
        val marked = ContentsWords.hasDone(c)
        return c.sections.flatMap { s ->
            val heading = listOfNotNull(
                StyledText.wrap(StyledText.Style.BOLD, s.title), s.detail, if (marked) ContentsWords.count(s) else null,
            ).joinToString(" · ")
            val detail = s.items.any { it.detail != null }
            val ends = s.items.map { i -> listOfNotNull(ContentsWords.percent(i.done), "now".takeIf { i.now }).joinToString(", ") }
            val trailing = ends.any { it.isNotEmpty() }
            val rows = s.items.mapIndexed { n, i ->
                val mark = if (!marked) "" else if (ContentsWords.isDone(i)) "[x] " else "[ ] "
                listOfNotNull(mark + i.title, if (detail) i.detail.orEmpty() else null, if (trailing) ends[n] else null)
            }
            val align = "l" + (if (detail) "l" else "") + (if (trailing) "r" else "")
            listOf(heading) + rows.chunked(StyledText.TABLE_ROWS).flatMap { table(it, align = align) }
        }
    }

    /** The share's value with its label as a big number, and its parts in a table: "Rent  € 800". */
    private fun share(s: WidgetSpec.Share): List<String> {
        val sum = s.items.map { it.value }.sum()
        val value = s.value?.let { StyledText.stats(listOf(CardWords.joined(it, s.unit) to s.label.orEmpty())) } ?: s.label
        return listOfNotNull(value) + table(s.items.map { listOf(it.label, CardWords.partText(it, sum).orEmpty()) }, align = "lr")
    }

    /** "Lisbon 14:05 to Porto 17:10", its status and what is left on a line, how far along it is as a bar, and its facts. */
    private fun trip(t: WidgetSpec.Trip, now: TimeFormats.Now): List<String> {
        fun stop(s: WidgetSpec.Stop) = listOfNotNull(s.name ?: s.code, s.at?.let { at(it, now.zone).format(clock(now)) }).joinToString(" ")
        return listOf("${stop(t.from)} to ${stop(t.to)}") +
                listOfNotNull(
                    listOfNotNull(t.status, t.left).joinToString(", ").takeIf { it.isNotEmpty() },
                    t.progress?.let { StyledText.bar(it.toDouble(), color = t.base.color) },
                ) +
                table(t.facts.map { listOf(it.label, it.value) }, align = "lr")
    }

    private fun stat(s: WidgetSpec.Stat): List<String> {
        val value = CardWords.joined(s.value, s.unit) + (s.target?.let { " of $it" } ?: "")
        val change = s.delta?.let { delta -> listOfNotNull(CardWords.arrow(s.trend), delta).joinToString(" ") }
        val numbers = listOf(value to s.label.orEmpty()) +
                listOfNotNull(change?.let { it to "" }) +
                s.more.map { it.value to it.label.orEmpty() }
        return listOfNotNull(
            StyledText.stats(numbers),
            s.progress?.let { StyledText.bar(it.toDouble(), color = s.base.color) },
        )
    }

    private fun rows(r: WidgetSpec.Rows): List<String> {
        val lead = r.lead?.let { StyledText.stats(listOf(CardWords.joined(it.value, it.unit) to it.label.orEmpty())) }
        // With no rows, its words and the smaller line under them ("Next: Sat 14:00").
        if (r.items.isEmpty()) return if (lead != null) listOf(lead) else listOfNotNull(r.empty ?: CardWords.NOTHING, r.emptyDetail)
        val detail = r.items.any { it.detail != null }
        val trailing = r.items.any { it.trailing != null }
        val table = StyledText.table(
            r.items.map { row ->
                val mark = when (row.done) {
                    true -> "[x] "
                    false -> "[ ] "
                    null -> ""
                }
                listOfNotNull(
                    mark + row.title,
                    if (detail) row.detail.orEmpty() else null,
                    if (trailing) row.trailing.orEmpty() else null,
                )
            },
            header = false,
            align = "l" + (if (detail) "l" else "") + (if (trailing) "r" else ""),
        )
        return listOfNotNull(lead, table)
    }

    private fun progress(p: WidgetSpec.Progress): List<String> {
        if (p.items.isNotEmpty()) return p.items.map { b ->
            StyledText.meter(
                0.0, share(b.value, 0f, b.max), b.color ?: p.base.color,
                label = b.label.orEmpty(),
                end = b.text ?: CardWords.joined(StyledText.number(b.value.toDouble()), b.unit),
            )
        }
        if (p.stages.isNotEmpty()) {
            val name = p.stages.getOrNull(p.stage - 1) ?: return emptyList()
            return listOf("$name, ${p.stage} of ${p.stages.size}")
        }
        val filled = share(p.value, p.min, p.max)
        val end = p.text
            ?: p.unit?.let { CardWords.joined(StyledText.number(p.value.toDouble()), it) }
            ?: "${(filled * 100).roundToInt()}%"
        return listOf(StyledText.meter(0.0, filled, p.base.color, label = p.label.orEmpty(), end = end))
    }

    /**
     * "Christmas, Fri 25 Dec", the time added when it isn't midnight; its `reached` words once it has
     * come. One that counts up: "Without sugar, 12 days".
     */
    private fun countdown(c: WidgetSpec.Countdown, now: TimeFormats.Now): String {
        if (c.up) {
            val (value, unit) = CardWords.passed(c.to, now.ms / 1000, c.style)
            return listOfNotNull(c.label, listOfNotNull(value, unit).joinToString(" ")).joinToString(", ")
        }
        val reached = c.reached
        if (reached != null && c.to * 1000 <= now.ms) return listOfNotNull(c.label, reached).joinToString(", ")
        val moment = at(c.to, now.zone)
        val day = TimeFormats.dayName(moment.toLocalDate(), now.today, now.locale)
        val time = if (moment.toLocalTime() == LocalTime.MIDNIGHT) day else "$day ${moment.format(clock(now))}"
        return listOfNotNull(c.label, time).joinToString(", ")
    }

    /** Each place and its time now, as a table: "Tokyo  23:40". A zone the phone doesn't know is left out. */
    private fun clocks(c: WidgetSpec.Clock, now: TimeFormats.Now): List<String> {
        val rows = c.zones.mapNotNull { z ->
            val zone = runCatching { ZoneId.of(z.zone) }.getOrNull() ?: return@mapNotNull null
            listOf(
                z.label ?: z.zone.substringAfterLast('/').replace('_', ' '),
                Instant.ofEpochMilli(now.ms).atZone(zone).format(clock(now)),
            )
        }
        return listOfNotNull(StyledText.table(rows, header = false, align = "lr").takeIf { it.isNotEmpty() })
    }

    /**
     * The events still to come by day, each day's name over a table of its times, titles and
     * places: the days the agenda's `days` count from today, as its card shows them. An event that
     * has ended is left out; one that began on an earlier day and goes on is under today. One that
     * has begun says "now" ([CardWords.agendaTime]).
     */
    private fun agenda(a: WidgetSpec.Agenda, now: TimeFormats.Now): List<String> {
        val byDay = CardWords.agendaDays(a, now.ms / 1000, now.zone)
        if (byDay.isEmpty()) return listOf(a.empty ?: CardWords.NO_EVENTS)
        return byDay.flatMap { (day, events) ->
            val rows = events.map { e ->
                listOfNotNull(
                    CardWords.agendaTime(e, now.ms / 1000, now.zone, clock(now)),
                    e.title,
                    e.where,
                )
            }
            listOf(TimeFormats.dayName(day, now.today, now.locale), StyledText.table(rows, header = false))
        }
    }

    /** "Arsenal 2–1 Chelsea" (or the names with "v" between them), then each side's own figures (its score, its clock, its text), then the card's last line. */
    private fun versus(v: WidgetSpec.Versus): List<String> {
        val names = v.sides.map { it.name }
        val score = v.score
        val match = if (score != null && names.size == 2) "${names[0]} $score ${names[1]}" else names.joinToString(" v ")
        val own = v.sides.filter { it.score != null || it.clock != null || it.text != null || it.detail != null }.map { s ->
            listOf(s.name, listOfNotNull(s.score, s.clock?.let(CardWords::clockText), s.text).joinToString(" "), s.detail.orEmpty())
        }
        return listOfNotNull(
            match,
            own.takeIf { it.isNotEmpty() }?.let { StyledText.table(it, header = false, align = "lrl") },
            v.line,
        )
    }

    /** "Sunrise 07:12, sunset 16:40", or the moon's. */
    private fun sky(s: WidgetSpec.Sky, now: TimeFormats.Now): String {
        val moon = s.phase != null
        fun time(t: Long) = at(t, now.zone).format(clock(now))
        return if (moon) "Moonrise ${time(s.rises)}, moonset ${time(s.sets)}"
        else "Sunrise ${time(s.rises)}, sunset ${time(s.sets)}"
    }

    /** How far [value] is from [low] to [high], from 0 to 1. A scale of nothing is empty. */
    private fun share(value: Float, low: Float, high: Float): Double =
        if (high > low) ((value - low) / (high - low)).toDouble().coerceIn(0.0, 1.0) else 0.0

    private fun at(seconds: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochSecond(seconds).atZone(zone)

    private fun clock(now: TimeFormats.Now) = TimeFormats.clockFormat(now.clock24, now.locale)

    /** Whether [last] and then [first] would join: both are table rows, or both bars. */
    private fun joins(last: String, first: String): Boolean {
        val a = StyledText.lines(last).lastOrNull() ?: return false
        val b = StyledText.lines(first).firstOrNull() ?: return false
        return (a.row != null && b.row != null) || (a.meter != null && b.meter != null)
    }
}
