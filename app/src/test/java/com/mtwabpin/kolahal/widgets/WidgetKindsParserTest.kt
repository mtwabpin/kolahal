// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The parser's rules for tiles, columns, a code, a terminal, a choice, a counter, a share, a trip and
 * a deck, a shader, and for a countdown that counts up. A table's are in TableCardTest.
 */
class WidgetKindsParserTest {
    private val clean: (String) -> String = { it.replace("s3cret", "•••") }

    private fun parse(kind: WidgetKind, vararg fields: Pair<String, Any?>): WidgetSpec =
        WidgetParser.parse(mapOf(*fields), kind, clean, { link ->
            if ("evil" in link) throw IllegalArgumentException("widget: refused link") else link
        })

    private fun refused(kind: WidgetKind, vararg fields: Pair<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(kind, *fields) }.message

    private fun args(args: String) = mapOf("args" to args)

    /** The kinds whose items must be there: a body counts on one at least, so a stored card without any is refused too. */
    @Test
    fun anEmptyListOfItemsIsRefused() {
        for (kind in listOf(WidgetKind.TILES, WidgetKind.COLUMNS, WidgetKind.CHOICE, WidgetKind.SHARE, WidgetKind.DECK)) {
            assertTrue(kind.id, refused(kind, "items" to emptyList<Any>())!!.contains("items"))
            assertTrue(kind.id, refused(kind)!!.contains("items is needed"))
            assertNull(kind.id, WidgetJson.decode("{\"v\":1,\"kind\":\"${kind.id}\",\"items\":[]}"))
            assertNull(kind.id, WidgetJson.decode("{\"v\":1,\"kind\":\"${kind.id}\"}"))
        }
    }

    @Test
    fun tiles() {
        val tile = mapOf(
            "label" to "steps", "value" to 6240, "unit" to "today", "icon" to "walk", "color" to "good", "trend" to "up", "tap" to args("steps"),
        )
        val spec = parse(WidgetKind.TILES, "items" to listOf(tile, mapOf("label" to "Key", "value" to "s3cret"))) as WidgetSpec.Tiles
        assertEquals(
            listOf(
                WidgetSpec.Tile("Steps", "6240", "today", "walk", StyledText.ColorRole.GOOD, "up", WidgetTap(args = "steps")),
                WidgetSpec.Tile("Key", "•••"),
            ),
            spec.items,
        )
        assertEquals("widget: items has 9 tiles: give 8 at most", refused(WidgetKind.TILES, "items" to List(9) { tile }))
        assertEquals("widget: item 1 of items: value is needed: the value, as text or a number", refused(WidgetKind.TILES, "items" to listOf(mapOf("label" to "a"))))
        assertEquals("widget: item 1 of items: trend must be up, down or flat, not 'high'", refused(WidgetKind.TILES, "items" to listOf(tile + ("trend" to "high"))))
        // A tile's link passes the same check as every other tap's.
        assertEquals("widget: refused link", refused(WidgetKind.TILES, "items" to listOf(tile + ("tap" to mapOf("url" to "https://evil.example")))))
    }

    @Test
    fun columns() {
        val spec = parse(
            WidgetKind.COLUMNS,
            "items" to List(14) { mapOf("top" to "$it:00", "value" to "2$it°", "detail" to "40%", "level" to it - 1, "now" to (it == 1)) },
        ) as WidgetSpec.Columns
        assertEquals(WidgetParser.MAX_MOMENTS, spec.items.size)
        assertEquals(WidgetSpec.Moment("1:00", value = "21°", detail = "40%", level = 0f, now = true), spec.items[1])
        // A level is held between 0 and 1.
        assertEquals(listOf(0f, 0f, 1f, 1f), spec.items.take(4).map { it.level })
        assertEquals(
            "widget: item 1 of items: top is needed: what names the column, such as \"14:00\"",
            refused(WidgetKind.COLUMNS, "items" to listOf(mapOf("value" to "21°"))),
        )
        assertEquals(
            "widget: item 1 of items: level must be a number from 0 to 1, not 'high'",
            refused(WidgetKind.COLUMNS, "items" to listOf(mapOf("top" to "Mon", "level" to "high"))),
        )
    }

