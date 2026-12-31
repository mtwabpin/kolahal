// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.Json
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * The stored form of a widget's description ([WidgetJson]) as Kolahal 0.5.30 wrote and read it,
 * pinned in test resources (widgets/stored-form/). Placed widgets are stored in this form on phones,
 * so a later version must read every one of them to the same spec, refuse what it refused, and write
 * the same text.
 * - written.txt: for each spec, the JSON it is stored as, its keys in their order. Android's JSON
 *   keeps the order it is given; the JVM's does not, so the map is written out here ([ordered]).
 * - read.txt: stored texts, and what each reads back as (`null` for one that is refused). Every
 *   written text is read back too, as `written/<name>`.
 * A case here that the files lack fails the test, and its line goes to build/stored-form/, ready to
 * be added. A line in the files is never rewritten: a change to one is a change of the stored form.
 */
class WidgetStoredFormGoldenTest {
    private fun parse(kind: WidgetKind, raw: Map<String, Any?>) = WidgetParser.parse(raw, kind, { it }, { it }, page = kind.pageOnly)

    private fun bold(s: String) = StyledText.wrap(StyledText.Style.BOLD, s)
    private fun good(s: String) = StyledText.color(StyledText.ColorRole.GOOD, s)
    private fun tag(role: StyledText.ColorRole, s: String) = StyledText.tag(role, s)
    private val link = "see " + StyledText.link("https://evil.example/x", bold("here"))

    // ---- what is written ----------------------------------------------------------------------

    private val base = mapOf(
        "title" to "Tokyo", "icon" to "☀", "color" to "warn", "shape" to "sun",
        "tap" to mapOf("args" to "now", "label" to "Refresh", "page" to "log"),
        "staleAfter" to 7200, "refresh" to 600, "note" to "Done today", "footer" to "City sensors",
    )
    private val badged = base + ("badge" to "live")

    private val fullBase = WidgetBase(
        title = "Weather", icon = "☀", color = StyledText.ColorRole.WARN, shape = WidgetShape.GEM,
        tap = WidgetTap(args = "full report", label = "Open the report", toLog = true),
        staleAfter = 7200, refresh = 60, note = "Done", badge = "3", footer = "Source",
    )
    private val bare = WidgetBase()
    private val go = WidgetTap(args = "go")

