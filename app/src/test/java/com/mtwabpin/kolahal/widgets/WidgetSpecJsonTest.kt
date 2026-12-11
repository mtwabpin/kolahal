// LAST_UPDATED: [2026-12-12 Sat 01:51]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stored form of a widget's description ([WidgetJson]). What `widget.show` checked comes back
 * the same, and anything else comes back as nothing: the main process never trusts stored JSON.
 */
class WidgetSpecJsonTest {
    private val fullBase = WidgetBase(
        title = "Weather",
        icon = "☀",
        color = StyledText.ColorRole.WARN,
        tap = WidgetTap(args = "full report", label = "Open the report", toLog = true),
        staleAfter = 7200,
        refresh = 60,
    )
    private val bare = WidgetBase()

    private fun roundTrip(spec: WidgetSpec) {
        val json = WidgetJson.encode(spec)
        assertTrue("encoded: $json", json.startsWith("{"))
        assertEquals(spec, WidgetJson.decode(json))
        // The same description gives the same text, so an equal write can be skipped.
        assertEquals(json, WidgetJson.encode(spec))
    }

    /** The stored JSON of [spec], with [change] applied to its fields. */
    private fun changed(spec: WidgetSpec, change: MutableMap<String, Any?>.() -> Unit): String {
        @Suppress("UNCHECKED_CAST")
        val map = (Json.parse(WidgetJson.encode(spec)) as Map<String, Any?>).toMutableMap()
        map.change()
        return Json.stringify(map)
    }

    private val stat = WidgetSpec.Stat(bare, value = "23°")
    private val text = WidgetSpec.Text(bare, text = "Hello")
    private val rows = WidgetSpec.Rows(bare, items = listOf(WidgetSpec.Row("One")))
    private val progress = WidgetSpec.Progress(bare, value = 0.5f)
    private val chart = WidgetSpec.Chart(bare, points = listOf(1f, 2f, 3f))
    private val countdown = WidgetSpec.Countdown(bare, to = 1_800_000_000L)

    private val go = WidgetTap(args = "go")
    private val buttons = WidgetSpec.Buttons(bare, items = listOf(WidgetSpec.Button("Go", go)))
    private val toggles =
        WidgetSpec.Toggles(bare, items = listOf(WidgetSpec.Toggle("Mute", on = false, tap = go)))
    private val clock = WidgetSpec.Clock(bare, zones = listOf(WidgetSpec.Zone("Asia/Tokyo")))
    private val agenda =
        WidgetSpec.Agenda(bare, events = listOf(WidgetSpec.Event("Final", starts = 1_800_000_000L)))
    private val media = WidgetSpec.Media(
        bare,
        title = "Song",
        artist = "Singer",
        app = "Player",
        playing = true,
        position = 1_000,
        positionAt = 2_000,
        speed = 1f,
        duration = 180_000
    )
    private val picture =
        WidgetSpec.Image(bare, image = "https://example.com/a.png", alt = "A graph")

    /**
     * Home fetches a picture without a tap. So the stored link is checked again as `widget.show`
     * checked it: https only, and not too long. The words for the picture must be there too.
     */
    @Test
    fun anImagesLinkAndWordsAreCheckedAgain() {
        fun refused(key: String, vararg values: Any?) = values.forEach { v ->
            assertNull(
                "$key = $v",
                WidgetJson.decode(changed(picture) { put(key, v) })
            )
        }
        assertNotNull(WidgetJson.decode(changed(picture) {
            put(
                "image",
                "HTTPS://example.com/a.png"
            )
        }))
        refused(
            "image",
            null,
            1,
            true,
            listOf("https://example.com/a.png"),
            mapOf("url" to "https://example.com/a.png")
        )
        refused(
            "image",
            "",
            "example.com/a.png",
            "http://example.com/a.png",
            "ftp://example.com/a.png",
            "file:///sdcard/a.png",
            "content://media/1",
            "data:image/png;base64,AAAA",
            " https://example.com/a.png"
        )
        assertNotNull(WidgetJson.decode(changed(picture) {
            put(
                "image",
                "https://example.com/" + "x".repeat(WidgetJson.MAX_LINK - 20)
            )
        }))
        refused("image", "https://example.com/" + "x".repeat(WidgetJson.MAX_LINK - 19))
        refused("alt", null, "", "   ", 1, listOf("a"), "a".repeat(WidgetJson.MAX_TEXT + 1))
        refused("caption", 1, listOf("a"), "c".repeat(WidgetJson.MAX_TEXT + 1))
        refused("fit", "stretch", "Fit", 1, true)
        // Left out, the caption and `fit` have no value: the card crops.
        assertEquals(
            picture,
            WidgetJson.decode("{\"v\":1,\"kind\":\"image\",\"image\":\"https://example.com/a.png\",\"alt\":\"A graph\",\"extra\":1}")
        )
    }

