// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetFields
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSpec

/**
 * The oddest content `widget.show` lets through, for every kind of card ([OddCardsTest] draws it):
 * empty and longest texts, one word that never breaks, right to left and emoji, no rows, one row,
 * the most rows, and numbers and times at their limits.
 *
 * The content goes through [WidgetParser], as a plugin's does, so a text is as long as the parser
 * leaves it. A new kind doesn't compile until it has its content here ([full], [limits]).
 */
internal object OddCards {
    /** A number past what a card's float holds: the parser holds it at the largest there is. */
    private const val HUGE = 1e39

    /** The largest number a counter counts with. A larger one is an error, not content. */
    private const val MOST_COUNTED = WidgetParser.COUNTER_BELOW - 1

    /** A number above 0 that is 0 as a float. */
    private const val TINY = 1e-60

    private const val LONGEST = 4_000

    /** The texts every field of a card gets, by name. The parser cuts each to its field's length. */
    private val texts: List<Pair<String, String>> = listOf(
        "empty texts" to "",
        "longest texts" to "The quick brown fox jumps over the lazy dog. ".repeat(LONGEST / 45),
        "one word that never breaks" to "W".repeat(LONGEST),
        "right to left and emoji" to "مرحبا بالعالم שלום 👨‍👩‍👧‍👦 日本語 123 ".repeat(LONGEST / 40),
    )

    /** Each odd content of [kind], by name, with [now] in seconds. Throws, with the name, for content the parser refuses. */
    fun of(kind: WidgetKind, now: Long): List<Pair<String, WidgetSpec>> {
        if (kind == WidgetKind.MEDIA) return media()
        val all = texts.map { (name, text) -> name to common(kind, text) + full(kind, text, now) } + limits(kind, now)
        return all.map { (name, raw) ->
            name to try {
                WidgetParser.parse(raw, kind, { it }, { it }, page = kind.pageOnly)
            } catch (e: IllegalArgumentException) {
                throw AssertionError("${kind.id}, $name: the parser refuses it, so it is no content for this test", e)
            }
        }
    }

    /** The fields every kind takes, each with [text] where it takes one. */
    private fun common(kind: WidgetKind, text: String): Map<String, Any?> {
        val all = mapOf(
            "title" to text, "icon" to "☀", "color" to "warn", "shape" to "sun", "tap" to mapOf("args" to "go"),
            "note" to text, "badge" to text, "footer" to text,
            "menu" to List(WidgetBase.MAX_MENU) { mapOf("label" to named(text), "args" to "menu $it") },
        )
        val taken = WidgetFields.namesOf(WidgetFields.commonOf(kind))
        val button = if (kind !in WidgetParser.TITLED) emptyMap() else
            mapOf("button" to mapOf("icon" to "add", "tap" to mapOf("args" to "add", "label" to named(text))))
        return all.filterKeys { it in taken } + button
    }

    /** [text], or a letter for a field that can't be empty. */
    private fun named(text: String) = text.ifBlank { "x" }

    private fun tap(args: String) = mapOf("args" to args)

