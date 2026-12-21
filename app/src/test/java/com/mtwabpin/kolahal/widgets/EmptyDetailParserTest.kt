// LAST_UPDATED: [2026-12-21 Mon 20:22]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A list's `emptyDetail` (Kolahal 1.11.0): a smaller line under its `empty` words, as long, on
 * kind `list` only.
 */
class EmptyDetailParserTest {
    private fun parse(raw: Map<String, Any?>, kind: WidgetKind = WidgetKind.LIST) =
        WidgetParser.parse(raw, kind, { it }, { it })

    @Test
    fun aListKeepsItsEmptyDetail() {
        val spec = parse(
            mapOf("items" to emptyList<Any>(), "empty" to "No live match", "emptyDetail" to "Next: India v Australia · Sat 14:00")
        ) as WidgetSpec.Rows
        assertEquals("No live match", spec.empty)
        assertEquals("Next: India v Australia · Sat 14:00", spec.emptyDetail)
    }

    @Test
    fun withoutItTheListIsAsBefore() {
        val spec = parse(mapOf("items" to emptyList<Any>(), "empty" to "No live match")) as WidgetSpec.Rows
        assertNull(spec.emptyDetail)
    }

    /** As long as `empty` may be: 60, then cut. */
    @Test
    fun itIsCutAtSixty() {
        val long = "Next: " + "India v Australia, ".repeat(6)
        val spec = parse(mapOf("items" to emptyList<Any>(), "emptyDetail" to long)) as WidgetSpec.Rows
        val kept = checkNotNull(spec.emptyDetail)
        assertTrue(kept, kept.length <= WidgetParser.MAX_LABEL)
        assertTrue(kept, kept.startsWith("Next: India v Australia"))
    }

    /** Only a list has it: another kind says it has no such field. */
    @Test
    fun anotherKindRefusesIt() {
        val message = assertThrows(IllegalArgumentException::class.java) {
            parse(mapOf("value" to "42", "emptyDetail" to "Next"), WidgetKind.STAT)
        }.message.orEmpty()
        assertTrue(message, message.contains("has no field 'emptyDetail'"))
    }

    /** The stored form keeps it, and reads it back. */
    @Test
    fun theStoredFormKeepsIt() {
        val spec = parse(mapOf("items" to emptyList<Any>(), "empty" to "No live match", "emptyDetail" to "Next: Sat 14:00"))
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
    }
}
