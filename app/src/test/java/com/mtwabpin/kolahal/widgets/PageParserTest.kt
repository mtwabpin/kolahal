// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.PluginPageRuns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A plugin's page (`page.show`, [PageParser]): a title, a subtitle, 1 to 8 cards that are widgets'
 * descriptions at a 4-wide size, and up to 3 buttons that run the plugin again; its limits, and its
 * stored form ([PageJson]).
 */
class PageParserTest {
    private fun parse(raw: Map<String, Any?>) = PageParser.parse(raw, { it.replace("s3cret", "•••") }, { it })

    private fun refused(raw: Map<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(raw) }.message

    private val stat = mapOf("kind" to "stat", "value" to 6, "label" to "Current streak")
    private val dots = mapOf(
        "kind" to "chart", "size" to "4x4", "style" to "dots", "points" to listOf(0, 3, 5), "last" to "2026-12-31",
        "zones" to listOf(mapOf("from" to 1, "color" to "bad"), mapOf("from" to 5, "color" to "good")),
    )

    @Test
    fun aPageHasItsTitleCardsAndButtons() {
        val page = parse(
            mapOf(
                "title" to "Mood", "subtitle" to "December 2026 · 10 of 31 days",
                "cards" to listOf(dots, stat),
                "buttons" to listOf(
                    mapOf("label" to "November", "icon" to "calendar", "args" to "month 2026-11"),
                    mapOf(
                        "label" to "set a day", "args" to "set",
                        "form" to mapOf("fields" to listOf(mapOf("name" to "day", "kind" to "date"))),
                    ),
                ),
            )
        )
        assertEquals("Mood", page.title)
        assertEquals("December 2026 · 10 of 31 days", page.subtitle)
        assertEquals(listOf(WidgetSize.S4X4, WidgetSize.S4X1), page.cards.map { it.size })
        val chart = page.cards[0].spec as WidgetSpec.Chart
        assertEquals("2026-12-31", chart.last)
        assertEquals(2, chart.zones.size)
        assertEquals("6", (page.cards[1].spec as WidgetSpec.Stat).value)
        assertEquals(listOf("November", "Set a day"), page.buttons.map { it.label })
        assertEquals("calendar", page.buttons[0].icon)
        assertEquals(WidgetTap(args = "month 2026-11", label = "November"), page.buttons[0].tap)
        assertEquals("set", page.buttons[1].tap.args)
        assertEquals(listOf("day"), page.buttons[1].tap.form?.fields?.map { it.name })
    }

    @Test
    fun aCardWithoutASizeTakesItsKindsWideOne() {
        assertEquals(WidgetSize.S4X2, PageParser.sizeOf(WidgetKind.LIST))
        assertEquals(WidgetSize.S4X1, PageParser.sizeOf(WidgetKind.STAT))
        assertEquals(WidgetSize.S4X2, PageParser.sizeOf(WidgetKind.CHART))
        assertEquals(WidgetSize.S4X1, PageParser.sizeOf(WidgetKind.BUTTONS))
        assertEquals(WidgetSize.S4X2, PageParser.sizeOf(WidgetKind.SKY))
    }

    @Test
    fun theTitleAndOneCardAreNeeded() {
        assertEquals("page: title is needed: the page's name", refused(mapOf("cards" to listOf(stat))))
        assertEquals(
            "page: cards is needed: 1 to 8 cards, each a widget's description with its kind",
            refused(mapOf("title" to "Mood")),
        )
        assertEquals("page: cards is empty: give 1 to 8 cards", refused(mapOf("title" to "Mood", "cards" to emptyList<Any>())))
        assertEquals(
            "page: no field 'cardz'; use title, subtitle, cards, buttons, refresh, back, staleAfter, previous, next, pager, views",
            refused(mapOf("title" to "Mood", "cardz" to listOf(stat))),
        )
    }

    @Test
    fun theLimitsAreErrorsNotCuts() {
        assertEquals(8, parse(mapOf("title" to "a", "cards" to List(8) { stat })).cards.size)
        assertEquals("page: cards has 9 cards: give 8 at most", refused(mapOf("title" to "a", "cards" to List(9) { stat })))
        val button = mapOf("label" to "Next", "args" to "next")
        assertEquals(3, parse(mapOf("title" to "a", "cards" to listOf(stat), "buttons" to List(3) { button })).buttons.size)
        assertEquals(
            "page: buttons has 4 buttons: give 3 at most",
            refused(mapOf("title" to "a", "cards" to listOf(stat), "buttons" to List(4) { button })),
        )
    }

