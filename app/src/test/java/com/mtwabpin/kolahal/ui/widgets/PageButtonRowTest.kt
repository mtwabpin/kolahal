// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.PageTurn
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    /** Three buttons on a phone 360 dp wide: what their labels are fitted to. */
    @Test
    fun theButtonsShareTheRow() {
        assertEquals(104f, PageButtonRow.widthDp(360f, 3))
        assertEquals(160f, PageButtonRow.widthDp(360f, 2))
        assertEquals(328f, PageButtonRow.widthDp(360f, 1))
    }

    /**
     * A button answers for a run that starts with its tap and fills this page: not for a link, a
     * form, whose run waits for Save, or a page opened over this one.
     */
    @Test
    fun aButtonAnswersForTheRunItStarts() {
        assertEquals(set.tap, PageButtonRow.pressed(set.tap))
        assertNull(PageButtonRow.pressed(WidgetTap(url = "https://github.com", label = "Open")))
        assertNull(PageButtonRow.pressed(WidgetTap(args = "set", form = WidgetForm())))
        assertNull(PageButtonRow.pressed(WidgetTap(args = "repo neovim", toPage = true)))
    }

    /**
     * The run shows in the place of the icon of the button whose tap started it, previous and next
     * too; a button without an icon, or a tap no button has, leaves it to the page's wavy line.
     */
    @Test
    fun theRunShowsInTheTappedButtonsIconsPlace() {
        val slots = PageButtonRow.slots(listOf(set), november, january)
        assertEquals(1, PageButtonRow.answering(slots, set.tap))
        assertEquals(2, PageButtonRow.answering(slots, january.tap))
        assertNull(PageButtonRow.answering(slots, WidgetTap(args = "row 3")))
        assertNull(PageButtonRow.answering(slots, null))
        val bare = WidgetSpec.Button("Add one", WidgetTap(args = "add", label = "Add one"))
        assertNull(PageButtonRow.answering(PageButtonRow.slots(listOf(bare), null, null), bare.tap))
    }

    /** Beside a button of the page's own, previous and next show as the page's pager says; else the buttons are even. */
    @Test
    fun thePagerCountsBesideAButtonOfThePagesOwn() {
        fun layout(buttons: List<WidgetSpec.Button>, previous: PageTurn?, next: PageTurn?, pager: PluginPage.Pager) =
            PageButtonRow.layout(PageButtonRow.slots(buttons, previous, next), pager)
        for (pager in PluginPage.Pager.entries) {
            assertEquals(PageButtonRow.Layout.EVEN, layout(listOf(set), null, null, pager))
            assertEquals(PageButtonRow.Layout.EVEN, layout(listOf(set, set, set), null, null, pager))
            assertEquals(PageButtonRow.Layout.EVEN, layout(emptyList(), november, january, pager))
        }
        assertEquals(PageButtonRow.Layout.ARROWS, layout(listOf(set), november, january, PluginPage.Pager.ARROWS))
        assertEquals(PageButtonRow.Layout.ARROWS, layout(listOf(set), november, null, PluginPage.Pager.ARROWS))
        assertEquals(PageButtonRow.Layout.NAMES, layout(listOf(set), null, january, PluginPage.Pager.NAMES))
    }

    /** A main button is wide beside the others' icons; alone, or with previous or next, it changes nothing. */
    @Test
    fun aMainButtonIsWideBesideTheOthersIcons() {
        fun slots(count: Int, main: Int?, next: PageTurn? = null) = PageButtonRow.slots(List(count) { set }, null, next, main)
        assertEquals(PageButtonRow.Layout.MAIN, PageButtonRow.layout(slots(3, 1), PluginPage.Pager.ARROWS))
        assertEquals(PageButtonRow.Layout.MAIN, PageButtonRow.layout(slots(2, 0), PluginPage.Pager.ARROWS))
        assertEquals(PageButtonRow.Layout.EVEN, PageButtonRow.layout(slots(1, 0), PluginPage.Pager.ARROWS))
        assertEquals(PageButtonRow.Layout.ARROWS, PageButtonRow.layout(slots(1, 0, january), PluginPage.Pager.ARROWS))
        assertEquals(listOf(false, true, false), slots(3, 1).map { it.main })
        assertEquals(200f, PageButtonRow.betweenDp(360f, 1f, icons = 2))
        assertEquals(264f, PageButtonRow.betweenDp(360f, 1f, icons = 1))
    }

    /** The arrows are 56 dp wide, and 48 dp on a narrow phone or with a large font; the button has the rest. */
    @Test
    fun theArrowsAreNarrowerWhereTheButtonNeedsTheRoom() {
        assertEquals(56f, PageButtonRow.arrowDp(360f, 1.3f))
        assertEquals(48f, PageButtonRow.arrowDp(320f, 1f))
        assertEquals(48f, PageButtonRow.arrowDp(360f, 1.5f))
        assertEquals(200f, PageButtonRow.betweenDp(360f, 1f))
        assertEquals(176f, PageButtonRow.betweenDp(320f, 1f))
    }

    @Test
    fun anArrowSaysWhereItGoes() {
        assertEquals("Previous, November", PageButtonRow.said(PageSlot.Turn.PREVIOUS, "November"))
        assertEquals("Next", PageButtonRow.said(PageSlot.Turn.NEXT, null))
    }

    /** A label gets narrower sides, then smaller text, then two lines, then smaller still. */
    @Test
    fun aLabelIsFittedStepByStep() {
        val steps = ActionFit.steps(16f, 14f, 10f)
        assertEquals(
            listOf(
                ActionFit.Step(24f, 16f, 1), ActionFit.Step(16f, 16f, 1), ActionFit.Step(16f, 14f, 1),
                ActionFit.Step(16f, 14f, 2), ActionFit.Step(16f, 13f, 2), ActionFit.Step(16f, 12f, 2),
                ActionFit.Step(16f, 11f, 2), ActionFit.Step(16f, 10f, 2),
            ),
            steps,
        )
        assertEquals(steps[0], ActionFit.choose(steps) { true })
        assertEquals(steps[3], ActionFit.choose(steps) { it.lines == 2 })
        assertNull(ActionFit.choose(steps) { false })
        // Previous and next alone get smaller on one line first, to what the usual font size draws: 14 sp at 1.25× is 11.2 sp.
        assertEquals(
            listOf(16f to 1, 16f to 1, 14f to 1, 13f to 1, 12f to 1, 11.2f to 1, 14f to 2, 13f to 2),
            ActionFit.steps(16f, 14f, 13f, oneLineSp = 11.2f).map { it.sp to it.lines },
        )
    }

    /** A page that turns keeps its row: other labels, or an end, are no other row. Another icon or layout is. */
    @Test
    fun aTurnKeepsTheRow() {
        fun shape(label: String, icon: String?, previous: PageTurn?, pager: PluginPage.Pager = PluginPage.Pager.ARROWS): Any {
            val slots = PageButtonRow.slots(listOf(WidgetSpec.Button(label, WidgetTap(args = label), icon)), previous, PageTurn("Argon", "18"))
            return PageButtonRow.shape(slots, PageButtonRow.layout(slots, pager))
        }
        val row = shape("Set", "wallpaper", PageTurn("Neon", "10"))
        assertEquals(row, shape("Set as wallpaper", "wallpaper", null))
        assertNotEquals(row, shape("Set", "add", PageTurn("Neon", "10")))
        assertNotEquals(row, shape("Set", "wallpaper", PageTurn("Neon", "10"), PluginPage.Pager.NAMES))
    }
}
