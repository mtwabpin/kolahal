// LAST_UPDATED: [2026-12-12 Sat 01:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

/** What a chart says of its points ([ChartPoints]), and how a screen reader hears it. */
class ChartPointsTest {
    private fun chart(points: List<Float>, style: String = "line", empty: String? = "No days yet", series: List<WidgetSpec.ChartSeries> = emptyList()) =
        WidgetSpec.Chart(WidgetBase(), points, style = style, series = series, empty = empty)

    /** A line or bars need two points to draw, dots one; with fewer, the chart's own words show. */
    @Test
    fun theEmptyWordsShowWhileThereIsNothingToDraw() {
        assertEquals("No days yet", ChartPoints.emptyWords(chart(emptyList())))
        assertEquals("No days yet", ChartPoints.emptyWords(chart(listOf(4f))))
        assertEquals("No days yet", ChartPoints.emptyWords(chart(listOf(4f), style = "bars")))
        assertNull(ChartPoints.emptyWords(chart(listOf(4f, 5f))))
        assertNull(ChartPoints.emptyWords(chart(listOf(4f), style = "dots")))
        assertEquals("No days yet", ChartPoints.emptyWords(chart(emptyList(), style = "dots")))
        // Without the words, the plot draws what it has.
        assertNull(ChartPoints.emptyWords(chart(listOf(4f), empty = null)))
        // Series count their longest.
        val one = WidgetSpec.ChartSeries(listOf(1f), "A")
        val two = WidgetSpec.ChartSeries(listOf(1f, 2f), "B")
        assertEquals("No days yet", ChartPoints.emptyWords(chart(listOf(1f), series = listOf(one, one))))
        assertNull(ChartPoints.emptyWords(chart(listOf(1f), series = listOf(one, two))))
    }

    /** A screen reader hears the words the card shows, in place of "1 value: 4". */
    @Test
    fun aChartWithNothingToDrawSaysItsWords() {
        val said = WidgetWords.description("Stars", chart(listOf(4f)), 0, ZoneId.of("UTC"))
        assertEquals("Stars: No days yet", said)
        // A summary of the plugin's own still wins.
        assertEquals("Stars: Starts tomorrow", WidgetWords.description("Stars", chart(listOf(4f)).copy(summary = "Starts tomorrow"), 0, ZoneId.of("UTC")))
    }
}
