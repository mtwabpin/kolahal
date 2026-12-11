// LAST_UPDATED: [2026-12-12 Sat 01:41]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A chart's `series` (Kolahal 0.5.28): 2 or 3 `{ points, label, color }` in place of `points`, each
 * cut to its last 60, the chart's points being the first one's, and its marks counting them.
 */
class ChartSeriesParserTest {
    private fun parse(raw: Map<String, Any?>) =
        WidgetParser.parse(raw, WidgetKind.CHART, { it }, { it }) as WidgetSpec.Chart

    private fun refused(raw: Map<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(raw) }.message

    private fun series(label: String?, points: Any?, color: String? = null) =
        mapOf("label" to label, "points" to points, "color" to color)

    private val thisWeek = series("this week", listOf(6100, 7400, 5200, 9100, 8800, 4300, 8210))
    private val lastWeek = series("Last week", listOf(5800, 6900, 7000, 6400, 9600, 5100, 7700), "info")

    @Test
    fun twoSeriesAreKeptAndThePointsAreTheFirstOnes() {
        val spec = parse(mapOf("series" to listOf(thisWeek, lastWeek)))
        // Labels start with a capital, as a chart's labels do.
        assertEquals(
            listOf(
                WidgetSpec.ChartSeries(listOf(6100f, 7400f, 5200f, 9100f, 8800f, 4300f, 8210f), "This week"),
                WidgetSpec.ChartSeries(listOf(5800f, 6900f, 7000f, 6400f, 9600f, 5100f, 7700f), "Last week", StyledText.ColorRole.INFO),
            ),
            spec.series,
        )
        assertEquals(spec.series.first().points, spec.points)
    }

    @Test
    fun threeSeriesOfDifferentLengthsAreKept() {
        val spec = parse(
            mapOf(
                "style" to "bars",
                "series" to listOf(series("a", listOf(1, 2)), series("b", listOf(3, 4, 5, 6)), series("c", listOf(7), "good")),
            )
        )
        assertEquals(listOf(listOf(1f, 2f), listOf(3f, 4f, 5f, 6f), listOf(7f)), spec.series.map { it.points })
        assertEquals(listOf("A", "B", "C"), spec.series.map { it.label })
        assertEquals(listOf(null, null, StyledText.ColorRole.GOOD), spec.series.map { it.color })
        assertEquals("bars", spec.style)
    }

    @Test
    fun notSetIsTheChartAsBefore() {
        val spec = parse(mapOf("points" to listOf(1, 2, 3)))
        assertEquals(WidgetSpec.Chart(WidgetBase(), listOf(1f, 2f, 3f)), spec)
        assertEquals(emptyList<WidgetSpec.ChartSeries>(), spec.series)
    }

    @Test
    fun oneOrFourSeriesAreRefused() {
        assertEquals(
            "widget: series must be a list of 2 or 3 { points, label, color, texts }; this one has 1",
            refused(mapOf("series" to listOf(thisWeek))),
        )
        assertEquals(
            "widget: series must be a list of 2 or 3 { points, label, color, texts }; this one has 4",
            refused(mapOf("series" to listOf(thisWeek, lastWeek, thisWeek, lastWeek))),
        )
        assertEquals(
            "widget: series must be a list of 2 or 3 { points, label, color, texts }; this one has 0",
            refused(mapOf("series" to emptyList<Any>())),
        )
        assertEquals(
            "widget: series must be a list of 2 or 3 { points, label, color, texts }, not 5",
            refused(mapOf("series" to 5)),
        )
    }

    @Test
    fun pointsAndSeriesTogetherAreRefused() {
        assertEquals(
            "widget: give points or series, not both",
            refused(mapOf("points" to listOf(1, 2), "series" to listOf(thisWeek, lastWeek))),
        )
    }

    @Test
    fun aSeriesNeedsALabelAndPoints() {
        assertEquals(
            "widget: item 2 of series: label is needed: a chart's series needs a label for the legend",
            refused(mapOf("series" to listOf(thisWeek, series(null, listOf(1, 2))))),
        )
        // An empty label is no label.
        assertEquals(
            "widget: item 1 of series: label is needed: a chart's series needs a label for the legend",
            refused(mapOf("series" to listOf(series(" ", listOf(1, 2)), lastWeek))),
        )
        assertEquals(
            "widget: item 2 of series: points is needed: a list of numbers, the oldest first",
            refused(mapOf("series" to listOf(thisWeek, series("b", null)))),
        )
        assertEquals(
            "widget: item 1 of series: points must be a list of numbers; one of them is 'x'",
            refused(mapOf("series" to listOf(series("a", listOf(1, "x")), lastWeek))),
        )
        // A field a series doesn't have is named.
        assertTrue(
            refused(mapOf("series" to listOf(thisWeek, lastWeek + ("style" to "bars"))))!!
                .startsWith("widget: item 2 of series: no field 'style'; use points, label, color, texts"),
        )
    }

