// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.ui.widgets.WidgetWords
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What some of the shared plugins ([LibraryFilesTest]) hand to `widget.show` passes the real parser ([WidgetParser]).
 *
 * `widget.show` checks a description even when the widget isn't placed. So one field the parser
 * refuses would end that script's runs in an error, for everyone who has the script.
 *
 * The device tests (LibraryScriptsTest) run most scripts with a widget to `widget.show`, which checks
 * what they really hand over. Here are the others, and a case the device runs don't reach. Each
 * description is written out by hand after its script, so it can fall behind the script. It is in
 * the form its engine passes on:
 * - Lua: a table arrives as a map, a list as a map with the keys 1.0, 2.0, …, and every number as
 *   a double. [Json.normalizeLua] reads that, as LuaEngine does.
 * - JavaScript: an object arrives as a map and an array as a list.
 * The kind comes from the script's own `@widget` line. Some tests read the script's own text too.
 */
class LibraryWidgetsTest {
    private fun kind(file: String): WidgetKind =
        ScriptMeta.widget(sourceFile("src/shared/scripts/$file").readText())!!.kind

    /** A link, as the host lets it pass: a web link only. */
    private fun link(url: String): String =
        url.also { require(it.startsWith("https://")) { "widget: not a web link" } }

    private fun parse(file: String, raw: Map<*, *>): WidgetSpec =
        WidgetParser.parse(raw, kind(file), { it }, ::link)

    private fun luaTable(vararg fields: Pair<String, Any?>): Map<*, *> = mapOf(*fields)

    private fun luaList(vararg items: Any?): Map<*, *> =
        items.withIndex().associate { (i, item) -> (i + 1).toDouble() to item }

    private fun fromLua(file: String, table: Map<*, *>): WidgetSpec =
        parse(file, Json.normalizeLua(table) as Map<*, *>)

    /** A tap that runs the script again with no arguments and turns home to the log. */
    private val toLog = WidgetTap(args = "", toLog = true)
    private val jsToLog = mapOf("args" to "", "page" to "log")

    /** quick-toggles asks for Do Not Disturb and the work profile, and for nothing else. */
    @Test
    fun quickTogglesAsksOnlyForWhatItSwitches() {
        val code = sourceFile("src/shared/scripts/quick-toggles.lua").readText()
        assertEquals(listOf("dnd", "work"), ScriptAccess.asksFor(code))
        assertEquals(listOf(ScriptAccess.WIDGET, "dnd", "work"), ScriptAccess.items(code))
        assertEquals(false, ScriptMeta.postsNotifications(code))
    }

    /** world-clocks asks for nothing: Kolahal knows the time zones. */
    @Test
    fun worldClocksAsksForNoAccess() {
        val code = sourceFile("src/shared/scripts/world-clocks.lua").readText()
        assertEquals(emptyList<String>(), ScriptAccess.asksFor(code))
        assertEquals(listOf(ScriptAccess.WIDGET), ScriptAccess.items(code))
        assertEquals(false, ScriptMeta.postsNotifications(code))
    }

    /**
     * habits asks for nothing: its days are in its own store. A word such as `url` or `status`
     * anywhere in its code would give it a switch.
     */
    @Test
    fun habitsAsksForNoAccess() {
        val code = sourceFile("src/shared/scripts/habits.lua").readText()
        assertEquals(emptyList<String>(), ScriptAccess.asksFor(code))
        assertEquals(listOf(ScriptAccess.WIDGET), ScriptAccess.items(code))
        assertEquals(false, ScriptMeta.postsNotifications(code))
    }

    /** counter asks for nothing: its counts are in its own store. Its options start as a water counter with a target of 8. */
    @Test
    fun counterAsksForNoAccess() {
        val code = sourceFile("src/shared/scripts/counter.lua").readText()
        assertEquals(emptyList<String>(), ScriptAccess.asksFor(code))
        assertEquals(listOf(ScriptAccess.WIDGET), ScriptAccess.items(code))
        assertEquals(false, ScriptMeta.postsNotifications(code))
        assertEquals(
            mapOf(
                "name" to "Water",
                "unit" to "glasses",
                "target" to "8",
                "icon" to "drop"
            ), ScriptMeta.options(code).associate { it.name to it.default })
    }

