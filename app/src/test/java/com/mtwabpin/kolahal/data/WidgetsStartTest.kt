// LAST_UPDATED: [2026-12-10 Thu 17:01]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `widgets.start`: the widgets page home opens on, stored by the page's id so it stays with the page. */
class WidgetsStartTest {
    // Page 3 was removed: the third page keeps its id, 4.
    private val pages = listOf(WidgetPage("panel"), WidgetPage("panel:2", "Travel"), WidgetPage("panel:4"))

    /** Stored values: off, or an id a widgets page can have; nothing else, "on" included. */
    @Test
    fun onlyOffOrAPagesIdIsStored() {
        assertEquals("off", WidgetsStart.parse("off"))
        assertEquals("off", WidgetsStart.parse("OFF"))
        assertEquals("widgets", WidgetsStart.parse("widgets"))
        assertEquals("widgets:4", WidgetsStart.parse(" Widgets:4 "))
        assertNull(WidgetsStart.parse("on"))
        assertNull(WidgetsStart.parse("2"))
        assertNull(WidgetsStart.parse("widgets:1"))
        assertNull(WidgetsStart.parse("log"))
        assertNull(WidgetsStart.parse(""))
    }

    /** Typed: a page's number or name gives its id; an id of a page that is there, as it is. */
    @Test
    fun aNumberOrANameGivesThePagesId() {
        assertEquals("off", WidgetsStart.typed("off", pages))
        assertEquals("widgets", WidgetsStart.typed("1", pages))
        assertEquals("widgets:2", WidgetsStart.typed("2", pages))
        assertEquals("by its place, not its id", "widgets:4", WidgetsStart.typed("3", pages))
        assertEquals("widgets:2", WidgetsStart.typed("travel", pages))
        assertEquals("widgets:2", WidgetsStart.typed("Tra", pages))
        assertEquals("widgets:4", WidgetsStart.typed("widgets:4", pages))
        assertNull("no page 4", WidgetsStart.typed("4", pages))
        assertNull("its page was removed", WidgetsStart.typed("widgets:3", pages))
        assertNull(WidgetsStart.typed("on", pages))
        assertNull(WidgetsStart.typed("Work", pages))
    }

    /** The page home opens on, by its index: it follows the page when the pages before it change; a page that is gone gives page 1. */
    @Test
    fun thePageFollowsItsIdAndFallsBackToPageOne() {
        assertNull(WidgetsStart.index("off", pages))
        assertEquals(0, WidgetsStart.index("widgets", pages))
        assertEquals(2, WidgetsStart.index("widgets:4", pages))
        // Page 2 removed: the page with id 4 is second now.
        assertEquals(1, WidgetsStart.index("widgets:4", pages - pages[1]))
        // Renamed: the same page.
        assertEquals(1, WidgetsStart.index("widgets:2", listOf(pages[0], pages[1].copy(name = "Work"), pages[2])))
        assertEquals(0, WidgetsStart.index("widgets:2", pages - pages[1]))
        assertNull(WidgetsStart.index("widgets", emptyList()))
        assertEquals("widgets:4", WidgetsStart.of(pages[2]))
    }

    /** A backup's start page with a gap in its ids, restored where page 1 is alone: its page's id here. */
    @Test
    fun aBackupsStartFollowsItsPagesNewId() {
        val (_, into) = WidgetPages.merge(WidgetPages.ONE, listOf(WidgetPage("panel"), WidgetPage("panel:3"), WidgetPage("panel:4")))
        assertEquals("widgets:3", WidgetsStart.imported("widgets:4", into))
        assertEquals("widgets:2", WidgetsStart.imported("widgets:3", into))
        assertEquals("widgets", WidgetsStart.imported("widgets", into))
        assertEquals("off", WidgetsStart.imported("off", into))
        assertEquals("its page didn't come: page 1", "widgets", WidgetsStart.imported("widgets:7", into))
    }

    /** A removed page that home opened on gives page 1, so a page added later with its id doesn't take its place; another stays. */
    @Test
    fun removingTheStartPageGivesPageOne() {
        assertEquals("widgets", WidgetsStart.afterRemoving("widgets:4", "panel:4"))
        assertEquals("widgets:4", WidgetsStart.afterRemoving("widgets:4", "panel:2"))
        assertEquals("off", WidgetsStart.afterRemoving("off", "panel:2"))
        assertEquals("widgets", WidgetsStart.afterRemoving("widgets", "panel:2"))
    }

    /**
     * The page's place in home's order, as MainActivity finds it: the start page's index through
     * [HomeOrder.placeOf], wherever `home.pages` puts it.
     */
    @Test
    fun thePlaceFollowsHomesOrder() {
        val order = HomeOrder.of(listOf("widgets:4", "log", "widgets", "widgets:2"), pages, assistant = false)
        assertEquals(0, order.placeOf(WidgetsStart.index("widgets:4", pages)!!))
        assertEquals(2, order.placeOf(WidgetsStart.index("widgets", pages)!!))
        assertEquals("a page that is gone: page 1", 2, order.placeOf(WidgetsStart.index("widgets:9", pages)!!))
    }

    /** What a saved `widgets.start` from when it was a switch reads as: the page home opens on, by its index. */
    private fun opensOn(saved: Map<String, String>): Int? {
        val value = Keys.migrate(saved)[Keys.WIDGETS_START.key] ?: return null
        return WidgetsStart.index(Keys.WIDGETS_START.parse(value) ?: return null, pages)
    }

    /** A saved setting from when it was a switch is kept: on opens on page 1, off on the log. */
    @Test
    fun aSavedSwitchKeepsWhereHomeOpens() {
        assertEquals(mapOf("widgets.start" to "widgets"), Keys.migrate(mapOf("widgets.start" to "on")))
        assertEquals(0, opensOn(mapOf("widgets.start" to "on")))
        assertEquals(mapOf("widgets.start" to "off"), Keys.migrate(mapOf("widgets.start" to "off")))
        assertNull(opensOn(mapOf("widgets.start" to "off")))
        // Today's values stay as they are.
        assertEquals(mapOf("widgets.start" to "widgets:4"), Keys.migrate(mapOf("widgets.start" to "widgets:4")))
    }

    /**
     * A backup from when it was a switch imports as page 1: the import reads its settings with lower-case
     * names, through [Keys.migrate], and sets each one ([Keys.WIDGETS_START] parses what it gets).
     */
    @Test
    fun aBackupWithTheSwitchOnImportsAsPageOne() {
        val backup = mapOf("widgets.start" to "true", "selector.rail" to "on")
        val imported = Keys.migrate(backup)
        assertEquals("widgets", Keys.WIDGETS_START.parse(imported.getValue("widgets.start")))
        assertEquals(0, opensOn(backup))
        assertEquals("off", Keys.WIDGETS_START.parse(Keys.migrate(mapOf("widgets.start" to "false")).getValue("widgets.start")))
    }
}
