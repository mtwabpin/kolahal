// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.graphics.Color
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** What a chart says of its points ([ChartPoints]), and how a screen reader hears it. */
class ChartPointsTest {
    private fun chart(points: List<Float>, style: String = "line", empty: String? = "No days yet", series: List<WidgetSpec.ChartSeries> = emptyList()) =
        WidgetSpec.Chart(WidgetBase(), points, style = style, series = series, empty = empty)

    /** A chart without a value says a pick in its label's place: the words in bold, then the name. */
    @Test
    fun aPickWithoutAValueIsOneLine() {
        val line = ChartPoints.pickedLine(ChartPoints.Picked("5h 12m", "Thu"), Color.White)
        assertEquals("5h 12m  Thu", line.text)
        assertEquals(0 until 6, line.spanStyles.single().let { it.start until it.end })
        assertEquals("1h", ChartPoints.pickedLine(ChartPoints.Picked("1h", null), Color.White).text)
    }

    /** The first and the last label share the room under a plot: a short one stays whole, and neither is squeezed to nothing. */
    @Test
    fun theEndLabelsShareTheRoom() {
        assertEquals("both fit", 40 to 50, ChartPoints.endWidths(40, 50, 100, 10))
        assertEquals("the last is short", 60 to 30, ChartPoints.endWidths(90, 30, 100, 10))
        assertEquals("the first is short", 30 to 60, ChartPoints.endWidths(30, 90, 100, 10))
        assertEquals("both are long", 45 to 45, ChartPoints.endWidths(90, 90, 100, 10))
        assertEquals("one alone has all the room", 0 to 95, ChartPoints.endWidths(0, 95, 100, 10))
        assertEquals("one alone has no more", 100 to 0, ChartPoints.endWidths(120, 0, 100, 10))
        assertEquals("no room", 0 to 0, ChartPoints.endWidths(40, 40, 5, 10))
    }

    /** A chart on a page names itself by its title where its label says something else. */
    @Test
    fun aLabelOfItsOwnLeavesRoomForTheTitle() {
        assertTrue(ChartPoints.titled("BTC", "In 24 hours"))
        assertFalse(ChartPoints.titled("By hour", "by hour "))
        assertFalse(ChartPoints.titled("BTC", null))
        assertFalse(ChartPoints.titled(null, "In 24 hours"))
    }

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

    private val week = listOf(192f, 245f, 131f, 312f, 208f, 96f, 221f)
    private val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val words = listOf("3h 12m", "4h 5m", "2h 11m", "5h 12m", "3h 28m", "1h 36m", "3h 41m")

    /** One label for each slot names each point; two for a longer chart are its ends. Dots name none. */
    @Test
    fun aChartNamesEachPointWithALabelForEach() {
        val named = chart(week, empty = null).copy(labels = days)
        assertTrue(ChartPoints.named(named))
        assertEquals("Thu", ChartPoints.nameOf(named, 3))
        val ends = named.copy(labels = listOf("Mon", "Sun"))
        assertFalse(ChartPoints.named(ends))
        assertNull(ChartPoints.nameOf(ends, 0))
        assertFalse(ChartPoints.named(named.copy(style = "dots")))
        // An empty name is none.
        assertNull(ChartPoints.nameOf(named.copy(labels = days.mapIndexed { i, d -> if (i == 2) "" else d }), 2))
        // With series, one for each slot of the longest.
        val series = chart(listOf(1f, 2f), empty = null, series = listOf(WidgetSpec.ChartSeries(listOf(1f, 2f), "A"), WidgetSpec.ChartSeries(listOf(1f, 2f, 3f), "B")))
        assertTrue(ChartPoints.named(series.copy(labels = listOf("Fri", "Sat", "Sun"))))
    }

    /** The lowest, the highest and the latest point, each by its words and its name. */
    @Test
    fun aScreenReaderHearsThePointsByTheirNamesAndWords() {
        val spec = chart(week, style = "bars", empty = null).copy(labels = days, texts = words)
        assertEquals("7 values, from 1h 36m (Sat) to 5h 12m (Thu), the latest 3h 41m (Sun)", ChartPoints.summary(spec, spec.points, spec.texts))
        assertEquals(
            "Screen time: 3h 41m, Today, 7 values, from 1h 36m (Sat) to 5h 12m (Thu), the latest 3h 41m (Sun)",
            WidgetWords.description("Screen time", spec.copy(value = "3h 41m", label = "Today"), 0, ZoneId.of("UTC")),
        )
        // Names alone, or words alone.
        assertEquals("7 values, from 96 (Sat) to 312 (Thu), the latest 221 (Sun)", ChartPoints.summary(spec, spec.points, emptyList()))
        assertEquals("7 values, from 1h 36m to 5h 12m, the latest 3h 41m", ChartPoints.summary(spec.copy(labels = emptyList()), spec.points, words))
        // Without either, as a chart always said it.
        assertEquals(WidgetWords.chartSummary(week), ChartPoints.summary(chart(week, empty = null), week, emptyList()))
        // Of equal values, the latest is said.
        assertEquals(6, ChartPoints.highest(listOf(1f, 5f, 2f, 5f, 0f, 1f, 5f)))
        assertEquals(4, ChartPoints.lowest(listOf(1f, 5f, 2f, 5f, 0f, 1f, 5f)))
    }

    /** A series is said by its own words, and by the names of the slots it ends at. */
    @Test
    fun aSeriesIsSaidByItsOwnWords() {
        val high = WidgetSpec.ChartSeries(listOf(12f, 14f, 13f), "High", texts = listOf("12°", "14°", "13°"))
        val low = WidgetSpec.ChartSeries(listOf(6f, 5f), "Low")
        val spec = chart(high.points, empty = null, series = listOf(high, low)).copy(labels = listOf("Fri", "Sat", "Sun"))
        assertEquals(
            "High: 3 values, from 12° (Fri) to 14° (Sat), the latest 13° (Sun); Low: 2 values, from 5 (Sun) to 6 (Sat), the latest 5 (Sun)",
            WidgetWords.seriesSummary(spec),
        )
    }
}