    // ---- styled text ------------------------------------------------------------------------

    private fun bold(s: String) = StyledText.wrap(StyledText.Style.BOLD, s)
    private fun good(s: String) = StyledText.color(StyledText.ColorRole.GOOD, s)
    private val styled = "A " + bold("b") + " " + good("c")

    /** The fields that may be styled come back with their styles. */
    @Test
    fun styledFieldsRoundTrip() {
        roundTrip(
            WidgetSpec.Text(
                fullBase,
                text = styled + "\n" + bold("second line"),
                caption = good("Who")
            )
        )
        roundTrip(
            WidgetSpec.Rows(
                bare,
                items = listOf(
                    WidgetSpec.Row(styled, detail = bold("D"), trailing = good("+2%")),
                    WidgetSpec.Row("plain")
                )
            )
        )
        roundTrip(stat.copy(label = styled))
        roundTrip(picture.copy(caption = styled))
        // Every style a card draws, on one piece.
        val all = StyledText.color(
            StyledText.ColorRole.WARN,
            StyledText.wrap(
                StyledText.Style.BOLD,
                StyledText.wrap(
                    StyledText.Style.ITALIC,
                    StyledText.wrap(
                        StyledText.Style.UNDERLINE,
                        StyledText.wrap(StyledText.Style.STRIKE, "x")
                    )
                )
            )
        )
        roundTrip(text.copy(text = all))
    }

    /**
     * The main process trusts no stored text. A styled field is read through StyledText.inline
     * again: a link, a tag, a code chip, a table and a bar come back as their words, whatever
     * the :script process wrote. So a stored text can't make a card draw one, but a list row's
     * tags, which its texts keep.
     */
    @Test
    fun aStoredStyledFieldKeepsOnlyWhatACardDraws() {
        val link = "see " + StyledText.link("https://evil.example/x", bold("here"))
        val read = WidgetJson.decode(changed(text) {
            put("text", link); put(
            "caption",
            StyledText.tag(StyledText.ColorRole.BAD, "LIVE") + StyledText.wrap(
                StyledText.Style.CODE,
                "x"
            )
        )
        }) as WidgetSpec.Text
        assertEquals("see " + bold("here"), read.text)
        assertEquals(emptyList<String>(), StyledText.linkTexts(read.text).map { it.second })
        assertEquals(StyledText.color(StyledText.ColorRole.BAD, "LIVE") + "x", read.caption)
        val table = StyledText.table(
            listOf(listOf("a", "b")),
            header = true
        ) + "\n" + StyledText.bar(0.5) + "\n" + StyledText.stats(listOf("1" to "one"))
        val row = (WidgetJson.decode(changed(rows) {
            put(
                "items",
                listOf(
                    mapOf(
                        "title" to table,
                        "detail" to link,
                        "trailing" to StyledText.item(1) + "x"
                    )
                )
            )
        }) as WidgetSpec.Rows).items.single()
        assertEquals(
            WidgetSpec.Row(
                "a\tb\n1 One",
                detail = "See " + bold("here"),
                trailing = "• x"
            ), row
        )
        assertEquals(
            "A\tb",
            (WidgetJson.decode(changed(stat) {
                put(
                    "label",
                    StyledText.table(listOf(listOf("a", "b")), header = false)
                )
            }) as WidgetSpec.Stat).label
        )
        assertEquals(
            "Go",
            (WidgetJson.decode(changed(picture) {
                put(
                    "caption",
                    StyledText.link("https://evil.example", "go")
                )
            }) as WidgetSpec.Image).caption
        )
        // A style left open is closed, and only the first 32 styled pieces keep their styles.
        assertEquals(
            bold("open"),
            (WidgetJson.decode(changed(text) {
                put(
                    "text",
                    StyledText.open(StyledText.Style.BOLD) + "open"
                )
            }) as WidgetSpec.Text).text
        )
        val many = (WidgetJson.decode(changed(text) {
            put(
                "text",
                (1..50).joinToString(" ") { bold("w$it") })
        }) as WidgetSpec.Text).text
        assertEquals(
            32,
            StyledText.lines(many).flatMap { it.spans }.count { it.styles.isNotEmpty() })
        // A styled field still has the limit of every text.
        assertNull(WidgetJson.decode(changed(text) {
            put(
                "text",
                bold("x".repeat(WidgetJson.MAX_TEXT))
            )
        }))
        // A row's texts keep their tags, and lose a link all the same.
        val live = StyledText.tag(StyledText.ColorRole.ACCENT, "67'")
        val tagged = (WidgetJson.decode(changed(rows) {
            put("items", listOf(mapOf("title" to "Arsenal v Chelsea $live", "detail" to link, "trailing" to live)))
        }) as WidgetSpec.Rows).items.single()
        assertEquals(WidgetSpec.Row("Arsenal v Chelsea $live", detail = "See " + bold("here"), trailing = live), tagged)
    }

