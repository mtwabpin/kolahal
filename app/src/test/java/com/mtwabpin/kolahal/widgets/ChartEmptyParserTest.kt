// LAST_UPDATED: [2026-12-12 Sat 01:40]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.script.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A chart's `empty`: the words in its plot's place while it has nothing to draw (Kolahal 0.5.38). */
class ChartEmptyParserTest {
    private fun parse(raw: Map<String, Any?>) =
        WidgetParser.parse(raw, WidgetKind.CHART, { it }, { it }) as WidgetSpec.Chart

    @Test
    fun theWordsAreKeptAsALabelIs() {
        val spec = parse(mapOf("points" to listOf(4), "empty" to "the line starts tomorrow"))
        // A label: it starts with a capital.
        assertEquals("The line starts tomorrow", spec.empty)
        // Up to 60 characters, cut with "…".
        val long = parse(mapOf("points" to emptyList<Int>(), "empty" to "x".repeat(90))).empty!!
        assertEquals(WidgetParser.MAX_LABEL, long.length)
        assertTrue(long.endsWith("…"))
    }

    @Test
    fun withoutItTheChartIsAsBefore() {
        val spec = parse(mapOf("points" to listOf(1, 2)))
        assertNull(spec.empty)
        assertEquals(WidgetSpec.Chart(WidgetBase(), listOf(1f, 2f)), spec)
        // Empty words are no words.
        assertNull(parse(mapOf("points" to listOf(1), "empty" to "  ")).empty)
    }

    @Test
    fun itIsText() {
        assertEquals(
            "widget: empty must be text, not true",
            assertThrows(IllegalArgumentException::class.java) { parse(mapOf("points" to listOf(1), "empty" to true)) }.message,
        )
    }

    /** It is kept in the stored form, and read back. Without it, nothing is written. */
    @Test
    fun theStoredFormKeepsIt() {
        val spec = parse(mapOf("points" to listOf(3), "style" to "dots", "empty" to "No days yet"))
        val text = WidgetJson.encode(spec)
        assertEquals("No days yet", (Json.parse(text) as Map<*, *>)["empty"])
        assertEquals(spec, WidgetJson.decode(text))
        assertTrue("empty" !in (Json.parse(WidgetJson.encode(parse(mapOf("points" to listOf(3))))) as Map<*, *>).keys)
    }
}
