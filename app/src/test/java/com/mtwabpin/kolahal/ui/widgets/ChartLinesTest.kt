// LAST_UPDATED: [2026-11-30 Mon 23:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A chart's series on its plot: one scale, lined up at the right, their colors and dashes, the legend's place and what is said. */
class ChartLinesTest {
    private val thisWeek = listOf(6100f, 7400f, 5200f, 9100f, 8800f, 4300f, 8210f)
    private val lastWeek = listOf(5800f, 6900f, 7000f, 6400f, 9600f, 5100f, 7700f)
    private val chart = WidgetSpec.Chart(
        WidgetBase(),
        thisWeek,
        series = listOf(
            WidgetSpec.ChartSeries(thisWeek, "This week"),
            WidgetSpec.ChartSeries(lastWeek, "Last week", ColorRole.INFO),
        ),
    )

    /** Every point of every series counts in the one scale, and the goal with them; min and max still win. */
    @Test
    fun oneScaleForAll() {
        assertEquals(4300f to 9600f, ChartLines.scale(listOf(thisWeek, lastWeek), null, null, false))
        assertEquals(4300f to 9100f, ChartLines.scale(listOf(thisWeek), null, null, false))
        assertEquals(0f to 12000f, ChartLines.scale(listOf(thisWeek, lastWeek), null, null, true, goal = 12000f))
        assertEquals(0f to 10000f, ChartLines.scale(listOf(thisWeek, lastWeek), 0f, 10000f, false))
        // Different lengths: the short one's points count all the same.
        assertEquals(1f to 50f, ChartLines.scale(listOf(listOf(5f, 6f, 7f, 8f), listOf(1f, 50f)), null, null, false))
    }

    /** Series of different lengths line up at their newest point, at the last slot. */
    @Test
    fun differentLengthsLineUpAtTheRight() {
        val lines = listOf(listOf(1f, 2f, 3f, 4f, 5f), listOf(9f, 8f), listOf(7f, 7f, 7f))
        assertEquals(5, ChartLines.slots(lines))
        // The longest fills the slots; the others start late and end at the last one.
        assertEquals(listOf(0, 1, 2, 3, 4), lines[0].indices.map { ChartLines.slotOf(it, 5, 5) })
        assertEquals(listOf(3, 4), lines[1].indices.map { ChartLines.slotOf(it, 2, 5) })
        assertEquals(listOf(2, 3, 4), lines[2].indices.map { ChartLines.slotOf(it, 3, 5) })
        // A first series shorter than another starts late too: its marks move with it.
        assertEquals(3, ChartLines.slotOf(0, 2, 5))
        assertEquals(0, ChartLines.slots(emptyList()))
    }

    /** The defaults are the card's color, then link, then warn; a color another series has is skipped. */
    @Test
    fun theDefaultColorsAndDashes() {
        assertEquals(listOf(ColorRole.ACCENT, ColorRole.LINK), ChartLines.roles(ColorRole.ACCENT, listOf(null, null)))
        assertEquals(
            listOf(ColorRole.ACCENT, ColorRole.LINK, ColorRole.WARN),
            ChartLines.roles(ColorRole.ACCENT, listOf(null, null, null)),
        )
        // The card's own color is link: the second goes to warn, the third to info.
        assertEquals(
            listOf(ColorRole.LINK, ColorRole.WARN, ColorRole.INFO),
            ChartLines.roles(ColorRole.LINK, listOf(null, null, null)),
        )
        // A given color wins, and a default skips it.
        assertEquals(
            listOf(ColorRole.ACCENT, ColorRole.INFO, ColorRole.WARN),
            ChartLines.roles(ColorRole.ACCENT, listOf(null, ColorRole.INFO, null)),
        )
        // The third's warn is taken: the first free one is the card's own, as the first series is good.
        assertEquals(
            listOf(ColorRole.GOOD, ColorRole.WARN, ColorRole.ACCENT),
            ChartLines.roles(ColorRole.ACCENT, listOf(ColorRole.GOOD, ColorRole.WARN, null)),
        )
        // Two the script gives alike stay alike.
        assertEquals(listOf(ColorRole.BAD, ColorRole.BAD), ChartLines.roles(ColorRole.ACCENT, listOf(ColorRole.BAD, ColorRole.BAD)))
        assertEquals(
            listOf(ChartLines.Dash.SOLID, ChartLines.Dash.DASHED, ChartLines.Dash.DOTTED),
            (0..2).map(ChartLines::dash),
        )
        assertEquals(
            listOf(
                ChartLines.Line(thisWeek, ColorRole.GOOD, ChartLines.Dash.SOLID, "This week"),
                ChartLines.Line(lastWeek, ColorRole.INFO, ChartLines.Dash.DASHED, "Last week"),
            ),
            ChartLines.lines(chart, ColorRole.GOOD),
        )
    }

    /** Plain, Tonal and Split draw every series but in a 1×1 card; a chart of one has none to draw. */
    @Test
    fun whatEachSizeDraws() {
        assertEquals(2, ChartLines.shown(chart, WidgetSizes.Box.LARGE, ColorRole.ACCENT).size)
        assertEquals(2, ChartLines.shown(chart, WidgetSizes.Box.WIDE, ColorRole.ACCENT).size)
        assertEquals(emptyList<ChartLines.Line>(), ChartLines.shown(chart, WidgetSizes.Box.SMALL, ColorRole.ACCENT))
        val one = WidgetSpec.Chart(WidgetBase(), thisWeek)
        assertEquals(emptyList<ChartLines.Line>(), ChartLines.shown(one, WidgetSizes.Box.LARGE, ColorRole.ACCENT))
    }

    /** The legend: at the end of the label's line on a 4×2, in its place on a 2×2, and none on a wide or 1×1 card or for one series. */
    @Test
    fun whereTheLegendGoes() {
        val from = CHART_SIDE_FROM.value
        assertEquals(ChartLines.Legend.END, ChartLines.legend(chart, WidgetSizes.Box.LARGE, 340f, from))
        assertEquals(ChartLines.Legend.INSTEAD, ChartLines.legend(chart, WidgetSizes.Box.LARGE, 150f, from))
        assertEquals(ChartLines.Legend.NONE, ChartLines.legend(chart, WidgetSizes.Box.WIDE, 340f, from))
        assertEquals(ChartLines.Legend.NONE, ChartLines.legend(chart, WidgetSizes.Box.SMALL, 80f, from))
        val one = WidgetSpec.Chart(WidgetBase(), thisWeek)
        assertEquals(ChartLines.Legend.NONE, ChartLines.legend(one, WidgetSizes.Box.LARGE, 340f, from))
    }

    /** A group's bars: at most 12 dp each, thinner when the slot is narrow, never under 1. */
    @Test
    fun aGroupsBars() {
        assertEquals(12f, ChartLines.groupBar(60f, 4f, 2, 12f, 1f))
        assertEquals(8f, ChartLines.groupBar(31f, 4f, 3, 12f, 1f))
        assertEquals(1f, ChartLines.groupBar(3f, 1f, 3, 12f, 1f))
    }

    /** A screen reader hears each series by its label, at every size. */
    @Test
    fun eachSeriesIsSaid() {
        assertEquals(
            "This week: 7 values, from 4300 to 9100, the latest 8210; Last week: 7 values, from 5100 to 9600, the latest 7700",
            WidgetWords.seriesSummary(chart),
        )
        assertNull(WidgetWords.seriesSummary(WidgetSpec.Chart(WidgetBase(), thisWeek)))
    }
}