    /** Every field of its own that [kind] takes together, each list as long as it may be and each text [text]. */
    private fun full(kind: WidgetKind, text: String, now: Long): Map<String, Any?> = when (kind) {
        WidgetKind.STAT -> mapOf(
            "value" to text, "label" to text, "unit" to text, "delta" to text, "trend" to "up", "target" to named(text),
            "progress" to 2, "points" to List(WidgetParser.MAX_POINTS) { it % 7 },
            "more" to List(WidgetParser.MAX_MORE) { mapOf("value" to text, "label" to text) },
        )

        WidgetKind.TEXT -> mapOf("text" to text, "caption" to text)

        WidgetKind.LIST -> mapOf(
            "items" to List(WidgetParser.MAX_ITEMS) {
                mapOf(
                    "title" to text, "detail" to text, "trailing" to text, "icon" to "☀", "color" to "good",
                    "tap" to tap("row $it"), "done" to (it % 2 == 0), "range" to mapOf("low" to -it, "high" to it, "value" to 0),
                )
            },
            "empty" to text, "emptyDetail" to text, "lead" to mapOf("value" to text, "unit" to text, "label" to text),
        )

        WidgetKind.PROGRESS -> mapOf(
            "label" to text, "text" to text,
            "items" to List(WidgetParser.MAX_BARS) { mapOf("label" to text, "text" to text, "value" to it, "color" to "info") },
        )

        WidgetKind.CHART -> mapOf(
            "points" to List(WidgetParser.MAX_POINTS) { it % 9 }, "value" to text, "label" to text, "summary" to text, "empty" to text,
            "labels" to List(WidgetParser.MAX_POINTS) { text }, "texts" to List(WidgetParser.MAX_POINTS) { text },
            "marks" to listOf(1, 30, WidgetParser.MAX_POINTS).map { mapOf("at" to it, "label" to text) },
            "goal" to mapOf("value" to 5, "label" to text),
        )

        WidgetKind.COUNTDOWN -> mapOf("to" to now + 400_000, "from" to now - 400_000, "label" to text, "reached" to text)

        WidgetKind.BUTTONS -> mapOf(
            "items" to List(WidgetParser.MAX_BUTTONS) {
                mapOf("label" to text, "icon" to "☀", "color" to "bad", "value" to text, "tap" to tap("$it"))
            },
        )

        WidgetKind.TOGGLES -> mapOf(
            "items" to List(WidgetParser.MAX_TOGGLES) {
                mapOf("label" to text, "icon" to "☀", "value" to text, "on" to (it % 2 == 0), "tap" to tap("$it"))
            },
        )

        WidgetKind.CLOCK -> mapOf(
            "zones" to listOf("Pacific/Kiritimati", "Pacific/Pago_Pago", "+05:45", "UTC").map { mapOf("zone" to it, "label" to text) },
            "seconds" to true,
        )

        WidgetKind.AGENDA -> mapOf(
            "events" to List(WidgetParser.MAX_EVENTS) {
                mapOf(
                    "title" to text, "where" to text, "color" to "link", "tap" to tap("$it"), "allDay" to (it % 5 == 4),
                    "starts" to now + (it - 2) * 20_000L, "ends" to now + (it - 1) * 20_000L,
                )
            },
            "days" to WidgetParser.MAX_DAYS, "empty" to text,
        )

        WidgetKind.IMAGE -> mapOf("image" to "https://example.com/a.png", "alt" to named(text), "caption" to text)

        WidgetKind.VERSUS -> mapOf(
            "sides" to List(2) {
                mapOf(
                    "name" to named(text), "mark" to text, "color" to "info", "value" to 3, "text" to text, "detail" to text,
                    "score" to text, "clock" to WidgetParser.MAX_CLOCK, "lines" to List(WidgetParser.MAX_SIDE_LINES) { text },
                )
            },
            "turn" to 1, "moving" to true, "caption" to text,
        )

        WidgetKind.SKY -> mapOf(
            "rises" to now - 20_000, "sets" to now + 20_000, "phase" to 0.5, "waxing" to true,
            "phases" to List(WidgetParser.MAX_PHASES) { mapOf("phase" to it / 3.0, "at" to now + it * 600_000L) },
        )

        WidgetKind.TILES -> mapOf(
            "items" to List(WidgetParser.MAX_TILES) {
                mapOf("label" to text, "value" to text, "unit" to text, "icon" to "☀", "color" to "good", "trend" to "down", "tap" to tap("$it"))
            },
        )

        WidgetKind.COLUMNS -> mapOf(
            "items" to List(WidgetParser.MAX_MOMENTS) {
                mapOf(
                    "top" to text, "icon" to "☀", "value" to text, "detail" to text, "level" to it / 11.0, "color" to "warn",
                    "now" to (it == WidgetParser.MAX_MOMENTS - 1),
                )
            },
        )

        WidgetKind.TABLE -> mapOf(
            // More than the parser keeps of both.
            "rows" to List(60) { List(10) { text } }, "header" to true, "align" to "lrlrlrlr", "mark" to 50, "strong" to 8,
        )

        WidgetKind.CODE -> mapOf("value" to "a".repeat(213), "label" to text)

        WidgetKind.TERMINAL -> mapOf("lines" to List(WidgetParser.MAX_LINES) { text }, "running" to true)

        WidgetKind.CHOICE -> mapOf(
            "items" to List(WidgetParser.MAX_OPTIONS) { mapOf("label" to text, "icon" to "☀", "value" to text, "tap" to tap("$it")) },
            "selected" to WidgetParser.MAX_OPTIONS,
        )

        WidgetKind.COUNTER -> mapOf(
            "value" to -99_999_999.1234, "step" to 0.0001, "goal" to 99_999_999, "unit" to text, "label" to text,
        )

        WidgetKind.SHARE -> mapOf(
            "items" to List(WidgetParser.MAX_PARTS) { mapOf("label" to text, "text" to text, "value" to it) },
            "value" to text, "unit" to text, "label" to text,
        )

        WidgetKind.TRIP -> mapOf(
            "from" to mapOf("name" to named(text), "code" to named(text), "at" to now - 9_000),
            "to" to mapOf("name" to named(text), "code" to named(text), "at" to now + 9_000),
            "progress" to 0.5, "left" to text, "status" to text, "statusColor" to "bad",
            "facts" to List(WidgetParser.MAX_FACTS) { mapOf("label" to text, "value" to text) },
        )

        WidgetKind.DECK -> mapOf(
            "items" to List(WidgetParser.MAX_DECK) {
                mapOf(
                    "title" to text, "text" to text, "back" to text, "icon" to "☀", "color" to "info",
                    "button" to mapOf("icon" to "add", "tap" to mapOf("args" to "$it", "label" to named(text))),
                )
            },
        )

        WidgetKind.SHADER -> mapOf(
            "shader" to "aurora", "alt" to named(text), "value" to text, "label" to text, "caption" to text,
            "sliders" to List(WidgetParser.MAX_SLIDERS) {
                mapOf("param" to "p$it", "label" to text, "unit" to text, "min" to 0, "max" to 1, "value" to it / 2.0)
            },
        )

        WidgetKind.WEB -> mapOf("html" to "<p>x</p>", "alt" to named(text))

        WidgetKind.CONTENTS -> mapOf(
            "sections" to List(3) { s ->
                mapOf(
                    "title" to text, "detail" to text, "open" to true,
                    "items" to List(WidgetParser.MAX_SECTION_ITEMS) { mapOf("title" to text, "detail" to text, "done" to it / 50.0, "now" to (s == 0 && it == 1), "tap" to tap("$s $it")) },
                )
            },
        )

        // Only Kolahal fills it ([media]).
        WidgetKind.MEDIA -> emptyMap()
    }

