// LAST_UPDATED: [2026-12-18 Fri 16:06]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The room in front of a list's titles ([rowLeadDp]): the titles line up whether a row has a mark or not. */
class RowLeadTest {
    private val live = WidgetSpec.Row("Liverpool v Everton", color = StyledText.ColorRole.ACCENT)
    private val over = WidgetSpec.Row("Arsenal v Chelsea")

    @Test
    fun aDotOnOneRowKeepsItsRoomOnEvery() {
        // A dot of 8 dp and 10 after it: the row without one keeps the same room.
        assertEquals(18f, rowLeadDp(listOf(live, over), pictureDp = null, iconDp = 0f))
        // No mark on any row: no room.
        assertEquals(0f, rowLeadDp(listOf(over, over.copy(title = "Spurs v Fulham")), pictureDp = null, iconDp = 0f))
        assertEquals(0f, rowLeadDp(emptyList(), pictureDp = null, iconDp = 0f))
    }

    @Test
    fun theWidestMarkSetsTheRoom() {
        val icon = WidgetSpec.Row("Rain", icon = "rainy")
        // An icon of 18 dp and 10 after it is wider than a dot.
        assertEquals(28f, rowLeadDp(listOf(live, icon, over), pictureDp = null, iconDp = 18f))
        // A picture of 32 dp and its gap, where the list draws pictures; else the row's icon or dot counts.
        val pictured = WidgetSpec.Row("Story", image = "https://example.com/a.png")
        assertEquals(32f + 10f, rowLeadDp(listOf(pictured, over), pictureDp = 32f, iconDp = 0f))
        assertEquals(0f, rowLeadDp(listOf(pictured, over), pictureDp = null, iconDp = 0f))
        // An app's icon is a picture.
        val app = WidgetSpec.Row("YouTube", app = "com.google.android.youtube")
        assertEquals(32f + 10f, rowLeadDp(listOf(app, live), pictureDp = 32f, iconDp = 0f))
    }

    @Test
    fun aCheckboxRowKeepsItsOwnPlace() {
        // A row with a checkbox has its color on the box: it gives the others no room, and takes none.
        val todo = WidgetSpec.Row("Buy milk", color = StyledText.ColorRole.GOOD, done = false)
        assertEquals(0f, rowLeadDp(listOf(todo, over), pictureDp = null, iconDp = 0f))
    }

    @Test
    fun theTodosCardsDotLinesUpItsTitles() {
        // The Todos card ([DoneMark.DOT]): each row's checkbox is a dot of 8 dp with 10 after it, in the
        // room in front of the titles, so the titles line up, ticked or not. The box's 34 dp are the title's.
        val open = WidgetSpec.Row("Pay rent", done = false)
        val ticked = WidgetSpec.Row("Call the bank", done = true)
        assertEquals(DoneDots.LEAD_DP, rowLeadDp(listOf(open, ticked), pictureDp = null, iconDp = 0f, mark = DoneMark.DOT))
        assertEquals(18f, DoneDots.LEAD_DP)
        // A row of another kind keeps the same room, as beside a color's dot.
        assertEquals(18f, rowLeadDp(listOf(open, over), pictureDp = null, iconDp = 0f, mark = DoneMark.DOT))
        // An icon still sets a wider room.
        val icon = WidgetSpec.Row("Rain", icon = "rainy")
        assertEquals(28f, rowLeadDp(listOf(open, icon), pictureDp = null, iconDp = 18f, mark = DoneMark.DOT))
        // A plugin's list keeps its checkboxes: the same rows give no room there.
        assertEquals(0f, rowLeadDp(listOf(open, ticked), pictureDp = null, iconDp = 0f))
    }

    @Test
    fun onlyAPluginsListHasCheckboxes() {
        val todo = WidgetSpec.Row("Buy milk", done = false)
        assertTrue(checked(todo, DoneMark.CHECK))
        assertFalse(dotted(todo, DoneMark.CHECK))
        assertFalse(checked(todo, DoneMark.DOT))
        assertTrue(dotted(todo, DoneMark.DOT))
        // A row without `done` is the same in both: its color's dot, or none.
        for (mark in DoneMark.entries) {
            assertFalse(checked(over, mark))
            assertFalse(dotted(over, mark))
            assertTrue(dotted(live, mark))
        }
    }
}