    /** Specs, by name: for each kind, all its fields and the fewest, made by the parser and by hand. */
    private val specs: List<Pair<String, WidgetSpec>> = buildList {
        fun p(name: String, kind: WidgetKind, raw: Map<String, Any?>) = add(name to parse(kind, raw))
        fun h(name: String, spec: WidgetSpec) = add(name to spec)

        // Stat.
        p("stat/least", WidgetKind.STAT, mapOf("value" to "7"))
        p(
            "stat/full", WidgetKind.STAT, badged + mapOf(
                "value" to "27°", "label" to "Sunny " + bold("day"), "unit" to "C", "delta" to "+2", "trend" to "up",
                "more" to listOf(mapOf("value" to "62%", "label" to "humidity"), mapOf("value" to "9 km/h")),
                "progress" to 1.4, "moving" to true, "points" to listOf(1, 2.5, 3), "scene" to "Pond", "target" to "8,000",
            )
        )
        p("stat/points-cut", WidgetKind.STAT, mapOf("value" to 1, "points" to (1..70).toList(), "progress" to 7))
        p("stat/url-tap", WidgetKind.STAT, mapOf("value" to 2.5, "tap" to mapOf("url" to "https://example.com/a")))
        h(
            "stat/hand", WidgetSpec.Stat(
                fullBase, value = "", label = "", unit = "", delta = "", trend = "flat",
                more = listOf(WidgetSpec.Small("", ""), WidgetSpec.Small("1", null)),
                progress = -0f, moving = false, points = listOf(0f, -0f, 1e-7f, 3.4e38f, 0.68f), scene = "rain", target = "",
            )
        )
        h("stat/not-finite", WidgetSpec.Stat(bare, value = "x", progress = Float.NaN, points = listOf(1f, Float.NaN, Float.POSITIVE_INFINITY)))

        // Text.
        p("text/least", WidgetKind.TEXT, mapOf("text" to "hello"))
        p("text/full", WidgetKind.TEXT, badged + mapOf("text" to "Carry\nan " + bold("umbrella") + ".", "caption" to "today"))
        h("text/hand", WidgetSpec.Text(fullBase, text = "First\n\t\"quoted\" \\ — 日本語 👨‍👩‍👧", caption = ""))
        h("text/empty", WidgetSpec.Text(WidgetBase(title = "", icon = "", note = "", footer = ""), text = ""))
        StyledText.ColorRole.entries.forEach { h("text/color-${it.role}", WidgetSpec.Text(WidgetBase(color = it), "c")) }
        WidgetShape.entries.forEach { h("text/shape-${it.id}", WidgetSpec.Text(WidgetBase(shape = it), "s")) }
        h("text/tap-url-http", WidgetSpec.Text(WidgetBase(tap = WidgetTap(url = "http://example.com", label = "Site")), "t"))
        h("text/tap-empty-args", WidgetSpec.Text(WidgetBase(tap = WidgetTap(args = "")), "t"))
        h("text/tap-url-to-log", WidgetSpec.Text(WidgetBase(tap = WidgetTap(url = "https://e.example", toLog = true)), "t"))
        h("text/tap-both", WidgetSpec.Text(WidgetBase(tap = WidgetTap(args = "a", url = "https://e.example")), "t"))
        h("text/tap-none", WidgetSpec.Text(WidgetBase(tap = WidgetTap()), "t"))
        h("text/limits", WidgetSpec.Text(WidgetBase(staleAfter = 60, refresh = 10), "t"))
        h("text/limits-top", WidgetSpec.Text(WidgetBase(staleAfter = 604_800, refresh = 3_600), "t"))

        // List.
        p("list/least", WidgetKind.LIST, mapOf("items" to emptyList<Any>()))
        p(
            "list/full", WidgetKind.LIST, badged + mapOf(
                "items" to listOf(
                    mapOf(
                        "title" to bold("Story"), "detail" to "by pg", "trailing" to good("412"), "icon" to "Y", "color" to "good",
                        "tap" to mapOf("url" to "https://example.com/1"), "done" to true, "image" to "https://example.com/story.png",
                    ),
                    mapOf("title" to "Buy milk", "done" to false, "tap" to mapOf("args" to "done 1", "label" to "Tick")),
                    mapOf("title" to "Sat", "range" to mapOf("low" to 22, "high" to 31)),
                    mapOf("title" to "BTC", "range" to mapOf("low" to 94_100.5, "high" to 97_900, "value" to 99_000)),
                ),
                "empty" to "nothing new",
                "lead" to mapOf("value" to 42, "unit" to "min", "label" to "next"),
                "avatars" to true,
            )
        )
        p("list/many", WidgetKind.LIST, mapOf("items" to (1..15).map { mapOf("title" to "Row $it") }))
        h(
            "list/hand", WidgetSpec.Rows(
                fullBase,
                items = listOf(
                    WidgetSpec.Row("", detail = "", trailing = "", icon = "", done = false, range = WidgetSpec.Range(-0f, 0f, Float.NaN)),
                    WidgetSpec.Row("A", color = StyledText.ColorRole.MUTED, tap = WidgetTap(args = "x"), done = null, range = WidgetSpec.Range(1f, 2f)),
                ),
                empty = "", lead = WidgetSpec.Lead("", "", ""), avatars = false,
            )
        )
        // A row's app, a package name: its icon (0.5.38). A row with an image draws the image.
        p(
            "list/app", WidgetKind.LIST, mapOf(
                "items" to listOf(
                    mapOf("title" to "YouTube", "app" to "com.google.android.youtube", "trailing" to "1h 12m"),
                    mapOf("title" to "Gone", "app" to "org.example.gone", "image" to "https://example.com/a.png"),
                ),
            )
        )
        // A row's texts keep their tags (0.5.38).
        p(
            "list/tags", WidgetKind.LIST, mapOf(
                "items" to listOf(
                    mapOf(
                        "title" to "Arsenal v Chelsea " + tag(StyledText.ColorRole.ACCENT, "HT"),
                        "detail" to "12 points " + tag(StyledText.ColorRole.MUTED, "rust"),
                        "trailing" to tag(StyledText.ColorRole.GOOD, "FT"),
                    ),
                ),
            )
        )

        // Progress.
        p("progress/least", WidgetKind.PROGRESS, mapOf("value" to 0.5))
        p(
            "progress/full-rings", WidgetKind.PROGRESS, badged + mapOf(
                "value" to 72, "max" to 100, "text" to "72%", "label" to "goal", "style" to "rings", "moving" to true,
                "items" to listOf(
                    mapOf("label" to "water", "value" to 4, "max" to 8, "text" to "4 of 8", "color" to "info", "unit" to "glasses", "moving" to true),
                    mapOf("label" to "Steps", "value" to 12_000),
                ),
            )
        )
        p(
            "progress/bars-scale", WidgetKind.PROGRESS, mapOf(
                "value" to 150, "style" to "bar",
                "items" to listOf(mapOf("value" to 41, "max" to 64), mapOf("value" to 4.1), mapOf("value" to -3)),
            )
        )
        p(
            "progress/gauge", WidgetKind.PROGRESS, mapOf(
                "value" to 95, "max" to 80, "min" to 10, "unit" to "°C", "style" to "gauge",
                "zones" to listOf(mapOf("from" to 5, "color" to "good"), mapOf("from" to 60, "color" to "bad"), mapOf("from" to 90, "color" to "warn")),
            )
        )
        p(
            "progress/stages", WidgetKind.PROGRESS, mapOf(
                "stages" to listOf("ordered", "Shipped", "Delivered"), "stage" to 2, "value" to 0.5,
                "details" to listOf("mon 09:12", "Tue 18:40", "Wed", "Thu"),
            )
        )
        p("progress/stages-least", WidgetKind.PROGRESS, mapOf("stages" to listOf("A", "B"), "stage" to 1))
        h(
            "progress/hand", WidgetSpec.Progress(
                fullBase, value = Float.NaN, max = Float.POSITIVE_INFINITY, text = "", label = "", style = "ring",
                items = listOf(
                    WidgetSpec.Bar(null, 0f, 1f, null, null),
                    WidgetSpec.Bar("Thu", 1e10f, 3.4e38f, "", StyledText.ColorRole.BAD, unit = "", moving = true),
                ),
                moving = false, labelIcon = 7, min = -0f, unit = "", zones = emptyList(),
                stages = emptyList(), stage = 3, details = listOf("lost"),
            )
        )
        h("progress/min", WidgetSpec.Progress(bare, value = 1f, min = 0.25f, stages = listOf("A", "B"), stage = 0, details = emptyList()))

        // Chart.
        p("chart/least", WidgetKind.CHART, mapOf("points" to listOf(1, 2)))
        p(
            "chart/full", WidgetKind.CHART, badged + mapOf(
                "points" to listOf(41, 58, 37.5), "style" to "bars", "min" to 0, "max" to 80, "value" to 46,
                "label" to "unlocks today", "labels" to listOf("2 days ago", "today"), "summary" to "Unlocks",
                "marks" to listOf(mapOf("at" to 2, "label" to "release"), mapOf("at" to 3)),
                "goal" to mapOf("value" to 50, "label" to "budget"),
            )
        )
        p(
            "chart/series", WidgetKind.CHART, mapOf(
                "series" to listOf(
                    mapOf("points" to listOf(6, 7, 5), "label" to "this week", "color" to "info"),
                    mapOf("points" to listOf(5, 8), "label" to "Last week"),
                    mapOf("points" to (1..70).toList(), "label" to "Long"),
                ),
                "marks" to listOf(mapOf("at" to 1)),
            )
        )
        p(
            "chart/marks-past-the-cut", WidgetKind.CHART, mapOf(
                "points" to (1..70).toList(), "marks" to listOf(mapOf("at" to 5), mapOf("at" to 65, "label" to "late")),
            )
        )
        p("chart/dots", WidgetKind.CHART, mapOf("points" to List(35) { if (it % 6 == 2) 0 else 1 }, "style" to "dots", "value" to 5))
        p("chart/empty", WidgetKind.CHART, mapOf("points" to emptyList<Any>(), "style" to "line"))
        p(
            "chart/zones-and-last", WidgetKind.CHART, mapOf(
                "points" to listOf(0, 1, 3, 5, 4), "style" to "dots", "last" to "2026-11-30",
                "zones" to listOf(mapOf("from" to 1, "color" to "bad"), mapOf("from" to 3, "color" to "muted"), mapOf("from" to 5, "color" to "good")),
            )
        )
        p("chart/zones-bars", WidgetKind.CHART, mapOf("points" to listOf(2, 9), "style" to "bars", "zones" to listOf(mapOf("from" to 8, "color" to "warn"))))
        h(
            "chart/hand", WidgetSpec.Chart(
                bare, points = listOf(1f, Float.NaN), style = "dots", min = Float.NEGATIVE_INFINITY, max = 0f,
                value = "", label = "", labels = listOf("", "b", "c"), summary = "",
                marks = listOf(WidgetSpec.ChartMark(9)), goal = WidgetSpec.ChartGoal(Float.NaN),
            )
        )
        h(
            "chart/series-and-points", WidgetSpec.Chart(
                bare, points = listOf(9f), series = listOf(WidgetSpec.ChartSeries(emptyList(), ""), WidgetSpec.ChartSeries(listOf(-0f), "B", StyledText.ColorRole.LINK)),
            )
        )

        // Countdown.
        p("countdown/least", WidgetKind.COUNTDOWN, mapOf("to" to 1_797_000_000L))
        p(
            "countdown/full", WidgetKind.COUNTDOWN, badged + mapOf(
                "to" to 1_797_000_000.9, "from" to 1_790_000_000L, "label" to "goa trip", "style" to "days", "reached" to "today!",
            )
        )
        p("countdown/dots", WidgetKind.COUNTDOWN, mapOf("to" to 1_797_000_000L, "from" to -1.5, "style" to "dots"))
        p("countdown/page", WidgetKind.COUNTDOWN, mapOf("to" to WidgetParser.MAX_TIME, "style" to "page"))
        h("countdown/hand", WidgetSpec.Countdown(bare, to = -WidgetParser.MAX_TIME, from = 5, label = "", style = "clock", reached = ""))

        // Buttons.
        p("buttons/least", WidgetKind.BUTTONS, mapOf("items" to listOf(mapOf("label" to "Go", "tap" to mapOf("args" to "")))))
        p(
            "buttons/full", WidgetKind.BUTTONS, base + mapOf(
                "items" to listOf(
                    mapOf("label" to "on", "icon" to "☀", "color" to "good", "tap" to mapOf("args" to "on", "label" to "Switch on"), "value" to "21°"),
                    mapOf("label" to "Report", "tap" to mapOf("args" to "report", "page" to "log")),
                    mapOf("label" to "Docs", "tap" to mapOf("url" to "https://example.com/docs")),
                ),
            )
        )
        h("buttons/hand-badge", WidgetSpec.Buttons(fullBase, items = listOf(WidgetSpec.Button("", go, icon = "", value = ""))))
        h("buttons/hand-none", WidgetSpec.Buttons(bare, items = emptyList()))

        // Toggles.
        p("toggles/least", WidgetKind.TOGGLES, mapOf("items" to listOf(mapOf("label" to "Mute", "on" to false, "tap" to mapOf("args" to "mute")))))
        p(
            "toggles/full", WidgetKind.TOGGLES, base + mapOf(
                "items" to listOf(
                    mapOf("label" to "do not disturb", "icon" to "🌙", "on" to true, "tap" to mapOf("args" to "dnd off", "label" to "Turn off"), "value" to "40%"),
                    mapOf("label" to "Work", "on" to false, "tap" to mapOf("args" to "work on", "page" to "log")),
                ),
            )
        )
        h("toggles/hand", WidgetSpec.Toggles(fullBase.copy(staleAfter = null), items = listOf(WidgetSpec.Toggle("", false, go, icon = "", value = ""))))

        // Clock.
        p("clock/least", WidgetKind.CLOCK, mapOf("zones" to listOf(mapOf("zone" to "UTC"))))
        p(
            "clock/full", WidgetKind.CLOCK, badged + mapOf(
                "zones" to listOf(
                    mapOf("zone" to "Asia/Tokyo", "label" to "Tokyo"), mapOf("zone" to "America/New_York"),
                    mapOf("zone" to "+05:45"), mapOf("zone" to "Europe/Lisbon", "label" to "lisbon"), mapOf("zone" to "UTC"),
                ),
                "seconds" to true,
            )
        )
        h("clock/hand", WidgetSpec.Clock(bare, zones = listOf(WidgetSpec.Zone("UTC", "")), seconds = false))

        // Agenda.
        p("agenda/least", WidgetKind.AGENDA, mapOf("events" to emptyList<Any>()))
        p(
            "agenda/full", WidgetKind.AGENDA, badged + mapOf(
                "events" to listOf(
                    mapOf(
                        "title" to "Final", "starts" to 1_800_000_000.7, "ends" to 1_800_007_200L, "allDay" to true,
                        "where" to "Tokyo", "color" to "good", "tap" to mapOf("args" to "open"), "id" to 7,
                    ),
                    mapOf("title" to "Long ago", "starts" to -300_000_000.5, "tap" to mapOf("url" to "https://example.com/final")),
                ),
                "days" to 7.9,
                "empty" to "nothing planned",
            )
        )
        p("agenda/many", WidgetKind.AGENDA, mapOf("events" to (1..25).map { mapOf("title" to "E$it", "starts" to it) }, "days" to 0))
        h("agenda/hand", WidgetSpec.Agenda(bare, events = listOf(WidgetSpec.Event("", 0, ends = -1, allDay = false, where = "")), days = 99, empty = ""))

        // Image.
        p("image/least", WidgetKind.IMAGE, mapOf("image" to "https://example.com/a.png", "alt" to "A picture"))
        p(
            "image/full", WidgetKind.IMAGE, badged + mapOf(
                "image" to "HTTPS://example.com/comics/a%20b.png?size=2x&v=3#top", "alt" to "A \"graph\" — 日本語",
                "caption" to "monday " + good("late"), "fit" to "fit",
            )
        )
        h("image/hand", WidgetSpec.Image(bare, image = "https://example.com/" + "x".repeat(WidgetJson.MAX_LINK - 20), alt = " ", caption = "", fit = "crop"))

        // Versus.
        p("versus/least", WidgetKind.VERSUS, mapOf("sides" to listOf(mapOf("name" to "Lisbon"), mapOf("name" to "Paris")), "score" to "0–0"))
        p(
            "versus/full", WidgetKind.VERSUS, badged + mapOf(
                "sides" to listOf(
                    mapOf(
                        "name" to "Nilsen", "mark" to "NIL", "color" to "accent", "value" to 72, "text" to "1:12",
                        "detail" to "3rd · 41 pts", "score" to "1", "clock" to 252.9, "lines" to listOf("moss 23", " ", "Kahn"),
                    ),
                    mapOf("name" to "Carter", "mark" to "👨‍👩‍👧x", "value" to 0),
                ),
                "score" to "1–0", "turn" to 2, "moving" to true, "caption" to "17. " + bold("b3"),
            )
        )
        p(
            "versus/own-scores", WidgetKind.VERSUS, mapOf(
                "sides" to listOf(mapOf("name" to "Iris", "clock" to 0), mapOf("name" to "Tomas", "score" to "½")),
                "turn" to 1,
            )
        )
        h(
            "versus/hand", WidgetSpec.Versus(
                fullBase.copy(badge = "base"),
                sides = listOf(
                    WidgetSpec.Side("", mark = "", value = Float.NaN, text = "", detail = "", score = "", clock = 0, lines = listOf("")),
                    WidgetSpec.Side("B", value = -0f, clock = WidgetParser.MAX_CLOCK),
                ),
                score = "", turn = 3, moving = false, line = "", badge = "own",
            )
        )
        h("versus/hand-own-badge", WidgetSpec.Versus(bare, sides = emptyList(), badge = "LIVE"))
        h("versus/hand-base-badge", WidgetSpec.Versus(WidgetBase(badge = "base"), sides = emptyList(), line = "last"))

        // Sky.
        p("sky/least", WidgetKind.SKY, mapOf("rises" to 1_800_000_000L, "sets" to 1_800_036_000L))
        p(
            "sky/full", WidgetKind.SKY, badged + mapOf(
                "rises" to 1_800_000_000.5, "sets" to 1_800_089_000L, "phase" to 1.78, "waxing" to true,
                "phases" to listOf(
                    mapOf("phase" to 1, "waxing" to true, "at" to 1_800_300_000L), mapOf("phase" to -0.5, "at" to 1_800_900_000.9),
                    mapOf("phase" to 0.25, "at" to 1), mapOf("phase" to 0.5, "at" to 2), mapOf("phase" to 0.75, "at" to 3),
                ),
            )
        )
        h("sky/hand", WidgetSpec.Sky(bare, rises = 10, sets = 5, phase = Float.NaN, waxing = true, phases = listOf(WidgetSpec.Phase(-0f, false, -1))))

        // The kinds and fields of 1.12.0. A table was a page's alone before it.
        h(
            "table/hand", WidgetSpec.Table(
                WidgetBase(title = "Habits"), rows = listOf(listOf("Habit", "Streak"), listOf("Floss", "4 days", "")),
                header = true, align = "lr",
            )
        )

        p("countdown/since", WidgetKind.COUNTDOWN, mapOf("since" to 1_790_000_000L, "label" to "without sugar", "style" to "clock"))
        p(
            "tiles/full", WidgetKind.TILES, badged + mapOf(
                "items" to listOf(
                    mapOf(
                        "label" to "steps", "value" to 6240, "unit" to "today", "icon" to "walk", "color" to "good", "trend" to "up",
                        "tap" to mapOf("args" to "steps"),
                    ),
                    mapOf("label" to "Sleep", "value" to "7h"),
                ),
            )
        )
        p(
            "columns/full", WidgetKind.COLUMNS, mapOf(
                "items" to listOf(
                    mapOf("top" to "14:00", "icon" to "sun", "value" to "21°", "detail" to "40%", "level" to 0.5, "color" to "warn", "now" to true),
                    mapOf("top" to "15:00", "level" to 3),
                ),
            )
        )
        p(
            "table/marked", WidgetKind.TABLE,
            mapOf("rows" to listOf(listOf("Team", "Points"), listOf("Lisbon", 41)), "header" to true, "align" to "lr", "mark" to 1, "strong" to 2)
        )
        p("code/full", WidgetKind.CODE, mapOf("value" to "one\ntwo", "label" to "my card"))
        p("terminal/full", WidgetKind.TERMINAL, mapOf("lines" to listOf("$ make", "  done", ""), "running" to true))
        p(
            "choice/full", WidgetKind.CHOICE, mapOf(
                "items" to listOf(
                    mapOf("label" to "Car", "tap" to mapOf("args" to "car"), "icon" to "car", "value" to "24 min"),
                    mapOf("label" to "bike", "tap" to mapOf("args" to "bike")),
                ),
                "selected" to 2,
            )
        )
        p("counter/least", WidgetKind.COUNTER, mapOf("value" to 3))
        p("counter/full", WidgetKind.COUNTER, mapOf("value" to 0.3, "step" to 0.1, "min" to 0, "max" to 5, "goal" to 2.5, "unit" to "l", "label" to "water"))
        p(
            "share/full", WidgetKind.SHARE, mapOf(
                "items" to listOf(mapOf("label" to "Rent", "value" to 800, "text" to "€ 800", "color" to "info"), mapOf("label" to "Food", "value" to 0)),
                "value" to "€ 460", "unit" to "left", "label" to "December",
            )
        )
        p(
            "trip/full", WidgetKind.TRIP, mapOf(
                "from" to mapOf("name" to "Lisbon", "code" to "LIS", "at" to 1_800_000_000L), "to" to mapOf("code" to "HND", "at" to 1_800_050_000L),
                "progress" to 0.25, "left" to "9h 40m", "status" to "on time", "statusColor" to "good",
                "facts" to listOf(mapOf("label" to "Gate", "value" to "B22")),
            )
        )
        p(
            "deck/full", WidgetKind.DECK, mapOf(
                "items" to listOf(
                    mapOf(
                        "title" to "Capital of Portugal?", "text" to "geography", "back" to "Lisbon", "icon" to "star", "color" to "info",
                        "button" to mapOf("icon" to "check", "tap" to mapOf("args" to "known 1", "label" to "I knew it")),
                    ),
                    mapOf("title" to "Second"),
                ),
            )
        )
        p(
            "shader/full", WidgetKind.SHADER, mapOf(
                "shader" to "shells", "alt" to "Iron's shells", "params" to mapOf("count" to 4), "data" to mapOf("electrons" to listOf(2, 8.5)),
                "value" to "Fe", "label" to "Iron", "caption" to "number 26", "moves" to false,
                "sliders" to listOf(
                    mapOf("param" to "amp", "label" to "ω", "min" to 0.25, "max" to 1, "step" to 0.25, "value" to 0.5, "unit" to "m", "color" to "info"),
                    mapOf("param" to "count", "label" to "Shells", "min" to 1, "max" to 7),
                ),
            )
        )
        p("web/full", WidgetKind.WEB, mapOf("file" to "lesson.html", "data" to listOf(1, 2), "alt" to "A question"))
        p(
            "contents/full", WidgetKind.CONTENTS, mapOf(
                "sections" to listOf(
                    mapOf("title" to "A", "detail" to "2 lessons", "open" to true, "items" to listOf(mapOf("title" to "a", "detail" to "b", "done" to true, "now" to true), mapOf("title" to "c", "done" to 0))),
                    mapOf("title" to "B", "items" to listOf(mapOf("title" to "d", "done" to 0.25, "tap" to mapOf("args" to "go")))),
                ),
            )
        )

        // Media is never stored.
        h(
            "media/never", WidgetSpec.Media(
                fullBase, title = "Song", artist = "Singer", app = "Player", playing = true,
                position = 1_000, positionAt = 2_000, speed = 1f, duration = 180_000,
            )
        )
    }