    @Test
    fun aCardIsAWidgetsDescriptionWithItsKind() {
        assertEquals(
            "page: card 1: kind is needed: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky, tiles, columns, table, code, terminal, choice, counter, share, trip, deck, shader, web, contents",
            refused(mapOf("title" to "a", "cards" to listOf(mapOf("value" to 1)))),
        )
        assertEquals(
            "page: card 2: size must be 4x1, 4x2 or 4x4, not '2x2'",
            refused(mapOf("title" to "a", "cards" to listOf(stat, stat + ("size" to "2x2")))),
        )
        // The widget's own errors, said for the card.
        assertEquals(
            "page: card 1: item 1 of zones: no color '#ff0000'; use accent, link, info, muted, text, good, warn, bad",
            refused(mapOf("title" to "a", "cards" to listOf(dots + ("zones" to listOf(mapOf("from" to 1, "color" to "#ff0000")))))),
        )
        assertTrue(refused(mapOf("title" to "a", "cards" to listOf(mapOf("kind" to "stat")))).orEmpty().startsWith("page: card 1: value is needed"))
    }

    /** A card of HTML: as tall as its content, so it takes no size, and a page has three at most. */
    @Test
    fun aWebCardIsAPagesAlone() {
        val web = mapOf("kind" to "web", "html" to "<p>Why?</p>", "data" to mapOf("a" to listOf(1, "s3cret")), "alt" to "A question")
        fun page(vararg cards: Map<String, Any?>) = mapOf("title" to "a", "cards" to cards.toList())
        val page = parse(page(web))
        val spec = page.cards.single().spec as WidgetSpec.Web
        assertEquals("<p>Why?</p>", spec.html)
        assertEquals("""{"a":[1,"\u2022\u2022\u2022"]}""", spec.data)
        assertEquals(page, PageJson.decode(PageJson.encode(page)))
        assertEquals("page: card 1: a web card takes no size: it is as tall as its content", refused(page(web + ("size" to "4x4"))))
        assertEquals("page: cards has 4 web cards: give 3 at most", refused(page(web, web, web, web)))
        for ((fields, said) in listOf(
            web - "alt" to "alt is needed",
            web - "html" to "give file",
            web + ("file" to "lesson.html") to "give file",
            web - "html" + ("file" to "../lesson.html") to "file must be the name of an HTML file",
            web - "html" + ("file" to "quiz.js") to "file must be the name of an HTML file",
            web + ("html" to "x".repeat(WidgetParser.MAX_HTML + 1)) to "html is over 32000 characters",
            web + ("data" to "x".repeat(WidgetParser.MAX_WEB_DATA)) to "data is over 32000 characters",
            web + ("title" to "A") to "title",
            web + ("tap" to mapOf("args" to "a")) to "tap",
        )) refused(page(fields)).let { assertTrue("$it", it != null && it.startsWith("page: card 1: ") && said in it) }
        // On the widgets page there is none.
        val e = assertThrows(IllegalArgumentException::class.java) { WidgetParser.parse(web, WidgetKind.STAT, { it }, { it }) }
        assertEquals("widget: web is a card of a page: show it with page.show", e.message)
        assertNull(WidgetJson.decode(WidgetJson.encode(spec)))
    }

    @Test
    fun aButtonRunsThePluginAgain() {
        fun button(vararg fields: Pair<String, Any?>) = refused(mapOf("title" to "a", "cards" to listOf(stat), "buttons" to listOf(mapOf(*fields))))
        assertEquals("page: button 1: label is needed: the button's words", button("args" to "next"))
        assertEquals("page: button 1: give args or url", button("label" to "Next"))
        assertEquals(
            "page: button 1: no field 'link'; use label, icon, args, url, page, form, danger, main",
            button("label" to "Site", "link" to "https://example.com"),
        )
    }

