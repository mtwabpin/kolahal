// LAST_UPDATED: [2026-12-24 Thu 15:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A chart's marks and goal on its plot: the scale, the labels that show, what each size draws and what is said. */
class ChartMarksTest {
    private val marks = listOf(WidgetSpec.ChartMark(5, "Rent"), WidgetSpec.ChartMark(2, "Trip"))
    private val goal = WidgetSpec.ChartGoal(1500f, "Budget")
    private val chart = WidgetSpec.Chart(WidgetBase(), listOf(0f, 400f, 900f, 1100f, 1240f), marks = marks, goal = goal)

    /** The scale takes the goal in, so a line under the goal is drawn under it; min and max still win. */
    @Test
    fun theScaleTakesInTheGoal() {
        val points = listOf(10f, 40f, 30f)
        assertEquals(10f to 40f, WidgetWords.scale(points, null, null, false))
        assertEquals(10f to 60f, WidgetWords.scale(points, null, null, false, goal = 60f))
        assertEquals(5f to 40f, WidgetWords.scale(points, null, null, false, goal = 5f))
        // Bars still stand on zero.
        assertEquals(0f to 60f, WidgetWords.scale(points, null, null, true, goal = 60f))
        assertEquals(0f to 100f, WidgetWords.scale(points, 0f, 100f, false, goal = 150f))
    }

    /** Two labels that would touch: the later one shows, the earlier keeps only its ring. */
    @Test
    fun theLaterLabelWins() {
        // 40 px wide each, at 80 and 120: they meet.
        assertEquals(listOf(null, 120f), ChartMarks.place(listOf(100f, 140f), listOf(40f, 40f), 300f, 4f))
        // Far enough apart, both show.
        assertEquals(listOf(80f, 180f), ChartMarks.place(listOf(100f, 200f), listOf(40f, 40f), 300f, 4f))
        // Closer than the gap counts as touching.
        assertEquals(listOf(null, 122f), ChartMarks.place(listOf(100f, 142f), listOf(40f, 40f), 300f, 4f))
        // Of three, the last wins over the middle one, and the first, clear of the last, shows.
        assertEquals(listOf(0f, null, 200f), ChartMarks.place(listOf(10f, 200f, 220f), listOf(40f, 40f, 40f), 300f, 4f))
        // A mark without a label takes no room.
        assertEquals(listOf(80f, null), ChartMarks.place(listOf(100f, 105f), listOf(40f, null), 300f, 4f))
    }

    /** A label is held inside the plot: at its start and at its end. */
    @Test
    fun aLabelStaysInsideThePlot() {
        assertEquals(listOf(0f, 260f), ChartMarks.place(listOf(2f, 299f), listOf(40f, 40f), 300f, 4f))
    }

    @Test
    fun eachSizeDrawsItsShare() {
        val large = ChartMarks.shown(chart, WidgetSizes.Box.LARGE)
        // In the order of the points they mark.
        assertEquals(listOf(2, 5), large.marks.map { it.at })
        assertEquals(goal, large.goal)
        assertEquals(true, large.words)
        val wide = ChartMarks.shown(chart, WidgetSizes.Box.WIDE)
        assertEquals(2, wide.marks.size)
        assertEquals(false, wide.words)
        assertEquals(ChartMarks.Shown.NONE, ChartMarks.shown(chart, WidgetSizes.Box.SMALL))
        // Dots have no height scale.
        assertEquals(ChartMarks.Shown.NONE, ChartMarks.shown(chart.copy(style = "dots"), WidgetSizes.Box.LARGE))
        // Bold and Shape: the goal's line, no label, no marks.
        assertEquals(ChartMarks.Shown(goal = goal), ChartMarks.goalOnly(chart, WidgetSizes.Box.LARGE))
        assertEquals(ChartMarks.Shown.NONE, ChartMarks.goalOnly(chart, WidgetSizes.Box.SMALL))
        assertEquals(ChartMarks.Shown.NONE, ChartMarks.goalOnly(chart.copy(style = "dots"), WidgetSizes.Box.WIDE))
    }

    @Test
    fun aScreenReaderHearsTheGoalAndTheMarks() {
        assertEquals("Budget 1500; marked: Trip, point 2; Rent, point 5", WidgetWords.marksSummary(chart))
        assertEquals("Goal 1500", WidgetWords.marksSummary(chart.copy(marks = emptyList(), goal = WidgetSpec.ChartGoal(1500f))))
        assertEquals("marked: point 3", WidgetWords.marksSummary(chart.copy(marks = listOf(WidgetSpec.ChartMark(3)), goal = null)))
        assertNull(WidgetWords.marksSummary(chart.copy(marks = emptyList(), goal = null)))
        assertNull(WidgetWords.marksSummary(chart.copy(style = "dots")))
    }

    /** The last bar is in full color, and so are marked and picked ones. Without the highlight all are, unless one is called out. */
    @Test
    fun whichBarsAreInFullColor() {
        /** The bars in full color of 4, with those of [marks] marked and [picked] picked. */
        fun full(highlight: Boolean, marks: Set<Int> = emptySet(), picked: Int? = null) = (0..3).filter {
            ChartMarks.full(it == 3, highlight, marked = it in marks, picked = it == picked, called = marks.isNotEmpty() || picked != null)
        }
        assertEquals(listOf(3), full(true))
        assertEquals(listOf(1, 3), full(true, marks = setOf(1)))
        assertEquals(listOf(0, 3), full(true, picked = 0))
        assertEquals(listOf(0, 1, 2, 3), full(false))
        assertEquals(listOf(1), full(false, marks = setOf(1)))
        assertEquals(listOf(0, 1), full(false, marks = setOf(1), picked = 0))
        assertEquals(listOf(3), full(false, marks = setOf(3)))
    }
}
