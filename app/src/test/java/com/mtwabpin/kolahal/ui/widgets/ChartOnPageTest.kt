// LAST_UPDATED: [2026-12-12 Sat 09:26]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

/** What a large chart on a plugin's page adds: its highest and lowest called out, names along the bottom, a pick. */
class ChartOnPageTest {
    private val week = listOf(192f, 245f, 131f, 312f, 208f, 96f, 221f)
    private val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val words = listOf("3h 12m", "4h 5m", "2h 11m", "5h 12m", "3h 28m", "1h 36m", "3h 41m")
    private val bars = WidgetSpec.Chart(WidgetBase(), week, style = "bars", labels = days, texts = words)

    /**
     * A line's highest and lowest, as marks with their words, in the order of the points. Bars have
     * their highest alone: the lowest's label, on the plot's top line, would read as a tall neighbor's.
     */
    @Test
    fun aPageCallsOutTheHighestAndTheLowest() {
        val line = bars.copy(style = "line")
        assertEquals(
            listOf(WidgetSpec.ChartMark(4, "5h 12m"), WidgetSpec.ChartMark(6, "1h 36m")),
            ChartMarks.shown(line, WidgetSizes.Box.LARGE, page = true).marks,
        )
        assertEquals(listOf(WidgetSpec.ChartMark(4, "5h 12m")), ChartMarks.shown(bars, WidgetSizes.Box.LARGE, page = true).marks)
        // Names alone call them out with their numbers.
        assertEquals(
            listOf(WidgetSpec.ChartMark(4, "312"), WidgetSpec.ChartMark(6, "96")),
            ChartPoints.called(line.copy(texts = emptyList())),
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

    /** A picked point's words go in the value's place and its name in the label's; a screen reader hears both. */
    @Test
    fun aPickedPointSaysItsWordsAndItsName() {
        assertEquals(ChartPoints.Picked("5h 12m", "Thu"), ChartPoints.picked(bars, 3))
        assertEquals("Thu, 5h 12m", ChartPoints.said(bars, 3))
        // Without words, its number; without names, no name.
        assertEquals(ChartPoints.Picked("312", "Thu"), ChartPoints.picked(bars.copy(texts = emptyList()), 3))
        assertEquals("5h 12m", ChartPoints.said(bars.copy(labels = emptyList()), 3))
        // Series: each by its label, where it has a point.
        val high = WidgetSpec.ChartSeries(listOf(12f, 14f, 13f), "High", texts = listOf("12°", "14°", "13°"))
        val low = WidgetSpec.ChartSeries(listOf(6f, 5f), "Low")
        val spec = WidgetSpec.Chart(WidgetBase(), high.points, labels = listOf("Fri", "Sat", "Sun"), series = listOf(high, low))
        assertEquals(ChartPoints.Picked("High 12°", "Fri"), ChartPoints.picked(spec, 0))
        assertEquals(ChartPoints.Picked("High 14°, Low 6", "Sat"), ChartPoints.picked(spec, 1))
    }

    /** A screen reader's step goes one point at least toward its target, and stays on the plot. */
    @Test
    fun aScreenReadersStepMovesOnePointAtLeast() {
        assertEquals(4, ChartPoints.step(3, 3.05f, 7))
        assertEquals(2, ChartPoints.step(3, 2.95f, 7))
        assertEquals(5, ChartPoints.step(3, 5f, 7))
        assertEquals(3, ChartPoints.step(3, 3f, 7))
        assertEquals(6, ChartPoints.step(6, 7f, 7))
        assertEquals(0, ChartPoints.step(0, -1f, 7))
    }

    /** Bars: the slot a finger is in. A line: the nearest point, the first at its start, the last at its end. */
    @Test
    fun aFingerPicksTheSlotUnderIt() {
        // Seven bars in 280 px: 40 px each.
        assertEquals(0, ChartLines.slotAt(10f, 280f, 7, bars = true, start = 0f, end = 280f))
        assertEquals(3, ChartLines.slotAt(140f, 280f, 7, bars = true, start = 0f, end = 280f))
        assertEquals(6, ChartLines.slotAt(300f, 280f, 7, bars = true, start = 0f, end = 280f))
        assertEquals(0, ChartLines.slotAt(-20f, 280f, 7, bars = true, start = 0f, end = 280f))
        // Seven points from 4 to 244 px: 40 px apart.
        assertEquals(0, ChartLines.slotAt(10f, 280f, 7, bars = false, start = 4f, end = 244f))
        assertEquals(1, ChartLines.slotAt(30f, 280f, 7, bars = false, start = 4f, end = 244f))
        assertEquals(6, ChartLines.slotAt(270f, 280f, 7, bars = false, start = 4f, end = 244f))
        assertEquals(0, ChartLines.slotAt(100f, 280f, 1, bars = false, start = 4f, end = 244f))
    }

    /** A picked dot says its words, or done or not, or its number, and its day as seen from today. */
    @Test
    fun aPickedDotSaysItsDay() {
        val last = LocalDate.of(2026, 12, 8)
        val habit = WidgetSpec.Chart(WidgetBase(), listOf(1f, 0f, 1f), style = "dots")
        assertEquals(ChartPoints.Picked("Done", "Today"), ChartPoints.dotPicked(habit, 2, last, last, Locale.UK))
        assertEquals(ChartPoints.Picked("Not done", "Yesterday"), ChartPoints.dotPicked(habit, 1, last, last, Locale.UK))
        assertEquals(ChartPoints.Picked("Done", "Sun 6 Dec"), ChartPoints.dotPicked(habit, 0, last, last, Locale.UK))
        val later = LocalDate.of(2026, 12, 20)
        val mood = habit.copy(points = listOf(3f, 5f, 2f), texts = listOf("Fine", "Great", ""))
        assertEquals(ChartPoints.Picked("Great", "Mon 7 Dec"), ChartPoints.dotPicked(mood, 1, last, later, Locale.UK))
        // An empty text: its number.
        assertEquals("Tue 8 Dec, 2", ChartPoints.said(ChartPoints.dotPicked(mood, 2, last, later, Locale.UK)))
    }

    /** A finger on the calendar finds the dot in its row and column; a day to come has none. */
    @Test
    fun aFingerFindsTheDotUnderIt() {
        // Ten days, today in the fourth column (Thursday of a week from Monday): two rows.
        val cells = DotCalendar.cells(10, 3, 2)
        assertEquals(9, DotCalendar.at(cells, 1, 3))
        assertEquals(2, DotCalendar.at(cells, 0, 3))
        // Before the first day.
        assertEquals(null, DotCalendar.at(cells, 0, 0))
        // A day to come.
        assertEquals(null, DotCalendar.at(cells, 1, 4))
        assertEquals(LocalDate.of(2026, 12, 6), DotCalendar.dayOf(7, 10, LocalDate.of(2026, 12, 8)))
    }
}