    /** Screen time: today large, a bar a day for the days Android has data for, oldest first. */
    @Test
    fun screenTime() {
        val tap = luaTable("args" to "today", "page" to "plugin", "label" to "Show today's apps")
        val spec = fromLua(
            "screen-time.lua",
            luaTable(
                "title" to "Screen time",
                "icon" to "timer",
                "value" to "4h 12m",
                "label" to "screen time today",
                "points" to luaList(252.0, 190.0, 300.0, 252.0),
                "style" to "bars",
                "min" to 0.0,
                "labels" to luaList("Fri", "Today"),
                "summary" to "Fri 4h 12m, Sat 3h 10m, Sun 5h 0m, Today 4h 12m",
                "staleAfter" to 900.0,
                "tap" to tap,
            ),
        ) as WidgetSpec.Chart
        assertEquals("4h 12m", spec.value)
        assertEquals(listOf(252f, 190f, 300f, 252f), spec.points)
        assertEquals(
            WidgetTap(args = "today", label = "Show today's apps", toPage = true),
            spec.base.tap
        )
        // Under the daily limit, or with none, usage.today's color is nil: the card keeps its own.
        assertEquals(null, spec.base.color)
        // Over it, the card takes the role usage.today gives.
        val over = fromLua(
            "screen-time.lua",
            luaTable(
                "title" to "Screen time",
                "icon" to "timer",
                "value" to "4h 12m",
                "label" to "screen time today",
                "points" to luaList(252.0),
                "style" to "bars",
                "min" to 0.0,
                "labels" to luaList("Today", "Today"),
                "summary" to "Today 4h 12m",
                "color" to "warn",
                "staleAfter" to 900.0,
                "tap" to tap,
            ),
        ) as WidgetSpec.Chart
        assertEquals(StyledText.ColorRole.WARN, over.base.color)
        assertTrue(sourceFile("src/shared/scripts/screen-time.lua").readText().contains("color = today.color,"))
    }

    /** Screen time, as the script describes it with today's total, the daily limit and the top app. */
    private fun screenTimeCard(label: String, note: String?, summary: String, color: String? = null) =
        fromLua(
            "screen-time.lua",
            luaTable(
                "title" to "Screen time",
                "icon" to "timer",
                "value" to "1h 48m",
                "label" to label,
                "note" to note,
                "points" to luaList(200.0, 150.0, 108.0),
                "style" to "bars",
                "min" to 0.0,
                "labels" to luaList("Tue", "Today"),
                "summary" to summary,
                "color" to color,
                "staleAfter" to 900.0,
                "tap" to luaTable("args" to "today", "page" to "plugin", "label" to "Show today's apps"),
            ),
        ) as WidgetSpec.Chart

    /**
     * Against the daily limit, the label says the time left, or the time over it; without a limit,
     * what the value is. A screen reader hears the limit first.
     */
    @Test
    fun screenTimeAgainstTheLimit() {
        val code = sourceFile("src/shared/scripts/screen-time.lua").readText()
        assertTrue(code.contains("label = label,"))
        assertTrue(code.contains("duration(left) .. \" left\""))
        assertTrue(code.contains("duration(-left) .. \" over\""))

        // 3h limit, 1h 48m used.
        val under = screenTimeCard(
            "1h 12m left", "Maps 48m",
            "1h 12m left of your 3h limit. Most used: Maps 48m. Tue 3h 20m, Wed 2h 30m, Today 1h 48m"
        )
        assertEquals("1h 12m left", under.label)
        assertEquals(null, under.base.color)
        // 3h limit, 3h 22m used: the warning color too.
        val over = screenTimeCard(
            "22m over", "Maps 1h 15m",
            "22m over your 3h limit. Most used: Maps 1h 15m. Tue 3h 20m, Wed 2h 30m, Today 3h 22m",
            color = "warn"
        )
        assertEquals("22m over", over.label)
        assertEquals(StyledText.ColorRole.WARN, over.base.color)
        assertTrue(
            WidgetWords.description("Screen time", over, 0, java.time.ZoneOffset.UTC)
                .contains("22m over your 3h limit")
        )
        // No limit: the label it always had, and the days alone after the top app.
        val none = screenTimeCard(
            "Screen time today", "Maps 48m",
            "Most used: Maps 48m. Tue 3h 20m, Wed 2h 30m, Today 1h 48m"
        )
        assertEquals("Screen time today", none.label)
        // Each label fits a 2x1 card's 120 dp beside the chart, as "Screen time today" did.
        listOf(under, over, none).forEach { assertTrue(it.label!!.length <= "Screen time today".length) }
    }

