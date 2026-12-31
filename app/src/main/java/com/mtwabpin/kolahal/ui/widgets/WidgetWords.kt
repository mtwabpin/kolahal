// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.terminal.spokenTable
import com.mtwabpin.kolahal.ui.widgets.WidgetWords.MEDIA_TEXT_DP
import com.mtwabpin.kolahal.ui.widgets.WidgetWords.PLAY_EXTRA_DP
import com.mtwabpin.kolahal.widgets.CardWords
import com.mtwabpin.kolahal.widgets.ContentsWords
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSpec
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * The words of a widget: what a card says, and what a screen reader hears. Pure, so it is unit
 * tested. Times are in seconds, as a script gives them.
 */
internal object WidgetWords {
    const val NOTHING = CardWords.NOTHING
    const val UNAVAILABLE = "Widget unavailable"

    /** What a card says when its first run hasn't come within the loading time: not [NOTHING], which says the script cleared its widget. */
    const val NOT_LOADED = "Not loaded yet"

    /** As [NOT_LOADED], while the phone is offline and the script's run waits for a network. */
    const val NO_NETWORK = "Waiting for network"

    /** What a card says when no script has its name any more. */
    const val REMOVED = "Plugin removed"

    /** What a card says while its script is switched off. */
    const val OFF = "Plugin is off"

    /** What a card says while its plugin has to be set up first. */
    const val NOT_SET_UP = "Not set up yet"

    /** What a card says while its script is on and its widget is switched off. */
    const val WIDGET_OFF = "Widget is off"

    /** What a card says when its script's code has no `@widget` line any more. */
    const val NO_WIDGET = "Plugin has no widget now"

    /**
     * A number without a needless ".0": 9, 2.5, 3.14. At most two decimals. One from 10^15 is
     * written out in digits, never as "1.0E20": it has no decimals a float could hold.
     */
    fun num(v: Float): String {
        if (v.isNaN() || v.isInfinite()) return "–"
        if (abs(v) >= 1e15f) return java.math.BigDecimal(v.toString()).toPlainString()
        val r = (v * 100.0).roundToLong() / 100.0
        return if (r == floor(r) && abs(r) < 1e15) r.toLong().toString() else r.toString()
    }

    /** A value with its unit: "24°C", "68%", but "12 km", as its `page.log` line writes it too ([CardWords.joined]). */
    fun joined(value: String, unit: String?): String = CardWords.joined(value, unit)

    /** How full a bar or ring is, from 0 to 1. A scale of nothing is empty. */
    fun fraction(value: Float, max: Float): Float =
        if (value.isNaN() || max.isNaN() || max <= 0f) 0f else (value / max).coerceIn(0f, 1f)

    fun percent(value: Float, max: Float): String = "${(fraction(value, max) * 100).roundToInt()}%"

    /**
     * A stat's share of its target ([WidgetSpec.Stat.target]): its progress as a percent, past 100
     * when it is over ("112%"), up to 200.
     */
    fun share(progress: Float): String =
        "${((if (progress.isNaN()) 0f else progress.coerceIn(0f, 2f)) * 100).roundToInt()}%"

    /** A stat's value with its unit and its target: "6,240 of 8,000", "24°C". */
    fun valueOf(spec: WidgetSpec.Stat): String =
        joined(spec.value, spec.unit) + (spec.target?.let { " of $it" } ?: "")

    /** The arrow beside a change, as its `page.log` line writes it too ([CardWords.arrow]). An unknown trend has none. */
    fun arrow(trend: String?): String? = CardWords.arrow(trend)

    /** The same for a screen reader, which may not say an arrow. */
    fun trendWord(trend: String?): String? = when (trend) {
        "up" -> "up"
        "down" -> "down"
        "flat" -> "no change"
        else -> null
    }

    /** A row's checkbox for a screen reader: "done", "not done", or nothing for a row without one. */
    fun doneWord(done: Boolean?): String? = when (done) {
        true -> "done"
        false -> "not done"
        null -> null
    }

