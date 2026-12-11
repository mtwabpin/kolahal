// LAST_UPDATED: [2026-12-12 Sat 01:25]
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
 *     (`fmt.table`), a row's checkbox as `[x]` or `[ ]`; with no rows, its empty text;
 *   - progress: a bar each, with its label and text; with stages, the stage it is at;
 *   - chart: its summary, else its value and label;
 *   - countdown, clock, agenda and sky: their times as the app writes them at [TimeFormats.Now];
 *   - switches: each one on or off; a picture: what it shows (`alt`) and its caption; versus: the
 *     sides and the score, each side's own figures, and its last line.
 *   - buttons: nothing, as a line's text has nothing to tap. Nor does a kind this file doesn't name.
 * - A card that has nothing to write is left out, its title too.
 * - The page's buttons that run the plugin (with `args`) become the line's buttons ([Line.buttons]).
 *   One that opens a link has no place under a line.
 */
object PageText {
    /** The line: its [title], the [body] under it (null for none), and the page's [buttons] that run the plugin. */
    data class Line(val title: String, val body: String?, val buttons: List<WidgetSpec.Button>)

    /** What an empty list says without its own `empty` text, as its card says it. */
    const val NOTHING = "Nothing to show"

    /** What an agenda with no event to show says without its own `empty` text, as its card says it. */
    const val NO_EVENTS = "No events"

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
        is WidgetSpec.Table -> listOfNotNull(StyledText.table(spec.rows, spec.header, spec.align.orEmpty()).takeIf { it.isNotEmpty() })
        // Buttons are for a tap: the page's own buttons go under the line. A media card is Kolahal's only.
        else -> emptyList()
    }

    private fun stat(s: WidgetSpec.Stat): List<String> {
        val value = joined(s.value, s.unit) + (s.target?.let { " of $it" } ?: "")
        val change = s.delta?.let { delta -> listOfNotNull(arrow(s.trend), delta).joinToString(" ") }
        val numbers = listOf(value to s.label.orEmpty()) +
                listOfNotNull(change?.let { it to "" }) +
                s.more.map { it.value to it.label.orEmpty() }
        return listOfNotNull(
            StyledText.stats(numbers),
            s.progress?.let { StyledText.bar(it.toDouble(), color = s.base.color) },
        )
    }

    private fun rows(r: WidgetSpec.Rows): List<String> {
        val lead = r.lead?.let { StyledText.stats(listOf(joined(it.value, it.unit) to it.label.orEmpty())) }
        if (r.items.isEmpty()) return listOf(lead ?: (r.empty ?: NOTHING))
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
                end = b.text ?: joined(StyledText.number(b.value.toDouble()), b.unit),
            )
        }
        if (p.stages.isNotEmpty()) {
            val name = p.stages.getOrNull(p.stage - 1) ?: return emptyList()
            return listOf("$name, ${p.stage} of ${p.stages.size}")
        }
        val filled = share(p.value, p.min, p.max)
        val end = p.text
            ?: p.unit?.let { joined(StyledText.number(p.value.toDouble()), it) }
            ?: "${(filled * 100).roundToInt()}%"
        return listOf(StyledText.meter(0.0, filled, p.base.color, label = p.label.orEmpty(), end = end))
    }

    /** "Christmas, Fri 25 Dec", the time added when it isn't midnight; its `reached` words once it has come. */
    private fun countdown(c: WidgetSpec.Countdown, now: TimeFormats.Now): String {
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
     * has ended is left out; one that began on an earlier day and goes on is under today.
     */
    private fun agenda(a: WidgetSpec.Agenda, now: TimeFormats.Now): List<String> {
        val seconds = now.ms / 1000
        val today = now.today
        val last = today.plusDays(a.days.coerceIn(WidgetParser.MIN_DAYS, WidgetParser.MAX_DAYS) - 1L)
        val byDay = a.events.filter { e ->
            val ends = e.ends
            if (ends != null) ends > seconds else !at(e.starts, now.zone).toLocalDate().isBefore(today)
        }.groupBy { e ->
            val began = at(e.starts, now.zone).toLocalDate()
            if (began.isBefore(today)) today else began
        }.filterKeys { !it.isAfter(last) }.entries.sortedBy { it.key.toEpochDay() }
        if (byDay.isEmpty()) return listOf(a.empty ?: NO_EVENTS)
        return byDay.flatMap { (day, events) ->
            val rows = events.sortedWith(compareBy({ !it.allDay }, { it.starts })).map { e ->
                listOfNotNull(
                    if (e.allDay) "all day" else at(e.starts, now.zone).format(clock(now)),
                    e.title,
                    e.where,
                )
            }
            listOf(TimeFormats.dayName(day, today, now.locale), StyledText.table(rows, header = false))
        }
    }

    /** "Arsenal 2–1 Chelsea" (or the names with "v" between them), then each side's own figures, then the card's last line. */
    private fun versus(v: WidgetSpec.Versus): List<String> {
        val names = v.sides.map { it.name }
        val score = v.score
        val match = if (score != null && names.size == 2) "${names[0]} $score ${names[1]}" else names.joinToString(" v ")
        val own = v.sides.filter { it.score != null || it.text != null || it.detail != null }.map { s ->
            listOf(s.name, listOfNotNull(s.score, s.text).joinToString(" "), s.detail.orEmpty())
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

    /** A value with its unit, as a card writes them: a word after a space ("12 steps"), a sign without ("21°", "40%"). */
    private fun joined(value: String, unit: String?): String = when {
        unit.isNullOrEmpty() -> value
        unit.first().isLetter() -> "$value $unit"
        else -> value + unit
    }

    /** The arrow beside a change, as a card draws it: none for a trend that is flat or unknown. */
    private fun arrow(trend: String?): String? = when (trend) {
        "up" -> "↑"
        "down" -> "↓"
        else -> null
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
