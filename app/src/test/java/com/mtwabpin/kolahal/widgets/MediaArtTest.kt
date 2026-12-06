// LAST_UPDATED: [2026-11-30 Mon 17:06]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.script.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Album art ([MediaArt], [AlbumArt]): where the track's cover shows on the Now playing card (None,
 * the default; Play button; Background), and how the choice is kept per placed card, after its
 * shape, color and hidden parts, in the saved list and in backups.
 */
class MediaArtTest {
    private val looks = listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.SPLIT, WidgetLook.SHAPE)

    private fun media(column: Int = 0, art: AlbumArt = AlbumArt.NONE, hidden: Set<String> = emptySet()) =
        PlacedWidget(
            null, WidgetSource.builtin(WidgetSource.MEDIA), 0L, 88, 0,
            span = 6, column = column, topDp = 0, hidden = hidden, art = art
        )

    /** A card is None until the choice is made. */
    @Test
    fun noneIsTheDefault() {
        assertEquals(AlbumArt.NONE, media().art)
        assertEquals(AlbumArt.NONE, PlacedWidget(null, "com.a/.W", 0L, 88, 0).art)
    }

    /** Background and a cover: the cover is the ground in every look and size, but a small Split card, which is play or pause alone. */
    @Test
    fun theCoverIsTheGroundOnlyWithBackgroundAndACover() {
        for (look in looks) for (box in WidgetSizes.Box.entries) {
            val where = "${look.id} ${box.name}"
            val small = look == WidgetLook.SPLIT && box == WidgetSizes.Box.SMALL
            assertEquals(where, !small, MediaArt.ground(AlbumArt.BACKGROUND, cover = true, look, box))
            // No cover, or another choice: nothing behind the card.
            assertFalse(where, MediaArt.ground(AlbumArt.BACKGROUND, cover = false, look, box))
            assertFalse(where, MediaArt.ground(AlbumArt.BUTTON, cover = true, look, box))
            assertFalse(where, MediaArt.ground(AlbumArt.NONE, cover = true, look, box))
        }
    }

    /** Play or pause has the cover with Play button, and with Background only where it can't be behind the card; never with None or without a cover. */
    @Test
    fun theCoverIsOnPlayOnlyWhereTheChoicePutsIt() {
        for (look in looks) for (box in WidgetSizes.Box.entries) {
            val where = "${look.id} ${box.name}"
            val small = look == WidgetLook.SPLIT && box == WidgetSizes.Box.SMALL
            assertFalse(where, MediaArt.onButton(AlbumArt.NONE, cover = true, look, box))
            assertTrue(where, MediaArt.onButton(AlbumArt.BUTTON, cover = true, look, box))
            assertEquals(where, small, MediaArt.onButton(AlbumArt.BACKGROUND, cover = true, look, box))
            AlbumArt.entries.forEach { assertFalse("$where $it", MediaArt.onButton(it, cover = false, look, box)) }
        }
    }

    /** Only the built-in Now playing card has the choice. */
    @Test
    fun onlyNowPlayingOffersIt() {
        assertTrue(MediaArt.offered(WidgetSource.MEDIA))
        listOf(WidgetSource.BATTERY, WidgetSource.AGENDA, WidgetSource.TODOS, null)
            .forEach { assertFalse("$it", MediaArt.offered(it)) }
    }

    /** It is the line's fourteenth field, after empty ones for what isn't set: `art` for Background, `button` for Play button. None: the line as it was. */
    @Test
    fun theSavedListKeepsIt() {
        val all = listOf(
            media(art = AlbumArt.BACKGROUND),
            media(column = 6, art = AlbumArt.BACKGROUND, hidden = setOf(WidgetParts.NAME)),
            media(column = 0, art = AlbumArt.BUTTON).copy(topDp = 192),
            media(column = 0).copy(topDp = 96),
        )
        val text = WidgetCodec.encode(all)
        assertEquals(
            listOf(
                "-|builtin:media|0|88|0|panel|6|plain|0|0||||art",
                "-|builtin:media|0|88|0|panel|6|plain|6|0|||name|art",
                "-|builtin:media|0|88|0|panel|6|plain|0|192||||button",
                "-|builtin:media|0|88|0|panel|6|plain|0|96",
            ),
            text.lines()
        )
        assertEquals(all, WidgetCodec.decode(text))
        assertFalse(WidgetCodec.start(text).changed)
        // Each value round-trips on its own.
        AlbumArt.entries.forEach {
            assertEquals("$it", it, WidgetCodec.decode(WidgetCodec.encode(listOf(media(art = it)))).single().art)
        }
    }

    /** A line saved with the old switch on (`art`) stays Background; one without it, or with a word this version doesn't know, is None, as is an app's widget. */
    @Test
    fun oldOddAndAppLines() {
        assertEquals(AlbumArt.BACKGROUND, WidgetCodec.decode("-|builtin:media|0|88|0|panel|6|plain|0|0||||art").single().art)
        assertEquals(AlbumArt.NONE, WidgetCodec.decode("-|builtin:media|0|88|0|panel|6|plain|0|0").single().art)
        assertEquals(AlbumArt.NONE, WidgetCodec.decode("-|builtin:media|0|88|0|panel|6|plain|0|0|||name").single().art)
        assertEquals(AlbumArt.NONE, WidgetCodec.decode("-|builtin:media|0|88|0|panel|6|plain|0|0||||blur").single().art)
        assertEquals(AlbumArt.NONE, WidgetCodec.decode("5|com.a/.W|0|88|0|panel|6|plain|0|0||||art").single().art)
        assertEquals(AlbumArt.NONE, WidgetCodec.decode("5|com.a/.W|0|88|0|panel|6|plain|0|0||||button").single().art)
    }

    /** A backup carries it only when not None, as `album-art`, and reads it back, also through JSON. */
    @Test
    fun backupsCarryIt() {
        val all = listOf(media(art = AlbumArt.BACKGROUND), media(column = 6, art = AlbumArt.BUTTON), media(column = 0).copy(topDp = 96))
        val exported = WidgetCodec.export(all)
        assertEquals(
            listOf("background", "button", null),
            exported.map { it[MediaArt.BACKUP] }
        )
        assertFalse(exported[2].containsKey(MediaArt.BACKUP))
        exported.forEach { assertFalse(it.containsKey(MediaArt.OLD_BACKUP)) }
        assertEquals(all, WidgetCodec.fromExport(exported))
        @Suppress("UNCHECKED_CAST")
        val read = Json.parse(Json.stringify(exported)) as List<Map<String, Any?>>
        assertEquals(all, WidgetCodec.fromExport(read))
    }

    /** An older backup's `art-background: true` is Background; without a key, or with anything else, None; an app's widget has none. */
    @Test
    fun olderBackupsAndOddValues() {
        assertEquals(
            listOf(
                AlbumArt.BACKGROUND,
                AlbumArt.BACKGROUND,
                AlbumArt.NONE,
                AlbumArt.NONE,
                AlbumArt.NONE,
                AlbumArt.NONE,
                AlbumArt.NONE,
            ),
            WidgetCodec.fromExport(
                listOf(
                    mapOf("provider" to "builtin:media", MediaArt.OLD_BACKUP to true),
                    mapOf("provider" to "builtin:media", MediaArt.OLD_BACKUP to "true"),
                    mapOf("provider" to "builtin:media"),
                    mapOf("provider" to "builtin:media", MediaArt.OLD_BACKUP to false),
                    mapOf("provider" to "builtin:media", MediaArt.OLD_BACKUP to 3),
                    mapOf("provider" to "builtin:media", MediaArt.BACKUP to "blur"),
                    mapOf("provider" to "com.a/.W", MediaArt.BACKUP to "background"),
                )
            ).map { it.art }
        )
    }
}
