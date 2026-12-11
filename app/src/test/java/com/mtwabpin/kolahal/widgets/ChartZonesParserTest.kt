// LAST_UPDATED: [2026-12-11 Fri 18:03]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText.ColorRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * A chart's `zones` (each dot or bar in its value's zone's role, as a gauge's) and dots' `last`
 * (the day of the last dot) (Kolahal 0.5.38).
 */
class ChartZonesParserTest {
    private fun parse(raw: Map<String, Any?>) =
        WidgetParser.parse(raw, WidgetKind.CHART, { it }, { it }) as WidgetSpec.Chart

    private fun refused(raw: Map<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(raw) }.message

    private fun zone(from: Any?, color: Any?) = mapOf("from" to from, "color" to color)

    private val moods = listOf(zone(1, "bad"), zone(2, "warn"), zone(3, "muted"), zone(4, "text"), zone(5, "good"))

    @Test
    fun dotsAndBarsKeepTheirZonesAsGiven() {
        val dots = parse(mapOf("style" to "dots", "points" to listOf(0, 3, 5), "zones" to moods))
        assertEquals(
            listOf(
                WidgetSpec.GaugeZone(1f, ColorRole.BAD), WidgetSpec.GaugeZone(2f, ColorRole.WARN),
                WidgetSpec.GaugeZone(3f, ColorRole.MUTED), WidgetSpec.GaugeZone(4f, ColorRole.TEXT),
                WidgetSpec.GaugeZone(5f, ColorRole.GOOD),
            ),
            dots.zones,
        )
        // A chart has no fixed scale: a start outside the points stays where it is.
        val bars = parse(mapOf("style" to "bars", "points" to listOf(2, 9), "max" to 10, "zones" to listOf(zone(-5, "info"), zone(40, " Bad "))))
        assertEquals(listOf(WidgetSpec.GaugeZone(-5f, ColorRole.INFO), WidgetSpec.GaugeZone(40f, ColorRole.BAD)), bars.zones)
    }

    @Test
    fun theFirstFiveAreKept() {
        val six = moods + listOf(zone(6, "accent"))
        assertEquals(5, parse(mapOf("style" to "dots", "points" to listOf(1), "zones" to six)).zones.size)
    }

    @Test
    fun aColorIsARoleNeverAValue() {
        assertEquals(
            "widget: item 1 of zones: no color '#ff0000'; use accent, link, info, muted, text, good, warn, bad",
            refused(mapOf("style" to "bars", "points" to listOf(1), "zones" to listOf(zone(1, "#ff0000")))),
        )
        assertEquals(
            "widget: item 2 of zones: no color 'teal'; use accent, link, info, muted, text, good, warn, bad",
            refused(mapOf("style" to "dots", "points" to listOf(1), "zones" to listOf(zone(1, "good"), zone(2, "teal")))),
        )
        assertEquals(
            "widget: item 1 of zones: color is needed: the zone's role, such as good, warn or bad",
            refused(mapOf("style" to "dots", "points" to listOf(1), "zones" to listOf(mapOf("from" to 1)))),
        )
    }

    @Test
    fun zonesGoUp() {
        assertEquals(
            "widget: item 2 of zones: from must be above 3, where the zone before starts",
            refused(mapOf("style" to "dots", "points" to listOf(1), "zones" to listOf(zone(3, "bad"), zone(3, "good")))),
        )
    }

    @Test
    fun aLineAndSeriesTakeNoZones() {
        assertEquals(
            "widget: zones go with style 'bars' or 'dots'",
            refused(mapOf("points" to listOf(1), "zones" to listOf(zone(1, "bad")))),
        )
        val series = listOf(mapOf("label" to "a", "points" to listOf(1)), mapOf("label" to "b", "points" to listOf(2)))
        assertEquals(
            "widget: zones go with points, not with series",
            refused(mapOf("style" to "bars", "series" to series, "zones" to listOf(zone(1, "bad")))),
        )
    }

    @Test
    fun dotsTakeTheDayOfTheLastDot() {
        assertEquals("2026-11-30", parse(mapOf("style" to "dots", "points" to listOf(1), "last" to "2026-11-30")).last)
        assertEquals(null, parse(mapOf("style" to "dots", "points" to listOf(1))).last)
        assertEquals(
            "widget: last goes with style 'dots'",
            refused(mapOf("style" to "bars", "points" to listOf(1), "last" to "2026-11-30")),
        )
        for (odd in listOf("2026-11-31", "30 Nov", "2026-1-5", "2026-11-30T00:00")) {
            assertEquals(
                "widget: last must be a day as YYYY-MM-DD, such as 2026-11-30, not '$odd'",
                refused(mapOf("style" to "dots", "points" to listOf(1), "last" to odd)),
            )
        }
    }

    @Test
    fun theStoredFormKeepsZonesAndTheLastDay() {
        val spec = parse(mapOf("style" to "dots", "points" to listOf(0, 4), "zones" to moods, "last" to "2026-11-30"))
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
    }
}