    /** Every other text is plain. One with a style marker in it was not written by `widget.show`, and is refused. */
    @Test
    fun aMarkerInAPlainFieldIsRefused() {
        val marked = listOf(
            bold("b"),
            good("g"),
            "x" + StyledText.close(StyledText.Style.ITALIC),
            StyledText.link("https://example.com", "l"),
            StyledText.tag(StyledText.ColorRole.BAD, "t")
        )

        fun refused(spec: WidgetSpec, change: MutableMap<String, Any?>.(String) -> Unit) =
            marked.forEach { m ->
                assertNull(
                    "$m in ${WidgetJson.encode(spec)}",
                    WidgetJson.decode(changed(spec) { change(m) })
                )
            }
        // The fields every kind has, and a tap's.
        refused(stat) { put("title", it) }
        refused(stat) { put("icon", it) }
        refused(stat) { put("tap", mapOf("args" to it)) }
        refused(stat) { put("tap", mapOf("args" to "x", "label" to it)) }
        refused(stat) { put("tap", mapOf("url" to "https://example.com/$it")) }
        // Each kind's plain fields.
        refused(stat) { put("value", it) }
        refused(stat) { put("unit", it) }
        refused(stat) { put("delta", it) }
        refused(stat) { put("more", listOf(mapOf("value" to it))) }
        refused(stat) { put("more", listOf(mapOf("value" to "1", "label" to it))) }
        refused(rows) { put("empty", it) }
        refused(rows) { m -> put("items", listOf(mapOf("title" to "t", "icon" to m))) }
        refused(progress) { put("text", it) }
        refused(progress) { put("label", it) }
        refused(progress) { m -> put("items", listOf(mapOf("label" to m, "value" to 1))) }
        refused(chart) { put("value", it) }
        refused(chart) { put("label", it) }
        refused(chart) { put("summary", it) }
        refused(chart) { m -> put("labels", listOf("a", m)) }
        refused(countdown) { put("label", it) }
        refused(countdown) { put("reached", it) }
        refused(buttons) { m ->
            put(
                "items",
                listOf(mapOf("label" to m, "tap" to mapOf("args" to "x")))
            )
        }
        refused(toggles) { m ->
            put(
                "items",
                listOf(mapOf("label" to m, "on" to true, "tap" to mapOf("args" to "x")))
            )
        }
        refused(clock) { m -> put("zones", listOf(mapOf("zone" to "UTC", "label" to m))) }
        refused(agenda) { m -> put("events", listOf(mapOf("title" to m, "starts" to 1))) }
        refused(agenda) { m ->
            put(
                "events",
                listOf(mapOf("title" to "t", "starts" to 1, "where" to m))
            )
        }
        refused(agenda) { put("empty", it) }
        refused(picture) { put("alt", it) }
        refused(picture) { m -> put("image", "https://example.com/$m.png") }
        // A character that only looks like a marker is plain text, and passes.
        val near = String(Character.toChars(0x10FB80))
        assertEquals(
            "a${near}b",
            (WidgetJson.decode(changed(stat) {
                put(
                    "value",
                    "a${near}b"
                )
            }) as WidgetSpec.Stat).value
        )
    }