    @Test
    fun dotsCantDrawSeries() {
        assertEquals(
            "widget: style dots can't draw series: a dot a day holds one number",
            refused(mapOf("style" to "dots", "series" to listOf(thisWeek, lastWeek))),
        )
    }

    @Test
    fun aColorIsOneOfTheRoles() {
        assertEquals(
            "widget: item 2 of series: no color 'blue'; use accent, link, info, muted, text, good, warn, bad",
            refused(mapOf("series" to listOf(thisWeek, series("b", listOf(1), "blue")))),
        )
    }

    /**
     * Without points or series, the error is the one older Kolahal gives for a chart of series,
     * which it doesn't know: points is missing.
     */
    @Test
    fun withNeitherPointsAreNeeded() {
        assertEquals("widget: points is needed: a list of numbers, the oldest first", refused(emptyMap()))
    }

    /** Each series keeps its last 60 points; a label is cut at 16. */
    @Test
    fun eachSeriesIsCutOnItsOwn() {
        val spec = parse(
            mapOf(
                "series" to listOf(
                    series("x".repeat(30), (1..70).toList()),
                    series("b", (1..65).toList()),
                    series("c", (1..10).toList()),
                )
            )
        )
        assertEquals(listOf(60, 60, 10), spec.series.map { it.points.size })
        assertEquals(11f, spec.series[0].points.first())
        assertEquals(6f, spec.series[1].points.first())
        assertEquals(WidgetParser.MAX_SERIES_LABEL, spec.series[0].label.length)
        assertTrue(spec.series[0].label.endsWith("…"))
    }

    /** A mark's `at` counts the first series' points as given, past the ones its cut dropped. */
    @Test
    fun marksCountTheFirstSeries() {
        val spec = parse(
            mapOf(
                "series" to listOf(series("a", (1..70).toList()), series("b", listOf(1, 2, 3))),
                "marks" to listOf(mapOf("at" to 5), mapOf("at" to 15, "label" to "trip")),
            )
        )
        // The first 10 points were cut: the mark at 5 goes, the one at 15 is at 5 of the points kept.
        assertEquals(listOf(WidgetSpec.ChartMark(5, "Trip")), spec.marks)
        // The second series' length is no limit: at counts the first one's.
        assertEquals(
            "widget: item 1 of marks: at must be a whole number from 1 to 3, not 4",
            refused(mapOf("series" to listOf(series("a", listOf(1, 2, 3)), series("b", (1..9).toList())), "marks" to listOf(mapOf("at" to 4)))),
        )
    }

    /** The stored form keeps the series, and reads back the chart as the parser made it. */
    @Test
    fun theStoredFormKeepsTheSeries() {
        val spec = parse(
            mapOf(
                "series" to listOf(thisWeek, lastWeek),
                "goal" to mapOf("value" to 9000, "label" to "Goal"),
                "marks" to listOf(mapOf("at" to 4)),
            )
        )
        val text = WidgetJson.encode(spec)
        assertEquals(spec, WidgetJson.decode(text))
        // The points are stored once, in the first series.
        val stored = Json.parse(text) as Map<*, *>
        assertTrue(text, "points" !in stored)
        assertEquals(2, (stored["series"] as List<*>).size)
    }

    /** A stored chart with series and points, or with one series, or series on dots, is no chart. */
    @Test
    fun theStoredFormRefusesOddSeries() {
        val good: Map<String, Any?> = (Json.parse(WidgetJson.encode(parse(mapOf("series" to listOf(thisWeek, lastWeek))))) as Map<*, *>)
            .entries.associate { (k, v) -> k.toString() to v }
        fun read(m: Map<*, *>) = WidgetJson.decode(Json.stringify(m))
        assertTrue(read(good) != null)
        assertEquals(null, read(good + ("points" to listOf(1, 2))))
        assertEquals(null, read(good + ("style" to "dots")))
        assertEquals(null, read(good + ("series" to (good["series"] as List<*>).take(1))))
        // A series without its label is no series.
        val unnamed = (good["series"] as List<*>).map { (it as Map<*, *>).filterKeys { k -> k != "label" } }
        assertEquals(null, read(good + ("series" to unnamed)))
    }
}
