// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home's pages in one ordered list (`home.pages`): today's rule when it is empty, its order when it isn't. */
class HomeOrderTest {
    private val one = WidgetPages.ONE
    private val three = listOf(WidgetPage("panel"), WidgetPage("panel:2", "Travel"), WidgetPage("panel:4"))

    /**
     * Home's pager before `home.pages`, copied from MainActivity's HomePages as it was: the place of each
     * pager page as "log", "assistant" or the widgets page's index. [side] is `widgets.page`.
     */
    private fun formulas(pages: List<WidgetPage>, side: String, assistant: Boolean): List<String> {
        val shown = if (side == "off") emptyList() else pages
        val left = side == "left"
        val extra = if (assistant) 1 else 0
        val count = shown.size + 1 + extra
        val shift = if (left) extra else 0
        val assistantPlace = if (!assistant) -1 else if (left) 0 else count - 1
        val terminalPage = if (left) shown.size + shift else 0
        fun pageAt(place: Int): String = when (place) {
            terminalPage -> "log"
            assistantPlace -> "assistant"
            else -> "${if (left) shift + shown.size - 1 - place else place - 1}"
        }
        return (0 until count).map(::pageAt)
    }

    /** [order]'s pages in the same form as [formulas]. */
    private fun HomeOrder.places() = entries.map {
        when (it) {
            HomeEntry.Log -> "log"
            HomeEntry.Assistant -> "assistant"
            HomeEntry.Apps -> "apps"
            is HomeEntry.Widgets -> "${it.index}"
        }
    }


    private fun of(order: String, pages: List<WidgetPage>, widgets: Boolean = true, assistant: Boolean = false) =
        HomeOrder.of(HomeOrder.listed(order), if (widgets) pages else emptyList(), assistant)

    /** Home after an old `widgets.page` [side] is carried over ([Keys.migrate]), as the pager builds it. */
    private fun migrated(side: String, pages: List<WidgetPage>, assistant: Boolean): HomeOrder {
        val saved = mapOf("widgets.page" to side, "assistant.page" to if (assistant) "on" else "off")
        val out = Keys.migrate(saved)
        assertFalse(out.containsKey("widgets.page"))
        val widgets = out[Keys.WIDGETS_SHOW.key] != "off"
        return of(out[Keys.HOME_PAGES.key].orEmpty(), pages, widgets, assistant)
    }

    /** Every old side, with and without the Assistant, keeps home as it was: nobody's home flips. */
    @Test
    fun anOldSideCarriedOverKeepsThePagesWhereTheyWere() {
        for (side in listOf("left", "right", "off")) for (assistant in listOf(false, true)) for (pages in listOf(one, three)) {
            assertEquals("$side $assistant ${pages.size}", formulas(pages, side, assistant), migrated(side, pages, assistant).places())
        }
    }

    @Test
    fun anOldSideBecomesTheSwitchAndAnOrder() {
        // left was the default: nothing to keep.
        assertEquals(emptyMap<String, String>(), Keys.migrate(mapOf("widgets.page" to "left")))
        assertEquals(mapOf("home.pages" to "log,widgets"), Keys.migrate(mapOf("widgets.page" to "right")))
        assertEquals(mapOf("widgets.show" to "off"), Keys.migrate(mapOf("widgets.page" to "off")))
        assertEquals(
            mapOf("assistant.page" to "on", "widgets.show" to "off", "home.pages" to "log,assistant"),
            Keys.migrate(mapOf("widgets.page" to "off", "assistant.page" to "on")),
        )
        // An order already set stays.
        assertEquals(mapOf("home.pages" to "widgets,log"), Keys.migrate(mapOf("widgets.page" to "right", "home.pages" to "widgets,log")))
        assertTrue(right(Keys.migrate(mapOf("widgets.page" to "right")).getValue("home.pages")))
    }

    @Test
    fun theDefaultOrderPlacesTheLogAndTheAssistantAtTheEnds() {
        assertEquals(listOf("assistant", "widgets:4", "widgets:2", "widgets", "log"), of("", three, assistant = true).ids)
        assertEquals(formulas(three, "left", true), of("", three, assistant = true).places())
        assertEquals(listOf("assistant", "log"), of("", three, widgets = false, assistant = true).ids)
        assertEquals(listOf("log"), of("", three, widgets = false).ids)
    }

    @Test
    fun anOrderPutsThePagesInIt() {
        val order = of("widgets:2,log,assistant,widgets,widgets:4", three, assistant = true)
        assertEquals(listOf("widgets:2", "log", "assistant", "widgets", "widgets:4"), order.ids)
        assertEquals(1, order.logPlace)
        assertEquals(2, order.assistantPlace)
        assertEquals(3, order.placeOf(0))
        assertEquals(0, order.placeOf(1))
        assertEquals(4, order.placeOf(2))
        assertEquals(HomeEntry.Widgets(1, three[1]), order.at(0))
        assertNull(order.at(5))
        assertEquals(2, order.placeOf("assistant"))
    }