    /** [v] as JSON, maps with their keys in the order they have. Values are written as [Json] writes them. */
    private fun ordered(v: Any?): String = when (v) {
        is Map<*, *> -> v.entries.joinToString(",", "{", "}") { (k, x) -> JSONObject.quote(k.toString()) + ":" + ordered(x) }
        is List<*> -> v.joinToString(",", "[", "]") { ordered(it) }
        else -> Json.stringify(v)
    }

    /** What [spec] is stored as: "" when it is never stored. */
    private fun written(spec: WidgetSpec): String {
        val text = WidgetJson.encode(spec)
        if (text.isEmpty()) return ""
        val json = ordered(WidgetJson.toMap(spec))
        // The order aside, it is the text the JVM's JSON writes.
        assertEquals(Json.parse(text), Json.parse(json))
        return json
    }

    // ---- what is read -------------------------------------------------------------------------

    /** A stored text of [kind] with [body], written with ' for ". */
    private fun s(kind: String, body: String = ""): String =
        ("{'v':1,'kind':'$kind'" + (if (body.isEmpty()) "" else ",$body") + "}").replace('\'', '"')

    private val marked = bold("b")
    private val long = "x".repeat(WidgetJson.MAX_TEXT)

    /** Stored texts, by name: older or odd values, and ones that are refused. */
    private val stored: List<Pair<String, String>> = buildList {
        fun r(name: String, text: String) = add(name to text)

        // Not a description at all.
        listOf("", " ", "null", "true", "12", "\"text\"", "[]", "{}", "{", "not json", "{\"v\":1}").forEachIndexed { i, t -> r("rubbish/$i", t) }
        r("rubbish/no-v", "{\"kind\":\"stat\",\"value\":\"1\"}")
        r("rubbish/v-text", s("stat", "'value':'1'").replace("\"v\":1", "\"v\":\"1\""))
        r("rubbish/v-2", s("stat", "'value':'1'").replace("\"v\":1", "\"v\":2"))
        r("rubbish/v-1.0", s("stat", "'value':'1'").replace("\"v\":1", "\"v\":1.0"))
        r("rubbish/v-true", s("stat", "'value':'1'").replace("\"v\":1", "\"v\":true"))
        r("rubbish/kind-upper", s("STAT", "'value':'1'"))
        r("rubbish/kind-spaced", s(" stat", "'value':'1'"))
        r("rubbish/kind-media", s("media", "'app':'Player'"))
        r("rubbish/kind-unknown", s("hologram", "'value':'1'"))
        r("rubbish/trailing", s("stat", "'value':'1'") + " {")
        r("rubbish/extra-keys", s("text", "'text':'Hi','later':{'a':[1,2]},'kind2':1"))
        r("rubbish/nulls", s("stat", "'value':'7','label':null,'more':null,'moving':null,'tap':null,'shape':null"))

        // The fields every kind has.
        r("base/title-empty", s("text", "'text':'t','title':''"))
        r("base/title-number", s("text", "'text':'t','title':1"))
        r("base/title-marker", s("text", "'text':'t','title':'$marked'"))
        r("base/title-longest", s("text", "'text':'t','title':'$long'"))
        r("base/title-too-long", s("text", "'text':'t','title':'${long}x'"))
        r("base/title-spaced", s("text", "'text':'t','title':'  a  b  '"))
        r("base/icon-word", s("text", "'text':'t','icon':'sunn'"))
        r("base/icon-long", s("text", "'text':'t','icon':'ABCDEFGH'"))
        r("base/icon-name", s("text", "'text':'t','icon':'sun'"))
        r("base/color-spaced", s("text", "'text':'t','color':' accent'"))
        r("base/color-upper", s("text", "'text':'t','color':'ACCENT'"))
        r("base/color-number", s("text", "'text':'t','color':1"))
        r("base/shape", s("text", "'text':'t','shape':'clover4'"))
        r("base/shape-upper", s("text", "'text':'t','shape':'SUN'"))
        r("base/shape-spaced", s("text", "'text':'t','shape':' sun'"))
        r("base/shape-unknown", s("text", "'text':'t','shape':'square'"))
        r("base/shape-number", s("text", "'text':'t','shape':1"))
        r("base/stale-0", s("text", "'text':'t','staleAfter':0"))
        r("base/stale-negative", s("text", "'text':'t','staleAfter':-5"))
        r("base/stale-fraction", s("text", "'text':'t','staleAfter':100.7"))
        r("base/stale-float-rounds", s("text", "'text':'t','staleAfter':100.99999999"))
        r("base/stale-huge", s("text", "'text':'t','staleAfter':1e10"))
        r("base/stale-past-float", s("text", "'text':'t','staleAfter':1e39"))
        r("base/stale-text", s("text", "'text':'t','staleAfter':'60'"))
        r("base/refresh-0", s("text", "'text':'t','refresh':0"))
        r("base/refresh-fraction", s("text", "'text':'t','refresh':59.5"))
        r("base/refresh-huge", s("text", "'text':'t','refresh':86400"))
        r("base/refresh-bool", s("text", "'text':'t','refresh':false"))
        r("base/note-marker", s("text", "'text':'t','note':'$marked'"))
        r("base/footer-lower", s("text", "'text':'t','footer':'city sensors'"))
        r("base/footer-empty", s("text", "'text':'t','footer':''"))
        r("base/footer-number", s("text", "'text':'t','footer':2"))
        r("base/badge", s("stat", "'value':'1','badge':'3'"))
        r("base/badge-long", s("stat", "'value':'1','badge':'a long badge'"))
        r("base/badge-number", s("stat", "'value':'1','badge':3"))
        r("base/badge-on-buttons", s("buttons", "'items':[{'label':'a','tap':{'args':''}}],'badge':'3'"))
        r("base/badge-on-buttons-number", s("buttons", "'items':[{'label':'a','tap':{'args':''}}],'badge':3"))
        r("base/badge-on-toggles", s("toggles", "'items':[{'label':'a','on':true,'tap':{'args':''}}],'badge':'3'"))
        r("base/badge-on-toggles-marker", s("toggles", "'items':[{'label':'a','on':true,'tap':{'args':''}}],'badge':'$marked'"))
        r("base/tap-url-page", s("text", "'text':'t','tap':{'url':'https://e.example','page':'log'}"))
        r("base/tap-long-args", s("text", "'text':'t','tap':{'args':'${"a".repeat(300)}'}"))
        r("base/tap-http", s("text", "'text':'t','tap':{'url':'http://e.example'}"))
        r("base/tap-upper", s("text", "'text':'t','tap':{'url':'HTTPS://E.example'}"))
        r("base/tap-spaced-url", s("text", "'text':'t','tap':{'url':' https://e.example'}"))
        r("base/tap-page-upper", s("text", "'text':'t','tap':{'args':'a','page':'LOG'}"))
        r("base/tap-page-home", s("text", "'text':'t','tap':{'args':'a','page':'home'}"))
        r("base/tap-label-marker", s("text", "'text':'t','tap':{'args':'a','label':'$marked'}"))
        r("base/tap-label-long", s("text", "'text':'t','tap':{'args':'a','label':'${"l".repeat(100)}'}"))
        r("base/tap-args-marker", s("text", "'text':'t','tap':{'args':'$marked'}"))
        r("base/tap-both", s("text", "'text':'t','tap':{'args':'a','url':'https://e.example'}"))
        r("base/tap-none", s("text", "'text':'t','tap':{'label':'x'}"))
        r("base/tap-list", s("text", "'text':'t','tap':['a']"))
        r("base/tap-text", s("text", "'text':'t','tap':'a'"))
        r("base/tap-javascript", s("text", "'text':'t','tap':{'url':'javascript:alert(1)'}"))
        r("base/tap-url-longest", s("text", "'text':'t','tap':{'url':'https://e.example/${"x".repeat(WidgetJson.MAX_LINK - 18)}'}"))
        r("base/tap-url-too-long", s("text", "'text':'t','tap':{'url':'https://e.example/${"x".repeat(WidgetJson.MAX_LINK - 17)}'}"))
        r("base/tap-extra", s("text", "'text':'t','tap':{'args':'a','command':'torch'}"))

        // Stat.
        r("stat/value-empty", s("stat", "'value':''"))
        r("stat/value-number", s("stat", "'value':1"))
        r("stat/value-missing", s("stat", "'label':'a'"))
        r("stat/value-marker", s("stat", "'value':'$marked'"))
        r("stat/label-styled", s("stat", "'value':'1','label':'sunny ${bold("day")}'"))
        r("stat/label-link", s("stat", "'value':'1','label':'$link'"))
        r("stat/label-empty", s("stat", "'value':'1','label':''"))
        r("stat/trend-upper", s("stat", "'value':'1','trend':'UP'"))
        r("stat/trend-flat", s("stat", "'value':'1','trend':'flat'"))
        r("stat/more-many", s("stat", "'value':'1','more':[{'value':'1'},{'value':'2'},{'value':'3','label':'x','later':1},{'value':4}]"))
        r("stat/more-number", s("stat", "'value':'1','more':[{'value':4}]"))
        r("stat/more-map", s("stat", "'value':'1','more':{}"))
        r("stat/progress-over", s("stat", "'value':'1','progress':1.5"))
        r("stat/progress-target", s("stat", "'value':'1','progress':1.5,'target':'8,000'"))
        r("stat/progress-past-target", s("stat", "'value':'1','progress':2.5,'target':'8,000'"))
        r("stat/progress-empty-target", s("stat", "'value':'1','progress':1.5,'target':''"))
        r("stat/progress-null-target", s("stat", "'value':'1','progress':1.5,'target':null"))
        r("stat/target-number", s("stat", "'value':'1','progress':1.5,'target':5"))
        r("stat/progress-negative", s("stat", "'value':'1','progress':-0.5"))
        r("stat/progress-minus-zero", s("stat", "'value':'1','progress':-0.0"))
        r("stat/progress-past-float", s("stat", "'value':'1','progress':1e39"))
        r("stat/progress-fine", s("stat", "'value':'1','progress':0.123456789"))
        r("stat/moving-number", s("stat", "'value':'1','moving':1"))
        r("stat/points-many", s("stat", "'value':'1','points':[${(1..70).joinToString(",")}]"))
        r("stat/points-null", s("stat", "'value':'1','points':[1,null]"))
        r("stat/points-past-float", s("stat", "'value':'1','points':[1e39]"))
        r("stat/points-text", s("stat", "'value':'1','points':['1']"))
        r("stat/points-map", s("stat", "'value':'1','points':{}"))
        r("stat/points-fine", s("stat", "'value':'1','points':[0.1,1e-50,-0.0,3.4e38]"))
        r("stat/scene", s("stat", "'value':'1','scene':'pond'"))
        r("stat/scene-upper", s("stat", "'value':'1','scene':'Pond'"))
        r("stat/scene-unknown", s("stat", "'value':'1','scene':'nosuch'"))
        r("stat/scene-number", s("stat", "'value':'1','scene':1"))

        // Text.
        r("text/link", s("text", "'text':'$link'"))
        r("text/empty", s("text", "'text':''"))
        r("text/number", s("text", "'text':1"))
        r("text/longest-styled", s("text", "'text':'${bold("x".repeat(WidgetJson.MAX_TEXT - 2))}'"))
        r("text/too-long-styled", s("text", "'text':'${bold(long)}'"))
        r("text/caption-lower", s("text", "'text':'t','caption':'today'"))
        r("text/caption-empty", s("text", "'text':'t','caption':''"))
        r("text/lines", s("text", "'text':'a\\r\\nb\\n\\n c '"))

        // List.
        r("list/items-map", s("list", "'items':{}"))
        r("list/items-missing", s("list", "'empty':'x'"))
        r("list/items-many", s("list", "'items':[${(1..15).joinToString(",") { "{'title':'R$it'}" }}]"))
        r("list/items-bad-past-the-cut", s("list", "'items':[${(1..12).joinToString(",") { "{'title':'R$it'}" }},{'title':1}]"))
        r("list/title-styled", s("list", "'items':[{'title':'${bold("a")}','detail':'by ${good("pg")}','trailing':'${good("2")}'}]"))
        r("list/detail-lower", s("list", "'items':[{'title':'a','detail':'by pg'}]"))
        r("list/title-empty", s("list", "'items':[{'title':''}]"))
        r("list/row-icon-word", s("list", "'items':[{'title':'a','icon':'sunn'}]"))
        r("list/row-color-spaced", s("list", "'items':[{'title':'a','color':' good'}]"))
        r("list/done-text", s("list", "'items':[{'title':'a','done':'yes'}]"))
        r("list/done-false", s("list", "'items':[{'title':'a','done':false},{'title':'b','done':null}]"))
        r("list/range-upside-down", s("list", "'items':[{'title':'a','range':{'low':5,'high':1}}]"))
        r("list/range-value-outside", s("list", "'items':[{'title':'a','range':{'low':1,'high':5,'value':9}},{'title':'b','range':{'low':1,'high':5,'value':-9}}]"))
        r("list/range-no-high", s("list", "'items':[{'title':'a','range':{'low':1}}]"))
        r("list/range-list", s("list", "'items':[{'title':'a','range':[1,2]}]"))
        r("list/range-equal", s("list", "'items':[{'title':'a','range':{'low':2,'high':2,'value':2,'later':1}}]"))
        r("list/image-http", s("list", "'items':[{'title':'a','image':'http://e.example/a.png'}]"))
        r("list/image-spaced", s("list", "'items':[{'title':'a','image':' https://e.example/a.png'}]"))
        r("list/image-marker", s("list", "'items':[{'title':'a','image':'https://e.example/$marked.png'}]"))
        r("list/image-upper", s("list", "'items':[{'title':'a','image':'HTTPS://e.example/a.png'}]"))
        r("list/lead-number", s("list", "'items':[],'lead':{'value':1}"))
        r("list/lead-lower", s("list", "'items':[],'lead':{'value':'42','unit':'min','label':'next'}"))
        r("list/lead-list", s("list", "'items':[],'lead':['42']"))
        r("list/lead-empty", s("list", "'items':[],'lead':{'value':''}"))
        r("list/avatars-text", s("list", "'items':[],'avatars':'true'"))
        r("list/empty-empty", s("list", "'items':[],'empty':''"))
        r("list/app-not-a-package", s("list", "'items':[{'title':'a','app':'youtube'}]"))
        r("list/app-number", s("list", "'items':[{'title':'a','app':5}]"))
        r("list/app-empty", s("list", "'items':[{'title':'a','app':''}]"))

        // Progress.
        r("progress/value-only", s("progress", "'value':3"))
        r("progress/no-value-stages", s("progress", "'stages':['A','B'],'stage':1"))
        r("progress/no-value-items", s("progress", "'items':[{'value':1}]"))
        r("progress/value-over", s("progress", "'value':150,'max':100"))
        r("progress/value-under", s("progress", "'value':-5"))
        r("progress/max-0", s("progress", "'value':1,'max':0"))
        r("progress/max-negative", s("progress", "'value':1,'max':-1"))
        r("progress/max-tiny", s("progress", "'value':1,'max':1e-50"))
        r("progress/min-without-gauge", s("progress", "'value':6,'min':5,'max':10"))
        r("progress/min-at-max", s("progress", "'value':6,'min':10,'max':10"))
        r("progress/min-above-max", s("progress", "'value':6,'min':11,'max':10"))
        r("progress/min-zero", s("progress", "'value':6,'min':0"))
        r("progress/min-text", s("progress", "'value':6,'min':'1'"))
        r("progress/unit-without-gauge", s("progress", "'value':6,'unit':'C'"))
        r("progress/zones-without-gauge", s("progress", "'value':6,'max':10,'zones':[{'from':9,'color':'bad'},{'from':2,'color':'good'},{'from':50,'color':'warn'}]"))
        r("progress/zones-many", s("progress", "'value':6,'style':'gauge','zones':[${(1..7).joinToString(",") { "{'from':$it,'color':'good'}" }}]"))
        r("progress/zone-no-color", s("progress", "'value':6,'style':'gauge','zones':[{'from':1}]"))
        r("progress/zone-no-from", s("progress", "'value':6,'style':'gauge','zones':[{'color':'good'}]"))
        r("progress/zones-map", s("progress", "'value':6,'zones':{}"))
        r("progress/rings-no-items", s("progress", "'value':6,'style':'rings'"))
        r("progress/ring-items", s("progress", "'value':6,'style':'ring','items':[{'value':1}]"))
        r("progress/gauge-items", s("progress", "'value':6,'style':'gauge','items':[{'value':1}]"))
        r("progress/bar-unit-moving", s("progress", "'value':6,'style':'bar','items':[{'value':1,'unit':'u','moving':true}]"))
        r("progress/bar-max-missing", s("progress", "'value':6,'max':10,'items':[{'value':4},{'value':9,'max':3},{'value':-1}]"))
        r("progress/bar-max-0", s("progress", "'value':6,'items':[{'value':4,'max':0}]"))
        r("progress/bar-label-lower", s("progress", "'value':6,'items':[{'value':4,'label':'water'}]"))
        r("progress/bars-many", s("progress", "'value':6,'items':[${(1..6).joinToString(",") { "{'value':$it}" }}]"))
        r("progress/stages-many", s("progress", "'value':0,'stages':['a','b','c','d','e','f','g','h'],'stage':2"))
        r("progress/stages-one", s("progress", "'value':0,'stages':['A'],'stage':1"))
        r("progress/stages-none", s("progress", "'value':0,'stages':[]"))
        r("progress/stages-none-stage-text", s("progress", "'value':0,'stages':[],'stage':'x'"))
        r("progress/stage-without-stages", s("progress", "'value':0,'stage':2"))
        r("progress/stages-marker", s("progress", "'value':0,'stages':['A','$marked'],'stage':1"))
        r("progress/stages-numbers", s("progress", "'value':0,'stages':[1,2],'stage':1"))
        r("progress/stages-text", s("progress", "'value':0,'stages':'A','stage':1"))
        r("progress/stage-fraction", s("progress", "'value':0,'stages':['A','B','C'],'stage':1.5"))
        r("progress/stage-half", s("progress", "'value':0,'stages':['A','B','C'],'stage':0.5"))
        r("progress/stage-fraction-top", s("progress", "'value':0,'stages':['A','B','C'],'stage':3.7"))
        r("progress/stage-past", s("progress", "'value':0,'stages':['A','B','C'],'stage':4"))
        r("progress/stage-missing", s("progress", "'value':0,'stages':['A','B','C']"))
        r("progress/stages-with-items-and-style", s("progress", "'value':0,'stages':['A','B'],'stage':1,'style':'ring','items':[{'value':1}]"))
        r("progress/details-many", s("progress", "'value':0,'stages':['a','b'],'stage':1,'details':['mon','tue','wed']"))
        r("progress/details-without-stages", s("progress", "'value':0,'details':['mon']"))
        r("progress/details-numbers-without-stages", s("progress", "'value':0,'details':[1]"))
        r("progress/details-text-without-stages", s("progress", "'value':0,'details':'mon'"))
        r("progress/details-numbers", s("progress", "'value':0,'stages':['a','b'],'stage':1,'details':[1]"))
        r("progress/style-upper", s("progress", "'value':0,'style':'Ring'"))

        // Chart.
        r("chart/min-above-max", s("chart", "'points':[1],'min':5,'max':1"))
        r("chart/min-at-max", s("chart", "'points':[1],'min':5,'max':5"))
        r("chart/points-many-marks", s("chart", "'points':[${(1..70).joinToString(",")}],'marks':[{'at':3},{'at':60,'label':'last'}]"))
        r("chart/points-many-mark-past", s("chart", "'points':[${(1..70).joinToString(",")}],'marks':[{'at':65}]"))
        r("chart/mark-fraction", s("chart", "'points':[1,2,3],'marks':[{'at':1.5}]"))
        r("chart/mark-0", s("chart", "'points':[1,2,3],'marks':[{'at':0}]"))
        r("chart/mark-no-points", s("chart", "'points':[],'marks':[{'at':1}]"))
        r("chart/mark-missing", s("chart", "'points':[1],'marks':[{'label':'x'}]"))
        r("chart/marks-many", s("chart", "'points':[1,2,3,4,5],'marks':[{'at':1},{'at':2,'label':'release'},{'at':3},{'at':4},{'at':99}]"))
        r("chart/goal", s("chart", "'points':[1],'goal':{'value':50,'label':'budget'}"))
        r("chart/goal-no-value", s("chart", "'points':[1],'goal':{'label':'x'}"))
        r("chart/goal-list", s("chart", "'points':[1],'goal':[50]"))
        r("chart/zones-line", s("chart", "'points':[1],'zones':[{'from':1,'color':'bad'}]"))
        r("chart/zones-hex", s("chart", "'points':[1],'style':'bars','zones':[{'from':1,'color':'#ff0000'}]"))
        r("chart/zones-falling", s("chart", "'points':[1],'style':'dots','zones':[{'from':3,'color':'bad'},{'from':1,'color':'good'}]"))
        r("chart/last-line", s("chart", "'points':[1],'last':'2026-11-30'"))
        r("chart/last-odd", s("chart", "'points':[1],'style':'dots','last':'30 Nov'"))
        r("chart/series-and-points", s("chart", "'points':[1],'series':[{'points':[1],'label':'a'},{'points':[2],'label':'b'}]"))
        r("chart/series-one", s("chart", "'series':[{'points':[1],'label':'a'}]"))
        r("chart/series-four", s("chart", "'series':[${(1..4).joinToString(",") { "{'points':[$it],'label':'s$it'}" }}]"))
        r("chart/series-dots", s("chart", "'style':'dots','series':[{'points':[1],'label':'a'},{'points':[2],'label':'b'}]"))
        r("chart/series-label-empty", s("chart", "'series':[{'points':[1],'label':''},{'points':[],'label':'b'}],'marks':[{'at':1}]"))
        r("chart/series-label-missing", s("chart", "'series':[{'points':[1]},{'points':[2],'label':'b'}]"))
        r("chart/series-label-number", s("chart", "'series':[{'points':[1],'label':1},{'points':[2],'label':'b'}]"))
        r("chart/series-label-marker", s("chart", "'series':[{'points':[1],'label':'$marked'},{'points':[2],'label':'b'}]"))
        r("chart/series-points-many", s("chart", "'series':[{'points':[${(1..70).joinToString(",")}],'label':'a','color':'info'},{'points':[2],'label':'b'}],'marks':[{'at':60}]"))
        r("chart/series-points-missing", s("chart", "'series':[{'label':'a'},{'points':[2],'label':'b'}]"))
        r("chart/series-color-pink", s("chart", "'series':[{'points':[1],'label':'a','color':'pink'},{'points':[2],'label':'b'}]"))
        r("chart/series-map", s("chart", "'series':{}"))
        r("chart/labels-many", s("chart", "'points':[1],'labels':['mon','','sun']"))
        r("chart/labels-numbers", s("chart", "'points':[1],'labels':[1]"))
        r("chart/style-upper", s("chart", "'points':[1],'style':'Line'"))
        r("chart/style-null", s("chart", "'points':[1],'style':null"))
        r("chart/points-missing", s("chart", "'style':'bars'"))
        r("chart/points-null-item", s("chart", "'points':[1,null]"))
        r("chart/value-number", s("chart", "'points':[1],'value':12"))

        // Countdown.
        r("countdown/from-after-to", s("countdown", "'to':100,'from':200"))
        r("countdown/to-fraction", s("countdown", "'to':1.9"))
        r("countdown/to-negative-fraction", s("countdown", "'to':-1.5,'from':-2.5"))
        r("countdown/to-huge", s("countdown", "'to':1e30"))
        r("countdown/to-past-max", s("countdown", "'to':${WidgetParser.MAX_TIME + 1}"))
        r("countdown/to-max", s("countdown", "'to':${WidgetParser.MAX_TIME},'from':${-WidgetParser.MAX_TIME}"))
        r("countdown/to-text", s("countdown", "'to':'tomorrow'"))
        r("countdown/style-upper", s("countdown", "'to':1,'style':'Days'"))
        r("countdown/lower", s("countdown", "'to':1,'label':'goa trip','reached':'today!'"))

        // Buttons.
        r("buttons/nine", s("buttons", "'items':[${(1..9).joinToString(",") { "{'label':'b$it','tap':{'args':'$it'}}" }}]"))
        r("buttons/eight", s("buttons", "'items':[${(1..8).joinToString(",") { "{'label':'b$it','tap':{'args':'$it'}}" }}]"))
        r("buttons/none", s("buttons", "'items':[]"))
        r("buttons/map", s("buttons", "'items':{}"))
        r("buttons/label-empty", s("buttons", "'items':[{'label':'','tap':{'args':'a'}}]"))
        r("buttons/no-tap", s("buttons", "'items':[{'label':'a'}]"))
        r("buttons/url-page", s("buttons", "'items':[{'label':'a','tap':{'url':'https://e.example','page':'log'},'icon':'sunn','value':'21°'}]"))
        r("buttons/value-number", s("buttons", "'items':[{'label':'a','tap':{'args':'a'},'value':21}]"))

        // Toggles.
        r("toggles/no-stale", s("toggles", "'items':[{'label':'a','on':true,'tap':{'args':'a'}}]"))
        r("toggles/url", s("toggles", "'items':[{'label':'a','on':true,'tap':{'url':'https://e.example'}}]"))
        r("toggles/no-on", s("toggles", "'items':[{'label':'a','tap':{'args':'a'}}]"))
        r("toggles/label-empty", s("toggles", "'items':[{'label':'','on':false,'tap':{'args':'a'}}]"))
        r("toggles/seven", s("toggles", "'items':[${(1..7).joinToString(",") { "{'label':'t$it','on':true,'tap':{'args':'$it'}}" }}]"))

        // Clock.
        r("clock/zone-spaced", s("clock", "'zones':[{'zone':' UTC'}]"))
        r("clock/zone-lower", s("clock", "'zones':[{'zone':'utc'}]"))
        r("clock/zone-marker", s("clock", "'zones':[{'zone':'UTC$marked'}]"))
        r("clock/zones-many", s("clock", "'zones':[{'zone':'UTC'},{'zone':'Asia/Tokyo','label':'tokyo'},{'zone':'+05:45'},{'zone':'Europe/Lisbon'},{'zone':'Not/AZone'}]"))
        r("clock/zones-none", s("clock", "'zones':[]"))
        r("clock/zones-map", s("clock", "'zones':{}"))
        r("clock/zone-unknown", s("clock", "'zones':[{'zone':'Europe/Atlantis'}]"))
        r("clock/seconds-text", s("clock", "'zones':[{'zone':'UTC'}],'seconds':'true'"))

        // Agenda.
        r("agenda/ends-before-starts", s("agenda", "'events':[{'title':'a','starts':100,'ends':50}]"))
        r("agenda/starts-fraction", s("agenda", "'events':[{'title':'a','starts':1.5,'ends':-1.5}]"))
        r("agenda/days", s("agenda", "'events':[],'days':2.9"))
        r("agenda/days-0", s("agenda", "'events':[],'days':0"))
        r("agenda/days-huge", s("agenda", "'events':[],'days':99"))
        r("agenda/days-text", s("agenda", "'events':[],'days':'3'"))
        r("agenda/events-many", s("agenda", "'events':[${(1..25).joinToString(",") { "{'title':'E$it','starts':$it}" }}]"))
        r("agenda/event-extra", s("agenda", "'events':[{'title':'a','starts':1,'id':7,'later':true,'allDay':true,'where':''}]"))
        r("agenda/events-map", s("agenda", "'events':{}"))
        r("agenda/events-missing", s("agenda", "'days':3"))
        r("agenda/empty-lower", s("agenda", "'events':[],'empty':'nothing planned'"))
        r("agenda/starts-ms", s("agenda", "'events':[{'title':'a','starts':1800000000000}]"))

        // Image.
        r("image/alt-blank", s("image", "'image':'https://e.example/a.png','alt':'   '"))
        r("image/alt-empty", s("image", "'image':'https://e.example/a.png','alt':''"))
        r("image/alt-missing", s("image", "'image':'https://e.example/a.png'"))
        r("image/alt-spaced", s("image", "'image':'https://e.example/a.png','alt':' a '"))
        r("image/upper", s("image", "'image':'HTTPS://e.example/a.png','alt':'a','caption':'monday ${bold("x")}','fit':'fit'"))
        r("image/http", s("image", "'image':'http://e.example/a.png','alt':'a'"))
        r("image/fit-upper", s("image", "'image':'https://e.example/a.png','alt':'a','fit':'Fit'"))
        r("image/longest", s("image", "'image':'https://e.example/${"x".repeat(WidgetJson.MAX_LINK - 18)}','alt':'a'"))
        r("image/too-long", s("image", "'image':'https://e.example/${"x".repeat(WidgetJson.MAX_LINK - 17)}','alt':'a'"))

        // Versus.
        val two = "{'name':'A'},{'name':'B'}"
        r("versus/three-sides", s("versus", "'sides':[$two,{'name':'C'}],'score':'1'"))
        r("versus/one-side", s("versus", "'sides':[{'name':'A'}],'score':'1'"))
        r("versus/sides-map", s("versus", "'sides':{},'score':'1'"))
        r("versus/name-empty", s("versus", "'sides':[{'name':''},{'name':'B'}],'score':'1'"))
        r("versus/name-missing", s("versus", "'sides':[{'mark':'A'},{'name':'B'}],'score':'1'"))
        r("versus/mark-long", s("versus", "'sides':[{'name':'A','mark':'ABCDE'},{'name':'B','mark':''}],'score':'1'"))
        r("versus/value-negative", s("versus", "'sides':[{'name':'A','value':-3},{'name':'B','value':-0.0}],'score':'1'"))
        r("versus/clock-odd", s("versus", "'sides':[{'name':'A','clock':-5},{'name':'B','clock':400000}]"))
        r("versus/clock-fraction", s("versus", "'sides':[{'name':'A','clock':1.9},{'name':'B','clock':-1.5}]"))
        r("versus/clock-huge", s("versus", "'sides':[{'name':'A','clock':1e13},{'name':'B','clock':1}]"))
        r("versus/clock-text", s("versus", "'sides':[{'name':'A','clock':'1:00'},{'name':'B','clock':1}]"))
        r("versus/lines-many", s("versus", "'sides':[{'name':'A','lines':['moss','',' ','kahn','ruiz']},{'name':'B'}],'score':'1'"))
        r("versus/lines-numbers", s("versus", "'sides':[{'name':'A','lines':[1]},{'name':'B'}],'score':'1'"))
        r("versus/lines-marker", s("versus", "'sides':[{'name':'A','lines':['$marked']},{'name':'B'}],'score':'1'"))
        r("versus/detail-lower", s("versus", "'sides':[{'name':'A','detail':'3rd'},{'name':'B'}],'score':'1'"))
        r("versus/turn-fraction", s("versus", "'sides':[$two],'score':'1','turn':1.5"))
        r("versus/turn-fraction-top", s("versus", "'sides':[$two],'score':'1','turn':2.9"))
        r("versus/turn-3", s("versus", "'sides':[$two],'score':'1','turn':3"))
        r("versus/turn-0", s("versus", "'sides':[$two],'score':'1','turn':0"))
        r("versus/turn-text", s("versus", "'sides':[$two],'score':'1','turn':'1'"))
        r("versus/score-empty", s("versus", "'sides':[$two],'score':''"))
        r("versus/score-missing", s("versus", "'sides':[$two]"))
        r("versus/score-missing-one-own", s("versus", "'sides':[{'name':'A','score':'3'},{'name':'B'}]"))
        r("versus/score-missing-all-own", s("versus", "'sides':[{'name':'A','score':'3'},{'name':'B','clock':60}]"))
        r("versus/score-number", s("versus", "'sides':[$two],'score':1"))
        r("versus/caption-styled", s("versus", "'sides':[$two],'score':'1','caption':'17. ${bold("b3")}','badge':'LIVE'"))
        r("versus/badge-marker", s("versus", "'sides':[$two],'score':'1','badge':'$marked'"))
        r("versus/moving-number", s("versus", "'sides':[$two],'score':'1','moving':1"))

        // Sky.
        r("sky/phases-without-phase", s("sky", "'rises':100,'sets':200,'phases':[{'phase':0.5,'at':300}]"))
        r("sky/phase-over", s("sky", "'rises':100,'sets':200,'phase':1.5,'waxing':true"))
        r("sky/phase-under", s("sky", "'rises':100,'sets':200,'phase':-1"))
        r("sky/sets-before-rises", s("sky", "'rises':200,'sets':100"))
        r("sky/sets-at-rises", s("sky", "'rises':200,'sets':200"))
        r("sky/sun-day", s("sky", "'rises':0,'sets':86400"))
        r("sky/sun-day-less", s("sky", "'rises':0,'sets':86399"))
        r("sky/moon-day", s("sky", "'rises':0,'sets':87000,'phase':0.5"))
        r("sky/moon-day-past", s("sky", "'rises':0,'sets':89428,'phase':0.5"))
        r("sky/phases-many", s("sky", "'rises':0,'sets':10,'phase':0.5,'phases':[${(1..6).joinToString(",") { "{'phase':0.$it,'at':$it}" }}]"))
        r("sky/phases-odd", s("sky", "'rises':0,'sets':10,'phase':0.5,'phases':[{'phase':2,'at':1.9},{'phase':-1,'waxing':true,'at':-1.5}]"))
        r("sky/phase-at-missing", s("sky", "'rises':0,'sets':10,'phase':0.5,'phases':[{'phase':0.5}]"))
        r("sky/phase-waxing-text", s("sky", "'rises':0,'sets':10,'phase':0.5,'phases':[{'phase':0.5,'at':1,'waxing':'yes'}]"))
        r("sky/fractions", s("sky", "'rises':1.9,'sets':-1.5"))
        r("sky/fractions-ok", s("sky", "'rises':-1.5,'sets':1.9"))
        r("sky/rises-missing", s("sky", "'sets':10"))

        // The kinds and fields of 1.12.0.
        r("countdown/since-and-to", s("countdown", "'since':1,'to':2"))
        r("countdown/since-text", s("countdown", "'since':'today'"))
        r("tiles/none", s("tiles", "'items':[]"))
        r("tiles/missing", s("tiles", ""))
        r("tiles/no-value", s("tiles", "'items':[{'label':'a'}]"))
        r("tiles/trend-odd", s("tiles", "'items':[{'label':'a','value':'1','trend':'Up'}]"))
        r("tiles/value-number", s("tiles", "'items':[{'label':'a','value':1}]"))
        r("tiles/nine", s("tiles", "'items':[{'label':'A','value':'1'},{'label':'A','value':'1'},{'label':'A','value':'1'},{'label':'A','value':'1'},{'label':'A','value':'1'},{'label':'A','value':'1'},{'label':'A','value':'1'},{'label':'A','value':'1'},{'label':'A','value':'1'}]"))
        r("columns/none", s("columns", "'items':[]"))
        r("columns/missing", s("columns", ""))
        r("columns/no-top", s("columns", "'items':[{'value':'1'}]"))
        r("columns/level-text", s("columns", "'items':[{'top':'a','level':'1'}]"))
        r("columns/level-over", s("columns", "'items':[{'top':'a','level':2}]"))
        r("table/no-rows", s("table", "'rows':[]"))
        r("table/rows-missing", s("table", "'header':true"))
        r("table/row-text", s("table", "'rows':['a']"))
        r("table/mark-0", s("table", "'rows':[['a']],'mark':0"))
        r("table/mark-past", s("table", "'rows':[['a']],'mark':2,'strong':2"))
        r("code/no-value", s("code", "'label':'a'"))
        r("code/value-empty", s("code", "'value':''"))
        r("code/ean-wrong", s("code", "'value':'5901234123450','format':'ean13'"))
        r("code/format-odd", s("code", "'value':'a','format':'aztec'"))
        r("code/no-format", s("code", "'value':'a'"))
        r("terminal/none", s("terminal", "'lines':[]"))
        r("terminal/missing", s("terminal", "'running':true"))
        r("terminal/number", s("terminal", "'lines':[1]"))
        r("terminal/map", s("terminal", "'lines':{}"))
        r("terminal/blanks", s("terminal", "'lines':['  a ','']"))
        r("choice/one", s("choice", "'items':[{'label':'A','tap':{'args':'a'}}]"))
        r("choice/none", s("choice", "'items':[]"))
        r("choice/selected-3", s("choice", "'items':[{'label':'A','tap':{'args':'a'}},{'label':'B','tap':{'args':'b'}}],'selected':3"))
        r("choice/selected-0", s("choice", "'items':[{'label':'A','tap':{'args':'a'}},{'label':'B','tap':{'args':'b'}}],'selected':0"))
        r("choice/url", s("choice", "'items':[{'label':'A','tap':{'url':'https://e.example'}},{'label':'B','tap':{'args':'b'}}]"))
        r("counter/missing", s("counter", "'step':1"))
        r("counter/value-text", s("counter", "'value':'1'"))
        r("counter/step-0", s("counter", "'value':1,'step':0"))
        r("counter/min-over-max", s("counter", "'value':1,'min':3,'max':2"))
        r("counter/value-over", s("counter", "'value':9,'max':5"))
        r("share/none", s("share", "'items':[]"))
        r("share/missing", s("share", "'value':'1'"))
        r("share/negative", s("share", "'items':[{'label':'A','value':-1}]"))
        r("share/value-missing", s("share", "'items':[{'label':'A'}]"))
        r("share/zero", s("share", "'items':[{'label':'A','value':0}]"))
        r("trip/no-from", s("trip", "'to':{'name':'B'}"))
        r("trip/no-name", s("trip", "'from':{'at':1},'to':{'name':'B'}"))
        r("trip/backwards", s("trip", "'from':{'name':'A','at':2},'to':{'name':'B','at':1}"))
        r("trip/color-odd", s("trip", "'from':{'name':'A'},'to':{'name':'B'},'statusColor':'pink'"))
        r("trip/least", s("trip", "'from':{'name':'A'},'to':{'code':'B'}"))
        r("deck/none", s("deck", "'items':[]"))
        r("deck/missing", s("deck", ""))
        r("deck/no-title", s("deck", "'items':[{'text':'a'}]"))
        r("deck/button-no-tap", s("deck", "'items':[{'title':'a','button':{'icon':'add'}}]"))
        r("deck/link", s("deck", "'items':[{'title':'a','button':{'icon':'add','tap':{'url':'https://e.example','label':'Open'}}}]"))
        r("web/file", s("web", "'file':'lesson.html','alt':'A question'"))
        r("web/html", s("web", "'html':'Why?','data':'[1]','alt':'A question'"))
        r("web/both", s("web", "'file':'lesson.html','html':'Why?','alt':'A question'"))
        r("web/no-alt", s("web", "'file':'lesson.html'"))
        r("web/file-odd", s("web", "'file':'../lesson.html','alt':'A question'"))
        r("web/data-odd", s("web", "'file':'lesson.html','data':[1],'alt':'A question'"))
        r("contents/least", s("contents", "'sections':[{'title':'A','items':[{'title':'a'}]}]"))
        r("contents/missing", s("contents", ""))
        r("contents/no-items", s("contents", "'sections':[{'title':'A','items':[]}]"))
        r("contents/two-now", s("contents", "'sections':[{'title':'A','items':[{'title':'a','now':true},{'title':'b','now':true}]}]"))
        r("contents/done-odd", s("contents", "'sections':[{'title':'A','items':[{'title':'a','done':'half'}]}]"))
        r("contents/done-over", s("contents", "'sections':[{'title':'A','items':[{'title':'a','done':7}]}]"))
        r("shader/least", s("shader", "'shader':'pond','alt':'A pond'"))
        r("shader/no-alt", s("shader", "'shader':'pond'"))
        r("shader/name-odd", s("shader", "'shader':'../pond','alt':'A pond'"))
        r("shader/data-odd", s("shader", "'shader':'pond','alt':'A pond','data':{'a b':[1]}"))
        r("shader/slider-backwards", s("shader", "'shader':'pond','alt':'A pond','sliders':[{'param':'a','label':'A','min':2,'max':1}]"))
    }