    @Test
    fun aCode() {
        val spec = parse(WidgetKind.CODE, "value" to "BEGIN:VCARD\nEND:VCARD", "label" to "my card") as WidgetSpec.Code
        assertEquals("BEGIN:VCARD\nEND:VCARD", spec.value)
        assertEquals("qr", spec.format)
        assertEquals("My card", spec.label)
        // Never cut: the longest a code holds is kept whole.
        assertEquals("x".repeat(213), (parse(WidgetKind.CODE, "value" to "x".repeat(213)) as WidgetSpec.Code).value)
        assertEquals("ean13", (parse(WidgetKind.CODE, "value" to 5901234123457L, "format" to "EAN13") as WidgetSpec.Code).format)
        assertEquals("widget: value is needed: the text the code holds", refused(WidgetKind.CODE))
        assertEquals("widget: value is empty: give the text the code holds", refused(WidgetKind.CODE, "value" to " "))
        assertEquals("widget: value is 214 bytes, too long for a QR code: give 213 at most", refused(WidgetKind.CODE, "value" to "x".repeat(214)))
        assertEquals("widget: value must be 12 or 13 digits for an EAN-13 code", refused(WidgetKind.CODE, "value" to "123", "format" to "ean13"))
        assertEquals("widget: format must be qr, ean13 or code128, not 'aztec'", refused(WidgetKind.CODE, "value" to "a", "format" to "aztec"))
        // A masked secret would make a code that doesn't work, and the message doesn't have it either.
        assertEquals(
            "widget: value has a secret in it: a code would show it to anyone who scans the card",
            refused(WidgetKind.CODE, "value" to "token=s3cret"),
        )
        assertEquals(
            "widget: a code takes no tap: a tap shows it full screen. Give this plugin's own actions in menu",
            refused(WidgetKind.CODE, "value" to "a", "tap" to args("a")),
        )
        assertFalse("tap" in WidgetFields.namesOf(WidgetFields.commonOf(WidgetKind.CODE)))
        // A stored value that makes no code is refused, as the card counts on one.
        assertNull(WidgetJson.decode("""{"v":1,"kind":"code","value":"123","format":"ean13"}"""))
    }

    /** Output is lined up with blanks: those at a line's start stay, those at its end go, and an empty line stays. */
    @Test
    fun aTerminalKeepsItsLinesAsTheyAre() {
        fun lines(vararg lines: Any?) = (parse(WidgetKind.TERMINAL, "lines" to lines.toList()) as WidgetSpec.Terminal).lines
        assertEquals(listOf("  a  b", "", "7"), lines("  a  b  ", "", 7))
        assertEquals(listOf("one", "  two", "", "three", "four"), lines("one\r\n  two\n\nthree\n", "four"))
        assertEquals(listOf("    a    b"), lines("\ta\tb"))
        // The newest 60, counted after a text is split.
        assertEquals((41..100).map { "$it" }, lines(*(1..100).map { "$it" }.toTypedArray()))
        assertEquals((41..100).map { "$it" }, lines((1..100).joinToString("\n")))
        assertEquals(WidgetParser.MAX_LINE, lines("x".repeat(500)).single().length)
        // A secret is masked, one split by a style too, and styles stay on their own lines.
        assertEquals(listOf("key •••"), lines("key s3cret"))
        val bold = lines(StyledText.wrap(StyledText.Style.BOLD, "  ok\nfine  "))
        assertEquals(listOf("  ok", "fine"), bold.map(StyledText::plain))
        assertTrue(bold.all(StyledText::hasMarker))
        assertEquals("see here", lines("see " + StyledText.link("https://evil.example", "here")).single())
        assertEquals(emptyList<String>(), lines())
        assertEquals("widget: lines is needed: a list of texts, the newest last", refused(WidgetKind.TERMINAL))
        assertEquals("widget: lines must be a list of texts; one of them is a table", refused(WidgetKind.TERMINAL, "lines" to listOf(mapOf("a" to 1))))
        // The stored form keeps them, blanks and styles too.
        val spec = parse(WidgetKind.TERMINAL, "lines" to listOf("  a", "", bold[0]), "running" to true)
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
    }

