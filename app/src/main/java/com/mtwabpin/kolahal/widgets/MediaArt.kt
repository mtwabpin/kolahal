// LAST_UPDATED: [2026-11-30 Mon 17:06]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

/**
 * Where the Now playing card draws the track's cover ([PlacedWidget.art], [MediaArt]), chosen on its
 * settings page. [id] is its word in the stored line and in a backup; [label] its name on the page.
 */
enum class AlbumArt(val id: String, val label: String) {
    /** No cover anywhere: play or pause draws its plain icon, as with a track that has none. The default. */
    NONE("none", "None"),

    /** The cover is the face of play or pause. */
    BUTTON("button", "Play button"),

    /** The cover fills the card, behind the words and buttons. */
    BACKGROUND("background", "Background");

    companion object {
        /** The choice named [id], or null for a word this version doesn't know. */
        fun named(id: String?): AlbumArt? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Album art: the Now playing card's choice, on its settings page, of where the track's cover shows
 * ([PlacedWidget.art], [AlbumArt]). None by default: no cover; Play button: the cover is the face of
 * play or pause; Background: the cover behind the whole card.
 * - Background is the card's ground only while the track has a cover ([ground]). With none (nothing
 *   playing, "Last played" without a picture, an app that gives none), the card is as it is without one.
 * - In every look the card has: Plain, Tonal and Shape draw the cover behind the whole card,
 *   in its own corners; Split behind all its tiles. A small Split card is play or pause alone,
 *   whose face is the cover then ([onButton]).
 * - The cover behind the card takes the place of the one on play or pause: the same picture twice
 *   reads badly.
 */
object MediaArt {
    /** The choice's name on the settings page. */
    const val LABEL = "Album art"

    /** The line under it. */
    const val DETAIL = "Where the track's cover shows"

    /** The stored line's field: this word for Background (as it was kept before the choice had three values), Play button's [AlbumArt.id] for it, nothing for None. */
    const val STORED = "art"

    /** Its key in a backup's entry ([AlbumArt.id]), there only when not None. */
    const val BACKUP = "album-art"

    /** The key older backups have, `true` for Background. */
    const val OLD_BACKUP = "art-background"

    /** Whether the settings page offers the choice: for the built-in Now playing card ([builtin]) only. */
    fun offered(builtin: String?): Boolean = builtin == WidgetSource.MEDIA

    /**
     * Whether the cover is the card's ground: the choice is [AlbumArt.BACKGROUND], the track has a
     * cover ([cover]), and the card is not a small Split card, which is play or pause alone with the
     * cover as its face. [look] is the look the card is drawn in.
     */
    fun ground(art: AlbumArt, cover: Boolean, look: WidgetLook, box: WidgetSizes.Box): Boolean =
        art == AlbumArt.BACKGROUND && cover && !(look == WidgetLook.SPLIT && box == WidgetSizes.Box.SMALL)

    /**
     * Whether play or pause has the cover as its face: with [AlbumArt.BUTTON], or with
     * [AlbumArt.BACKGROUND] where the cover can't be the card's ground ([ground]). Never with None.
     */
    fun onButton(art: AlbumArt, cover: Boolean, look: WidgetLook, box: WidgetSizes.Box): Boolean =
        cover && when (art) {
            AlbumArt.NONE -> false
            AlbumArt.BUTTON -> true
            AlbumArt.BACKGROUND -> !ground(art, cover, look, box)
        }

    /** The stored line's word for [art] ([STORED]): empty for None. */
    fun write(art: AlbumArt): String = when (art) {
        AlbumArt.NONE -> ""
        AlbumArt.BUTTON -> AlbumArt.BUTTON.id
        AlbumArt.BACKGROUND -> STORED
    }

    /** The choice as the stored line's field holds it ([write]): None for nothing or a word this version doesn't know. */
    fun read(raw: Any?): AlbumArt = when (raw?.toString()?.trim()) {
        STORED -> AlbumArt.BACKGROUND
        AlbumArt.BUTTON.id -> AlbumArt.BUTTON
        else -> AlbumArt.NONE
    }

    /** The choice in a backup's entry [m]: its [BACKUP] key, else an older backup's [OLD_BACKUP] `true` as Background, else None. */
    fun fromBackup(m: Map<String, Any?>): AlbumArt =
        AlbumArt.named(m[BACKUP]?.toString()?.trim())
            ?: if (m[OLD_BACKUP] == true || m[OLD_BACKUP]?.toString()?.trim() == "true") AlbumArt.BACKGROUND else AlbumArt.NONE
}