    // ---- the fixtures -------------------------------------------------------------------------

    /** [s] on one line: a backslash, a line break, a tab and the other control characters escaped. */
    private fun escaped(s: String): String = buildString {
        for (c in s) when {
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
    }

    /**
     * What [text] reads back as. The fields that came after 0.5.30 (a tap's form and danger, a card's
     * button, the menus, a chart's and a series' `texts`, a chart's `empty`, a row's app and its mark tap, a countdown's `up`, a table's marks) are left out where they hold nothing, as 0.5.30 had none: the recorded lines stay as they were.
     */
    private fun read(text: String): String = escaped(
        (WidgetJson.decode(text, page = "\"kind\":\"web\"" in text || "\"kind\":\"contents\"" in text)?.toString() ?: "null")
            // What an entry of Kolahal's Agenda card is (never stored either) comes after an event's menu.
            .replace(", plan=null)", ")")
            // A chart's last bar stands out, unless it says not to (1.17.0).
            .replace(", highlight=true)", ")")
            // A row's mark tap (Kolahal's own cards only, never stored) comes after its app, and its app after
            // its menu: the menu is left out next.
            .replace(", markTap=null)", ")")
            .replace(", app=null)", ")")
            // An empty list's line under its words (1.11.0) is left out when it has none.
            .replace(", emptyDetail=null)", ")")
            .replace(", toPage=false)", ")")
            .replace(", form=null, danger=false)", ")")
            .replace(", button=null, menu=[])", ")")
            .replace(", menu=[])", ")")
            .replace(Regex(", last=([^,)]*), texts=\\[\\], empty=null\\)"), ", last=\$1)")
            .replace(", texts=[])", ")")
            .replace(", zones=[], last=null)", ")")
            // A countdown that counts up, and a table's marks (1.12.0).
            .replace(", up=false)", ")")
            .replace(", mark=null, strong=null)", ")")
    )

    /** The lines of the fixture [name], split at tabs; none when it isn't there. */
    private fun fixture(name: String): List<List<String>> {
        val stream = javaClass.getResourceAsStream("/widgets/stored-form/$name") ?: return emptyList()
        return stream.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.split('\t') }
    }