    /**
     * A button with `page = "plugin"` opens its run's page over this one, as a row's tap with it does;
     * it is kept in the stored form. Without it the button changes the page in place. It goes with
     * args alone, and takes no other word.
     */
    @Test
    fun aButtonMayOpenAPageOverThisOne() {
        val page = parse(
            mapOf(
                "title" to "a", "cards" to listOf(stat),
                "buttons" to listOf(mapOf("label" to "Releases", "args" to "repo neovim", "page" to "plugin"), mapOf("label" to "Check", "args" to "check")),
            )
        )
        assertEquals(WidgetTap(args = "repo neovim", label = "Releases", toPage = true), page.buttons[0].tap)
        assertEquals(WidgetTap(args = "check", label = "Check"), page.buttons[1].tap)
        assertEquals(page, PageJson.decode(PageJson.encode(page)))
        fun button(vararg fields: Pair<String, Any?>) = refused(mapOf("title" to "a", "cards" to listOf(stat), "buttons" to listOf(mapOf(*fields))))
        assertEquals(
            "page: button 1: page must be 'plugin', not 'log': the page the button opens",
            button("label" to "Log", "args" to "log", "page" to "log"),
        )
        assertEquals("page: button 1: page goes with args, not with url", button("label" to "Site", "url" to "https://example.com", "page" to "plugin"))
        // Previous, next and views turn this page: they open none over it.
        assertEquals(
            "page: next: no field 'page'; use label, args",
            refused(mapOf("title" to "a", "cards" to listOf(stat), "next" to mapOf("label" to "Next", "args" to "2", "page" to "plugin"))),
        )
    }

    /** A button with `url` in place of `args` opens that link, checked as a card's tap's link is. */
    @Test
    fun aButtonMayBeALink() {
        val page = parse(
            mapOf("title" to "a", "cards" to listOf(stat), "buttons" to listOf(mapOf("label" to "Open on GitHub", "url" to " https://github.com/neovim/neovim ")))
        )
        assertEquals(WidgetTap(url = "https://github.com/neovim/neovim", label = "Open on GitHub"), page.buttons.single().tap)
        assertEquals(page, PageJson.decode(PageJson.encode(page)))
        // The link goes through the same check as a card's: a plugin without internet access is refused.
        val checked = assertThrows(IllegalArgumentException::class.java) {
            PageParser.parse(
                mapOf("title" to "a", "cards" to listOf(stat), "buttons" to listOf(mapOf("label" to "Site", "url" to "https://example.com"))),
                { it },
                { throw IllegalArgumentException("widget: example.com isn't allowed") },
            )
        }.message
        assertEquals("widget: example.com isn't allowed", checked)
    }

    @Test
    fun aWrongLinkIsRefused() {
        fun button(vararg fields: Pair<String, Any?>) = refused(mapOf("title" to "a", "cards" to listOf(stat), "buttons" to listOf(mapOf(*fields))))
        assertEquals("page: button 1: give args or url, not both", button("label" to "Site", "args" to "site", "url" to "https://example.com"))
        assertEquals("page: button 1: url must be a web link, not 5", button("label" to "Site", "url" to 5))
        assertEquals(
            "page: button 1: form goes with args, not with url: a link opens no form",
            button("label" to "Site", "url" to "https://example.com", "form" to mapOf("fields" to listOf(mapOf("name" to "day", "kind" to "date")))),
        )
        // Previous, next and views run the plugin: they take no link.
        assertEquals(
            "page: next: no field 'url'; use label, args",
            refused(mapOf("title" to "a", "cards" to listOf(stat), "next" to mapOf("label" to "Site", "url" to "https://example.com"))),
        )
    }

    /** `back = { args }` is the run as Back leads to the page, read as a refresh's. */
    @Test
    fun backIsARunOfItsOwn() {
        fun back(v: Any?) = mapOf("title" to "News", "cards" to listOf(stat), "back" to v)
        val page = parse(back(mapOf("args" to "front")))
        assertEquals(WidgetTap(args = "front", label = "Back"), page.backTap)
        assertNull(page.refresh)
        assertEquals("", parse(back(mapOf("args" to ""))).back)
        assertNull(parse(mapOf("title" to "News", "cards" to listOf(stat))).backTap)
        assertEquals("page: back must be { args }, not 'front'", refused(back("front")))
    }

    /** `refresh = { args }` is the run that shows the page again, its words read as a button's; a page without one has none. */
    @Test
    fun aPageTakesItsRefresh() {
        val page = parse(mapOf("title" to "News", "cards" to listOf(stat), "refresh" to mapOf("args" to " front ")))
        assertEquals("front", page.refresh)
        assertEquals(WidgetTap(args = "front", label = "Refresh"), page.refreshTap)
        assertEquals("", parse(mapOf("title" to "News", "cards" to listOf(stat), "refresh" to mapOf("args" to ""))).refresh)
        val bare = parse(mapOf("title" to "News", "cards" to listOf(stat)))
        assertNull(bare.refresh)
        assertNull(bare.refreshTap)
    }

