// LAST_UPDATED: [2026-12-12 Sat 02:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.PageTurn
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The places of a plugin page's row of buttons ([PageButtonRow]): the page's own, with previous and next at the ends. */
class PageButtonRowTest {
    private val set = WidgetSpec.Button("Set a day", WidgetTap(args = "set", label = "Set a day"), icon = "edit_calendar")
    private val november = PageTurn("November", "month 2026-11")
    private val january = PageTurn("January", "month 2027-01")

    /** Without previous or next the row is the page's buttons, as they were given. */
    @Test
    fun withoutTurnsTheRowIsThePagesButtons() {
        assertEquals(listOf(PageSlot("Set a day", "edit_calendar", set.tap)), PageButtonRow.slots(listOf(set), null, null))
        assertEquals(emptyList<PageSlot>(), PageButtonRow.slots(emptyList(), null, null))
    }

    /** Previous is first and next last, each with its arrow; the page's own button stays between them. */
    @Test
    fun previousAndNextAreAtTheEnds() {
        val slots = PageButtonRow.slots(listOf(set), november, january)
        assertEquals(listOf("November", "Set a day", "January"), slots.map { it.label })
        assertEquals(listOf("chevron_left", "edit_calendar", "chevron_right"), slots.map { it.icon })
        assertEquals(WidgetTap(args = "month 2026-11", label = "November"), slots.first().tap)
        assertEquals(PageSlot.Turn.PREVIOUS, slots.first().turn)
        assertEquals(PageSlot.Turn.NEXT, slots.last().turn)
        assertNull(slots[1].turn)
    }

    /** A button that opens a link has the mark for a link out in its icon's place, whatever icon it was given. */
    @Test
    fun aLinkButtonHasTheLinkMark() {
        val github = WidgetSpec.Button("Open on GitHub", WidgetTap(url = "https://github.com", label = "Open on GitHub"), icon = "star")
        assertEquals(
            listOf(PageSlot("Open on GitHub", null, github.tap, link = true), PageSlot("Set a day", "edit_calendar", set.tap)),
            PageButtonRow.slots(listOf(github, set), null, null),
        )
    }

    /**
     * At an end the side the page left out keeps its place, with its arrow, no words and no tap: the
     * button between doesn't move under the thumb as the pages turn.
     */
    @Test
    fun atAnEndTheSideKeepsItsPlaceDisabled() {
        val last = PageButtonRow.slots(listOf(set), november, null)
        assertEquals(3, last.size)
        assertEquals(PageSlot(null, "chevron_right", null, PageSlot.Turn.NEXT), last.last())
        val first = PageButtonRow.slots(emptyList(), null, january)
        assertEquals(listOf(PageSlot(null, "chevron_left", null, PageSlot.Turn.PREVIOUS)), first.dropLast(1))
        assertEquals("January", first.last().label)
    }

    /**
     * A button answers for a run that starts with its tap and fills this page: not for a link, a
     * form, whose run waits for Save, or a page opened over this one.
     */
    @Test
    fun aButtonAnswersForTheRunItStarts() {
        assertEquals(set.tap, PageRow.pressed(set.tap))
        assertNull(PageRow.pressed(WidgetTap(url = "https://github.com", label = "Open")))
        assertNull(PageRow.pressed(WidgetTap(args = "set", form = WidgetForm())))
        assertNull(PageRow.pressed(WidgetTap(args = "repo neovim", toPage = true)))
    }

    /**
     * The run shows in the place of the icon of the button whose tap started it, previous and next
     * too; a button without an icon, or a tap no button has, leaves it to the page's wavy line.
     */
    @Test
    fun theRunShowsInTheTappedButtonsIconsPlace() {
        val slots = PageRow.slots(listOf(set), november, january)
        assertEquals(1, PageRow.answering(slots, set.tap))
        assertEquals(2, PageRow.answering(slots, january.tap))
        assertNull(PageRow.answering(slots, WidgetTap(args = "row 3")))
        assertNull(PageRow.answering(slots, null))
        val bare = WidgetSpec.Button("Add one", WidgetTap(args = "add", label = "Add one"))
        assertNull(PageRow.answering(PageRow.slots(listOf(bare), null, null), bare.tap))
    }
}