    @Test
    fun aChoice() {
        val car = mapOf("label" to "car", "tap" to args("car"), "icon" to "car", "value" to "24 min")
        val bike = mapOf("label" to "Bike", "tap" to args("bike"))
        val spec = parse(WidgetKind.CHOICE, "items" to listOf(car, bike), "selected" to 2) as WidgetSpec.Choice
        assertEquals(WidgetSpec.Option("Car", WidgetTap(args = "car"), "car", "24 min"), spec.items[0])
        assertEquals(2, spec.selected)
        assertNull((parse(WidgetKind.CHOICE, "items" to listOf(car, bike)) as WidgetSpec.Choice).selected)
        assertEquals("widget: items has 1 option: give 2 at least", refused(WidgetKind.CHOICE, "items" to listOf(car)))
        assertEquals("widget: items has 7 options: give 6 at most", refused(WidgetKind.CHOICE, "items" to List(7) { car }))
        assertEquals("widget: selected must be from 1 to 2, not 3", refused(WidgetKind.CHOICE, "items" to listOf(car, bike), "selected" to 3))
        for (n in listOf(0, 1.5)) assertEquals(
            "widget: selected must be a whole number from 1, the option chosen, not $n",
            refused(WidgetKind.CHOICE, "items" to listOf(car, bike), "selected" to n),
        )
        assertEquals(
            "widget: item 2 of items: tap is needed: { args }, the arguments that choose it",
            refused(WidgetKind.CHOICE, "items" to listOf(car, bike - "tap")),
        )
        assertEquals(
            "widget: item 2 of items: tap must be { args }, not { url }: an option runs this plugin again",
            refused(WidgetKind.CHOICE, "items" to listOf(car, bike + ("tap" to mapOf("url" to "https://example.com")))),
        )
    }

    @Test
    fun aCounter() {
        val spec = parse(
            WidgetKind.COUNTER, "value" to 0.3, "step" to 0.1, "min" to 0, "max" to 5, "goal" to 2.5, "unit" to "l", "label" to "water",
            "tap" to args("set"),
        ) as WidgetSpec.Counter
        assertEquals(WidgetSpec.Counter(WidgetBase(tap = WidgetTap(args = "set")), 0.3, 0.1, 0.0, 5.0, 2.5, "l", "Water"), spec)
        // Kept as the plugin gave it, not as a float.
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
        assertEquals(WidgetSpec.Counter(WidgetBase(), 3.0), parse(WidgetKind.COUNTER, "value" to 3))
        // Held between its limits.
        assertEquals(5.0, (parse(WidgetKind.COUNTER, "value" to 9, "max" to 5) as WidgetSpec.Counter).value, 0.0)
        assertEquals(1.0, (parse(WidgetKind.COUNTER, "value" to -9, "min" to 1) as WidgetSpec.Counter).value, 0.0)
        assertEquals("widget: value is needed: the number to show", refused(WidgetKind.COUNTER))
        assertEquals("widget: value must be a number, not '3'", refused(WidgetKind.COUNTER, "value" to "3"))
        assertEquals("widget: step must be a number above 0, not 0", refused(WidgetKind.COUNTER, "value" to 1, "step" to 0))
        assertEquals("widget: goal must be a number above 0, not -2", refused(WidgetKind.COUNTER, "value" to 1, "goal" to -2))
        assertEquals("widget: min must be below max", refused(WidgetKind.COUNTER, "value" to 1, "min" to 5, "max" to 5))
        // The card has no digits for these: it would say 0, and + would send 1.
        for (field in listOf("value", "min", "max", "goal", "step")) assertEquals(
            "widget: $field is too large for a counter: give a number of up to 12 digits",
            refused(WidgetKind.COUNTER, *(mapOf<String, Any>("value" to 1) + (field to if (field == "min") -1e12 else 1e12)).toList().toTypedArray()),
        )
        assertEquals("widget: step must be 0.0001 or more", refused(WidgetKind.COUNTER, "value" to 1, "step" to 0.00001))
        assertEquals(999_999_999_999.0, (parse(WidgetKind.COUNTER, "value" to 999_999_999_999L, "step" to 0.0001) as WidgetSpec.Counter).value, 0.0)
        // One an older version stored still reads back.
        val large = WidgetSpec.Counter(WidgetBase(), 1e12)
        assertEquals(large, WidgetJson.decode(WidgetJson.encode(large)))
        assertEquals(
            "widget: tap must be { args }, not { url }: − and + run this plugin with the new number",
            refused(WidgetKind.COUNTER, "value" to 1, "tap" to mapOf("url" to "https://example.com")),
        )
        assertEquals(
            "widget: tap takes no form on a counter: − and + run this plugin with the new number",
            refused(
                WidgetKind.COUNTER, "value" to 1,
                "tap" to args("set") + ("form" to mapOf("fields" to listOf(mapOf("name" to "n", "kind" to "number")))),
            ),
        )
    }