    /** What stands at a limit of [kind]: no rows, one row, and numbers and times as far as they go. */
    private fun limits(kind: WidgetKind, now: Long): List<Pair<String, Map<String, Any?>>> = when (kind) {
        WidgetKind.STAT -> listOf(
            "a value alone" to mapOf("value" to "7"),
            "the largest numbers" to mapOf("value" to HUGE, "progress" to -HUGE, "points" to listOf(-HUGE, HUGE, 0)),
            "points all the same" to mapOf("value" to 0, "progress" to 0, "points" to listOf(5, 5, 5)),
            "one point" to mapOf("value" to -1, "points" to listOf(HUGE)),
        )

        WidgetKind.TEXT -> listOf("line breaks alone" to mapOf("text" to "a" + "\n".repeat(400) + "b"))

        WidgetKind.LIST -> listOf(
            "no rows" to mapOf("items" to emptyList<Any>()),
            "no rows and a lead" to mapOf("items" to emptyList<Any>(), "lead" to mapOf("value" to HUGE)),
            "one row" to mapOf("items" to listOf(mapOf("title" to "One"))),
            "the largest ranges" to mapOf(
                "items" to listOf(
                    mapOf("title" to "All", "range" to mapOf("low" to -HUGE, "high" to HUGE, "value" to HUGE)),
                    mapOf("title" to "None", "range" to mapOf("low" to HUGE, "high" to HUGE)),
                ),
            ),
            "one range of no length" to mapOf("items" to listOf(mapOf("title" to "0", "range" to mapOf("low" to 0, "high" to 0, "value" to 0)))),
        )

        WidgetKind.PROGRESS -> listOf(
            "a value alone" to mapOf("value" to 0),
            "the largest value" to mapOf("value" to HUGE, "max" to HUGE),
            "a scale too small to hold" to mapOf("value" to 1, "max" to TINY),
            "one bar of nothing" to mapOf("items" to listOf(mapOf("value" to 0))),
            "the largest bars" to mapOf("items" to listOf(mapOf("value" to HUGE), mapOf("value" to -HUGE), mapOf("value" to 1, "max" to TINY))),
            "the largest rings" to mapOf("style" to "rings", "items" to listOf(mapOf("value" to HUGE, "unit" to "km", "moving" to true), mapOf("value" to 0))),
            "the longest gauge" to mapOf(
                "style" to "gauge", "min" to -HUGE, "max" to HUGE, "value" to 0, "unit" to "km",
                "zones" to listOf(-HUGE, -1, 0, 1, HUGE).map { mapOf("from" to it, "color" to "good") },
            ),
            "the first of two stages" to mapOf("stages" to listOf("", ""), "stage" to 1),
            "the last of the most stages" to mapOf(
                "stages" to List(WidgetParser.MAX_STAGES) { "W".repeat(WidgetParser.MAX_SHORT) }, "stage" to WidgetParser.MAX_STAGES, "value" to 1,
                "details" to List(WidgetParser.MAX_STAGES) { "W".repeat(WidgetParser.MAX_STAGE_DETAIL) },
            ),
        )

        WidgetKind.CHART -> listOf("line", "bars", "dots").flatMap { style ->
            listOf(
                "$style, no points" to mapOf("style" to style, "points" to emptyList<Any>()),
                "$style, one point" to mapOf("style" to style, "points" to listOf(0)),
                "$style, the largest numbers" to mapOf(
                    "style" to style, "points" to listOf(-HUGE, 0, HUGE), "goal" to mapOf("value" to HUGE, "label" to "Most"),
                    "marks" to listOf(mapOf("at" to 1, "label" to "a"), mapOf("at" to 3, "label" to "b")), "labels" to listOf("a", "b"),
                ),
                "$style, points all the same" to mapOf("style" to style, "points" to List(WidgetParser.MAX_POINTS) { 5 }),
            )
        } + listOf(
            "the longest scale" to mapOf("points" to listOf(1, 2), "min" to -HUGE, "max" to HUGE),
            "points off the scale" to mapOf("points" to listOf(-HUGE, HUGE), "min" to 1, "max" to 2, "style" to "bars"),
            "zones" to mapOf(
                "points" to listOf(-HUGE, HUGE), "style" to "bars", "zones" to listOf(-HUGE, 0, HUGE).map { mapOf("from" to it, "color" to "bad") },
            ),
            "series of different lengths" to mapOf(
                "series" to listOf(emptyList<Any>(), listOf(HUGE), List(WidgetParser.MAX_POINTS) { it }).map { mapOf("points" to it, "label" to "Series") },
            ),
            "series with no points" to mapOf("style" to "bars", "series" to List(2) { mapOf("points" to emptyList<Any>(), "label" to "Series") }),
        )

        WidgetKind.COUNTDOWN -> listOf("days", "clock", "dots", "page").flatMap { style ->
            listOf(
                "$style, to the last moment" to mapOf("style" to style, "to" to WidgetParser.MAX_TIME, "from" to -WidgetParser.MAX_TIME),
                "$style, to the first moment" to mapOf("style" to style, "to" to -WidgetParser.MAX_TIME),
                "$style, to this moment" to mapOf("style" to style, "to" to now, "from" to now - 1),
            )
        } + listOf(
            "days, since the first moment" to mapOf("style" to "days", "since" to -WidgetParser.MAX_TIME),
            "clock, since the first moment" to mapOf("style" to "clock", "since" to -WidgetParser.MAX_TIME),
            "since a moment to come" to mapOf("since" to WidgetParser.MAX_TIME),
        )

        WidgetKind.BUTTONS -> listOf("one button" to mapOf("items" to listOf(mapOf("label" to "Go", "tap" to tap("")))))

        WidgetKind.TOGGLES -> listOf("one switch" to mapOf("items" to listOf(mapOf("label" to "Wi-Fi", "on" to true, "tap" to tap("")))))

        WidgetKind.CLOCK -> listOf("one place" to mapOf("zones" to listOf(mapOf("zone" to "UTC"))))

        WidgetKind.AGENDA -> listOf(
            "no events" to mapOf("events" to emptyList<Any>()),
            "one event that never ends" to mapOf(
                "events" to listOf(mapOf("title" to "Always", "starts" to -WidgetParser.MAX_TIME, "ends" to WidgetParser.MAX_TIME)),
            ),
            "one event of no length" to mapOf("events" to listOf(mapOf("title" to "Now", "starts" to now + 60, "ends" to now + 60)), "days" to 1),
            "the last moment" to mapOf("events" to listOf(mapOf("title" to "Last", "starts" to WidgetParser.MAX_TIME, "allDay" to true))),
        )

        WidgetKind.IMAGE -> listOf("the whole picture" to mapOf("image" to "https://example.com/a.png", "alt" to "x", "fit" to "fit"))

        WidgetKind.VERSUS -> listOf(
            "names and a score" to mapOf("sides" to listOf(mapOf("name" to "A"), mapOf("name" to "B")), "score" to "–"),
            "a bar of nothing" to mapOf("sides" to listOf(mapOf("name" to "A", "value" to 0), mapOf("name" to "B", "value" to 0)), "score" to "0–0"),
            "the largest bar" to mapOf("sides" to listOf(mapOf("name" to "A", "value" to HUGE), mapOf("name" to "B", "value" to HUGE)), "score" to "1:1"),
            "one side has it all" to mapOf(
                "sides" to listOf(mapOf("name" to "A", "value" to HUGE, "clock" to 0), mapOf("name" to "B", "value" to TINY, "clock" to 0)),
                "turn" to 2, "moving" to true,
            ),
        )

        WidgetKind.SKY -> listOf(
            "the shortest day" to mapOf("rises" to now, "sets" to now + 1),
            "the longest day" to mapOf("rises" to now - 86_000, "sets" to now + 399),
            "the first moment" to mapOf("rises" to -WidgetParser.MAX_TIME, "sets" to -WidgetParser.MAX_TIME + 1),
            "the last moment" to mapOf("rises" to WidgetParser.MAX_TIME - 1, "sets" to WidgetParser.MAX_TIME),
            "a new moon" to mapOf("rises" to now, "sets" to now + 40_000, "phase" to 0),
        )

        WidgetKind.TILES -> listOf("one tile" to mapOf("items" to listOf(mapOf("label" to "Steps", "value" to HUGE))))

        WidgetKind.COLUMNS -> listOf("one column" to mapOf("items" to listOf(mapOf("top" to "1", "level" to -HUGE))))

        WidgetKind.TABLE -> listOf(
            "no rows" to mapOf("rows" to emptyList<Any>()),
            "no rows and a header" to mapOf("rows" to emptyList<Any>(), "header" to true),
            "rows of no cells" to mapOf("rows" to listOf(emptyList<Any>(), emptyList<Any>())),
            "a header alone" to mapOf("rows" to listOf(listOf("Team", "Points")), "header" to true),
            "one cell" to mapOf("rows" to listOf(listOf(HUGE)), "mark" to 1, "strong" to 1),
            "rows of different lengths" to mapOf("rows" to listOf(listOf("a"), emptyList<Any>(), List(8) { "b" }), "header" to true, "align" to "r"),
        )

        WidgetKind.CODE -> listOf(
            "one character" to mapOf("value" to "1"),
            "the longest Code 128" to mapOf("value" to "a".repeat(40), "format" to "code128"),
            "an EAN-13" to mapOf("value" to "590123412345", "format" to "ean13"),
        )

        WidgetKind.TERMINAL -> listOf(
            "no lines" to mapOf("lines" to emptyList<Any>()),
            "no lines yet" to mapOf("lines" to emptyList<Any>(), "running" to true),
            "one line" to mapOf("lines" to listOf("$ make")),
        )

        WidgetKind.CHOICE -> listOf(
            "two options and none chosen" to mapOf("items" to List(2) { mapOf("label" to "Option $it", "tap" to tap("$it")) }),
        )

        WidgetKind.COUNTER -> listOf(
            "a number alone" to mapOf("value" to 0),
            "the largest number" to mapOf(
                "value" to MOST_COUNTED, "step" to MOST_COUNTED, "min" to -MOST_COUNTED, "max" to MOST_COUNTED, "goal" to MOST_COUNTED,
            ),
            "the smallest step" to mapOf("value" to MOST_COUNTED, "step" to WidgetParser.COUNTER_STEP, "goal" to WidgetParser.COUNTER_STEP),
        )

        WidgetKind.SHARE -> listOf(
            "one part" to mapOf("items" to listOf(mapOf("label" to "All", "value" to 1))),
            "parts of nothing" to mapOf("items" to List(3) { mapOf("label" to "None", "value" to 0) }),
            "the largest parts" to mapOf("items" to List(WidgetParser.MAX_PARTS) { mapOf("label" to "Most", "value" to HUGE) }),
            "the smallest parts" to mapOf("items" to List(2) { mapOf("label" to "Least", "value" to Float.MIN_VALUE.toDouble()) }),
        )

        WidgetKind.TRIP -> listOf(
            "two codes" to mapOf("from" to mapOf("code" to "A"), "to" to mapOf("code" to "B")),
            "the longest trip" to mapOf(
                "from" to mapOf("name" to "A", "at" to -WidgetParser.MAX_TIME), "to" to mapOf("name" to "B", "at" to WidgetParser.MAX_TIME), "progress" to HUGE,
            ),
        )

        WidgetKind.DECK -> listOf("one card" to mapOf("items" to listOf(mapOf("title" to "One"))))

        WidgetKind.SHADER -> listOf(
            "a shader that isn't there" to mapOf("shader" to "no-such-shader", "alt" to "x"),
            "the longest slider" to mapOf(
                "shader" to "aurora", "alt" to "x",
                "sliders" to listOf(mapOf("param" to "p", "label" to "p", "min" to -1e38, "max" to 1e38, "step" to TINY)),
            ),
        )

        WidgetKind.CONTENTS -> listOf("one item, nothing done" to mapOf("sections" to listOf(mapOf("title" to "One", "items" to listOf(mapOf("title" to "a"))))))

        WidgetKind.WEB, WidgetKind.MEDIA -> emptyList()
    }

    /** What is playing, as an app can report it. */
    private fun media(): List<Pair<String, WidgetSpec>> {
        fun playing(title: String?, position: Long, duration: Long, speed: Float = 1f) = WidgetSpec.Media(
            WidgetBase(), title = title, artist = title, app = title.orEmpty(), playing = true,
            position = position, positionAt = 0, speed = speed, duration = duration, canSeek = true,
        )
        return texts.map { (name, text) -> name to playing(text, position = 1_000, duration = 180_000) } + listOf(
            "no words and no length" to playing(null, position = 0, duration = 0),
            "the largest times" to playing("Song", position = Long.MAX_VALUE, duration = Long.MAX_VALUE, speed = Float.MAX_VALUE),
            "times below 0" to playing("Song", position = -1, duration = -1, speed = -1f),
        )
    }
}