    @Test
    fun aWrongRefreshIsRefused() {
        fun refresh(v: Any?) = refused(mapOf("title" to "a", "cards" to listOf(stat), "refresh" to v))
        assertEquals(
            "page: refresh must be { args }, the words that show the page again: a page has no timer",
            refresh(60),
        )
        assertEquals("page: refresh must be { args }, not 'front'", refresh("front"))
        assertEquals("page: refresh: args is needed: the words that show the page again, such as \"front\"", refresh(mapOf<String, Any>()))
        assertEquals("page: refresh: no field 'label'; use args", refresh(mapOf("args" to "front", "label" to "Again")))
        assertEquals("page: refresh: args is over 200 characters: keep the long part in store and pass its key", refresh(mapOf("args" to "x".repeat(201))))
    }

    /** `staleAfter` is seconds, kept within a card's limits; without it the page has none, and counts as current for an hour. */
    @Test
    fun aPageTakesItsStaleAfter() {
        fun stale(v: Any?) = parse(mapOf("title" to "a", "cards" to listOf(stat), "staleAfter" to v)).staleAfter
        assertEquals(900, stale(900))
        assertEquals(60, stale(5))
        assertEquals(604_800, stale(10_000_000))
        assertNull(stale(0))
        assertNull(parse(mapOf("title" to "a", "cards" to listOf(stat))).staleAfter)
        assertEquals(
            "page: staleAfter must be a number of seconds, not 'soon'",
            refused(mapOf("title" to "a", "cards" to listOf(stat), "staleAfter" to "soon")),
        )
    }

    /** `previous` and `next` are `{ label, args }`, read as a button's; without them a page has neither. */
    @Test
    fun aPageTakesItsPreviousAndNext() {
        val page = parse(
            mapOf(
                "title" to "Mood", "cards" to listOf(stat),
                "previous" to mapOf("label" to "november", "args" to "month 2026-11"),
                "buttons" to listOf(mapOf("label" to "Set a day", "args" to "set")),
            )
        )
        assertEquals(PageTurn("November", "month 2026-11"), page.previous)
        assertEquals(WidgetTap(args = "month 2026-11", label = "November"), page.previous?.tap)
        assertNull("at the newest month there is no next", page.next)
        val bare = parse(mapOf("title" to "Mood", "cards" to listOf(stat)))
        assertNull(bare.previous)
        assertNull(bare.next)
    }

    @Test
    fun aWrongPreviousOrNextIsRefused() {
        fun page(vararg fields: Pair<String, Any?>) = refused(mapOf("title" to "a", "cards" to listOf(stat), *fields))
        assertEquals("page: next must be { label, args }, not 'month 2027-01'", page("next" to "month 2027-01"))
        assertEquals("page: previous: label is needed: the button's words", page("previous" to mapOf("args" to "month 2026-11")))
        assertEquals(
            "page: next: args is needed: the words the plugin runs with, such as \"month 2026-11\"",
            page("next" to mapOf("label" to "January")),
        )
        assertEquals(
            "page: next: no field 'icon'; use label, args",
            page("next" to mapOf("label" to "January", "icon" to "chevron_right", "args" to "month 2027-01")),
        )
        // The row holds previous, the page's own button and next.
        val button = mapOf("label" to "Set a day", "args" to "set")
        assertEquals(
            "page: buttons has 2 buttons: with previous or next, give 1 at most",
            page("next" to mapOf("label" to "January", "args" to "month 2027-01"), "buttons" to listOf(button, button)),
        )
    }

    /** `pager` is arrows or names, arrows without it, and the stored form keeps it. */
    @Test
    fun aPageTakesItsPager() {
        val bare = mapOf("title" to "Argon", "cards" to listOf(stat))
        assertEquals(PluginPage.Pager.ARROWS, parse(bare).pager)
        assertEquals(PluginPage.Pager.ARROWS, parse(bare + ("pager" to "arrows")).pager)
        val names = parse(bare + ("pager" to " Names "))
        assertEquals(PluginPage.Pager.NAMES, names.pager)
        assertEquals(names, PageJson.decode(PageJson.encode(names)))
        assertNull(PageJson.decode(PageJson.encode(names).replace("\"names\"", "\"dots\"")))
        assertEquals("page: pager must be arrows or names, not 'dots'", refused(bare + ("pager" to "dots")))
        assertEquals("page: pager must be arrows or names, not true", refused(bare + ("pager" to true)))
    }