    @Test
    fun anIdOfNoPageIsSkippedAndAPageNotListedGoesBeyondItsNeighbor() {
        // widgets:3 is gone, and widgets:4 and the Assistant came after the order was set: each goes
        // beyond its neighbor toward the log, as the default order has them.
        assertEquals(
            listOf("widgets", "log", "widgets:2", "widgets:4", "assistant"),
            of("widgets:3,widgets,log,widgets:2", three, assistant = true).ids,
        )
        assertEquals(
            listOf("assistant", "widgets:4", "widgets:2", "widgets", "log"),
            of("widgets:2,widgets,log", three, assistant = true).ids,
        )
        // Page 1 left out goes left of the log; the log alone is the default order.
        assertEquals(listOf("widgets", "log", "assistant"), of("log,assistant", one, assistant = true).ids)
        assertEquals(of("", three, assistant = true).ids, of("log", three, assistant = true).ids)
        // A log left out is still there, once, on the right.
        assertEquals(listOf("assistant", "widgets", "log"), of("assistant,widgets", one, assistant = true).ids)
    }

    @Test
    fun pagesTurnedOffLeaveTheOrder() {
        // widgets.show off, and the Assistant off (or a Play build): only what is on stays.
        assertEquals(listOf("assistant", "log"), of("widgets,assistant,log", three, widgets = false, assistant = true).ids)
        assertEquals(listOf("widgets", "log"), of("widgets,assistant,log", one).ids)
        assertEquals(listOf("log"), of("widgets,assistant,log", three, widgets = false).ids)
        assertEquals(-1, of("widgets,log", one).assistantPlace)
    }

    @Test
    fun theNeighborsAreNamedInTheNewOrder() {
        val order = of("widgets:2,log,assistant,widgets", three, assistant = true)
        assertEquals(
            listOf("Page 3", "Travel", "Log", "Assistant", "Page 1"),
            order.entries.map { HomeOrder.name(it, three) },
        )
        assertEquals(listOf("Log", "Widgets", "Assistant"), of("log,widgets,assistant", one, assistant = true).entries.map { HomeOrder.name(it, one) })
    }

    @Test
    fun aTypedOrderTakesIdsOnly() {
        assertEquals("widgets:2,log,assistant", HomeOrder.parse("Widgets:2, log  assistant"))
        assertEquals("", HomeOrder.parse(""))
        assertEquals("", HomeOrder.parse(" , "))
        assertNull(HomeOrder.parse("log,log"))
        assertNull(HomeOrder.parse("log,panel"))
        assertNull(HomeOrder.parse("log,widgets:1"))
        assertNull(HomeOrder.parse("log,widgets:x"))
        assertNull(HomeOrder.parse("log,settings"))
        assertEquals("widgets", HomeOrder.idOf("panel"))
        assertEquals("widgets:3", HomeOrder.idOf("panel:3"))
        // The Apps page has a word of its own.
        assertEquals("apps,log", HomeOrder.parse("Apps log"))
    }

    private fun withApps(order: String, pages: List<WidgetPage>, assistant: Boolean = false, apps: Boolean = true) =
        HomeOrder.of(HomeOrder.listed(order), pages, assistant, apps)

    /** The Apps page, unlisted, is just right of the log: a swipe left from the log reaches it. */
    @Test
    fun theAppsPageGoesRightOfTheLog() {
        assertEquals(listOf("assistant", "widgets:4", "widgets:2", "widgets", "log", "apps"), withApps("", three, assistant = true).ids)
        assertEquals(listOf("log", "apps"), withApps("", emptyList()).ids)
        assertEquals(1, withApps("", emptyList()).appsPlace)
        // The log moved: the Apps page stays beside it, on its right.
        assertEquals(listOf("log", "apps", "widgets"), withApps("log,widgets", one).ids)
        assertEquals("Apps", HomeOrder.name(HomeEntry.Apps, one))
    }

    /** Named in `home.pages`, the Apps page is where the order puts it, and the others go around it as before. */
    @Test
    fun theAppsPageFollowsTheOrder() {
        assertEquals(listOf("apps", "widgets", "log"), withApps("apps,widgets,log", one).ids)
        assertEquals(listOf("widgets", "apps", "log", "assistant"), withApps("widgets,apps,log,assistant", one, assistant = true).ids)
        // Unlisted widgets pages still go next to their neighbor toward the log, on the side away from it.
        assertEquals(listOf("apps", "widgets:2", "widgets", "log"), withApps("apps,log", three.take(2)).ids)
    }

