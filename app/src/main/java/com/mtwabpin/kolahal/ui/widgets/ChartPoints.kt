// LAST_UPDATED: [2026-12-12 Sat 01:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetSpec

/**
 * What a chart ([WidgetSpec.Chart]) says of its points, apart from how a look draws them. Pure, so
 * JVM tests cover it.
 */
internal object ChartPoints {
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
}
