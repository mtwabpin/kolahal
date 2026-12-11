// LAST_UPDATED: [2026-12-12 Sat 01:41]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A chart's `labels` with a name for each point, and `texts`, each point's value in words, on the
 * chart and on each series (Kolahal 0.5.38).
 */
class ChartWordsParserTest {
    private fun parse(raw: Map<String, Any?>) =
        WidgetParser.parse(raw, WidgetKind.CHART, { it }, { it }) as WidgetSpec.Chart

    private fun refused(raw: Map<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(raw) }.message

    private val week = listOf(192, 245, 131, 312, 208, 96, 221)
    private val days = listOf("mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val words = listOf("3h 12m", "4h 5m", "2h 11m", "5h 12m", "3h 28m", "1h 36m", "3h 41m")

    @Test
    fun aNameForEachPointIsKept() {
        val spec = parse(mapOf("points" to week, "labels" to days))
        // Each starts with a capital, as two labels do.
        assertEquals(listOf("Mon") + days.drop(1), spec.labels)
        // Two are the first and the last point's, as they always were; another number keeps its first two.
        assertEquals(listOf("Mon", "Sun"), parse(mapOf("points" to week, "labels" to listOf("mon", "Sun"))).labels)
        assertEquals(listOf("Mon", "Tue"), parse(mapOf("points" to week, "labels" to days.take(3))).labels)
        assertEquals(listOf("Mon", "Tue"), parse(mapOf("points" to week, "labels" to days + "Mon")).labels)
    }

    /** The names are cut with the points, to the newest 60; each is up to 16 characters. */
    @Test
    fun theNamesAreCutWithThePoints() {
        val spec = parse(mapOf("points" to (1..70).toList(), "labels" to (1..70).map { "Day $it" }))
        assertEquals(60, spec.labels.size)
        assertEquals("Day 11", spec.labels.first())
        assertEquals("Day 70", spec.labels.last())
        val long = parse(mapOf("points" to listOf(1, 2, 3), "labels" to listOf("x".repeat(30), "b", "c"))).labels.first()
        assertEquals(WidgetParser.MAX_POINT_LABEL, long.length)
        assertTrue(long.endsWith("…"))
    }

    /** With series, a name for each point of the longest. */
    @Test
    fun seriesAreNamedByTheirLongest() {
        val spec = parse(
            mapOf(
                "series" to listOf(mapOf("points" to listOf(1, 2), "label" to "A"), mapOf("points" to listOf(1, 2, 3), "label" to "B")),
                "labels" to listOf("Fri", "Sat", "Sun"),
            )
        )
        assertEquals(listOf("Fri", "Sat", "Sun"), spec.labels)
    }

    @Test
    fun theWordsAreKeptAsWritten() {
        val spec = parse(mapOf("points" to week, "texts" to words))
        assertEquals(words, spec.texts)
        // Not capitalized: a value stays as written.
        assertEquals("good", parse(mapOf("points" to listOf(4), "style" to "dots", "texts" to listOf("good"))).texts.single())
        // Cut with the points.
        val many = parse(mapOf("points" to (1..70).toList(), "texts" to (1..70).map { "$it min" }))
        assertEquals((11..70).map { "$it min" }, many.texts)
        // A number is written as text.
        assertEquals(listOf("1", "2.5"), parse(mapOf("points" to listOf(1, 2), "texts" to listOf(1, 2.5))).texts)
    }

    @Test
    fun theWordsAreOneForEachPoint() {
        assertEquals(
            "widget: texts must have one text for each point: 7, not 6",
            refused(mapOf("points" to week, "texts" to words.drop(1))),
        )
        assertEquals("widget: texts must be a list of texts, not '3h'", refused(mapOf("points" to listOf(1), "texts" to "3h")))
        assertEquals("widget: texts must be text, not true", refused(mapOf("points" to listOf(1), "texts" to listOf(true))))
    }

    @Test
    fun aSeriesHasWordsOfItsOwn() {
        val spec = parse(
            mapOf(
                "series" to listOf(
                    mapOf("points" to listOf(12, 14), "label" to "High", "texts" to listOf("12°", "14°")),
                    mapOf("points" to listOf(4, 6), "label" to "Low"),
                ),
            )
        )
        assertEquals(listOf("12°", "14°"), spec.series[0].texts)
        assertEquals(emptyList<String>(), spec.series[1].texts)
        assertEquals(emptyList<String>(), spec.texts)
        assertEquals(
            "widget: item 2 of series: texts must have one text for each point: 2, not 1",
            refused(mapOf("series" to listOf(mapOf("points" to listOf(1, 2), "label" to "A"), mapOf("points" to listOf(1, 2), "label" to "B", "texts" to listOf("x"))))),
        )
        assertEquals(
            "widget: texts go in each series, beside its points",
            refused(mapOf("series" to listOf(mapOf("points" to listOf(1), "label" to "A"), mapOf("points" to listOf(2), "label" to "B")), "texts" to listOf("x"))),
        )
    }

    /** The stored form keeps them, and reads them back; without them, nothing is written. */
    @Test
    fun theStoredFormKeepsThem() {
        val named = parse(mapOf("points" to week, "labels" to days, "texts" to words))
        assertEquals(named, WidgetJson.decode(WidgetJson.encode(named)))
        val series = parse(
            mapOf(
                "series" to listOf(
                    mapOf("points" to listOf(12, 14), "label" to "High", "texts" to listOf("12°", "14°")),
                    mapOf("points" to listOf(4, 6, 5), "label" to "Low", "texts" to listOf("4°", "6°", "5°")),
                ),
                "labels" to listOf("Fri", "Sat", "Sun"),
            )
        )
        assertEquals(series, WidgetJson.decode(WidgetJson.encode(series)))
        val plain = WidgetJson.encode(parse(mapOf("points" to week)))
        assertTrue(plain, "texts" !in plain && "labels" !in plain)
    }
}