    /**
     * `media` is made by Kolahal only, in the main process. It is never stored, so it has no stored
     * form, and no stored text reads back as one: the :script process can't hand one over.
     */
    @Test
    fun mediaIsNeverStoredAndNeverRead() {
        assertEquals("", WidgetJson.encode(media))
        assertEquals("", WidgetJson.encode(media.copy(base = fullBase)))
        assertNull(WidgetJson.decode(WidgetJson.encode(media)))
        listOf(
            "{\"v\":1,\"kind\":\"media\"}",
            "{\"v\":1,\"kind\":\"media\",\"title\":\"Song\",\"artist\":\"Singer\",\"app\":\"Player\",\"playing\":true,\"position\":0,\"positionAt\":0,\"speed\":1,\"duration\":1000}",
            "{\"v\":1,\"kind\":\"MEDIA\",\"app\":\"Player\"}",
        ).forEach { assertNull("decoded: $it", WidgetJson.decode(it)) }
        // Every other kind's stored form names a kind a script can use.
        listOf(
            stat,
            text,
            rows,
            progress,
            chart,
            countdown,
            buttons,
            toggles,
            clock,
            agenda,
            picture
        ).forEach { spec ->
            val kind = (Json.parse(WidgetJson.encode(spec)) as Map<*, *>)["kind"]
            assertNotNull("$kind", WidgetKind.named(kind as String))
        }
    }

    /** The keys are the script's field names, plus the format number and the kind. Empty fields are left out. */
    @Test
    fun theStoredFormUsesTheScriptsFieldNames() {
        val small = Json.parse(WidgetJson.encode(stat)) as Map<*, *>
        assertEquals(setOf("v", "kind", "value"), small.keys)
        assertEquals(WidgetJson.FORMAT, (small["v"] as Number).toInt())
        assertEquals("stat", small["kind"])

        val full = Json.parse(
            WidgetJson.encode(
                WidgetSpec.Rows(
                    fullBase,
                    items = listOf(WidgetSpec.Row("A", tap = WidgetTap(url = "https://a.example"))),
                    empty = "None"
                )
            )
        ) as Map<*, *>
        assertEquals(
            setOf(
                "v",
                "kind",
                "title",
                "icon",
                "color",
                "tap",
                "staleAfter",
                "refresh",
                "items",
                "empty"
            ), full.keys
        )
        assertEquals("list", full["kind"])
        assertEquals("warn", full["color"])
        assertEquals(
            mapOf("args" to "full report", "label" to "Open the report", "page" to "log"),
            full["tap"]
        )
        assertEquals(
            listOf(mapOf("title" to "A", "tap" to mapOf("url" to "https://a.example"))),
            full["items"]
        )

        // A float is stored as it is written, not in its long double form.
        assertTrue(WidgetJson.encode(progress.copy(value = 0.68f)).contains("0.68"))
        assertTrue(!WidgetJson.encode(progress.copy(value = 0.68f)).contains("0.680000"))
        assertEquals(
            setOf("v", "kind", "value", "max"),
            (Json.parse(WidgetJson.encode(progress)) as Map<*, *>).keys
        )
        assertEquals(
            setOf("v", "kind", "points", "style"),
            (Json.parse(WidgetJson.encode(chart)) as Map<*, *>).keys
        )
        assertEquals(
            setOf("v", "kind", "to"),
            (Json.parse(WidgetJson.encode(countdown)) as Map<*, *>).keys
        )
        assertEquals(
            setOf("v", "kind", "text"),
            (Json.parse(WidgetJson.encode(text)) as Map<*, *>).keys
        )
    }

