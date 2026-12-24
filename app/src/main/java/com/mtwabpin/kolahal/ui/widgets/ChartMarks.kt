// LAST_UPDATED: [2026-12-24 Thu 15:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec

/**
 * A chart's marks and goal on its plot ([Plot]): what each size and look draws of them, and where
 * the marks' labels go. Pure, so JVM tests cover it.
 */
internal object ChartMarks {
    /** The room a plot keeps at its top for the marks' labels, in dp. */
    const val TOP_DP = 14

    /** The room between two labels, in dp: closer, they touch. */
    const val GAP_DP = 4

    /** What a plot draws of a chart's [WidgetSpec.Chart.marks] and [WidgetSpec.Chart.goal]. */
    data class Shown(
        val marks: List<WidgetSpec.ChartMark> = emptyList(),
        val goal: WidgetSpec.ChartGoal? = null,
        /** With the labels: a large card's. A wide one has the rings and the goal's line only. */
        val words: Boolean = false,
    ) {
        companion object {
            val NONE = Shown()
        }
    }

    /**
     * What a plot of [spec] in [box] draws: in a large card both with their labels, in a wide one
     * the rings and the goal's line, in a small (1×1) one neither. Dots draw neither: they have no
     * height scale. Plain, Tonal and Split.
     * - On a plugin's [page], a large card whose chart has no marks of its own calls out its highest
     *   point as a mark, and a line its lowest too, with their words ([ChartPoints.called]).
     */
    fun shown(spec: WidgetSpec.Chart, box: WidgetSizes.Box, page: Boolean = false): Shown {
        if (spec.style == "dots" || box == WidgetSizes.Box.SMALL) return Shown.NONE
        val own = spec.marks.sortedBy { it.at }
        return Shown(
            marks = if (page && box == WidgetSizes.Box.LARGE && own.isEmpty()) ChartPoints.called(spec) else own,
            goal = spec.goal,
            words = box == WidgetSizes.Box.LARGE,
        )
    }

    /**
     * Bold's and Shape's: the goal's line only, without its label, and no marks. A small card and
     * dots have none, as in [shown].
     */
    fun goalOnly(spec: WidgetSpec.Chart, box: WidgetSizes.Box): Shown =
        if (spec.style == "dots" || box == WidgetSizes.Box.SMALL) Shown.NONE else Shown(goal = spec.goal)

    /**
     * Whether a bar is in full color, the others lighter ([olderBars]): the last one, as the latest value
     * is the news, one that is marked and one that is picked. Without [highlight] ([WidgetSpec.Chart.highlight])
     * the last is as the others are; then all are in full color, unless a mark or a pick calls one out ([called]).
     */
    fun full(last: Boolean, highlight: Boolean, marked: Boolean = false, picked: Boolean = false, called: Boolean = false): Boolean =
        marked || picked || if (highlight) last else !called

    /**
     * Where the marks' labels go: the left edge of each one that shows, or null.
     * - [centers] are where each label would have its middle (over its point), [widths] its width,
     *   null for a mark without a label, both in px and in the order of the points marked.
     * - A label is held inside [room], the plot's width.
     * - Two that would come closer than [gap]: the later one shows. The earlier keeps its ring.
     */
    fun place(centers: List<Float>, widths: List<Float?>, room: Float, gap: Float): List<Float?> {
        val lefts = arrayOfNulls<Float>(centers.size)
        val kept = mutableListOf<Pair<Float, Float>>()
        // The latest first: it is the one that shows when two touch.
        for (i in centers.indices.reversed()) {
            val w = widths.getOrNull(i) ?: continue
            val left = (centers[i] - w / 2).coerceIn(0f, (room - w).coerceAtLeast(0f))
            val right = left + w
            if (kept.any { (l, r) -> left < r + gap && right + gap > l }) continue
            kept += left to right
            lefts[i] = left
        }
        return lefts.toList()
    }
}