    /** One button can be the main one; the others then need an icon, or a link's mark. The stored form keeps it. */
    @Test
    fun aPageTakesItsMainButton() {
        val open = mapOf("label" to "Open", "url" to "https://example.org")
        val search = mapOf("label" to "Search", "icon" to "globe", "args" to "find")
        val random = mapOf("label" to "Random", "icon" to "star", "args" to "random")
        fun page(vararg buttons: Map<String, Any>) = mapOf("title" to "Wiki", "cards" to listOf(stat), "buttons" to buttons.toList())
        assertNull(parse(page(open, search, random)).main)
        assertNull(parse(page(open, search + ("main" to false), random)).main)
        val main = parse(page(open, search + ("main" to true), random))
        assertEquals(1, main.main)
        assertEquals(main, PageJson.decode(PageJson.encode(main)))
        assertNull(PageJson.decode(PageJson.encode(main).replace("\"main\":1", "\"main\":3")))
        assertEquals(
            "page: buttons has 2 with main = true: give one at most",
            refused(page(search + ("main" to true), random + ("main" to true))),
        )
        assertEquals("page: button 2: main must be true or false, not 'yes'", refused(page(open, search + ("main" to "yes"))))
        assertEquals(
            "page: button 2: icon is needed: beside a main button only its icon shows",
            refused(page(search + ("main" to true), random - "icon")),
        )
    }

    /** `views` are 2 to 4 `{ label, args, on }`, exactly one on; without them a page has none. */
    @Test
    fun aPageTakesItsViews() {
        val page = parse(
            mapOf(
                "title" to "Screen time", "cards" to listOf(stat),
                "views" to listOf(
                    mapOf("label" to "Today", "args" to "today", "on" to true),
                    mapOf("label" to "Weeks", "args" to "weeks"),
                    mapOf("label" to "Each app over the last year", "args" to "year", "on" to false),
                ),
            )
        )
        assertEquals(listOf("Today", "Weeks", "Each app over t…"), page.views.map { it.label })
        assertEquals(listOf(true, false, false), page.views.map { it.on })
        assertEquals(WidgetTap(args = "weeks", label = "Weeks"), page.views[1].tap)
        assertEquals(emptyList<PageView>(), parse(mapOf("title" to "a", "cards" to listOf(stat))).views)
    }

    @Test
    fun wrongViewsAreRefused() {
        fun views(vararg v: Any?) = refused(mapOf("title" to "a", "cards" to listOf(stat), "views" to listOf(*v)))
        val today = mapOf("label" to "Today", "args" to "today", "on" to true)
        val weeks = mapOf("label" to "Weeks", "args" to "weeks")
        assertEquals("page: views has 1 views: give 2 to 4", views(today))
        assertEquals("page: views has 5 views: give 2 to 4", views(today, weeks, weeks, weeks, weeks))
        assertEquals("page: views: exactly one needs on = true, the view that shows; 0 have it", views(weeks, weeks))
        assertEquals("page: views: exactly one needs on = true, the view that shows; 2 have it", views(today, today))
        assertEquals("page: view 2: on must be true or false, not 'yes'", views(today, weeks + ("on" to "yes")))
        assertEquals("page: view 2: no field 'icon'; use label, args, on", views(today, weeks + ("icon" to "calendar")))
        assertEquals("page: view 2: must be { label, args, on }, not 'weeks'", views(today, "weeks"))
        assertEquals("page: view 1: label is needed: the button's words", views(mapOf("args" to "today", "on" to true), weeks))
    }

    @Test
    fun secretsAreMasked() {
        val page = parse(mapOf("title" to "key s3cret", "subtitle" to "s3cret", "cards" to listOf(mapOf("kind" to "text", "text" to "s3cret"))))
        assertEquals("key •••", page.title)
        assertEquals("•••", page.subtitle)
        assertEquals("•••", (page.cards[0].spec as WidgetSpec.Text).text)
    }

