// LAST_UPDATED: [2026-12-12 Sat 01:40]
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
}