    /**
     * The app used most today and its time, as the note on a large card's last line; none until an
     * app has a minute. A long name is cut in the script, so the time stays within the note's 16.
     */
    @Test
    fun screenTimeTopApp() {
        val code = sourceFile("src/shared/scripts/screen-time.lua").readText()
        assertTrue(code.contains("note = note,"))
        assertTrue(code.contains("local room = 16 - #time - 1"))

        val maps = screenTimeCard("1h 12m left", "Maps 48m", "Most used: Maps 48m. Today 1h 48m")
        assertEquals("Maps 48m", maps.base.note)
        assertEquals(
            "Screen time, Maps 48m: 1h 48m, 1h 12m left, Most used: Maps 48m. Today 1h 48m",
            WidgetWords.description("Screen time", maps, 0, java.time.ZoneOffset.UTC)
        )
        // "A very long application name", 10h 15m: cut to 16 with the time whole.
        val long = screenTimeCard("Screen time today", "A very… 10h 15m", "Today 10h 15m")
        assertEquals("A very… 10h 15m", long.base.note)
        assertTrue(long.base.note!!.length <= 16)
        // No app has a minute yet: no note.
        val first = screenTimeCard("2h left", null, "2h left of your 2h limit. Today 0m")
        assertEquals(null, first.base.note)
    }

    /** Screen time with its months view: the time a day large, a bar a month, the oldest first, the newest called "Now". */
    @Test
    fun screenTimeMonths() {
        val tap = luaTable("args" to "months", "page" to "plugin", "label" to "Show the months")
        val spec = fromLua(
            "screen-time.lua",
            luaTable(
                "title" to "Screen time by month",
                "icon" to "timer",
                "value" to "≈1h 41m",
                "label" to "A day · 3 months",
                "points" to luaList(58.0, 211.0, 124.0),
                "style" to "bars",
                "min" to 0.0,
                "labels" to luaList("12 Aug", "Now"),
                "summary" to "12 Aug 58m, 11 Sep 3h 31m, 12 Oct 2h 4m",
                "staleAfter" to 3600.0,
                "tap" to tap,
            ),
        ) as WidgetSpec.Chart
        assertEquals("≈1h 41m", spec.value)
        assertEquals(listOf(58f, 211f, 124f), spec.points)
        assertEquals(
            WidgetTap(args = "months", label = "Show the months", toPage = true),
            spec.base.tap
        )
    }

    /**
     * With a daily limit, both of Screen time's charts, days and months, draw it as their goal, in
     * minutes as their bars are; without one, no goal. `usage` gives seconds since Kolahal 1.25.0, so
     * the script asks for that.
     */
    @Test
    fun screenTimeLimitIsTheGoal() {
        val code = sourceFile("src/shared/scripts/screen-time.lua").readText()
        assertEquals("1.25.0", ScriptMeta.requires(code))
        assertTrue(code.contains("goal = today.limit and { value = minutes(today.limit), label = \"Limit\" } or nil,"))
        assertTrue(code.contains("goal = limit and { value = minutes(limit), label = \"Limit\" } or nil,"))
        // 3h limit, today 3h 22m: a bar over the line.
        fun card(goal: Map<*, *>?, value: String = "3h 22m", label: String = "22m over") = fromLua(
            "screen-time.lua",
            luaTable(
                "title" to "Screen time",
                "icon" to "timer",
                "value" to value,
                "label" to label,
                "points" to luaList(200.0, 150.0, 202.0),
                "style" to "bars",
                "min" to 0.0,
                "labels" to luaList("Tue", "Today"),
                "summary" to "Tue 3h 20m, Wed 2h 30m, Today 3h 22m",
                "goal" to goal,
                "staleAfter" to 900.0,
                "tap" to luaTable("args" to "today", "page" to "plugin", "label" to "Show today's apps"),
            ),
        ) as WidgetSpec.Chart
        val limit = luaTable("value" to 180.0, "label" to "Limit")
        assertEquals(WidgetSpec.ChartGoal(180f, "Limit"), card(limit).goal)
        assertEquals(WidgetSpec.ChartGoal(180f, "Limit"), card(limit, "≈3h 4m", "A day · 3 months").goal)
        // No limit: `goal = nil` leaves the field out, as before.
        assertEquals(null, card(null).goal)
    }

