// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.widgets.WidgetSpec
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What a chart ([WidgetSpec.Chart]) says of its points, apart from how a look draws them. Pure, so
 * JVM tests cover it.
 */
internal object ChartPoints {
    /**
     * Whether a large chart (or a Plain or Tonal stat or countdown, [NameOverLabel]) has its [title]
     * over it as its name: it has a [label] of its own that is another text. Without a label the
     * title is the label already.
     */
    fun titled(title: String?, label: String?): Boolean =
        !title.isNullOrBlank() && !label.isNullOrBlank() && !title.trim().equals(label.trim(), ignoreCase = true)

    /** The slots of [spec]'s plot: one a point of its longest series, or one a point ([ChartLines.slots]). */
    fun slots(spec: WidgetSpec.Chart): Int =
        if (spec.series.isEmpty()) spec.points.size else ChartLines.slots(spec.series.map { it.points })

    /**
     * The chart's `empty` words while its plot has nothing to draw: fewer than two slots for a line or
     * bars, no point for dots. Null when it has something to draw, or no such words: the plot draws
     * what it has, as a chart without them does.
     */
    fun emptyWords(spec: WidgetSpec.Chart): String? {
        val words = spec.empty ?: return null
        val nothing = if (spec.style == "dots") spec.points.isEmpty() else slots(spec) < 2
        return words.takeIf { nothing }
    }

    /**
     * Whether [spec]'s `labels` name each point: one for each slot, as the parser keeps them
     * (WidgetParser.chartLabels). Two for a chart of two points name both. Dots have the days of the
     * week instead.
     */
    fun named(spec: WidgetSpec.Chart): Boolean =
        spec.style != "dots" && spec.labels.isNotEmpty() && spec.labels.size == slots(spec)

    /** The name of [slot] when [spec] names each point ([named]); null for none, or an empty one. */
    fun nameOf(spec: WidgetSpec.Chart, slot: Int): String? =
        if (named(spec)) spec.labels.getOrNull(slot)?.takeIf { it.isNotBlank() } else null

    /** Whether [spec]'s points have more to say than their numbers: a name each, or words. */
    fun hasWords(spec: WidgetSpec.Chart): Boolean =
        named(spec) || spec.texts.isNotEmpty() || spec.series.any { it.texts.isNotEmpty() }

    /** Point [index] of [points] in words: its text of [texts] ("3h 41m"), else its number ([WidgetWords.num]). */
    fun wordOf(points: List<Float>, texts: List<String>, index: Int): String =
        texts.getOrNull(index)?.takeIf { it.isNotBlank() } ?: WidgetWords.num(points[index])

    /** The place of the highest of [points], the latest of equal ones; null for none. */
    fun highest(points: List<Float>): Int? = points.indices.lastOrNull { i -> points.all { it <= points[i] } }

    /** The place of the lowest of [points], the latest of equal ones; null for none. */
    fun lowest(points: List<Float>): Int? = points.indices.lastOrNull { i -> points.all { it >= points[i] } }

    /**
     * A series of [spec] ([points], with its [texts]) in words for a screen reader, each point said by
     * its words and its name: "7 values, from 1h 36m (Sat) to 5h 12m (Thu), the latest 3h 41m (Sun)".
     * Without names and words it is [WidgetWords.chartSummary]'s "7 values, from 96 to 312, the
     * latest 221". A series of fewer points than the plot's slots ends at the last slot, as it is drawn.
     */
    fun summary(spec: WidgetSpec.Chart, points: List<Float>, texts: List<String>): String {
        val slots = slots(spec)
        fun said(i: Int): String {
            val name = nameOf(spec, ChartLines.slotOf(i, points.size, slots))
            val words = wordOf(points, texts, i)
            return if (name == null) words else "$words ($name)"
        }
        return when (points.size) {
            0 -> "No values"
            1 -> "1 value: ${said(0)}"
            else -> "${points.size} values, from ${said(lowest(points) ?: 0)} to ${said(highest(points) ?: 0)}, the latest ${said(points.lastIndex)}"
        }
    }

    /**
     * The points a page calls out on [spec]'s plot, as marks ([ChartMarks.shown]): a line's highest and
     * lowest, each labeled with its words ([wordOf]), in the order of the points; bars' highest alone.
     * Marks' labels sit on the plot's top line, where the lowest bar's would read as its tall
     * neighbor's value; a line has a hairline from each label down to its point. They count the first
     * series' points, as marks do. None for dots, for points without names or words ([hasWords]), and
     * where all are equal.
     */
    fun called(spec: WidgetSpec.Chart): List<WidgetSpec.ChartMark> {
        if (spec.style == "dots" || !hasWords(spec)) return emptyList()
        val points = spec.points
        val texts = spec.series.firstOrNull()?.texts ?: spec.texts
        val high = highest(points) ?: return emptyList()
        val low = lowest(points) ?: return emptyList()
        if (points[high] == points[low]) return emptyList()
        val shown = if (spec.style == "bars") listOf(high) else listOf(low, high)
        return shown.sorted().map { WidgetSpec.ChartMark(it + 1, wordOf(points, texts, it)) }
    }