    @Test
    fun theStoredFormReadsBackAsThePage() {
        val page = parse(
            mapOf(
                "title" to "Mood", "subtitle" to "December", "cards" to listOf(dots, stat),
                "buttons" to listOf(mapOf("label" to "Set a day", "icon" to "calendar", "args" to "set")),
                "refresh" to mapOf("args" to "month 2026-12"), "back" to mapOf("args" to "month 2026-12"), "staleAfter" to 900,
                "previous" to mapOf("label" to "November", "args" to "month 2026-11"),
                "next" to mapOf("label" to "January", "args" to "month 2027-01"),
                "views" to listOf(mapOf("label" to "Month", "args" to "month", "on" to true), mapOf("label" to "Year", "args" to "year")),
            )
        )
        assertEquals(page, PageJson.decode(PageJson.encode(page)))
        assertEquals("month 2026-12", page.refresh)
        assertEquals("month 2026-12", page.back)
        assertEquals(900, page.staleAfter)
        assertEquals(PageTurn("January", "month 2027-01"), page.next)
        assertEquals(listOf(PageView("Month", "month", true), PageView("Year", "year", false)), page.views)
        val bare = parse(mapOf("title" to "Mood", "cards" to listOf(stat)))
        assertEquals(bare, PageJson.decode(PageJson.encode(bare)))
        assertNull(PageJson.decode("{}"))
        assertNull(PageJson.decode("not json"))
        assertNull(PageJson.decode(null))
    }

    /** Before 1.28.0 each card was stored as text in the page's own: a page kept over the update has it so. */
    @Test
    fun aPageStoredBeforeReadsBackToo() {
        val page = parse(mapOf("title" to "Mood", "cards" to listOf(dots, stat), "buttons" to listOf(mapOf("label" to "Set a day", "args" to "set"))))
        val stored = PageJson.encode(page)
        assertTrue(stored, "\\\"" !in stored)
        val before = Json.stringify(
            mapOf(
                "title" to page.title,
                "cards" to page.cards.map { mapOf("size" to it.size.id, "spec" to WidgetJson.encode(it.spec)) },
                "buttons" to WidgetJson.encode(WidgetSpec.Buttons(WidgetBase(), page.buttons)),
            )
        )
        assertEquals(page, PageJson.decode(before))
        assertNull(PageJson.decode(before.replace("\"buttons\":\"", "\"buttons\":\"x")))
    }

    @Test
    fun aListOnAPageKeepsSixtyRows() {
        val rows = (1..61).map { mapOf("title" to "Row $it") }
        val page = parse(mapOf("title" to "News", "cards" to listOf(mapOf("kind" to "list", "items" to rows))))
        val list = page.cards[0].spec as WidgetSpec.Rows
        assertEquals((1..60).map { "Row $it" }, list.items.map { it.title })
        // The page's stored form keeps them all.
        assertEquals(page, PageJson.decode(PageJson.encode(page)))
        // A widget's list keeps 12, as it is shown and as it is stored.
        val widget = WidgetParser.parse(mapOf("items" to rows), WidgetKind.LIST, { it }, { it }) as WidgetSpec.Rows
        assertEquals(WidgetParser.MAX_ITEMS, widget.items.size)
        assertEquals(WidgetParser.MAX_ITEMS, (WidgetJson.decode(WidgetJson.encode(list)) as WidgetSpec.Rows).items.size)
    }

    @Test
    fun aTextOnAPageKeeps2000Characters() {
        val words = "word ".repeat(500).trim()
        val page = parse(mapOf("title" to "Comic", "cards" to listOf(mapOf("kind" to "text", "text" to words))))
        val text = (page.cards[0].spec as WidgetSpec.Text).text
        assertEquals(WidgetParser.MAX_PAGE_TEXT, text.length)
        assertTrue(text.endsWith("…"))
        // The page's stored form keeps it whole.
        assertEquals(page, PageJson.decode(PageJson.encode(page)))
        // A widget's text keeps 500.
        val widget = WidgetParser.parse(mapOf("text" to words), WidgetKind.TEXT, { it }, { it }) as WidgetSpec.Text
        assertEquals(WidgetParser.MAX_TEXT, widget.text.length)
    }

    @Test
    fun thePageLineGivesGuiItsWords() {
        assertEquals("month", ScriptMeta.page("-- @command\n-- @page month\n"))
        assertEquals("", ScriptMeta.page("// @page\n"))
        assertNull(ScriptMeta.page("-- @command\n"))
    }

    @Test
    fun theReadyLineAndItsCommand() {
        assertEquals("Mood is ready\nTap to open it", PluginPageRuns.readyLine("Mood"))
    }
}