    /**
     * With a daily unlock limit, Unlocks' chart of days draws it as its goal, and the top of its scale
     * takes it in, so the line shows over a quiet week; without one, no goal. `goal` and
     * `device.unlockLimit()` need Kolahal 0.5.28; its page needs 0.5.38, so the script asks for that.
     */
    @Test
    fun unlockLimitIsTheGoal() {
        val code = sourceFile("src/shared/scripts/unlock-times.lua").readText()
        assertEquals("0.5.38", ScriptMeta.requires(code))
        assertTrue(code.contains("local limit = device.unlockLimit()"))
        assertTrue(code.contains("local most, said = math.max(1, limit or 0), {}"))
        assertTrue(code.contains("goal = limit and { value = limit, label = \"Limit\" } or nil,"))
        // 40 a day, a week under it: the scale's top is the limit, not the busiest day (30).
        fun card(max: Double, summary: String, goal: Map<*, *>?) = fromLua(
            "unlock-times.lua",
            luaTable(
                "kind" to "chart",
                "title" to "Unlocks",
                "icon" to "unlock",
                "value" to "8",
                "label" to "Unlocks today",
                "points" to luaList(12.0, 30.0, 8.0),
                "style" to "bars",
                "min" to 0.0,
                "max" to max,
                "labels" to luaList("Sun", "Today"),
                "summary" to summary,
                "goal" to goal,
                "staleAfter" to 300.0,
                "tap" to luaTable("args" to "days", "page" to "plugin", "label" to "Show 30 days"),
            ),
        ) as WidgetSpec.Chart
        val limited = card(40.0, "Limit 40 a day. Sun 12, Mon 30, Today 8.", luaTable("value" to 40.0, "label" to "Limit"))
        assertEquals(WidgetSpec.ChartGoal(40f, "Limit"), limited.goal)
        assertEquals(40f, limited.max)
        assertEquals("Limit 40 a day. Sun 12, Mon 30, Today 8.", limited.summary)
        // No limit: `goal = nil` leaves the field out, as before.
        assertEquals(null, card(30.0, "Sun 12, Mon 30, Today 8.", null).goal)
    }

    /** Data this month: a bar toward the plan, red when the pace is over it; with no plan, or on Android 9, a number. */
    @Test
    fun dataMonth() {
        val tap = luaTable("args" to "month", "page" to "plugin", "label" to "Show the month")
        val bar = fromLua(
            "data-month.lua",
            luaTable(
                "title" to "Data this month",
                "icon" to "wifi",
                "value" to 31.2,
                "max" to 75.0,
                "text" to "31.2",
                "label" to "of 75 GB",
                "color" to "bad",
                "staleAfter" to 1800.0,
                "tap" to tap
            ),
        ) as WidgetSpec.Progress
        assertEquals("31.2", bar.text)
        assertEquals(StyledText.ColorRole.BAD, bar.base.color)
        val number = fromLua(
            "data-month.lua",
            luaTable(
                "kind" to "stat",
                "title" to "Data this month",
                "icon" to "wifi",
                "value" to "31.2",
                "unit" to "GB",
                "label" to "mobile since 1 Nov",
                "staleAfter" to 1800.0,
                "tap" to tap
            ),
        ) as WidgetSpec.Stat
        assertEquals("31.2", number.value)
        assertEquals("GB", number.unit)
    }

    /**
     * Unused apps: a row each, the app's icon at its start, its size under its name and the days at
     * its end; none says so. A tap opens its page at once.
     */
    @Test
    fun unusedApps() {
        val empty = "Every app you can uninstall was opened in the last 30 days"
        val tap = luaTable("args" to "list", "page" to "plugin", "label" to "Show the list")
        val spec = fromLua(
            "unused-apps.lua",
            luaTable(
                "icon" to "moon", "empty" to empty, "staleAfter" to 21_600.0, "tap" to tap,
                "items" to luaList(
                    luaTable(
                        "title" to "IRCTC Rail Connect",
                        "app" to "com.example.rail",
                        "detail" to "96 MB",
                        "trailing" to "112 days"
                    ),
                    luaTable("title" to "Old Game", "app" to "com.example.oldgame", "trailing" to "Never used"),
                ),
            ),
        ) as WidgetSpec.Rows
        assertEquals(
            listOf(
                WidgetSpec.Row(
                    "IRCTC Rail Connect",
                    detail = "96 MB",
                    trailing = "112 days",
                    app = "com.example.rail"
                ), WidgetSpec.Row("Old Game", trailing = "Never used", app = "com.example.oldgame")
            ), spec.items
        )
        assertEquals(WidgetTap(args = "list", label = "Show the list", toPage = true), spec.base.tap)
        assertTrue(sourceFile("src/shared/scripts/unused-apps.lua").readText().contains("app = a.pkg,"))
        assertEquals(
            empty,
            (fromLua(
                "unused-apps.lua",
                luaTable("items" to luaTable(), "empty" to empty)
            ) as WidgetSpec.Rows).empty
        )
    }