    @Test
    fun aShare() {
        val spec = parse(
            WidgetKind.SHARE, "items" to listOf(mapOf("label" to "rent", "value" to 800, "text" to "€ 800", "color" to "info"), mapOf("label" to "Food", "value" to 0)),
            "value" to "€ 460", "unit" to "left", "label" to "December",
        ) as WidgetSpec.Share
        assertEquals(listOf(WidgetSpec.Part("Rent", 800f, "€ 800", StyledText.ColorRole.INFO), WidgetSpec.Part("Food", 0f)), spec.items)
        assertEquals(listOf("€ 460", "left", "December"), listOf(spec.value, spec.unit, spec.label))
        val part = mapOf("label" to "a", "value" to 1)
        assertEquals("widget: items has 7 parts: give 6 at most", refused(WidgetKind.SHARE, "items" to List(7) { part }))
        assertEquals("widget: item 1 of items: value must be 0 or more, not -1", refused(WidgetKind.SHARE, "items" to listOf(part + ("value" to -1))))
        assertEquals(
            "widget: item 1 of items: value is needed: how large the part is, a number",
            refused(WidgetKind.SHARE, "items" to listOf(part - "value")),
        )
    }

    @Test
    fun aTrip() {
        val lisbon = mapOf("name" to "Lisbon", "code" to "LIS", "at" to 1_800_000_000L)
        val porto = mapOf("name" to "Porto", "at" to 1_800_010_000L)
        val spec = parse(
            WidgetKind.TRIP, "from" to lisbon, "to" to porto, "progress" to 1.5, "left" to "1h 20m", "status" to "on time", "statusColor" to "good",
            "facts" to List(5) { mapOf("label" to "gate", "value" to it) },
        ) as WidgetSpec.Trip
        assertEquals(WidgetSpec.Stop("Lisbon", "LIS", 1_800_000_000L), spec.from)
        assertEquals(WidgetSpec.Stop("Porto", at = 1_800_010_000L), spec.to)
        assertEquals(1f, spec.progress)
        assertEquals("On time", spec.status)
        assertEquals(StyledText.ColorRole.GOOD, spec.statusColor)
        assertEquals(WidgetParser.MAX_FACTS, spec.facts.size)
        assertEquals(WidgetSpec.Fact("Gate", "0"), spec.facts[0])
        assertEquals("widget: from is needed: { name, code, at }, with a name, a code or both", refused(WidgetKind.TRIP, "to" to porto))
        assertEquals(
            "widget: to: name or code is needed: the place, such as \"Lisbon\" or \"LIS\"",
            refused(WidgetKind.TRIP, "from" to lisbon, "to" to mapOf("at" to 1)),
        )
        assertEquals("widget: to's at must be after from's at", refused(WidgetKind.TRIP, "from" to lisbon, "to" to porto + ("at" to 1_800_000_000L)))
        assertTrue(refused(WidgetKind.TRIP, "from" to lisbon, "to" to porto, "statusColor" to "pink")!!.startsWith("widget: no color 'pink'"))
    }

    private val pond = arrayOf<Pair<String, Any?>>("shader" to "pond", "alt" to "A pond")