    /** A chart in words, for a screen reader: "7 values, from 3 to 12, the latest 9". */
    fun chartSummary(points: List<Float>): String = when (points.size) {
        0 -> "No values"
        1 -> "1 value: ${num(points[0])}"
        else -> "${points.size} values, from ${num(points.min())} to ${num(points.max())}, the latest ${
            num(
                points.last()
            )
        }"
    }

    /**
     * A chart's series in words, for a screen reader, each by its label: "This week: 7 values, from
     * 4300 to 9100, the latest 8210; Last week: 7 values, from 5100 to 9600, the latest 7700". Every
     * series, whatever the size draws of them. With names and words, each point is said by them
     * ([ChartPoints.summary]). Null for a chart of one.
     */
    fun seriesSummary(spec: WidgetSpec.Chart): String? =
        spec.series.takeIf { it.isNotEmpty() }?.joinToString("; ") { "${it.label}: ${ChartPoints.summary(spec, it.points, it.texts)}" }

    /**
     * A chart's goal and marks in words, for a screen reader: "Budget 1500; marked: Rent, point 5;
     * Trip, point 15". A goal without a label is "Goal 1500". Null when it has neither, and for dots,
     * which draw neither.
     */
    fun marksSummary(spec: WidgetSpec.Chart): String? {
        if (spec.style == "dots") return null
        val goal = spec.goal?.let { "${it.label ?: "Goal"} ${num(it.value)}" }
        val marks = spec.marks.sortedBy { it.at }.takeIf { it.isNotEmpty() }?.joinToString("; ", prefix = "marked: ") {
            listOfNotNull(it.label, "point ${it.at}").joinToString(", ")
        }
        return listOfNotNull(goal, marks).joinToString("; ").ifEmpty { null }
    }

    /**
     * A chart of dots in words (`style = "dots"`), for a screen reader. A point is a day, and the
     * last one is today, unless [today] is false: a past month's, or content set yesterday.
     * - Points that are all 0 or 1 ([DotCalendar.yesNo]): "Done on 23 of the last 35 days".
     * - Any others: "35 days, from 26 to 62, today 42".
     * - Without today: "Done on 23 of 35 days", and "35 days, from 26 to 62, the latest 42".
     */
    fun dotsSummary(points: List<Float>, today: Boolean = true): String = when {
        points.isEmpty() -> "No values"
        !today && DotCalendar.yesNo(points) -> "Done on ${points.count { it == 1f }} of ${points.size} ${if (points.size == 1) "day" else "days"}"
        !today && points.size == 1 -> "Latest: ${num(points[0])}"
        DotCalendar.yesNo(points) && points.size == 1 -> if (points[0] == 1f) "Done today" else "Not done today"
        DotCalendar.yesNo(points) -> "Done on ${points.count { it == 1f }} of the last ${points.size} days"
        points.size == 1 -> "Today: ${num(points[0])}"
        else -> "${points.size} days, from ${num(points.min())} to ${num(points.max())}, ${if (today) "today" else "the latest"} ${
            num(
                points.last()
            )
        }"
    }

    /**
     * A countdown's text in two parts: the [value] ("12") and its [unit] ("days"), or null for a
     * text with no number ("today", "03:25:10"). A card draws the value big and the unit small.
     * [ticks] is true when the text shows seconds, so it must be drawn again every second.
     */
    data class Count(val value: String, val unit: String?, val ticks: Boolean) {
        /** The whole text: "12 days". */
        val text: String get() = if (unit == null) value else "$value $unit"
    }

    private const val HOUR = 3600L
    private const val DAY = 86_400L

    /** A length of time by its largest unit, as a number and its unit: "12" and "days". "under a minute" has no number. */
    private fun spanParts(seconds: Long): Pair<String, String?> = when {
        seconds >= DAY -> (seconds / DAY).let { "$it" to if (it == 1L) "day" else "days" }
        seconds >= HOUR -> (seconds / HOUR).let { "$it" to if (it == 1L) "hour" else "hours" }
        seconds >= 60 -> "${seconds / 60}" to "min"
        else -> "under a minute" to null
    }

    /** A length of time as a clock: "03:25:10". Past two days, the days come first: "12d 03:25:10". */
    fun clock(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val days = if (s > 2 * DAY) s / DAY else 0
        val rest = s - days * DAY
        val time =
            String.format(Locale.ROOT, "%02d:%02d:%02d", rest / HOUR, rest % HOUR / 60, rest % 60)
        return if (days > 0) "${days}d $time" else time
    }

    /**
     * What a countdown to [to] says at [now].
     * - Before the moment: "12 days" ([style] "days"), or "03:25:10" ([style] "clock"). With no
     *   style, it counts days while the moment is more than 48 hours away, and is a clock after that.
     *   The styles that draw days ([CountdownDays.counts]) count days to the end.
     * - A moment at midnight is a day with no time of its own, so its days are those on the calendar: an exam on
     *   15 January is 20 days away at any hour of 26 December. Without [calendar] they are whole days of 24 hours, for a
     *   card with the hours beside them.
     * - On the day of the moment, once it has passed: [reached], or "today".
     * - On later days: the time since, as "3 days ago".
     */
    fun countdown(to: Long, now: Long, style: String?, reached: String?, zone: ZoneId, calendar: Boolean = true): Count {
        val left = to - now
        val days = if (calendar && CountdownDays.isDay(to, zone)) CountdownDays.daysLeft(to, now, zone) else 0
        if (left > 0) {
            val clock = style == "clock" || (style == null && left <= 48 * HOUR)
            if (clock) return Count(clock(left), null, ticks = true)
            val (n, unit) = spanParts(if (days > 0) days * DAY else left)
            return Count(n, unit, ticks = false)
        }
        fun day(t: Long) = Instant.ofEpochSecond(t).atZone(zone).toLocalDate()
        if (day(to) == day(now)) return Count(reached ?: "today", null, ticks = false)
        val (n, unit) = spanParts(if (days < 0) -days * DAY else -left)
        // "under a minute ago" has no number: all of it is the value.
        return if (unit == null) Count("$n ago", null, ticks = false) else Count(
            n,
            "$unit ago",
            ticks = false
        )
    }

    /** How far a countdown that started at [from] has come, from 0 to 1. Null without a start, or with one after the moment. */
    fun countdownFraction(from: Long?, to: Long, now: Long): Float? =
        if (from == null || to <= from) null else ((now - from).toFloat() / (to - from)).coerceIn(
            0f,
            1f
        )

    /**
     * The words under the two ends of a countdown's bar: its start [from] and its moment [to], at
     * [now], in the time zone [zone]. All three are in seconds.
     * - Each is its day: "1 Oct" and "20 Dec". A day in another year than now's has its year:
     *   "20 Dec 2027".
     * - When both are on one day, they are times of day in the form [clock24] says: "14:00" and "17:25".
     */
    fun countdownEnds(
        from: Long,
        to: Long,
        now: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault()
    ): Pair<String, String> {
        val start = Instant.ofEpochSecond(from).atZone(zone)
        val end = Instant.ofEpochSecond(to).atZone(zone)
        if (start.toLocalDate() == end.toLocalDate()) {
            val clock = TimeFormats.clockFormat(clock24, locale)
            return start.format(clock) to end.format(clock)
        }
        val year = Instant.ofEpochSecond(now).atZone(zone).year
        fun day(t: java.time.ZonedDateTime) = t.format(
            DateTimeFormatter.ofPattern(
                if (t.year == year) "d MMM" else "d MMM yyyy",
                locale
            )
        )
        return day(start) to day(end)
    }

    /**
     * The day of [seconds] in [zone], as a number of days since 1 January 1970. It changes at
     * midnight there: the moment under a countdown ([countdownEnds]) is written again then.
     */
    fun localDay(seconds: Long, zone: ZoneId): Long =
        Instant.ofEpochSecond(seconds).atZone(zone).toLocalDate().toEpochDay()

    /**
     * [fraction] in steps of a thousandth: about one pixel of a bar. A countdown's fraction changes
     * a little every second. Its bar gets the same value until it has moved a step, so it is not
     * drawn again, and does not start its spring again, every second.
     */
    fun barStep(fraction: Float): Float =
        if (fraction.isNaN()) 0f else (fraction.coerceIn(0f, 1f) * 1000).roundToInt() / 1000f

    /**
     * The scale of a chart: its lowest and its highest value. [min] and [max] win. Without them the
     * data decides, and a [goal] is part of the data: its line sits on the scale, so a line under the
     * goal is drawn under it.
     * - Bars stand on zero when no value is below it, so their heights can be compared.
     * - A line of one height (one point, or all the same) gets room around it and sits in the middle.
     * - The scale always has some height: a share of a large number, as adding 1 to it changes nothing in a float.
     */
    fun scale(points: List<Float>, min: Float?, max: Float?, bars: Boolean, goal: Float? = null): Pair<Float, Float> {
        val real = (points + listOfNotNull(goal)).filter { it.isFinite() }
        val low = min ?: (real.minOrNull() ?: 0f).let { if (bars) minOf(0f, it) else it }
        val high = max ?: real.maxOrNull() ?: 0f
        val height = maxOf(1f, abs(low) / 500)
        return when {
            high > low -> low to high
            !bars && min == null && max == null -> low - height / 2 to high + height / 2
            else -> low to low + height
        }
    }

    /**
     * The scale of a list's ranges ([WidgetSpec.Row.range]): from the lowest low to the highest high
     * of [ranges], those of the rows the card shows. A row without a range is left out. Null when no
     * row has one.
     */
    fun rangeScale(ranges: List<WidgetSpec.Range?>): Pair<Float, Float>? {
        val real = ranges.filterNotNull()
        if (real.isEmpty()) return null
        return real.minOf { it.low } to real.maxOf { it.high }
    }

    /** Where a range sits on its scale ([rangePlace]): its two ends and its value, each from 0 (the scale's low) to 1 (its high). */
    data class RangePlace(val start: Float, val end: Float, val value: Float?)

    /**
     * Where [range] sits on [scale] ([rangeScale]). A scale of one number has no length: everything
     * on it sits in the middle.
     */
    fun rangePlace(range: WidgetSpec.Range, scale: Pair<Float, Float>): RangePlace {
        val (low, high) = scale
        // In doubles: the length of a scale of very large numbers is more than a float holds.
        val length = high.toDouble() - low.toDouble()
        fun at(v: Float): Float =
            if (length > 0) ((v.toDouble() - low) / length).coerceIn(0.0, 1.0).toFloat() else 0.5f
        return RangePlace(at(range.low), at(range.high), range.value?.let(::at))
    }

    /** A range bar is at least this long, in dp. A shorter one says too little: the rows then draw none. */
    const val RANGE_MIN_DP = 48

    /** The room on each side of a range bar, in dp. */
    const val RANGE_GAP_DP = 6

    /** How a list's rows draw their range bars ([rangeFit]): the bars' length, in dp, and whether the rows keep their icons. */
    data class RangeFit(val barDp: Float, val marks: Boolean)

    /**
     * The length of a list's range bars, in rows [roomDp] wide. All the bars have one length and one
     * place, so they line up: between the words and the trailing texts.
     * - [wordsDp] is the widest title, [trailingDp] the widest trailing text (0 for none), and
     *   [markDp] what a row's icon takes, with its gap (0 for none).
     * - A bar takes the room that is left, up to half the row, and needs [RANGE_MIN_DP].
     * - The icons give way first. The words and the numbers never do: when even that leaves too
     *   little room, there is no bar, and this is null.
     */
    fun rangeFit(roomDp: Float, wordsDp: Float, trailingDp: Float, markDp: Float): RangeFit? {
        val gaps = RANGE_GAP_DP * if (trailingDp > 0f) 2 else 1
        val left = roomDp - wordsDp - trailingDp - gaps
        fun bar(free: Float) = minOf(free, roomDp / 2).takeIf { it >= RANGE_MIN_DP }
        bar(left - markDp)?.let { return RangeFit(it, marks = true) }
        if (markDp > 0f) bar(left)?.let { return RangeFit(it, marks = false) }
        return null
    }

    /** A range in words, for a screen reader: "from 22 to 31", or with its value "27, from 22 to 31". */
    fun rangeWords(range: WidgetSpec.Range): String {
        val span = "from ${num(range.low)} to ${num(range.high)}"
        return range.value?.let { "${num(it)}, $span" } ?: span
    }

    /**
     * What a screen reader says for [row]'s range: [rangeWords] when the row has no trailing text, or
     * when the range has a value, which only its dot shows. Else nothing: the bar is drawn beside the
     * row's numbers, and those are said already.
     */
    fun rowRange(row: WidgetSpec.Row): String? =
        row.range?.takeIf { row.trailing == null || it.value != null }?.let(::rangeWords)

    /**
     * The whole card in one sentence, for a screen reader: "Weather: 24°C, Sunny, 68% humidity".
     * It has everything in the description, also what a small card leaves out. A countdown is said
     * in words ("5 hours"), never as a running clock.
     * - [now] (seconds) and [zone] count for the kinds that tell the time ([timed]).
     * - [clock24] and [locale] say how a time of day is written, for an agenda and a clock.
     * - [lastIsToday]: whether a chart's last dot is today's ([dotsSummary]).
     */
    fun description(
        title: String?,
        spec: WidgetSpec,
        now: Long,
        zone: ZoneId,
        clock24: Boolean = false,
        locale: Locale = Locale.getDefault(),
        lastIsToday: Boolean = true,
    ): String {
        fun words(vararg parts: String?) = parts.filterNot { it.isNullOrBlank() }.joinToString(" ")
        val parts = buildList {
            when (spec) {
                is WidgetSpec.Stat -> {
                    add(valueOf(spec))
                    add(spec.label)
                    add(words(trendWord(spec.trend), spec.delta))
                    spec.more.forEach { add(words(it.value, it.label)) }
                    // With a target, the share may be past 100%.
                    add(spec.progress?.let { if (spec.target != null) share(it) else percent(it, 1f) })
                    // The sparkline's numbers, as a chart says them. The scene is a picture: nothing to say.
                    if (spec.points.isNotEmpty()) add(chartSummary(spec.points))
                }

                is WidgetSpec.Text -> {
                    add(spec.text)
                    add(spec.caption)
                }

                is WidgetSpec.Rows -> {
                    spec.lead?.let {
                        add(
                            listOfNotNull(
                                joined(it.value, it.unit),
                                it.label
                            ).joinToString(", ")
                        )
                    }
                    if (spec.items.isEmpty() && spec.lead == null) {
                        add(spec.empty ?: NOTHING)
                        // The smaller line under the words, after them ("Next: India v Australia").
                        spec.emptyDetail?.let { add(it) }
                    }
                    spec.items.forEach { r ->
                        add(
                            listOfNotNull(
                                r.title,
                                r.detail,
                                r.trailing,
                                rowRange(r),
                                doneWord(r.done)
                            ).joinToString(", ")
                        )
                    }
                }

                // A ring, bars, a gauge, rings or stages ([ProgressStyles.said]).
                is WidgetSpec.Progress -> addAll(ProgressStyles.said(spec, locale))

                is WidgetSpec.Chart -> {
                    add(spec.value)
                    add(spec.label)
                    // A plot with nothing to draw says the chart's own words for that, as the card shows them.
                    add(
                        spec.summary
                            ?: ChartPoints.emptyWords(spec)
                            ?: seriesSummary(spec)
                            ?: if (spec.style == "dots") dotsSummary(spec.points, lastIsToday)
                            // Each point by its words and its name, where the plugin gave them.
                            else if (ChartPoints.hasWords(spec)) ChartPoints.summary(spec, spec.points, spec.texts)
                            else chartSummary(spec.points)
                    )
                    // The goal and the marks, as every size says them: a small card leaves them out.
                    if (spec.summary == null) add(marksSummary(spec))
                }

                is WidgetSpec.Countdown -> if (spec.up) {
                    // As the card shows it, but a running clock by its hours and minutes.
                    add(
                        if (spec.style == "clock") hoursAndMinutesSaid(((now - spec.to).coerceAtLeast(0) / 60).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                            .ifEmpty { "under a minute" }
                        else CountUp.count(spec.to, now, spec.style).text
                    )
                    add(spec.label)
                } else {
                    add(CountdownDays.said(spec, now, zone, locale) ?: countdown(spec.to, now, "days", spec.reached, zone).text)
                    add(spec.label)
                }
                // Each button and each switch is an item of its own for a screen reader. The card names them.
                // A value is said after the label: "Heating, 21°, on".
                is WidgetSpec.Buttons -> spec.items.forEach { add(listOfNotNull(it.label, it.value).joinToString(", ")) }
                is WidgetSpec.Toggles -> spec.items.forEach {
                    add(
                        if (it.value != null) listOf(it.label, it.value, if (it.on) "on" else "off").joinToString(", ")
                        else words(it.label, if (it.on) "on" else "off")
                    )
                }

                is WidgetSpec.Clock -> {
                    // Without seconds: the words are made again by the minute. Each place is followed
                    // by its difference in whole words: "5 hours 30 minutes behind".
                    val format =
                        DateTimeFormatter.ofPattern(clockPattern(clock24, seconds = false), locale)
                    zoneTimes(spec.zones, now * 1000, zone, format).forEach {
                        add(words(it.label, it.time, it.day))
                        add(differenceSaid(it.ahead, it.here))
                    }
                }

                is WidgetSpec.Agenda -> {
                    // What the card shows at this moment: an event that has ended is not said either.
                    val days = agenda(spec, now, zone, clock24, locale)
                    if (days.isEmpty()) add(spec.empty ?: NO_EVENTS)
                    days.forEach { day ->
                        add(day.label)
                        day.lines.forEach {
                            add(
                                listOfNotNull(
                                    words(it.time.ifEmpty { null }, it.event.title),
                                    // Its bell or its box, in a word.
                                    when (it.event.plan?.kind) {
                                        WidgetSpec.Plan.Kind.REMINDER -> "reminder"
                                        WidgetSpec.Plan.Kind.TODO -> "todo"
                                        else -> null
                                    },
                                    it.event.where
                                ).joinToString(", ")
                            )
                        }
                    }
                }
                // The words for the picture, not the picture: they are the same whether it has loaded or not.
                is WidgetSpec.Image -> {
                    add(spec.alt)
                    add(spec.caption)
                }

                is WidgetSpec.Versus -> addAll(VersusWords.said(spec))
                // Where the sun or the moon is at this moment, and what comes next.
                is WidgetSpec.Sky -> addAll(SkyWords.said(spec, now, zone, clock24, locale))
                // Each row with its columns' names, as the log's table is said: "Habit Floss, Streak 4 days".
                is WidgetSpec.Table -> add(spokenTable(tableRows(spec)).ifEmpty { NOTHING })
                // Each value after its name: "Steps 6,240 up".
                is WidgetSpec.Tiles -> spec.items.forEach { add(words(it.label, joined(it.value, it.unit), trendWord(it.trend))) }
                // "14:00 21° 40%, now 15:00 22° 10%". A column with a bar alone says how high it stands.
                is WidgetSpec.Columns -> spec.items.forEach {
                    val level = it.level.takeIf { _ -> it.value == null && it.detail == null }?.let { l -> percent(l, 1f) }
                    add(words("now".takeIf { _ -> it.now }, it.top, it.value, it.detail, level))
                }
                // What it is and what it is for. The text a QR code holds is for a scanner; a barcode's number is written on the card.
                is WidgetSpec.Code -> {
                    add(if (spec.format == "qr") "QR code" else "Barcode")
                    add(spec.label ?: spec.value.takeIf { spec.format != "qr" })
                }

                is WidgetSpec.Terminal -> {
                    if (spec.running) add("running")
                    val lines = spec.lines.map { it.trim() }.filter { it.isNotEmpty() }
                    if (lines.isEmpty() && !spec.running) add("No output yet")
                    addAll(lines)
                }
                // Each option is an item of its own for a screen reader too. The card says which is chosen.
                is WidgetSpec.Choice -> spec.items.forEachIndexed { i, it ->
                    add(listOfNotNull(it.label, it.value, "selected".takeIf { spec.selected == i + 1 }).joinToString(", "))
                }

                is WidgetSpec.Counter -> {
                    add(joined(counted(spec.value), spec.unit))
                    add(spec.label)
                    spec.goal?.let { add("goal ${counted(it)}") }
                }
                // What it says of the whole, then each part: "Rent € 800".
                is WidgetSpec.Share -> {
                    val sum = spec.items.map { it.value }.sum()
                    spec.value?.let { add(joined(it, spec.unit)) }
                    add(spec.label)
                    if (sum > 0f) spec.items.forEach { add(words(it.label, CardWords.partText(it, sum))) } else add(NOTHING)
                }

                is WidgetSpec.Trip -> {
                    val format = DateTimeFormatter.ofPattern(clockPattern(clock24, seconds = false), locale)
                    fun stop(s: WidgetSpec.Stop) =
                        words(s.name ?: s.code, s.at?.let { Instant.ofEpochSecond(it).atZone(zone).format(format) })
                    add("from ${stop(spec.from)} to ${stop(spec.to)}")
                    add(spec.status)
                    // What the card says of it now ([TripWords]); with nothing to say, how far along it is.
                    add(TripWords.left(spec, now) ?: TripWords.along(spec, now)?.let { "${percent(it, 1f)} of the way" })
                    spec.facts.forEach { add(words(it.label, it.value)) }
                }
                // The card that shows is an item of its own, with its place and what a tap does. This names what is in the deck.
                is WidgetSpec.Deck -> {
                    add(if (spec.items.size == 1) "1 card" else "${spec.items.size} cards")
                    spec.items.forEach { add(listOfNotNull(it.title, it.text).joinToString(", ")) }
                }

                // The words for the scene, then those over it.
                is WidgetSpec.Shader -> {
                    add(spec.alt)
                    add(spec.value)
                    add(spec.label)
                    add(spec.caption)
                }

                is WidgetSpec.Web -> add(spec.alt)
                is WidgetSpec.Contents -> {
                    val marked = ContentsWords.hasDone(spec)
                    spec.sections.forEach { add(listOfNotNull(it.title, it.detail, if (marked) "${ContentsWords.count(it)} done" else null).joinToString(", ")) }
                }

                is WidgetSpec.Media -> {
                    add(spec.title)
                    add(spec.artist)
                    add(spec.app)
                    add(
                        when {
                            spec.lastPlayed -> "last played"
                            spec.playing -> "playing"
                            else -> "paused"
                        },
                    )
                }
            }
        }
        // A few fields may be styled ([WidgetParser]). A screen reader hears their plain words.
        // The footer is said last, before the content's age, which the card adds after this.
        val said = StyledText.plain((parts + spec.base.footer).filterNot { it.isNullOrBlank() }.joinToString(", "))
        // The badge ("live") and the note on a large card's last line ("Done today") are said after
        // the title. A versus card says its own badge with its sides ([VersusWords.said]).
        val heading =
            listOfNotNull(title?.takeIf { it.isNotBlank() }, spec.base.badge, spec.base.note).joinToString(", ")
        return if (heading.isEmpty()) said else "$heading: $said"
    }

    /** A counter's number as its card writes it ([CounterNumbers.exact]). */
    private fun counted(n: Double): String = CounterNumbers.exact(n)?.toPlainString() ?: StyledText.number(n)

    /**
     * True for a kind whose words change as time passes: the card's description for a screen reader
     * is then made again every minute, with the moment. For any other kind the moment is not read.
     */
    fun timed(spec: WidgetSpec?): Boolean =
        spec is WidgetSpec.Countdown || spec is WidgetSpec.Clock || spec is WidgetSpec.Agenda ||
                spec is WidgetSpec.Sky || spec is WidgetSpec.Trip

    /** What an image card says while its picture is on its way. */
    const val PICTURE_LOADING = "Loading picture…"

    /** What an image card says when its picture can't be fetched or isn't a picture. */
    const val PICTURE_UNAVAILABLE = "Picture unavailable"

    /**
     * What an image card says in the place of its picture, while it has no picture.
     * - [failed]: [PICTURE_UNAVAILABLE].
     * - Not there yet, and the widgets page is [inView]: [PICTURE_LOADING]. The fetch is on its way.
     * - Not there, and the page is not in view: the picture's [alt] text. Nothing is fetched then,
     *   so the card never says "Loading" for ever.
     */
    fun pictureNote(failed: Boolean, inView: Boolean, alt: String): String = when {
        failed -> PICTURE_UNAVAILABLE
        inView -> PICTURE_LOADING
        else -> alt
    }

    /** The size a picture is decoded at: at most [widthPx] wide, with at most [maxPixels] pixels. */
    data class PictureSize(val widthPx: Int, val maxPixels: Float)

    /** A place is counted in steps of this many pixels, so a place that is one pixel wider needs no new decode. */
    private const val PICTURE_STEP = 16

    /** The largest side a place counts with, in pixels. No card is larger, and the numbers stay small. */
    private const val PICTURE_SIDE = 4096

    /**
     * The size to decode a picture at for a place [widthPx] by [heightPx] on the card.
     * - At most twice as wide as the place, and at most twice its pixels. A picture that is wider
     *   or taller than its place is cropped, so it needs more than the place has.
     * - That caps its memory: 4 bytes a pixel, so at most 8 bytes for each pixel of the place.
     */
    fun pictureSize(widthPx: Int, heightPx: Int): PictureSize {
        fun stepped(px: Int) =
            (px.coerceIn(1, PICTURE_SIDE) + PICTURE_STEP - 1) / PICTURE_STEP * PICTURE_STEP

        val w = stepped(widthPx)
        val h = stepped(heightPx)
        return PictureSize(widthPx = w * 2, maxPixels = 2f * w * h)
    }

    /** A grid of buttons or switches: [columns] across and [rows] down, with the first [shown] of them in it. */
    data class Grid(val columns: Int, val rows: Int, val shown: Int)

    /** A button or a switch is at least this wide and this tall, in dp: the least a finger hits well. */
    const val CONTROL_DP = 48

    /** The room between two buttons or switches, in dp. */
    const val CONTROL_GAP_DP = 8

    /**
     * The grid for [count] buttons or switches in a box of [widthDp] by [heightDp].
     * - A cell is at least [CONTROL_DP] wide and tall, and cells are [gapDp] apart. A box too small
     *   for all shows fewer of them, never smaller ones. The first ones are kept.
     * - There are at most [maxColumns] in a row. One or two rows are used when they hold all.
     *   Otherwise there are as many rows as the height holds.
     * - The rows are spread evenly: five in two rows are three over two. With more rows, the columns
     *   are those that leave the fewest empty cells: eight where three fit across are four rows of
     *   two, if the height holds them. One column is only for a box too narrow for two.
     */
    fun grid(count: Int, widthDp: Int, heightDp: Int, maxColumns: Int, gapDp: Int = CONTROL_GAP_DP): Grid {
        if (count <= 0) return Grid(0, 0, 0)
        val cell = CONTROL_DP + gapDp
        val across = ((widthDp + gapDp) / cell).coerceIn(1, maxOf(1, maxColumns))
        val down = ((heightDp + gapDp) / cell).coerceAtLeast(1)
        val shown = minOf(count, across * down)
        fun rows(columns: Int) = (shown + columns - 1) / columns
        val columns = when {
            shown <= across -> shown
            shown <= across * 2 -> (shown + 1) / 2
            // The first of equals is taken: the most columns.
            else -> (across downTo minOf(2, across)).filter { rows(it) <= down }.minBy { rows(it) * it - shown }
        }
        return Grid(columns = columns, rows = rows(columns), shown = shown)
    }

    /**
     * One place of a clock as its card writes it.
     * - [day] is "tomorrow" or "yesterday" when the day there is not the day here, and [dayName]
     *   is then the day there by name: "Tue".
     * - [ahead] is how far the place's clocks are ahead of the phone's, in minutes. It is below 0
     *   for a place that is behind.
     * - [here] is true for the phone's own time zone.
     */
    data class ZoneTime(
        val label: String,
        val time: String,
        val day: String?,
        val ahead: Int = 0,
        val here: Boolean = false,
        val dayName: String? = null
    )

    /** What a card says under the place in the phone's own time zone. */
    const val HERE = "Here"

    /** What a card says under a place whose clocks show the phone's time. */
    const val SAME_TIME = "Same time"

    /** The minus sign of a short difference: "−5:30". */
    private const val MINUS = "−"

    /**
     * [minutes], 1 or more, in hours and minutes as the terminal writes a span ([TimeFormats.duration]):
     * "5h 30m", "3h", "45m". The one form a card writes a length of time in: a clock's difference,
     * the sky's time to go, an agenda's free time.
     */
    fun hoursAndMinutes(minutes: Int): String = TimeFormats.duration(minutes * 60_000L)

    /** [hoursAndMinutes] for a screen reader, in whole words: "5 hours 30 minutes", "1 hour", "1 minute". */
    fun hoursAndMinutesSaid(minutes: Int): String {
        fun count(n: Int, unit: String) = if (n == 1) "1 $unit" else "$n ${unit}s"
        val h = minutes / 60
        val m = minutes % 60
        return listOfNotNull(
            count(h, "hour").takeIf { h > 0 },
            count(m, "minute").takeIf { m > 0 }
        ).joinToString(" ")
    }

    /**
     * How far a place's clocks are from the phone's: "5h 30m behind", "3h ahead", "Same time",
     * or "Here" for the phone's own time zone. [ahead] is in minutes, below 0 for a place behind.
     */
    fun difference(ahead: Int, here: Boolean): String = when {
        here -> HERE
        ahead == 0 -> SAME_TIME
        ahead > 0 -> "${hoursAndMinutes(ahead)} ahead"
        else -> "${hoursAndMinutes(-ahead)} behind"
    }

    /** [difference] in little room, as hours and minutes with a sign: "−5:30", "+3:00", "±0:00", or "Here". */
    fun differenceShort(ahead: Int, here: Boolean): String = when {
        here -> HERE
        ahead == 0 -> "±0:00"
        else -> (if (ahead > 0) "+" else MINUS) + "${abs(ahead) / 60}:" + "${abs(ahead) % 60}".padStart(
            2,
            '0'
        )
    }

    /** [difference] for a screen reader, in whole words: "5 hours 30 minutes behind", "1 hour ahead", "same time", "here". */
    fun differenceSaid(ahead: Int, here: Boolean): String {
        val span = hoursAndMinutesSaid(abs(ahead))
        return when {
            here -> "here"
            ahead == 0 -> "same time"
            ahead > 0 -> "$span ahead"
            else -> "$span behind"
        }
    }

    /**
     * What a card writes beside or under a place, in four forms from the longest to the shortest:
     * its [difference], and its day when that is not the day here. A card writes one form for all
     * its places: the longest in which every place's words fit ([firstFitting]). The forms
     * line up between places, so a card that writes one place's difference as "−5:30" writes every
     * place's so.
     * - "5h 30m behind", "−5:30", "−5:30", then nothing.
     * - "10h 30m behind · Yesterday", "−10:30 · Yesterday", "−10:30 · Mon", then "Mon" alone.
     * - "Same time", "±0:00", "±0:00", then nothing. "Here", then nothing.
     * - The last form has no difference: where one place has no room for its difference, no place
     *   writes one, and a place on another day keeps only its day's name. Never a bare "+1".
     */
    fun placeLines(time: ZoneTime): List<String> {
        val long = difference(time.ahead, time.here)
        val short = differenceShort(time.ahead, time.here)
        val day = time.day?.replaceFirstChar { it.titlecase() }
            ?: return listOf(long, short, short, "")
        val name = time.dayName ?: day
        return listOf("$long · $day", "$short · $day", "$short · $name", name)
    }

    /** Which of [lines] (a place's [placeLines]) is the first that [fits]: its index, or the last one's where none does. */
    fun firstFitting(lines: List<String>, fits: (String) -> Boolean): Int =
        lines.indexOfFirst(fits).takeIf { it >= 0 } ?: lines.lastIndex

    /** A place's [lines] ([placeLines]) in a card's form, [level]. */
    fun formAt(lines: List<String>, level: Int): String = lines[level.coerceIn(0, lines.lastIndex)]

    /** A place's name. Without a label it is the last part of the zone's name: "Asia/Tokyo" is "Tokyo". */
    fun zoneLabel(zone: WidgetSpec.Zone): String =
        zone.label ?: zone.zone.substringAfterLast('/').replace('_', ' ')

    /** The pattern of a clock's time: "14:30" or "2:30 PM", and "14:30:05" or "2:30:05 PM" with [seconds]. */
    fun clockPattern(clock24: Boolean, seconds: Boolean): String = TimeFormats.clock(clock24, seconds)

    /** The most characters a time in [clockPattern] has: "22:30" is 5, "10:30:05 PM" is 11. */
    fun clockChars(clock24: Boolean, seconds: Boolean): Int =
        (if (clock24) 5 else 8) + (if (seconds) 3 else 0)

    /**
     * The time at each of [zones] at the moment [now] (milliseconds), written with [format], and
     * its day and its difference as seen from [here]. A zone the phone does not know is left out:
     * the parser has refused such a zone already, so this is only a guard.
     */
    fun zoneTimes(
        zones: List<WidgetSpec.Zone>,
        now: Long,
        here: ZoneId,
        format: DateTimeFormatter
    ): List<ZoneTime> =
        zoneTimesOf(places(zones), now, here, format)

    /** [zones] with their time zones, read once for a clock that ticks. A zone the phone does not know is left out. */
    fun places(zones: List<WidgetSpec.Zone>): List<Pair<WidgetSpec.Zone, ZoneId>> =
        zones.mapNotNull { zone ->
            runCatching { ZoneId.of(zone.zone) }.getOrNull()?.let { zone to it }
        }

    /**
     * [zoneTimes] for [places] whose time zones are read already ([places]).
     * - The difference is that of the two clocks at [now], so it follows summer time in both places.
     * - A place is [ZoneTime.here] when its zone is the phone's: the same name, or the same fixed
     *   offset ("UTC" and "GMT"). Another zone that keeps the same time has "Same time".
     */
    fun zoneTimesOf(
        places: List<Pair<WidgetSpec.Zone, ZoneId>>,
        now: Long,
        here: ZoneId,
        format: DateTimeFormatter
    ): List<ZoneTime> {
        val moment = Instant.ofEpochMilli(now)
        val local = moment.atZone(here)
        val today = local.toLocalDate()
        val home = here.normalized()
        // The day there by name, for a place on another day: "Tue".
        val weekday = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
        return places.map { (zone, id) ->
            val there = moment.atZone(id)
            val day = there.toLocalDate()
            val ahead = (there.offset.totalSeconds - local.offset.totalSeconds) / 60
            val isHere = id.normalized() == home || id.rules == here.rules
            when {
                day.isAfter(today) -> ZoneTime(
                    zoneLabel(zone),
                    there.format(format),
                    "tomorrow",
                    ahead,
                    isHere,
                    there.format(weekday)
                )

                day.isBefore(today) -> ZoneTime(
                    zoneLabel(zone),
                    there.format(format),
                    "yesterday",
                    ahead,
                    isHere,
                    there.format(weekday)
                )

                else -> ZoneTime(zoneLabel(zone), there.format(format), null, ahead, isHere)
            }
        }
    }

    /** The part of a day that a time of day is in, by fixed hours: no sunrise or sunset. */
    enum class DayPart { NIGHT, DAY, WORK }

    /** The part of the day at [minute] (0 to 1439): night before 06:00 and from 22:00, working hours from 09:00 to 18:00, day the rest. */
    fun dayPart(minute: Int): DayPart = when (minute) {
        in 9 * 60 until 18 * 60 -> DayPart.WORK
        in 6 * 60 until 22 * 60 -> DayPart.DAY
        else -> DayPart.NIGHT
    }

    /** A stretch of a day strip in one [part]: [from] and [to] are parts of the strip's length, from 0 to 1. */
    data class Stretch(val from: Float, val to: Float, val part: DayPart)

    /** A strip is read every quarter hour: every time zone is a whole number of quarter hours from another. */
    private const val QUARTERS = 96

    /**
     * The day strip of a place in [zone]: the phone's [day] from 00:00 to 24:00 by the clock in
     * [here], in stretches by the time of day at the place ([dayPart]). A summer-time change in
     * either place moves the stretches as the clocks move.
     */
    fun dayStrip(day: LocalDate, here: ZoneId, zone: ZoneId): List<Stretch> {
        val start = day.atStartOfDay()
        val parts = List(QUARTERS) { q ->
            val there = start.plusMinutes(q * 15L).atZone(here).withZoneSameInstant(zone)
            dayPart(there.hour * 60 + there.minute)
        }
        val out = ArrayList<Stretch>()
        var from = 0
        for (q in 1..QUARTERS) {
            if (q == QUARTERS || parts[q] != parts[from]) {
                out += Stretch(from / QUARTERS.toFloat(), q / QUARTERS.toFloat(), parts[from])
                from = q
            }
        }
        return out
    }

    /**
     * The hour that a tap at [x] on a day strip [width] wide picks: the nearest one, from 0 (00:00)
     * to 24 (the end of the day). With [rtl] the strip runs from the right, as the page reads.
     */
    fun hourAt(x: Float, width: Float, rtl: Boolean): Int {
        if (width <= 0f || x.isNaN()) return 0
        val along = (x / width).coerceIn(0f, 1f)
        return ((if (rtl) 1f - along else along) * 24).roundToInt()
    }

    /**
     * The hour a tap, or a sideways drag at [x], picks on a day strip [width] wide: the nearest whole
     * hour ([hourAt]), from 0 (00:00) to 23 (23:00) of the day shown.
     */
    fun pickedHourAt(x: Float, width: Float, rtl: Boolean): Int =
        hourAt(x, width, rtl).coerceAtMost(23)

    /** The moment of [hour] (0 to 24) on [day] in [here], in milliseconds. Hour 24 is 00:00 of the next day. */
    fun hourMoment(day: LocalDate, hour: Int, here: ZoneId): Long =
        day.atStartOfDay().plusHours(hour.coerceIn(0, 24).toLong()).atZone(here).toInstant()
            .toEpochMilli()

    /** Where the moment [at] (milliseconds) is on the day strip of [day] in [here], by the clock: 0 at 00:00, 1 at 24:00. */
    fun stripAt(at: Long, day: LocalDate, here: ZoneId): Float {
        val t = Instant.ofEpochMilli(at).atZone(here)
        val days = java.time.temporal.ChronoUnit.DAYS.between(day, t.toLocalDate())
        return ((days * 1440 + t.hour * 60 + t.minute) / 1440f).coerceIn(0f, 1f)
    }

    /** The hours written under a day strip: "00", "06", "12", "18" and "24", or "12 AM" to "12 AM" in 12-hour form. */
    fun hourMarks(clock24: Boolean, locale: Locale = Locale.getDefault()): List<String> {
        if (clock24) return listOf("00", "06", "12", "18", "24")
        val format = DateTimeFormatter.ofPattern("h a", locale)
        return listOf(0, 6, 12, 18, 0).map { java.time.LocalTime.of(it, 0).format(format) }
    }

    /** A digit is about this much of its font size wide. */
    private const val DIGIT_WIDTH = 0.62f

    /** The smallest font size of a clock's time, in dp. */
    private const val CLOCK_MIN_DP = 12

    /**
     * The font size, in dp, at which a time of [chars] characters fills [widthDp]: never under 12,
     * and never over [maxDp]. The size comes from the room and not from the text, so it does not
     * change as the digits do.
     */
    fun clockTextDp(widthDp: Int, chars: Int, maxDp: Int): Int =
        (widthDp / (chars.coerceAtLeast(1) * DIGIT_WIDTH)).toInt()
            .coerceIn(CLOCK_MIN_DP, maxOf(CLOCK_MIN_DP, maxDp))

    /**
     * How many of [count] places a wide box [widthDp] wide shows side by side. Each needs room for
     * its time at the smallest size, and at least 48 dp. The first places are kept.
     */
    fun clockColumns(count: Int, widthDp: Int, chars: Int): Int {
        val cell = maxOf(CONTROL_DP, (chars * DIGIT_WIDTH * CLOCK_MIN_DP + 0.5f).roundToInt())
        return ((widthDp + CONTROL_GAP_DP) / (cell + CONTROL_GAP_DP)).coerceIn(1, maxOf(1, count))
    }

    /** A row of a clock in a large box is at least this tall, in dp. */
    const val CLOCK_ROW_DP = 28

    /**
     * How many of [count] places a large box [heightDp] tall shows as rows, with [gapDp] between two.
     * A row is [rowDp] tall at least.
     */
    fun clockRows(count: Int, heightDp: Int, gapDp: Int = 0, rowDp: Int = CLOCK_ROW_DP): Int =
        ((heightDp + gapDp) / (maxOf(1, rowDp) + gapDp)).coerceIn(1, maxOf(1, count))

    /** What an agenda says with no event to show, when its description has no `empty` text. */
    const val NO_EVENTS = CardWords.NO_EVENTS

    /** One event of an agenda as its card writes it: [time] is "09:30", "all day" or "now", and for a todo "any time" or "overdue" ([CardWords.agendaTime]). */
    data class AgendaLine(val time: String, val event: WidgetSpec.Event)

    /**
     * One day of an agenda, its [date]: [label] is "Today", "Tomorrow" or the day ("Tue 20 Oct")
     * ([TimeFormats.dayName]). It has at least one line.
     */
    data class AgendaDay(val date: LocalDate, val label: String, val lines: List<AgendaLine>)

    /**
     * What an agenda shows at [now] (seconds): its events by day, in the time zone [zone].
     * - The days are today and the ones after it, as many as the description's `days`.
     * - An event that has ended is left out, with no run of the script. One with no `ends` is over
     *   when its day is.
     * - An event that began on an earlier day and still goes on is under Today.
     * - In a day, all-day events come first, then the others by their start.
     * - A time is written as [clock24] says ("14:30" or "2:30 PM"). An event with an end that has
     *   begun says "now".
     */
    fun agenda(
        spec: WidgetSpec.Agenda,
        now: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault()
    ): List<AgendaDay> {
        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        val clock = TimeFormats.clockFormat(clock24, locale)
        // The days and their events, as the card's `page.log` line has them too.
        return CardWords.agendaDays(spec, now, zone).map { (day, events) ->
            AgendaDay(
                day,
                TimeFormats.dayName(day, today, locale),
                events.map { e -> AgendaLine(CardWords.agendaTime(e, now, zone, clock), e) },
            )
        }
    }

    /**
     * How many of an agenda's events to draw in [heightDp]. [perDay] is the number of events of each
     * day. An event is [rowDp] tall, and a day's first event takes [headDp] more for the day's
     * heading (0 when the heading fits inside that row).
     * - A heading is never drawn without an event under it.
     * - When events are left out, [moreDp] is kept free for the "+3 more" line.
     * - With any event at all, the first one is drawn, however low the box.
     */
    fun agendaShown(perDay: List<Int>, heightDp: Int, headDp: Int, rowDp: Int, moreDp: Int): Int {
        val total = perDay.sum()
        var used = 0
        var shown = 0
        for (count in perDay) {
            for (i in 0 until count) {
                val cost = rowDp + if (i == 0) headDp else 0
                val after = if (shown + 1 < total) moreDp else 0
                if (used + cost + after > heightDp) return maxOf(shown, 1)
                used += cost
                shown++
            }
        }
        return shown
    }

    /** The words a media card's three buttons hand to `onTap`, as a tap's `args`. */
    const val MEDIA_PREV = "prev"
    const val MEDIA_TOGGLE = "toggle"
    const val MEDIA_NEXT = "next"

    /** The words of a media card's Play with nothing playing ([WidgetSpec.Media.lastPlayed]): it plays the last track again. */
    const val MEDIA_RESUME = "resume"

    /** The words that move a media card's track to [ms], in milliseconds: its bar hands them over on release. */
    fun mediaSeek(ms: Long): String = "seek $ms"

    /** What a media card says over the track with nothing playing ([WidgetSpec.Media.lastPlayed]). */
    const val LAST_PLAYED = "Last played"

    /** Whether a media card's bar moves the track: the player can seek, the length is known, and something is playing or paused. */
    fun mediaSeeks(spec: WidgetSpec.Media): Boolean =
        spec.canSeek && spec.duration > 0 && !spec.lastPlayed

    /** How far a media card's two skip buttons move the track, in milliseconds. */
    const val MEDIA_SKIP_MS = 10_000L

    /** Where a skip of [by] milliseconds from [at] lands: inside the track, which is [duration] long. */
    fun skipTarget(at: Long, by: Long, duration: Long): Long = (at + by).coerceIn(0, duration.coerceAtLeast(0))

    /** The place in a track [duration] long, in whole milliseconds, that a bar at [fraction] (0 to 1) stands for. */
    fun seekTarget(fraction: Float, duration: Long): Long {
        if (duration <= 0) return 0
        val f = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
        return (f.toDouble() * duration).roundToLong().coerceIn(0, duration)
    }

    /** The big line of a media card: the title, or the app's name when the player gives none. */
    fun mediaTitle(spec: WidgetSpec.Media): String =
        spec.title?.takeIf { it.isNotBlank() } ?: spec.app

    /** The small line of a media card: "Artist · App". The app is left out where it is the big line. */
    fun mediaLine(spec: WidgetSpec.Media): String =
        listOfNotNull(
            spec.artist?.takeIf { it.isNotBlank() },
            spec.app.takeIf { !spec.title.isNullOrBlank() && it.isNotBlank() }).joinToString(" · ")

    /**
     * Where playback is at [now], in milliseconds: from 0 to the duration, when that is known.
     * It moves only while playing, at the player's speed, from the last position the player gave.
     */
    fun mediaPosition(spec: WidgetSpec.Media, now: Long): Long {
        val speed = spec.speed.takeIf { it.isFinite() } ?: 1f
        val moved =
            if (spec.playing) ((now - spec.positionAt).coerceAtLeast(0) * speed.toDouble()) else 0.0
        val at = (spec.position + moved).coerceIn(0.0, Long.MAX_VALUE.toDouble()).toLong()
        return if (spec.duration > 0) at.coerceAtMost(spec.duration) else at
    }

    /** How far through the track playback is at [now], from 0 to 1. Null when the length is not known. */
    fun mediaFraction(spec: WidgetSpec.Media, now: Long): Float? =
        if (spec.duration > 0) (mediaPosition(spec, now).toDouble() / spec.duration).toFloat()
            .coerceIn(0f, 1f) else null

    /** A position or a length as players write it: "0:07", "3:45", "1:02:03". */
    fun mediaTime(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return if (s >= HOUR) String.format(
            Locale.ROOT,
            "%d:%02d:%02d",
            s / HOUR,
            s % HOUR / 60,
            s % 60
        )
        else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
    }

    /** The least width of a media card's texts beside its buttons, in dp. */
    private const val MEDIA_TEXT_DP = 96

    /**
     * How many of a media card's three buttons a box [widthDp] wide has: 3 (previous, play or pause,
     * next), 2 (play or pause, next) or 1 (play or pause). A button is 48 dp, with 4 dp between two.
     * With [besideText] the texts are in the same row and keep [MEDIA_TEXT_DP].
     *
     * With [skips], a track that can be moved in ([mediaSeeks]), it is 5 where all five fit: 10 seconds
     * back and 10 seconds forward are beside play or pause. Texts in the same row then keep twice as much.
     */
    fun mediaButtons(widthDp: Int, besideText: Boolean, skips: Boolean = false): Int {
        val fit = (mediaRoom(widthDp, besideText) + 4) / (CONTROL_DP + 4)
        val five = (mediaRoom(widthDp, besideText) - (if (besideText) MEDIA_TEXT_DP else 0) + 4) / (CONTROL_DP + 4) >= 5
        return if (skips && five) 5 else fit.coerceIn(1, 3)
    }

    /** The width the buttons of a media card [widthDp] wide have, in dp. */
    private fun mediaRoom(widthDp: Int, besideText: Boolean) =
        widthDp - if (besideText) MEDIA_TEXT_DP + CONTROL_GAP_DP else 0

    /** The play or pause button is up to this much wider than the others, in dp, where there is room. */
    private const val PLAY_EXTRA_DP = 16

    /**
     * How wide the play or pause button is, in dp, beside [count] - 1 others ([mediaButtons]): 48 dp
     * like the others, and up to [PLAY_EXTRA_DP] more with the room that is left. It is the main one.
     */
    fun mediaPlayDp(widthDp: Int, besideText: Boolean, count: Int): Int {
        val buttons = count * CONTROL_DP + (count - 1) * 4
        return CONTROL_DP + (mediaRoom(widthDp, besideText) - buttons).coerceIn(0, PLAY_EXTRA_DP)
    }

    /** How long a switch shows "working" after a tap, with no answer from its script, in milliseconds. */
    const val WORKING_MS = 10_000L

    /** The view model starts at most one run in this time for a tap with the same arguments, in milliseconds. */
    const val TAP_WINDOW_MS = 2_000L

    /**
     * True for a tap at [now] that comes too soon after the last one with the same arguments, at
     * [last] (null for none). The view model starts no run for such a tap, so a switch does not
     * show "working" for it. Both times are on one clock that never goes back.
     */
    fun tooSoon(last: Long?, now: Long): Boolean =
        last != null && now - last in 0 until TAP_WINDOW_MS

    /**
     * The small line of a card about its content. [said] is the same for a screen reader, with whole
     * words. [asked]: the card's Last updated is on ([com.mtwabpin.kolahal.widgets.WidgetParts.UPDATED]),
     * so the line shows wherever the card has room for it ([UpdatedLine]), not only on a large card.
     */
    data class Footer(val text: String, val said: String, val failed: Boolean, val asked: Boolean = false)


    /**
     * How long ago [then] was at [now], both in milliseconds: "just now", "5 min ago", "2 h ago",
     * "3 d ago". With [whole], in whole words: "5 minutes ago", "1 hour ago".
     */
    fun age(then: Long, now: Long, whole: Boolean = false): String {
        val seconds = (now - then) / 1000
        fun words(n: Long, short: String, long: String) =
            if (!whole) "$n $short ago" else if (n == 1L) "1 $long ago" else "$n ${long}s ago"
        return when {
            seconds < 60 -> "just now"
            seconds < HOUR -> words(seconds / 60, "min", "minute")
            seconds < DAY -> words(seconds / HOUR, "h", "hour")
            else -> words(seconds / DAY, "d", "day")
        }
    }

    /**
     * When content set at [then] was last updated, seen at [now], both in milliseconds: the [age]
     * under a day ("Updated just now", "Updated 3 min ago", "Updated 2 h ago"), then the day it was
     * ("Updated yesterday", "Updated Tue 20 Oct", with the year when it was another year). With
     * [whole], the age in whole words for a screen reader: "Updated 3 minutes ago".
     */
    fun updated(
        then: Long,
        now: Long,
        zone: ZoneId,
        whole: Boolean = false,
        locale: Locale = Locale.getDefault()
    ): String {
        if (now - then < DAY * 1000) return "Updated ${age(then, now, whole)}"
        val day = Instant.ofEpochMilli(then).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return "Updated " + if (day == today.minusDays(1)) "yesterday"
        else day.format(TimeFormats.dayFormat(day.year, today.year, locale))
    }

    /**
     * The footer of a card at [now] (milliseconds), or null for a card with nothing to say. There is
     * one line at most, whatever applies.
     * - The last run failed: "Failed 10:42", or "Failed 2 d ago" when that was not today. The content
     *   that was there stays on the card.
     * - The content is [old], or the card's Last updated is on ([always]): when it was set ([updated]),
     *   "Updated 2 h ago".
     * - Else, current content has no footer.
     */
    fun footer(
        hasContent: Boolean,
        old: Boolean,
        setAt: Long,
        triedAt: Long,
        failed: Boolean,
        now: Long,
        zone: ZoneId,
        clock24: Boolean,
        always: Boolean = false
    ): Footer? {
        if (failed) {
            val at = Instant.ofEpochMilli(triedAt).atZone(zone)
            // The time of day as the clock setting writes it, as everywhere else.
            val time = TimeFormats.clockFormat(clock24).format(at)
            val today = at.toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return if (today) Footer("Failed $time", "Failed at $time", failed = true, asked = always)
            else Footer(
                "Failed ${age(triedAt, now)}",
                "Failed ${age(triedAt, now, whole = true)}",
                failed = true,
                asked = always
            )
        }
        return if (hasContent && (old || always)) Footer(
            updated(setAt, now, zone),
            updated(setAt, now, zone, whole = true),
            failed = false,
            asked = always
        ) else null
    }

    /** The first line of an error with something on it, for a card with nothing else to show. */
    fun firstLine(error: String?): String? =
        error?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }

    /**
     * The badge of a large card whose content has no icon: the first letter or digit of [title], as
     * a capital. Null for a title with none.
     */
    fun badgeLetter(title: String): String? =
        title.firstOrNull { it.isLetterOrDigit() }?.uppercase()

    /** The last line of a failed run's log line: a tap on that line opens the editor at the line. */
    private val EDIT_LINE = Regex("""Tap to edit (\S+\.(?:lua|js), )?line (\d+)""")

    /**
     * A failed run's error as a card shows it: its first line ([firstLine]) without what only the
     * log line can do. The stored error is the log line's text, such as "weather: attempt to index
     * a nil value", then "Tap to edit line 7" on the last line. A tap on that line edits the script
     * or allows an item. A tap on the card runs the script again, or opens the Scripts screen after
     * a switch stopped the run, so the card promises no more.
     * "Tap to edit line 7" on the last line adds "(line 7)" to the first, and "Tap to edit days.lua, line 7" adds "(days.lua, line 7)".
     */
    fun cardError(error: String?): String? {
        val line = firstLine(error) ?: return null
        val edit = error.orEmpty().lines().drop(1).lastOrNull()?.trim()
            ?.let { EDIT_LINE.matchEntire(it) }?.let { " (${it.groupValues[1]}line ${it.groupValues[2]})" }.orEmpty()
        return line + edit
    }

    /**
     * How many of [count] rows to draw in [heightDp], each [rowDp] tall, with [gapDp] between two.
     * When rows are left out, [moreDp] is kept free for the "+3 more" line, as long as one row still
     * fits above it. A card with a title line says "+3 more" there, and keeps no room: [moreDp] 0.
     */
    fun rowsShown(count: Int, heightDp: Int, rowDp: Int, moreDp: Int, gapDp: Int = 0): Int {
        if (count <= 0 || rowDp <= 0) return 0
        val step = rowDp + gapDp
        // n rows take n * step - gapDp.
        if (count * step - gapDp <= heightDp) return count
        val aboveMore = (heightDp + gapDp - moreDp) / step
        return if (aboveMore >= 1) aboveMore else ((heightDp + gapDp) / step).coerceIn(1, count)
    }

    /** A list's rows grow to share a box's height up to this height, in dp ([rowHeight]). */
    const val ROW_MAX_DP = 56

    /**
     * The height of each of a list's rows, in dp. [shown] of [count] rows are drawn ([rowsShown]),
     * each at least [rowDp] tall, with [gapDp] between two, in a box [heightDp] tall.
     * - They grow to share the box's height evenly, up to [maxDp]: a short list fills its
     *   card, and so do the rows of a long one before "+3 more", as the mockup has them.
     * - When some are left out, [moreDp] is kept for the "+3 more" line under them (0 where it is
     *   elsewhere, as at the end of the name line).
     * - A row never gets smaller than [rowDp].
     */
    fun rowHeight(count: Int, shown: Int, heightDp: Float, rowDp: Int, gapDp: Int = 0, moreDp: Int = 0, maxDp: Int = ROW_MAX_DP): Float {
        if (shown <= 0) return rowDp.toFloat()
        val room = heightDp - if (shown < count) moreDp else 0
        val share = (room + gapDp) / shown - gapDp
        return share.coerceIn(rowDp.toFloat(), maxOf(rowDp, maxDp).toFloat())
    }

    /**
     * The height of a row of text, in dp: [leastDp], or the lines it holds ([linesDp], their line
     * heights at the phone's font size in whole dp) when they are taller. At the usual font size a
     * row keeps [leastDp]. With a larger font it grows, and [rowsShown] counts fewer rows.
     */
    fun textRowDp(leastDp: Int, linesDp: Int): Int = maxOf(leastDp, linesDp)

    /** Whether the "+3 more" line fits under [shown] rows ([rowsShown]). */
    fun showsMore(
        count: Int,
        shown: Int,
        heightDp: Int,
        rowDp: Int,
        moreDp: Int,
        gapDp: Int = 0
    ): Boolean =
        shown < count && shown * (rowDp + gapDp) - gapDp + moreDp <= heightDp
}