    /**
     * Each watched repo with its newest release: the tag as a chip under the repo's name, and its age
     * at the row's end. It gives no title, so the card has the script's `@title`. A tap on the card
     * opens the page of the repos.
     */
    @Test
    fun releases() {
        val empty = "No repos: releases add owner/repo"
        val tag = StyledText.tag(StyledText.ColorRole.ACCENT, "v0.11.4")
        val named = StyledText.tag(StyledText.ColorRole.ACCENT, "Kolahal 0.5.8: widgets from scripts")
        val spec = fromLua(
            "releases.lua",
            luaTable(
                "items" to luaList(
                    luaTable(
                        "title" to "neovim/neovim",
                        "detail" to tag,
                        "trailing" to "3 d",
                        "tap" to luaTable("url" to "https://github.com/neovim/neovim/releases/tag/v0.11.4")
                    ),
                    // A release with no tag in its link has its name as the chip, whole. With no date it has nothing at its end.
                    luaTable(
                        "title" to "a/named",
                        "detail" to named,
                        "tap" to luaTable("url" to "https://github.com/a/named/releases/1")
                    ),
                    luaTable("title" to "a/new", "detail" to "No releases yet"),
                    luaTable(
                        "title" to "a/gone",
                        "detail" to "Couldn't read its releases",
                        "color" to "bad"
                    ),
                ),
                "empty" to empty, "staleAfter" to 21_600.0,
                "tap" to luaTable("args" to "list", "page" to "plugin", "label" to "Show the repositories"),
            ),
        )
        val toList = WidgetTap(args = "list", label = "Show the repositories", toPage = true)
        assertEquals(
            WidgetSpec.Rows(
                WidgetBase(tap = toList, staleAfter = 21_600),
                items = listOf(
                    WidgetSpec.Row(
                        "neovim/neovim",
                        detail = tag,
                        trailing = "3 d",
                        tap = WidgetTap(url = "https://github.com/neovim/neovim/releases/tag/v0.11.4")
                    ),
                    WidgetSpec.Row(
                        "a/named",
                        detail = named,
                        tap = WidgetTap(url = "https://github.com/a/named/releases/1")
                    ),
                    WidgetSpec.Row("a/new", detail = "No releases yet"),
                    WidgetSpec.Row(
                        "a/gone",
                        detail = "Couldn't read its releases",
                        color = StyledText.ColorRole.BAD
                    ),
                ),
                empty = empty,
            ),
            spec,
        )
        // No repo is watched: Lua's empty table, which is an empty list. The card then says how to add one.
        val none = fromLua(
            "releases.lua",
            luaTable("items" to luaTable(), "empty" to empty, "staleAfter" to 21_600.0)
        )
        assertEquals(
            WidgetSpec.Rows(
                WidgetBase(staleAfter = 21_600),
                items = emptyList(),
                empty = empty
            ), none
        )
    }

    /** Unlocks with its days view. `device.unlocks(7)` gives whole numbers. Like every Lua number, they arrive as doubles. */
    @Test
    fun unlockDays() {
        fun week(vararg days: Double, max: Double, label: String, summary: String) = fromLua(
            "unlock-times.lua",
            luaTable(
                "kind" to "chart",
                "title" to "Unlocks",
                "icon" to "unlock",
                "value" to days.last().toInt().toString(),
                "label" to label,
                "points" to luaList(*days.toTypedArray()),
                "style" to "bars",
                "min" to 0.0,
                "max" to max,
                "labels" to luaList("Sun", "Today"),
                "summary" to summary,
                "staleAfter" to 300.0,
                "tap" to luaTable("args" to "days", "page" to "plugin", "label" to "Show 30 days"),
            ),
        )

        val tap = WidgetTap(args = "days", label = "Show 30 days", toPage = true)
        assertEquals(
            WidgetSpec.Chart(
                WidgetBase(title = "Unlocks", icon = "unlock", tap = tap, staleAfter = 300),
                points = listOf(12f, 30f, 0f, 45f, 7f, 1f, 8f), style = "bars", min = 0f, max = 45f,
                value = "8", label = "Unlocks today", labels = listOf("Sun", "Today"),
                summary = "Sun 12, Mon 30, Tue 0, Wed 45, Thu 7, Fri 1, Today 8.",
            ),
            week(
                12.0,
                30.0,
                0.0,
                45.0,
                7.0,
                1.0,
                8.0,
                max = 45.0,
                label = "Unlocks today",
                summary = "Sun 12, Mon 30, Tue 0, Wed 45, Thu 7, Fri 1, Today 8."
            ),
        )
        // A week with no unlocks: the script gives 1 as the top of the scale, so it stays above the bottom (0).
        val none = week(
            0.0,
            0.0,
            0.0,
            0.0,
            0.0,
            0.0,
            0.0,
            max = 1.0,
            label = "Unlocks today",
            summary = "Sun 0, Mon 0, Tue 0, Wed 0, Thu 0, Fri 0, Today 0."
        ) as WidgetSpec.Chart
        assertEquals("0", none.value)
        assertEquals(listOf(0f, 1f), listOf(none.min, none.max))
    }