    @Test
    fun aShader() {
        val spec = parse(
            WidgetKind.SHADER, *pond, "params" to mapOf("birds" to 4, "kind" to "round"), "data" to mapOf("electrons" to listOf(2, 8.5)),
            "value" to "y = sin(x)", "label" to "sine", "caption" to "a wave", "moves" to false,
            "sliders" to listOf(mapOf("param" to "amp", "label" to "ω", "min" to 0, "max" to 2, "step" to 5, "value" to 9)),
        ) as WidgetSpec.Shader
        assertEquals(mapOf("birds" to "4", "kind" to "round"), spec.params)
        assertEquals(mapOf("electrons" to listOf(2f, 8.5f)), spec.data)
        // A formula's letters stay as they are; the caption is a sentence.
        assertEquals(listOf("y = sin(x)", "sine", "A wave"), listOf(spec.value, spec.label, spec.caption))
        assertFalse(spec.moves)
        // A step longer than the slider is none, and it starts on the slider.
        assertEquals(WidgetSpec.ShaderSlider("amp", "ω", 0f, 2f, value = 2f), spec.sliders.single())
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
        assertTrue((parse(WidgetKind.SHADER, *pond, "data" to emptyList<Any>()) as WidgetSpec.Shader).moves)
    }

    @Test
    fun aShadersMistakesAreRefused() {
        fun says(part: String, vararg fields: Pair<String, Any?>) {
            val said = refused(WidgetKind.SHADER, *pond, *fields)!!
            assertTrue(said, said.startsWith("widget: ") && part in said)
        }
        assertTrue(refused(WidgetKind.SHADER, "alt" to "A pond")!!.contains("shader is needed"))
        assertTrue(refused(WidgetKind.SHADER, "shader" to "pond")!!.contains("alt is needed"))
        says("must be a shader's name", "shader" to "../pond")
        says("give 24 at most", "params" to (1..25).associate { "p$it" to 1 })
        says("birds must be a number or a word", "params" to mapOf("birds" to listOf(1)))
        says("give 4 at most", "data" to (1..5).associate { "d$it" to listOf(1) })
        says("electrons has 65 numbers: give 64 at most", "data" to mapOf("electrons" to List(65) { 1 }))
        says("one of them is", "data" to mapOf("electrons" to listOf(1, "two")))
        val slider = mapOf("param" to "amp", "label" to "A", "min" to 0, "max" to 1)
        says("sliders has 4 sliders: give 3 at most", "sliders" to List(4) { slider })
        says("sliders has two for amp", "sliders" to listOf(slider, slider))
        says("min must be under max", "sliders" to listOf(slider + ("max" to 0)))
        says("max is needed", "sliders" to listOf(slider - "max"))
    }

    /** `shader.picture` takes a card's fields and a few of its own, and names itself in its errors. */
    @Test
    fun aPicture() {
        val picture = WidgetParser.picture(
            mapOf("shader" to "pond", "value" to "Fe", "lines" to listOf("26", "s3cret"), "dark" to true, "time" to 9_999, "params" to mapOf("birds" to 2)), clean,
        )
        assertEquals(
            ShaderPicture("pond", mapOf("birds" to "2"), value = "Fe", lines = listOf("26", "•••"), dark = true, time = ShaderPicture.MAX_TIME), picture,
        )
        assertEquals(ShaderPicture("pond"), WidgetParser.picture(mapOf("shader" to "pond"), clean))
        fun wrong(vararg fields: Pair<String, Any?>) =
            assertThrows(IllegalArgumentException::class.java) { WidgetParser.picture(mapOf(*fields), clean) }.message!!
        assertTrue(wrong().startsWith("shader.picture: shader is needed"))
        assertTrue(wrong("shader" to "pond", "size" to "4x4").startsWith("shader.picture: "))
        assertEquals("shader.picture: lines has 5 lines: give 4 at most", wrong("shader" to "pond", "lines" to List(5) { "a" }))
        val passage = WidgetParser.picture(mapOf("shader" to "pond", "text" to " One.\r\n\nTwo s3cret. ", "tall" to true), clean)
        assertEquals(ShaderPicture("pond", text = "One.\n\nTwo •••.", tall = true), passage)
        assertEquals(ShaderPicture.MAX_TEXT, WidgetParser.picture(mapOf("shader" to "pond", "text" to "a".repeat(3_000)), clean).text!!.length)
        assertEquals("shader.picture: tall is for a text: give text too", wrong("shader" to "pond", "tall" to true, "text" to " "))
        assertTrue(wrong("shader" to "pond", "text" to "a", "tall" to "yes").startsWith("shader.picture: tall must be true or false"))
    }