    /**
     * While the page is off (its switch off, or the TTY style: [HomeOrder.appsPage]), `apps` in the order is skipped,
     * as a page that isn't there, and nothing else moves.
     */
    @Test
    fun theAppsPageOffLeavesTheOrder() {
        assertEquals(listOf("widgets", "log"), withApps("apps,widgets,log", one, apps = false).ids)
        assertEquals(of("widgets,log", one).ids, withApps("widgets,apps,log", one, apps = false).ids)
        assertEquals(-1, withApps("apps,log", one, apps = false).appsPlace)
        assertEquals(of("", three, assistant = true).ids, withApps("", three, assistant = true, apps = false).ids)
    }

    /** With the Apps page right of the log and no page left of it, the log is first with pages right of it. */
    @Test
    fun theAppsPageCountsAsAPageRightOfTheLog() {
        assertTrue(withApps("", emptyList()).pagesRight)
        assertFalse(withApps("", one).pagesRight)
    }

    /** Home has the Apps page only with `apps.page` on, in the GUI style: in the TTY style it isn't there. */
    @Test
    fun theAppsPageIsOnlyInTheGuiStyleWithItsSwitchOn() {
        assertTrue(HomeOrder.appsPage(switch = true, tty = false))
        assertFalse(HomeOrder.appsPage(switch = true, tty = true))
        assertFalse(HomeOrder.appsPage(switch = false, tty = false))
        assertFalse(Keys.APPS_PAGE.default)
        assertEquals("list", Keys.APPS_LAYOUT.default)
    }

    /** Whether the log is first with pages right of it, in the order home shows for `home.pages` [order]. */
    private fun right(order: String, pages: List<WidgetPage> = one, assistant: Boolean = false) =
        HomeOrder.of(HomeOrder.listed(order), pages, assistant).pagesRight

    @Test
    fun logLinesSwipeTowardThePagesToCopy() {
        assertFalse(right(""))
        assertFalse(right("log"))
        assertTrue(right("log,widgets"))
        assertFalse(right("widgets,log"))
        assertFalse(right("widgets,log,assistant"))
        assertTrue(right("log,widgets", three, assistant = true))
        // The log alone: no page to turn to.
        assertFalse(right("log,widgets", emptyList()))
    }

    /**
     * From the order home shows, not the setting's text: `log,assistant` with the Assistant off and the widgets
     * on shows widgets page 1 left of the log (it isn't listed), so the log isn't first.
     */
    @Test
    fun theOrderHomeShowsDecidesNotTheText() {
        assertFalse(right("log,assistant", one, assistant = false))
        assertTrue(right("log,assistant", emptyList(), assistant = true))
        // The Assistant on too: page 1, not listed, still goes left of the log.
        assertFalse(right("log,assistant", one, assistant = true))
        // A listed page that isn't there (removed) doesn't put the log second.
        assertTrue(right("widgets:2,log,widgets", one))
        assertFalse(right("widgets:2,log,widgets", three))
    }

    /** A move in Page order keeps the place of the pages that are off: each after the neighbor it had. */
    @Test
    fun aMoveKeepsThePagesThatAreOff() {
        fun moved(listed: String, shown: String, there: List<WidgetPage> = three) =
            HomeOrder.moved(HomeOrder.listed(listed), HomeOrder.listed(shown), there).joinToString(",")
        // The Assistant is off.
        assertEquals("log,assistant,widgets", moved("widgets,log,assistant", "log,widgets"))
        // The widgets pages are off, two of them side by side.
        assertEquals("log,widgets:2,widgets,assistant", moved("assistant,log,widgets:2,widgets", "log,assistant"))
        // The first page is off: it stays first.
        assertEquals("assistant,log,widgets", moved("assistant,widgets,log", "log,widgets"))
        assertEquals("assistant,apps,log,widgets", moved("assistant,apps,widgets,log", "log,widgets"))
        // A widgets page that was removed goes from the list, and with nothing off the order is the one shown.
        assertEquals("log,widgets", moved("widgets,widgets:3,log", "log,widgets"))
        assertEquals("log,widgets", moved("", "log,widgets"))
    }

    /**
     * A backup's order on a phone with page 1 alone: its pages, with a gap where one was removed, are
     * added here as `panel:2` and `panel:3`, and the order names them so. A page that didn't come is left out.
     */
    @Test
    fun aBackupsOrderFollowsItsPagesNewIds() {
        val (_, into) = WidgetPages.merge(one, listOf(WidgetPage("panel"), WidgetPage("panel:3"), WidgetPage("panel:4")))
        assertEquals("widgets:3,log,widgets,widgets:2", HomeOrder.imported("widgets:4,log,widgets,widgets:3", into))
        assertEquals("assistant,log", HomeOrder.imported("assistant,widgets:7,log", into))
        assertEquals("", HomeOrder.imported("", into))
        assertNull(HomeOrder.importedId("widgets:7", into))
    }
}