    @Test
    fun headlines() {
        val spec = parse(
            "headlines.js",
            mapOf(
                "title" to "Hacker News: Front Page",
                "items" to listOf(
                    mapOf("title" to "A story", "tap" to mapOf("url" to "https://a.example/x")),
                    // An item whose link isn't a web link has no tap, and one with no title says so.
                    mapOf("title" to "(untitled)"),
                ),
                "empty" to "No items", "staleAfter" to 7200L,
                // A tap on the card, beside its rows, opens its page.
                "tap" to mapOf("args" to "items", "page" to "plugin", "label" to "Show all items"),
            ),
        )
        assertEquals(
            WidgetSpec.Rows(
                WidgetBase(
                    title = "Hacker News: Front Page",
                    tap = WidgetTap(args = "items", label = "Show all items", toPage = true),
                    staleAfter = 7200
                ),
                items = listOf(
                    WidgetSpec.Row(
                        "A story",
                        tap = WidgetTap(url = "https://a.example/x")
                    ), WidgetSpec.Row("(untitled)")
                ),
                empty = "No items",
            ),
            spec,
        )
        // It passes the feed's first 12 items: as many as a list keeps.
        val full = parse(
            "headlines.js",
            mapOf(
                "title" to "Headlines",
                "items" to List(12) { mapOf("title" to "Item $it") },
                "empty" to "No items"
            )
        ) as WidgetSpec.Rows
        assertEquals(12, full.items.size)
        // A feed with no items: an empty array.
        val none = parse(
            "headlines.js",
            mapOf("title" to "Headlines", "items" to emptyList<Any?>(), "empty" to "No items")
        )
        assertEquals(
            WidgetSpec.Rows(
                WidgetBase(title = "Headlines"),
                items = emptyList(),
                empty = "No items"
            ), none
        )
    }

    /**
     * A feed item's own picture (here an RSS `media:thumbnail`) is its row's `image`; an item with
     * none has no picture. rss.parse gives it as `image`, an https address, from Kolahal 0.5.31; its
     * page (page.show) needs 0.5.38, so the script asks for that version.
     */
    @Test
    fun headlinesPictures() {
        val code = sourceFile("src/shared/scripts/headlines.js").readText()
        assertEquals("0.5.38", ScriptMeta.requires(code))
        assertTrue(code.contains("if (it.image && it.image.length <= 2000) r.image = it.image;"))
        // It reads no XML of its own.
        assertFalse(code.contains("matchAll"))
        // <item><title>A story</title><media:thumbnail url="https://img.example/a.jpg"/></item>
        // <item><title>Plain</title></item>
        val spec = parse(
            "headlines.js",
            mapOf(
                "title" to "News",
                "items" to listOf(
                    mapOf("title" to "A story", "image" to "https://img.example/a.jpg", "tap" to mapOf("url" to "https://a.example/x")),
                    mapOf("title" to "Plain", "tap" to mapOf("url" to "https://a.example/y")),
                ),
                "empty" to "No items", "staleAfter" to 7200L,
            ),
        ) as WidgetSpec.Rows
        assertEquals("https://img.example/a.jpg", spec.items[0].image)
        assertEquals(null, spec.items[1].image)
        assertEquals(false, spec.avatars)
    }

    /**
     * Each row has its repository owner's picture, round: `avatars` and `image` need Kolahal 0.5.28;
     * its page (page.show), which has the same rows, needs 0.5.38.
     */
    @Test
    fun releasesPictures() {
        val code = sourceFile("src/shared/scripts/releases.lua").readText()
        assertEquals("0.5.38", ScriptMeta.requires(code))
        assertTrue(code.contains("return owner and (\"https://github.com/\" .. owner .. \".png?size=96\") or nil"))
        assertTrue(code.contains("items = rows, avatars = true,"))
        assertEquals(4, Regex("image = ownerPicture\\(repo\\)").findAll(code).count())
    }