    @Test
    fun aDeck() {
        val card = mapOf(
            "title" to "Capital of Portugal?", "text" to "geography", "back" to "Lisbon", "icon" to "star", "color" to "info",
            "button" to mapOf("icon" to "check", "tap" to mapOf("args" to "known 1", "label" to "I knew it")),
        )
        val spec = parse(WidgetKind.DECK, "items" to listOf(card)) as WidgetSpec.Deck
        assertEquals(
            WidgetSpec.DeckCard(
                "Capital of Portugal?", "Geography", "Lisbon", "star", StyledText.ColorRole.INFO,
                WidgetButton("check", WidgetTap(args = "known 1", label = "I knew it")),
            ),
            spec.items.single(),
        )
        // A card's button may open a link, through the same check as a tap's.
        fun button(tap: Map<String, Any?>) = card + ("button" to mapOf("icon" to "globe", "tap" to tap))
        val opens = parse(WidgetKind.DECK, "items" to listOf(button(mapOf("url" to "https://example.com", "label" to "Open")))) as WidgetSpec.Deck
        assertEquals("https://example.com", opens.items.single().button?.tap?.url)
        assertEquals("widget: refused link", refused(WidgetKind.DECK, "items" to listOf(button(mapOf("url" to "https://evil.example", "label" to "Open")))))
        assertTrue(refused(WidgetKind.DECK, "items" to listOf(button(args("a"))))!!.contains("tap needs a label"))
        assertEquals("widget: items has 11 cards: give 10 at most", refused(WidgetKind.DECK, "items" to List(11) { card }))
        assertEquals("widget: item 1 of items: title is needed: the card's text", refused(WidgetKind.DECK, "items" to listOf(card - "title")))
        assertEquals(
            "widget: a deck takes no tap: a tap turns to the next card. Give a card a button, or the actions in menu",
            refused(WidgetKind.DECK, "items" to listOf(card), "tap" to args("a")),
        )
        assertEquals(
            "widget: button needs a card with a title row (list or text); give one of its cards a button",
            refused(WidgetKind.DECK, "items" to listOf(card), "button" to mapOf("icon" to "add", "tap" to args("a"))),
        )
    }

    /** `since` counts up: it takes the place of `to`, and the fields of a wait don't go with it. */
    @Test
    fun aCountdownCountsUp() {
        val spec = parse(WidgetKind.COUNTDOWN, "since" to 1_790_000_000L, "label" to "without sugar", "style" to "clock") as WidgetSpec.Countdown
        assertEquals(WidgetSpec.Countdown(WidgetBase(), to = 1_790_000_000L, label = "Without sugar", style = "clock", up = true), spec)
        val stored = WidgetJson.encode(spec)
        assertTrue(stored, "\"since\"" in stored && "\"to\"" !in stored)
        assertEquals(spec, WidgetJson.decode(stored))
        for (field in listOf("to", "from")) assertEquals(
            "widget: $field goes with a countdown to a moment, not with since",
            refused(WidgetKind.COUNTDOWN, "since" to 1_790_000_000L, field to 1_800_000_000L),
        )
        assertEquals(
            "widget: reached goes with a countdown to a moment, not with since",
            refused(WidgetKind.COUNTDOWN, "since" to 1_790_000_000L, "reached" to "Today"),
        )
        assertEquals("widget: style must be days or clock with since, not 'dots'", refused(WidgetKind.COUNTDOWN, "since" to 1_790_000_000L, "style" to "dots"))
        assertFalse((parse(WidgetKind.COUNTDOWN, "to" to 1_800_000_000L) as WidgetSpec.Countdown).up)
    }
}
