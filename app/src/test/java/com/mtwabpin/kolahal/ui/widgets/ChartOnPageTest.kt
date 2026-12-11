// LAST_UPDATED: [2026-12-12 Sat 01:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a large chart on a plugin's page adds: its highest and lowest called out, names along the bottom. */
class ChartOnPageTest {
    private val week = listOf(192f, 245f, 131f, 312f, 208f, 96f, 221f)
    private val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val words = listOf("3h 12m", "4h 5m", "2h 11m", "5h 12m", "3h 28m", "1h 36m", "3h 41m")
    private val bars = WidgetSpec.Chart(WidgetBase(), week, style = "bars", labels = days, texts = words)

    /** The highest and the lowest, as marks with their words, in the order of the points. */
    @Test
    fun aPageCallsOutTheHighestAndTheLowest() {
        assertEquals(
            listOf(WidgetSpec.ChartMark(4, "5h 12m"), WidgetSpec.ChartMark(6, "1h 36m")),
            ChartMarks.shown(bars, WidgetSizes.Box.LARGE, page = true).marks,
        )
        // Names alone call them out with their numbers.
        assertEquals(
            listOf(WidgetSpec.ChartMark(4, "312"), WidgetSpec.ChartMark(6, "96")),
            ChartPoints.called(bars.copy(texts = emptyList())),
        )
    }

    /** Only on a page, only large, only with names or words; a plugin's own marks take their place. */
    @Test
    fun theCallOutsAreAPagesAlone() {
        assertEquals(emptyList<WidgetSpec.ChartMark>(), ChartMarks.shown(bars, WidgetSizes.Box.LARGE).marks)
        assertEquals(emptyList<WidgetSpec.ChartMark>(), ChartMarks.shown(bars, WidgetSizes.Box.WIDE, page = true).marks)
        assertEquals(emptyList<WidgetSpec.ChartMark>(), ChartPoints.called(bars.copy(labels = listOf("Mon", "Sun"), texts = emptyList())))
        val own = listOf(WidgetSpec.ChartMark(2, "Trip"))
        assertEquals(own, ChartMarks.shown(bars.copy(marks = own), WidgetSizes.Box.LARGE, page = true).marks)
        // All equal: nothing stands out.
        assertEquals(emptyList<WidgetSpec.ChartMark>(), ChartPoints.called(bars.copy(points = List(7) { 5f })))
        // Dots have no height scale.
        assertEquals(emptyList<WidgetSpec.ChartMark>(), ChartPoints.called(bars.copy(style = "dots")))
    }

    /** With series, the first series' points and words, as marks count them. */
    @Test
    fun seriesCallOutTheirFirst() {
        val high = WidgetSpec.ChartSeries(listOf(12f, 14f, 13f), "High", texts = listOf("12°", "14°", "13°"))
        val low = WidgetSpec.ChartSeries(listOf(6f, 5f, 4f), "Low")
        val spec = WidgetSpec.Chart(WidgetBase(), high.points, series = listOf(high, low))
        assertEquals(listOf(WidgetSpec.ChartMark(1, "12°"), WidgetSpec.ChartMark(2, "14°")), ChartPoints.called(spec))
    }

    /** Every name while they fit; then every second, third and so on, counted back from the newest. */
    @Test
    fun asManyNamesAsFitTheNewestAlways() {
        val centers = List(7) { 20f + it * 40f }
        // 30 px names, 40 px apart, 8 px gap: each fits.
        assertEquals((0..6).toList(), ChartPoints.bottomNames(centers, List(7) { 30f }, 280f, 8f).map { it.first })
        // 40 px names: every second, ending at the last.
        assertEquals(listOf(0, 2, 4, 6), ChartPoints.bottomNames(centers, List(7) { 40f }, 280f, 8f).map { it.first })
        // 70 px names: every third.
        assertEquals(listOf(0, 3, 6), ChartPoints.bottomNames(centers, List(7) { 70f }, 280f, 8f).map { it.first })
        // One name wider than the plot: the newest alone, at its start.
        assertEquals(listOf(6 to 0f), ChartPoints.bottomNames(centers, List(7) { 400f }, 280f, 8f))
        assertEquals(emptyList<Pair<Int, Float>>(), ChartPoints.bottomNames(emptyList(), emptyList(), 280f, 8f))
    }

    /** A name is held inside the plot: the first at its start, the last at its end. */
    @Test
    fun theNamesStayInsideThePlot() {
        val shown = ChartPoints.bottomNames(listOf(5f, 140f, 275f), listOf(30f, 30f, 30f), 280f, 8f)
        assertEquals(listOf(0 to 0f, 1 to 125f, 2 to 250f), shown)
    }
}