    /**
     * The script writes the number as text itself ("67,123.46"), so the card shows it as it is. A tap
     * opens the page of its readings, and its menu the address.
     */
    @Test
    fun webnumber() {
        val spec = parse(
            "webnumber.js",
            mapOf(
                "title" to "Web number",
                "value" to "67,123.46",
                "label" to "BTC",
                "tap" to mapOf("args" to "history 1", "page" to "plugin", "label" to "Show its readings"),
                "menu" to listOf(mapOf("label" to "Open the address", "url" to "https://api.example/price.json")),
                "staleAfter" to 7200L
            ),
        )
        assertEquals(
            WidgetSpec.Stat(
                WidgetBase(
                    title = "Web number",
                    tap = WidgetTap(args = "history 1", label = "Show its readings", toPage = true),
                    staleAfter = 7200,
                    menu = listOf(WidgetTap(url = "https://api.example/price.json", label = "Open the address")),
                ),
                value = "67,123.46", label = "BTC",
            ),
            spec,
        )
        // The whole document is the number, and no label is set: an empty label is left out.
        val bare = parse(
            "webnumber.js",
            mapOf(
                "title" to "Web number",
                "value" to "2026",
                "label" to "",
                "tap" to mapOf("args" to "history 1", "page" to "plugin", "label" to "Show its readings"),
            )
        ) as WidgetSpec.Stat
        assertEquals(null, bare.label)
        // Before its options are set, the card says which one to set. It has no tap of its own, so a tap runs the script again.
        for (option in listOf("url", "path")) {
            val label = "Set its $option option, then tap here"
            assertEquals(
                WidgetSpec.Stat(
                    WidgetBase(title = "Web number"),
                    value = "–",
                    label = label
                ),
                parse(
                    "webnumber.js",
                    mapOf("title" to "Web number", "value" to "–", "label" to label)
                )
            )
        }
    }

    @Test
    fun hn() {
        val toPage = WidgetTap(args = "front", label = "Open the front page", toPage = true)
        val spec = fromLua(
            "hn.lua",
            luaTable(
                "title" to "Hacker News", "empty" to "No stories",
                // A tap on the card, beside its rows, opens the page of the front page.
                "tap" to luaTable("args" to "front", "page" to "plugin", "label" to "Open the front page"),
                "items" to luaList(
                    luaTable(
                        "title" to "A story",
                        "trailing" to "120",
                        "tap" to luaTable("url" to "https://a.example/x")
                    ),
                    // A story whose link isn't a web link has no tap, and one without points has no trailing text.
                    luaTable("title" to "No link", "trailing" to "3"),
                    luaTable("title" to "(untitled)"),
                ),
            ),
        )
        assertEquals(
            WidgetSpec.Rows(
                WidgetBase(title = "Hacker News", tap = toPage),
                items = listOf(
                    WidgetSpec.Row(
                        "A story",
                        trailing = "120",
                        tap = WidgetTap(url = "https://a.example/x")
                    ),
                    WidgetSpec.Row("No link", trailing = "3"),
                    WidgetSpec.Row("(untitled)"),
                ),
                empty = "No stories",
            ),
            spec,
        )
        // A feed with no stories: Lua's empty table, which is an empty list.
        val none = fromLua(
            "hn.lua",
            luaTable("title" to "Hacker News", "empty" to "No stories", "items" to luaTable())
        )
        assertEquals(
            WidgetSpec.Rows(
                WidgetBase(title = "Hacker News"),
                items = emptyList(),
                empty = "No stories"
            ), none
        )
    }

    /**
     * Comic of the day: the latest comic whole, with its number and title under it. The comic's own
     * words are its alt text. A tap opens its page, and its menu the comic on xkcd.com.
     */
    @Test
    fun xkcd() {
        val words = "Her daughter is named Help I'm trapped in a driver's license factory."
        fun comic(alt: String, title: String) = parse(
            "xkcd.js",
            mapOf(
                "image" to "https://imgs.xkcd.com/comics/exploits_of_a_mom.png",
                "alt" to alt,
                "caption" to "#327 $title",
                "fit" to "fit",
                "tap" to mapOf("args" to "comic", "page" to "plugin", "label" to "Read here"),
                "menu" to listOf(mapOf("label" to "Open on xkcd.com", "url" to "https://xkcd.com/327/")),
                "staleAfter" to 21_600L,
            ),
        ) as WidgetSpec.Image
        assertEquals(
            WidgetSpec.Image(
                WidgetBase(
                    tap = WidgetTap(args = "comic", label = "Read here", toPage = true),
                    staleAfter = 21_600,
                    menu = listOf(WidgetTap(url = "https://xkcd.com/327/", label = "Open on xkcd.com")),
                ),
                image = "https://imgs.xkcd.com/comics/exploits_of_a_mom.png",
                alt = words,
                caption = "#327 Exploits of a Mom",
                fit = "fit",
            ),
            comic(words, "Exploits of a Mom"),
        )
        // A comic's words can be long, and a title too: both are cut, not refused.
        val long = comic("w".repeat(900), "t".repeat(90))
        assertEquals(200, long.alt.length)
        assertEquals(60, long.caption!!.length)
        // Its @widget line: a picture, 4 cells wide and 2 rows tall.
        val code = sourceFile("src/shared/scripts/xkcd.js").readText()
        assertEquals(
            ScriptMeta.Widget(
                WidgetKind.IMAGE,
                com.mtwabpin.kolahal.widgets.WidgetSize.S4X2
            ), ScriptMeta.widget(code)
        )
        // It goes online, as before, and it has the widget's switch now.
        assertEquals(listOf(ScriptAccess.INTERNET), ScriptAccess.asksFor(code))
        assertEquals(true, ScriptAccess.WIDGET in ScriptAccess.items(code))
    }

