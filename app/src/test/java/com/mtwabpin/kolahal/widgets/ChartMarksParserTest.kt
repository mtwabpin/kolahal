// LAST_UPDATED: [2026-12-24 Thu 15:58]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A chart's `marks` and `goal` (Kolahal 0.5.28): up to 3 points called out, `at` the point's place
 * in `points` as given, and a level the scale takes in.
 */
class ChartMarksParserTest {
    private fun parse(raw: Map<String, Any?>) =
        WidgetParser.parse(mapOf("points" to listOf(1, 2, 3, 4, 5)) + raw, WidgetKind.CHART, { it }, { it }) as WidgetSpec.Chart

    private fun refused(raw: Map<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(raw) }.message

    private fun mark(at: Any?, label: String? = null) = mapOf("at" to at, "label" to label)

    @Test
    fun marksAndAGoalAreKept() {
        val spec = parse(
            mapOf(
                "marks" to listOf(mark(2, "rent"), mark(5.0)),
                "goal" to mapOf("value" to 4.5, "label" to "budget"),
            )
        )
        // Labels start with a capital, as a chart's labels do.
        assertEquals(listOf(WidgetSpec.ChartMark(2, "Rent"), WidgetSpec.ChartMark(5)), spec.marks)
        assertEquals(WidgetSpec.ChartGoal(4.5f, "Budget"), spec.goal)
    }

    @Test
    fun notSetIsTheChartAsBefore() {
        val spec = parse(emptyMap())
        assertEquals(emptyList<WidgetSpec.ChartMark>(), spec.marks)
        assertNull(spec.goal)
        assertEquals(WidgetSpec.Chart(WidgetBase(), listOf(1f, 2f, 3f, 4f, 5f)), spec)
    }

    /** The first 3 marks are kept; a mark's label is cut at 12, a goal's at 16. */
    @Test
    fun theFieldsHaveTheirLimits() {
        val spec = parse(
            mapOf(
                "marks" to listOf(mark(1, "x".repeat(20)), mark(2), mark(3), mark(4)),
                "goal" to mapOf("value" to 3, "label" to "y".repeat(30)),
            )
        )
        assertEquals(listOf(1, 2, 3), spec.marks.map { it.at })
        assertEquals(WidgetParser.MAX_MARK_LABEL, spec.marks[0].label!!.length)
        assertTrue(spec.marks[0].label!!.endsWith("…"))
        assertEquals(WidgetParser.MAX_GOAL_LABEL, spec.goal!!.label!!.length)
        // Only the marks that are kept are checked.
        assertEquals(3, parse(mapOf("marks" to listOf(mark(1), mark(2), mark(3), mark("x")))).marks.size)
    }

    @Test
    fun atIsAWholeNumberFromOneToThePoints() {
        assertEquals("widget: item 1 of marks: at must be a whole number from 1 to 5, not 0", refused(mapOf("marks" to listOf(mark(0)))))
        assertEquals("widget: item 2 of marks: at must be a whole number from 1 to 5, not 2.5", refused(mapOf("marks" to listOf(mark(1), mark(2.5)))))
        assertEquals("widget: item 1 of marks: at must be a whole number from 1 to 5, not 6", refused(mapOf("marks" to listOf(mark(6)))))
        assertEquals("widget: item 1 of marks: at must be a whole number, not 'two'", refused(mapOf("marks" to listOf(mark("two")))))
        assertEquals("widget: item 1 of marks: at is needed: the point's place in points, from 1", refused(mapOf("marks" to listOf(mapOf("label" to "Rent")))))
        assertEquals(
            "widget: item 1 of marks: at has no point to mark: points is empty",
            assertThrows(IllegalArgumentException::class.java) {
                WidgetParser.parse(mapOf("points" to emptyList<Int>(), "marks" to listOf(mark(1))), WidgetKind.CHART, { it }, { it })
            }.message
        )
        assertEquals("widget: item 1 of marks: no field 'where'; use at, label", refused(mapOf("marks" to listOf(mapOf("at" to 1, "where" to 2)))))
        assertEquals("widget: marks must be a list of { at, label }, not 3", refused(mapOf("marks" to 3)))
    }

    @Test
    fun aGoalNeedsANumber() {
        assertEquals("widget: goal: value is needed: the level to reach or to stay under", refused(mapOf("goal" to mapOf("label" to "Budget"))))
        assertEquals("widget: goal: value must be a number, not '1,500'", refused(mapOf("goal" to mapOf("value" to "1,500"))))
        assertEquals("widget: goal: no field 'max'; use value, label", refused(mapOf("goal" to mapOf("value" to 1, "max" to 2))))
        assertEquals("widget: goal must be { value, label }, not 1500", refused(mapOf("goal" to 1500)))
    }

    /** `at` counts the points as given: a mark on one the 60-point cut dropped is left out, the others move with the cut. */
    @Test
    fun theCutDropsAMarkOnAPointItDropped() {
        val spec = WidgetParser.parse(
            mapOf("points" to (1..70).toList(), "marks" to listOf(mark(10, "Gone"), mark(11, "First"), mark(70, "Last"))),
            WidgetKind.CHART, { it }, { it }
        ) as WidgetSpec.Chart
        assertEquals(60, spec.points.size)
        assertEquals(listOf(WidgetSpec.ChartMark(1, "First"), WidgetSpec.ChartMark(60, "Last")), spec.marks)
        assertEquals(11f, spec.points[spec.marks[0].at - 1])
        assertEquals(70f, spec.points[spec.marks[1].at - 1])
    }

    /** The error an older Kolahal gives names the field; this one lists both among a chart's fields. */
    @Test
    fun theFieldsAreAChartsOwn() {
        val message = refused(mapOf("goals" to 1))!!
        assertTrue(message, message.startsWith("widget: a chart widget has no field 'goals'; use "))
        assertTrue(message, message.endsWith("summary, marks, goal, series, zones, last, empty, highlight"))
        // Another kind has neither.
        assertTrue(
            assertThrows(IllegalArgumentException::class.java) {
                WidgetParser.parse(mapOf("value" to "1", "goal" to mapOf("value" to 1)), WidgetKind.STAT, { it }, { it })
            }.message!!.startsWith("widget: a stat widget has no field 'goal'")
        )
    }

    /** Stored and read back as parsed; a stored mark off the points kept, or a goal without a number, is refused. */
    @Test
    fun theStoredFormKeepsThem() {
        val spec = parse(mapOf("marks" to listOf(mark(2, "Rent"), mark(4)), "goal" to mapOf("value" to 4, "label" to "Budget")))
        val text = WidgetJson.encode(spec)
        assertEquals(spec, WidgetJson.decode(text))
        val plain = """{"v":1,"kind":"chart","points":[1,2,3]"""
        assertEquals(listOf(WidgetSpec.ChartMark(3)), (WidgetJson.decode("$plain,\"marks\":[{\"at\":3}]}") as WidgetSpec.Chart).marks)
        assertNull(WidgetJson.decode("$plain,\"marks\":[{\"at\":4}]}"))
        assertNull(WidgetJson.decode("$plain,\"marks\":[{\"at\":1.5}]}"))
        assertNull(WidgetJson.decode("$plain,\"marks\":[{\"label\":\"Rent\"}]}"))
        assertNull(WidgetJson.decode("$plain,\"goal\":{\"label\":\"Budget\"}}"))
        assertNull(WidgetJson.decode("$plain,\"goal\":1500}"))
        // A chart stored before them reads as it did.
        assertEquals(WidgetSpec.Chart(WidgetBase(), listOf(1f, 2f, 3f)), WidgetJson.decode("$plain}"))
    }
}
