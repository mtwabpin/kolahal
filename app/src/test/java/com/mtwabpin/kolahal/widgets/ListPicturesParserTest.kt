// LAST_UPDATED: [2026-12-21 Mon 20:22]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A list row's `image` and the list's `avatars` (Kolahal 0.5.28): a picture's https link at the
 * row's start, round with `avatars = true`.
 */
class ListPicturesParserTest {
    private val sam = "https://example.com/people/sam.jpg"

    private fun parse(raw: Map<String, Any?>, link: (String) -> String = { it }) =
        WidgetParser.parse(raw, WidgetKind.LIST, { it }, link) as WidgetSpec.Rows

    private fun row(vararg fields: Pair<String, Any?>) = mapOf("title" to "Sam") + fields

    private fun refused(raw: Map<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(raw) }.message

    @Test
    fun picturesAndAvatarsAreKept() {
        val spec = parse(mapOf("avatars" to true, "items" to listOf(row("image" to " $sam "), row())))
        // The link is taken trimmed, as an image card's is.
        assertEquals(sam, spec.items[0].image)
        assertNull(spec.items[1].image)
        assertTrue(spec.avatars)
    }

    /** Without them, a list is what it was before 0.5.28. */
    @Test
    fun notSetIsTheListAsBefore() {
        val spec = parse(mapOf("items" to listOf(row())))
        assertFalse(spec.avatars)
        assertEquals(WidgetSpec.Rows(WidgetBase(), listOf(WidgetSpec.Row("Sam"))), spec)
        assertFalse(parse(mapOf("avatars" to false, "items" to listOf(row()))).avatars)
    }

    @Test
    fun anImageIsAnHttpsLink() {
        assertEquals(
            "widget: item 1 of items: image must be a link to a picture that starts with https://, not 5",
            refused(mapOf("items" to listOf(row("image" to 5))))
        )
        assertEquals(
            "widget: item 2 of items: image must be a link to a picture that starts with https://, not an empty text",
            refused(mapOf("items" to listOf(row(), row("image" to " "))))
        )
        assertEquals(
            "widget: item 1 of items: image must be a link to a picture that starts with https://, not a table",
            refused(mapOf("items" to listOf(row("image" to mapOf("url" to sam)))))
        )
        assertEquals(
            "widget: item 1 of items: image must start with https://: a widget's picture is not fetched over plain http",
            refused(mapOf("items" to listOf(row("image" to "http://example.com/sam.jpg"))))
        )
        assertEquals(
            "widget: item 1 of items: image must start with https://: a widget's picture is not fetched over plain http",
            refused(mapOf("items" to listOf(row("image" to "sam.jpg"))))
        )
        assertEquals(
            "widget: item 1 of items: image is over ${WidgetJson.MAX_LINK} characters",
            refused(mapOf("items" to listOf(row("image" to "https://example.com/" + "a".repeat(WidgetJson.MAX_LINK)))))
        )
        // A link the script may not show is refused as a tap's is.
        val error = assertThrows(IllegalArgumentException::class.java) {
            parse(mapOf("items" to listOf(row("image" to sam)))) { throw IllegalArgumentException("widget: refused") }
        }
        assertEquals("widget: refused", error.message)
    }

    @Test
    fun avatarsIsTrueOrFalse() {
        assertEquals("widget: avatars must be true or false, not 'yes'", refused(mapOf("avatars" to "yes", "items" to listOf(row()))))
        assertEquals("widget: avatars must be true or false, not 1", refused(mapOf("avatars" to 1, "items" to listOf(row()))))
    }

    /**
     * Each at its own level: `avatars` on a row, or `image` on the list, is the error an older
     * Kolahal gives for both, naming the fields there are.
     */
    @Test
    fun eachIsAtItsOwnLevel() {
        val onRow = refused(mapOf("items" to listOf(row("avatars" to true))))!!
        assertTrue(onRow, onRow.startsWith("widget: item 1 of items: no field 'avatars'; use title, detail, trailing, icon, color, tap, done, range, image, app, menu"))
        val onList = refused(mapOf("image" to sam, "items" to listOf(row())))!!
        assertTrue(onList, onList.startsWith("widget: a list widget has no field 'image'; use "))
        assertTrue(onList, onList.endsWith("items, empty, lead, avatars, emptyDetail"))
        // Another kind has no avatars.
        val onStat = assertThrows(IllegalArgumentException::class.java) {
            WidgetParser.parse(mapOf("value" to "1", "avatars" to true), WidgetKind.STAT, { it }, { it })
        }.message!!
        assertTrue(onStat, onStat.startsWith("widget: a stat widget has no field 'avatars'"))
    }

    /** Stored and read back as parsed; a stored picture that isn't an https link, or avatars that isn't true or false, is refused. */
    @Test
    fun theStoredFormKeepsThem() {
        val spec = parse(mapOf("avatars" to true, "items" to listOf(row("image" to sam), row())))
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
        val plain = """{"v":1,"kind":"list","items":[{"title":"Sam""""
        assertEquals(sam, (WidgetJson.decode("$plain,\"image\":\"$sam\"}]}") as WidgetSpec.Rows).items[0].image)
        assertNull(WidgetJson.decode("$plain,\"image\":\"http://example.com/sam.jpg\"}]}"))
        assertNull(WidgetJson.decode("$plain,\"image\":5}]}"))
        assertNull(WidgetJson.decode("$plain}],\"avatars\":\"yes\"}"))
        // A list stored before them reads as it did.
        assertEquals(WidgetSpec.Rows(WidgetBase(), listOf(WidgetSpec.Row("Sam"))), WidgetJson.decode("$plain}]}"))
    }
}