    /**
     * Which names go along the bottom of a plot, and where: every one, or every second, third and so
     * on, counted back from the last, so the newest is always named. The smallest step at which no two
     * come closer than [gap] wins. [centers] are where each name would have its middle (under its
     * point), [widths] its width, both in px; a name is held inside [room], the plot's width. Gives
     * each name shown as its place and its left edge, the oldest first.
     */
    fun bottomNames(centers: List<Float>, widths: List<Float>, room: Float, gap: Float): List<Pair<Int, Float>> {
        val count = minOf(centers.size, widths.size)
        if (count == 0) return emptyList()
        for (step in 1..count) {
            val shown = (count - 1 downTo 0 step step).toList().asReversed()
            var right = Float.NEGATIVE_INFINITY
            val placed = ArrayList<Pair<Int, Float>>()
            for (i in shown) {
                val left = (centers[i] - widths[i] / 2).coerceIn(0f, (room - widths[i]).coerceAtLeast(0f))
                if (left < right + gap) break
                placed += i to left
                right = left + widths[i]
            }
            if (placed.size == shown.size) return placed
        }
        return emptyList()
    }

    /** What the head of a chart says while a point is picked: [value] in the value's place, [name] in the label's. */
    data class Picked(val value: String, val name: String?)

    /**
     * The line a large chart without a value says a [pick] on, in its label's place: the point's
     * words in bold in [ink], then its name, two spaces after: "1h 49m  Wed 18 Nov".
     */
    fun pickedLine(pick: Picked, ink: Color): AnnotatedString = buildAnnotatedString {
        withStyle(SpanStyle(color = ink, fontWeight = FontWeight.Bold)) { append(pick.value) }
        pick.name?.takeIf { it.isNotEmpty() }?.let { append("  $it") }
    }

    /**
     * What [spec]'s head says while [slot] is picked ([Picked]): the point's words ([wordOf]), and its
     * name ([nameOf]). With series, each series' words at that slot after its label ("High 14°, Low
     * 6°"); a series that has no point there is left out.
     */
    fun picked(spec: WidgetSpec.Chart, slot: Int): Picked {
        val name = nameOf(spec, slot)
        if (spec.series.isEmpty()) {
            val i = slot.coerceIn(0, (spec.points.size - 1).coerceAtLeast(0))
            return Picked(if (spec.points.isEmpty()) "" else wordOf(spec.points, spec.texts, i), name)
        }
        val slots = slots(spec)
        val each = spec.series.mapNotNull { s ->
            val i = slot - (slots - s.points.size)
            if (i in s.points.indices) "${s.label} ${wordOf(s.points, s.texts, i)}" else null
        }
        return Picked(each.joinToString(", "), name)
    }

    /** What a screen reader says of [slot]: its name, then its words ("Sat 5 Dec, 3h 41m"). */
    fun said(spec: WidgetSpec.Chart, slot: Int): String = said(picked(spec, slot))

    /** What a screen reader says of a [picked] point: its name, then its words. */
    fun said(picked: Picked): String = listOfNotNull(picked.name, picked.value.ifEmpty { null }).joinToString(", ")

    /**
     * What the head of a chart of dots says while dot [index] is picked: its words ([wordOf]; for days
     * done or not, "Done" or "Not done"), and its day as seen from [today] ("Today", "Yesterday",
     * "Tue 8 Dec" in [locale]; [TimeFormats.dayLabel]), the last dot on [last].
     */
    fun dotPicked(spec: WidgetSpec.Chart, index: Int, last: LocalDate, today: LocalDate, locale: Locale): Picked {
        val points = spec.points
        val i = index.coerceIn(0, (points.size - 1).coerceAtLeast(0))
        val words = spec.texts.getOrNull(i)?.takeIf { it.isNotBlank() } ?: when {
            points.isEmpty() -> ""
            DotCalendar.yesNo(points) -> if (points[i] == 1f) DONE else NOT_DONE
            else -> WidgetWords.num(points[i])
        }
        return Picked(words, TimeFormats.dayLabel(DotCalendar.dayOf(i, points.size, last), today, locale, capital = true))
    }

    /**
     * The widths of the first and the last label under a plot ([EndLabels]), which would take [first] and
     * [last], in [room] with [gap] between them. Where both don't fit, a label up to half the room keeps
     * its width and the other has the rest; two longer ones have half each. A label of no width takes no gap.
     */
    fun endWidths(first: Int, last: Int, room: Int, gap: Int): Pair<Int, Int> {
        if (first == 0 || last == 0) return minOf(first, room) to minOf(last, room)
        val both = (room - gap).coerceAtLeast(0)
        val half = both / 2
        return when {
            first + last <= both -> first to last
            last <= half -> both - last to last
            first <= half -> first to both - first
            else -> half to half
        }
    }

    /** What a picked day of yes-or-no dots says when it was done ([dotPicked]). */
    const val DONE = "Done"

    /** What a picked day of yes-or-no dots says when it wasn't. */
    const val NOT_DONE = "Not done"

    /**
     * The slot a screen reader's step from [at] goes to, of [slots], for its [target]: at least one
     * slot toward it, as a step of an adjustable item may be smaller than one slot.
     */
    fun step(at: Int, target: Float, slots: Int): Int {
        val to = if (target.isNaN()) at else target.roundToInt()
        val next = when {
            target > at -> maxOf(at + 1, to)
            target < at -> minOf(at - 1, to)
            else -> at
        }
        return next.coerceIn(0, (slots - 1).coerceAtLeast(0))
    }
}