    @Test
    fun rubbishGivesNull() {
        val rubbish = listOf(
            null,
            "",
            " ",
            "null",
            "true",
            "12",
            "\"text\"",
            "[]",
            "[1,2]",
            "{}",
            "{",
            "}",
            "{\"v\":1",
            "not json",
            "<html></html>",
            "{\"v\":1}",
            "{\"kind\":\"stat\",\"value\":\"1\"}",
            "{\"v\":1,\"kind\":\"stat\"}",
            "{\"v\":1,\"kind\":\"hologram\",\"value\":\"1\"}",
            "{\"v\":1,\"kind\":\"STAT\",\"value\":\"1\"}",
            "{\"v\":1,\"kind\":7,\"value\":\"1\"}",
            "{\"v\":\"1\",\"kind\":\"stat\",\"value\":\"1\"}",
            "{\"v\":2,\"kind\":\"stat\",\"value\":\"1\"}",
            "{\"v\":0,\"kind\":\"stat\",\"value\":\"1\"}",
            "{\"v\":1,\"kind\":\"stat\",\"value\":\"1\"} trailing {",
            "\u0000\u0001\u0002",
        )
        rubbish.forEach { assertNull("decoded: $it", WidgetJson.decode(it)) }
        // Deep nesting ends the reader, not the app.
        assertNull(WidgetJson.decode("[".repeat(50_000)))
        assertNull(WidgetJson.decode("{\"a\":".repeat(20_000)))
        // Far longer than `widget.show` allows.
        assertNull(WidgetJson.decode(changed(text) {
            put(
                "text",
                "x".repeat(WidgetJson.MAX_TEXT + 1)
            )
        }))
        assertNotNull(WidgetJson.decode(changed(text) {
            put(
                "text",
                "x".repeat(WidgetJson.MAX_TEXT)
            )
        }))
        assertNull(WidgetJson.decode(changed(rows) { put("pad", "x".repeat(WidgetJson.MAX_JSON)) }))
    }

    /** One check for each field: the wrong type is refused, not converted. */
    @Test
    fun aFieldOfTheWrongTypeGivesNull() {
        fun refused(spec: WidgetSpec, key: String, vararg values: Any?) = values.forEach { v ->
            assertNull("$key = $v", WidgetJson.decode(changed(spec) { put(key, v) }))
        }

        val map = mapOf("a" to 1)
        val list = listOf(1)
        // Every kind's own fields.
        refused(stat, "value", 23, true, map, list)
        refused(stat, "label", 1, false, map)
        refused(stat, "unit", 1, list)
        refused(stat, "delta", 2.5, map)
        refused(stat, "trend", "sideways", "UP", 1, true)
        refused(
            stat,
            "more",
            "x",
            1,
            map,
            listOf("x"),
            listOf(mapOf("label" to "no value")),
            listOf(mapOf("value" to 1)),
            listOf(mapOf("value" to "1", "label" to 2))
        )
        refused(stat, "progress", "0.5", true, map)
        refused(stat, "moving", "true", 1, map)
        refused(text, "text", 1, true, list)
        refused(text, "caption", 1, map)
        refused(
            rows,
            "items",
            "x",
            1,
            map,
            listOf("x"),
            listOf(mapOf("detail" to "no title")),
            listOf(mapOf("title" to 1)),
            listOf(mapOf("title" to "a", "color" to "pink"))
        )
        refused(
            rows,
            "items",
            listOf(mapOf("title" to "a", "tap" to "x")),
            listOf(mapOf("title" to "a", "tap" to mapOf("label" to "nothing to do")))
        )
        refused(rows, "empty", 1, list)
        refused(progress, "value", "0.5", true, map)
        refused(progress, "max", "1", 0, -1, list)
        refused(progress, "text", 1, map)
        refused(progress, "style", "circle", "Ring", 1)
        refused(
            progress,
            "items",
            "x",
            map,
            listOf(1),
            listOf(mapOf("label" to "no value")),
            listOf(mapOf("value" to "1")),
            listOf(mapOf("value" to 1, "max" to 0)),
            listOf(mapOf("value" to 1, "color" to "pink"))
        )
        refused(progress, "moving", "yes", 0)
        refused(
            chart,
            "points",
            "1,2",
            1,
            map,
            listOf("1"),
            listOf(1, null),
            listOf(1, true),
            listOf(listOf(1))
        )
        refused(chart, "style", "pie", "Line", "Dots", "dot", 1)
        refused(chart, "min", "0", true)
        refused(chart, "max", "9", list)
        refused(chart, "value", 12, map)
        refused(chart, "labels", "Mon", 1, map, listOf(1, 2), listOf("Mon", 2))
        refused(chart, "summary", 1, list)
        refused(countdown, "to", "tomorrow", true, map, 1e30, -1e30)
        refused(countdown, "from", "then", list, 1e30)
        refused(countdown, "style", "weeks", "Days", 1)
        refused(countdown, "reached", 1, map)
        // The fields every kind has.
        refused(text, "title", 1, true, map)
        refused(text, "icon", 1, list)
        refused(text, "color", "pink", "#ff0000", "ACCENT", " accent", 1, map)
        refused(text, "staleAfter", "3600", true, map)
        refused(text, "refresh", "60", false, list)
        // A needed field that is missing.
        listOf(
            stat to "value",
            text to "text",
            rows to "items",
            progress to "value",
            chart to "points",
            countdown to "to"
        ).forEach { (spec, key) ->
            assertNull("no $key", WidgetJson.decode(changed(spec) { remove(key) }))
        }
    }