    /** Fails for [missing] lines, and writes them to build/stored-form/[name], to be added to the fixture. */
    private fun missing(name: String, missing: List<String>) {
        if (missing.isEmpty()) return
        val out = File("build/stored-form/$name")
        out.parentFile.mkdirs()
        out.writeText(missing.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
        fail("$name: ${missing.size} cases are not recorded; their lines are in ${out.absolutePath}")
    }

    @Test
    fun everyKindIsCovered() {
        for (kind in WidgetKind.entries) {
            assertTrue("written: ${kind.id}", specs.any { it.second.let(WidgetJson::kindOf) == kind })
        }
        for (kind in WidgetKind.forScripts) {
            assertTrue("read: ${kind.id}", stored.count { it.first.startsWith("${kind.id}/") } >= 5)
        }
        for (names in listOf(specs.map { it.first }, stored.map { it.first })) {
            assertEquals("names are unique", names.size, names.toSet().size)
        }
    }

    /** Each spec is written as 0.5.30 wrote it, key for key. */
    @Test
    fun theWrittenFormIsAsRecorded() {
        val recorded = fixture("written.txt").associate { it[0] to it.getOrElse(1) { "" } }
        val absent = ArrayList<String>()
        for ((name, spec) in specs) {
            val json = written(spec)
            assertTrue(name, '\t' !in json && '\n' !in json)
            val was = recorded[name]
            if (was == null) absent += "$name\t$json" else assertEquals(name, was, json)
        }
        assertEquals("recorded cases that are gone", emptySet<String>(), recorded.keys - specs.map { it.first }.toSet())
        missing("written.txt", absent)
    }

    /** Each stored text reads back as it did in 0.5.30, or is refused as it was. */
    @Test
    fun theStoredFormReadsAsRecorded() {
        val recorded = fixture("read.txt")
        val byName = recorded.associateBy { it[0] }
        // Every recorded text, also one only the fixture has.
        for (line in recorded) assertEquals(line[0], line[2], read(line[1]))
        val cases = specs.map { (name, spec) -> "written/$name" to written(spec) } + stored
        val absent = ArrayList<String>()
        for ((name, text) in cases) {
            assertTrue(name, '\t' !in text && '\n' !in text && '\r' !in text)
            val was = byName[name]
            if (was == null) absent += "$name\t$text\t${read(text)}" else assertEquals("$name: the stored text", was[1], text)
        }
        missing("read.txt", absent)
    }
}
