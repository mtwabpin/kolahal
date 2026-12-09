// LAST_UPDATED: [2026-12-09 Wed 21:43]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A held card's place on Arrange widgets, the widgets the page preview draws, and a pill chart's marks on a low plot. */
class ArrangeAndPreviewTest {
    private fun w(id: Int?, order: Int, column: Int = 0, top: Int = 0, location: String = WidgetLocation.PANEL) =
        PlacedWidget(id, "com.a/.W$order", 0L, 120, order, location, span = 6, column = column, topDp = top)

    /**
     * A held widget lands where the finger shows it, on whichever page is in the frame: its top left when
     * it was lifted, moved as far as the finger, which moves less on a page drawn smaller.
     */
    @Test
    fun aHeldWidgetLandsWhereTheFingerShowsIt() {
        val d = Dragged(
            key = "w1",
            pointer = PointerId(0),
            from = Offset(500f, 1000f),
            grab = Offset(20f, 20f),
            widthPx = 500,
            widthDp = 190,
            start = Offset(400f, 900f),
            scroll = 0,
            scale = 0.5f,
            oneShape = false,
            before = emptyList(),
        )
        assertEquals(Offset(500f, 1000f), d.from + d.moved(0))
        d.window = Offset(450f, 950f)
        assertEquals(Offset(600f, 1100f), d.from + d.moved(0))
        // The page scrolled 30 down under the finger.
        assertEquals(Offset(600f, 1130f), d.from + d.moved(30))
    }

    /** App widgets restored from a backup that wait for Add again aren't on the page, so the preview leaves them out. */
    @Test
    fun thePreviewLeavesOutWidgetsWaitingForAddAgain() {
        val placed = w(7, 1, column = 6, top = 0)
        val waiting = w(null, 0)
        assertTrue(waiting.pending)
        val other = w(8, 2, location = WidgetPages.locationOf(2))
        assertEquals(listOf(placed), previewedWidgets(listOf(waiting, placed, other)))
        // Only waiting ones: the preview says there are no widgets yet.
        assertEquals(emptyList<PlacedWidget>(), previewedWidgets(listOf(waiting)))
        // In reading order: the start column first on a row.
        assertEquals(listOf(w(9, 3), placed), previewedWidgets(listOf(waiting, placed, w(9, 3))))
    }

    /** A plot lower than one pill (a large font size) used to throw while drawing: the marks fit the plot now. */
    @Test
    fun aPlotLowerThanOnePillDoesNotThrow() {
        // A low value is still a round dot, one pill high.
        assertEquals(14f, PillPlot.pillHeight(100f, 0f, 14f), 0f)
        assertEquals(50f, PillPlot.pillHeight(100f, 0.5f, 14f), 0f)
        // The plot lower than the pill: every pill is the plot's height.
        assertEquals(8f, PillPlot.pillHeight(8f, 0f, 14f), 0f)
        assertEquals(8f, PillPlot.pillHeight(8f, 1f, 14f), 0f)
        // The goal line stays inside the plot, and in a plot under its own width it stays at the top.
        assertEquals(1f, PillPlot.goalY(0f, 100f, 1f), 0f)
        assertEquals(99f, PillPlot.goalY(120f, 100f, 1f), 0f)
        assertEquals(1f, PillPlot.goalY(0.5f, 1f, 1f), 0f)
    }
}