    /** A tap has exactly one of `args` and `url`, and a link is a web link. Nothing else is ever opened from a stored description. */
    @Test
    fun aTapIsCheckedAgain() {
        fun tap(vararg fields: Pair<String, Any?>) =
            WidgetJson.decode(changed(text) { put("tap", mapOf(*fields)) })
        assertEquals(WidgetTap(args = "add 1"), tap("args" to "add 1")!!.base.tap)
        assertEquals(
            WidgetTap(url = "HTTPS://Example.com"),
            tap("url" to "HTTPS://Example.com")!!.base.tap
        )
        assertEquals(
            WidgetTap(args = "report", toLog = true),
            tap("args" to "report", "page" to "log")!!.base.tap
        )
        // An unknown key is skipped, as a later version may add one.
        assertEquals(WidgetTap(args = "x"), tap("args" to "x", "later" to 1)!!.base.tap)
        assertNull(tap())
        assertNull(tap("label" to "nothing to do"))
        assertNull(tap("args" to "add 1", "url" to "https://example.com"))
        assertNull(tap("args" to 1))
        assertNull(tap("url" to 1))
        // A link as long as `widget.show` allows reads back; a longer one was never written.
        assertNotNull(tap("url" to "https://example.com/" + "x".repeat(WidgetJson.MAX_LINK - 20)))
        assertNull(tap("url" to "https://example.com/" + "x".repeat(WidgetJson.MAX_LINK - 19)))
        assertNull(tap("args" to "x", "label" to 1))
        assertNull(tap("args" to "x", "page" to "home"))
        assertNull(tap("args" to "x", "page" to true))
        listOf(
            "intent://scan/#Intent;scheme=zxing;end",
            "file:///sdcard/a.txt",
            "content://contacts/1",
            "javascript:alert(1)",
            "tel:123",
            "market://details?id=a",
            "example.com",
            "//example.com",
            " https://example.com",
            "ftp://example.com",
            "",
        ).forEach { assertNull("url: $it", tap("url" to it)) }
        assertNull(WidgetJson.decode(changed(text) { put("tap", "add 1") }))
        assertNull(WidgetJson.decode(changed(text) { put("tap", listOf("add 1")) }))
        // A command is not an action: a description can't plant one.
        assertNull(tap("command" to "torch on"))
    }

    /** What a field has when the stored form leaves it out. */
    @Test
    fun missingFieldsGetTheirDefaults() {
        assertEquals(
            WidgetSpec.Progress(bare, value = 3f, max = 1f),
            WidgetJson.decode("{\"v\":1,\"kind\":\"progress\",\"value\":3}")
        )
        assertEquals(
            WidgetSpec.Chart(bare, points = listOf(1f, 2.5f), style = "line"),
            WidgetJson.decode("{\"v\":1,\"kind\":\"chart\",\"points\":[1,2.5]}")
        )
        assertEquals(
            WidgetSpec.Stat(bare, value = "7"),
            WidgetJson.decode("{\"v\":1,\"kind\":\"stat\",\"value\":\"7\",\"label\":null,\"more\":null,\"moving\":null,\"tap\":null}")
        )
        assertEquals(
            WidgetSpec.Rows(bare, items = emptyList()),
            WidgetJson.decode("{\"v\":1,\"kind\":\"list\",\"items\":[]}")
        )
        // A key from a later version is skipped.
        assertEquals(
            WidgetSpec.Text(bare, text = "Hi"),
            WidgetJson.decode("{\"v\":1,\"kind\":\"text\",\"text\":\"Hi\",\"later\":{\"a\":[1,2]}}")
        )
    }
}
