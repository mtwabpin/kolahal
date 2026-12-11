// LAST_UPDATED: [2026-12-12 Sat 01:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A chart's series ([WidgetSpec.Chart.series]) on its plot ([Plot]): which a size and a look draw,
 * their colors and dashes, where they sit on the one scale, and where the legend goes. Pure, so JVM
 * tests cover it.
 * - Plain, Tonal and Split draw every series: lines, or a group of bars a slot. A 1×1 card draws
 *   the first only. Bold and Shape draw the first only, as their pills hold one number a point.
 * - Series of different lengths line up at their newest point, at the right: a slot a point of the
 *   longest one.
 */
internal object ChartLines {
    /** How a series' line is drawn: the first solid, the second dashed, the third dotted, so they part without color too. */
    enum class Dash { SOLID, DASHED, DOTTED }

    /** The thickest a bar of a group is, in dp, when a chart has series. One series' bars go to 24. */
    const val GROUP_BAR_DP = 12

    /** The room between two bars of a group, in dp. */
    const val GROUP_GAP_DP = 1

    /** A series as a plot draws it: its points, its role and its dash. */
    data class Line(
        val points: List<Float>,
        val role: StyledText.ColorRole,
        val dash: Dash,
        val label: String,
    )

    /** Where a large card's legend goes. */
    enum class Legend {
        /** No legend: a chart of one series, a wide or a 1×1 card, Bold and Shape. */
        NONE,

        /** At the end of the label's line: a 4×2 card. */
        END,

        /** In the label's place: a 2×2 card, too narrow for both. A screen reader still hears the label. */
        INSTEAD,
    }

    /** The dash of the series at [index]. */
    fun dash(index: Int): Dash = when (index) {
        0 -> Dash.SOLID
        1 -> Dash.DASHED
        else -> Dash.DOTTED
    }

    /**
     * The roles of series that [given] these roles, null for the default. The defaults are the card's
     * role [card], then link, then warn, in the series' order. One that another series has already
     * gives way to the first of these (then info, good, bad) that none has, so two series share a
     * color only when the script says so.
     */
    fun roles(card: StyledText.ColorRole, given: List<StyledText.ColorRole?>): List<StyledText.ColorRole> {
        val order = listOf(
            card,
            StyledText.ColorRole.LINK,
            StyledText.ColorRole.WARN,
            StyledText.ColorRole.INFO,
            StyledText.ColorRole.GOOD,
            StyledText.ColorRole.BAD,
            StyledText.ColorRole.ACCENT,
        ).distinct()
        val taken = given.filterNotNull().toMutableSet()
        return given.mapIndexed { i, role ->
            role ?: (order.getOrNull(i)?.takeIf { it !in taken } ?: order.firstOrNull { it !in taken } ?: order[i % order.size])
                .also { taken += it }
        }
    }

    /** Every series of [spec] as a plot draws it, with [card] the card's role. Empty for a chart of one series. */
    fun lines(spec: WidgetSpec.Chart, card: StyledText.ColorRole): List<Line> {
        val roles = roles(card, spec.series.map { it.color })
        return spec.series.mapIndexed { i, s -> Line(s.points, roles[i], dash(i), s.label) }
    }

    /**
     * The series a Plain, Tonal or Split plot of [spec] in [box] draws: all of them, but in a 1×1
     * card none (the plot draws the first, as a chart of one). Dots never have series.
     */
    fun shown(spec: WidgetSpec.Chart, box: WidgetSizes.Box, card: StyledText.ColorRole): List<Line> =
        if (spec.style == "dots" || box == WidgetSizes.Box.SMALL) emptyList() else lines(spec, card)

    /**
     * Where the legend of [spec] goes in Plain, Tonal and Split, in a [box] [widthDp] wide: at the
     * end of the label's line from [wideFrom] (a 4×2), in its place under it (a 2×2). A wide and a
     * 1×1 card have none: no room.
     */
    fun legend(spec: WidgetSpec.Chart, box: WidgetSizes.Box, widthDp: Float, wideFrom: Float): Legend = when {
        spec.series.isEmpty() || spec.style == "dots" || box != WidgetSizes.Box.LARGE -> Legend.NONE
        widthDp >= wideFrom -> Legend.END
        else -> Legend.INSTEAD
    }

    /** The number of slots on the plot: one a point of the longest series. */
    fun slots(lines: List<List<Float>>): Int = lines.maxOfOrNull { it.size } ?: 0

    /** The slot of point [index] of a series of [count] points, on a plot of [slots]: the newest is at the last slot. */
    fun slotOf(index: Int, count: Int, slots: Int): Int = slots - count + index

    /**
     * The slot under [x] on a plot [width] wide of [slots] slots, as [Plot] draws them (px): for bars,
     * the slot it is in; for a line, the nearest point, the first at [start] and the last at [end].
     * Held to the plot's slots.
     */
    fun slotAt(x: Float, width: Float, slots: Int, bars: Boolean, start: Float, end: Float): Int {
        if (slots <= 1) return 0
        val at = if (bars) {
            if (width <= 0f) return slots - 1
            floor(x / (width / slots)).toInt()
        } else {
            if (end <= start) return slots - 1
            ((x - start) / (end - start) * (slots - 1)).roundToInt()
        }
        return at.coerceIn(0, slots - 1)
    }

    /**
     * The one scale of [lines], each series' points: every point of each counts, with the [goal]
     * ([WidgetWords.scale]). With one series, its own scale.
     */
    fun scale(lines: List<List<Float>>, min: Float?, max: Float?, bars: Boolean, goal: Float? = null): Pair<Float, Float> =
        WidgetWords.scale(lines.flatten(), min, max, bars, goal)

    /**
     * The width of each bar of a group of [count] in a [slot] with [gap] between groups: at most
     * [most], with [inner] between the bars of a group. At least 1.
     */
    fun groupBar(slot: Float, gap: Float, count: Int, most: Float, inner: Float): Float =
        ((slot - gap) / count - inner).coerceIn(1f, most.coerceAtLeast(1f))
}
