// LAST_UPDATED: [2026-12-24 Thu 15:58]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.script.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A chart's `highlight`: whether its last bar stands out (Kolahal 1.17.0). */
class ChartHighlightParserTest {
    private val hours = mapOf("points" to listOf(4, 9, 6), "style" to "bars")

    private fun parse(raw: Map<String, Any?>) =
        WidgetParser.parse(raw, WidgetKind.CHART, { it }, { it }) as WidgetSpec.Chart

    private fun message(raw: Map<String, Any?>) =
        assertThrows(IllegalArgumentException::class.java) { parse(raw) }.message

    @Test
    fun theLastBarStandsOutUnlessItSaysFalse() {
        assertTrue(parse(hours).highlight)
        assertTrue(parse(hours + ("highlight" to true)).highlight)
        assertFalse(parse(hours + ("highlight" to false)).highlight)
    }

    @Test
    fun itIsForBarsAndTrueOrFalse() {
        for (style in listOf("line", "dots")) {
            assertEquals("widget: highlight goes with style 'bars'", message(hours + mapOf("style" to style, "highlight" to false)))
        }
        assertEquals("widget: highlight must be true or false, not 'last'", message(hours + ("highlight" to "last")))
    }

    /** Only false is written, so a chart of before is stored as it was. */
    @Test
    fun theStoredFormKeepsIt() {
        val spec = parse(hours + ("highlight" to false))
        val text = WidgetJson.encode(spec)
        assertEquals(false, (Json.parse(text) as Map<*, *>)["highlight"])
        assertEquals(spec, WidgetJson.decode(text))
        assertTrue("highlight" !in (Json.parse(WidgetJson.encode(parse(hours))) as Map<*, *>).keys)
    }
}