    /** The scores' scripts start as a versus card 4 cells by 1 row, and have the widget's switch beside what they had. */
    @Test
    fun theScoresHaveAWideVersusWidget() {
        for (file in listOf("cricket.js", "football.js")) {
            val code = sourceFile("src/shared/scripts/$file").readText()
            assertEquals(
                file,
                ScriptMeta.Widget(WidgetKind.VERSUS, com.mtwabpin.kolahal.widgets.WidgetSize.S4X1),
                ScriptMeta.widget(code)
            )
            assertEquals(file, true, ScriptAccess.WIDGET in ScriptAccess.items(code))
            assertEquals(file, false, ScriptMeta.postsNotifications(code))
        }
    }

    /**
     * A gauge with a zone for each color of the scale's bands, the scale as its unit. The figure is a
     * whole number in JavaScript, which arrives as a long or as a double. Past the scale's top, the
     * arc is full.
     */
    @Test
    fun aqi() {
        fun spec(value: Any) = parse(
            "aqi.js",
            mapOf(
                "title" to "Tokyo", "icon" to "wind", "style" to "gauge", "value" to value, "max" to 300L,
                "unit" to "US AQI", "text" to "156", "label" to "Unhealthy", "color" to "bad",
                "zones" to listOf(
                    mapOf("from" to 0L, "color" to "good"),
                    mapOf("from" to 51L, "color" to "warn"),
                    mapOf("from" to 151L, "color" to "bad"),
                ),
                "tap" to jsToLog,
            ),
        )

        val expected = WidgetSpec.Progress(
            WidgetBase(title = "Tokyo", icon = "wind", color = StyledText.ColorRole.BAD, tap = toLog),
            value = 156f, max = 300f, text = "156", label = "Unhealthy", style = "gauge", unit = "US AQI",
            zones = listOf(
                WidgetSpec.GaugeZone(0f, StyledText.ColorRole.GOOD),
                WidgetSpec.GaugeZone(51f, StyledText.ColorRole.WARN),
                WidgetSpec.GaugeZone(151f, StyledText.ColorRole.BAD),
            ),
        )
        assertEquals(expected, spec(156L))
        assertEquals(expected, spec(156.0))
        assertEquals(300f, (spec(999L) as WidgetSpec.Progress).value)
    }

    /** Every symbol forecast.js has for the sky fits an icon whole: none is cut with "…". */
    @Test
    fun forecastsSymbolsFitAnIcon() {
        val code = sourceFile("src/shared/scripts/forecast.js").readText()
        val symbols = Regex("""return "([^"\w ]+)";""").findAll(
            code.substringAfter("function icon(code)").substringBefore("\n}")
        ).map { it.groupValues[1] }.toList()
        assertEquals(9, symbols.size)
        for (symbol in symbols) {
            val row = (parse(
                "forecast.js",
                mapOf("items" to listOf(mapOf("title" to "Today", "icon" to symbol)))
            ) as WidgetSpec.Rows).items.single()
            assertEquals(symbol, row.icon)
        }
    }

    /**
     * No shared plugin is offered for the top of home unless it calls `status(…)`: a variable of that name doesn't
     * count ([ScriptMeta.setsStatus]).
     */
    @Test
    fun aScriptWithoutAStatusLineNeverNamesIt() {
        val call = Regex("""(?<![.:\w])status\s*\(""")
        val library = sourceFile("src/shared/scripts").listFiles()!!
            .filter { it.extension == "lua" || it.extension == "js" }
        for (f in library) {
            val code = f.readText()
            if (!call.containsMatchIn(code)) assertEquals(
                f.name,
                false,
                ScriptMeta.setsStatus(code)
            )
        }
        assertEquals(
            false,
            ScriptMeta.setsStatus(sourceFile("src/shared/scripts/hn.lua").readText())
        )
    }
}
