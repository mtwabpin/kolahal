// LAST_UPDATED: [2026-12-23 Wed 13:22]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import com.mtwabpin.kolahal.data.StyledText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a picture's words go ([PictureWords]). */
class PictureWordsTest {
    @Test
    fun theWordsGrowWithTheScreensShorterFit() {
        assertEquals(1f, PictureWords.scale(360, 800))
        assertEquals(3f, PictureWords.scale(1080, 2400))
        assertEquals("a longer screen has no larger words", 3f, PictureWords.scale(1080, 2700))
        assertEquals("a wide one is held by its height", 2f, PictureWords.scale(1600, 1600))
    }

    /** Android shows the picture as it is, or enlarged about its center: the words keep their room both ways. */
    @Test
    fun theWordsKeepTheirRoomWhereAndroidEnlargesThePicture() {
        // Where a point at [part] of a side is seen at [zoom], as a part of that side.
        fun seen(part: Float, zoom: Float) = 0.5f + (part - 0.5f) * zoom
        for ((width, height) in listOf(1080 to 2400, 1080 to 2340, 1440 to 3120, 720 to 1600, 1600 to 1600, 1840 to 2208)) {
            val scale = PictureWords.scale(width, height)
            val side = PictureWords.side(width, scale) / width
            for (zoom in listOf(1f, PictureWords.ZOOM)) {
                val margin = seen(side, zoom) * width / scale
                assertTrue("$width × $height at $zoom: a margin of $margin", margin >= PictureWords.SIDE - 0.01f)
                // The padlock and the shortcuts are in the lowest fifth.
                val foot = seen(1f - PictureWords.BOTTOM, zoom)
                assertTrue("$width × $height at $zoom: the foot at $foot", foot <= 0.8f)
            }
        }
        assertEquals(24f, seen(PictureWords.side(1080, 3f) / 1080, 1.1f) * 360, 0.01f)
        assertEquals("the margin of the picture itself", 38.2f, PictureWords.side(1080, 3f) / 3, 0.05f)
    }

    /** JetBrains Mono's letters are all 0.6 of the text size wide. An element's symbol has its full size; a long value shrinks to its line. */
    @Test
    fun aLongValueGetsSmaller() {
        val scale = 3f
        val room = (1080 - 2 * PictureWords.side(1080, scale)).toInt()
        fun wide(letters: Int, size: Float) = letters * (0.6f + PictureWords.VALUE_SPACING) * size
        fun size(letters: Int) = PictureWords.valueSize(wide(letters, PictureWords.VALUE * scale), room, scale)
        for (letters in 1..8) assertEquals("$letters letters", 180f, size(letters))
        for (letters in 9..28) assertTrue("$letters letters", size(letters) < 180f && wide(letters, size(letters)) <= room)
        assertEquals("no smaller than this: the line then ends in …", PictureWords.VALUE_LEAST * scale, size(40))
    }

    /** Each role is one of the colors a shader has, which the picture is made with. */
    @Test
    fun eachColorRoleHasItsColor() {
        val names = setOf("bg", "surface", "fg", "dim", "accent", "error", "warn", "good", "info", "link")
        for (role in StyledText.ColorRole.entries) assertTrue(role.name, PictureWords.colorName(role) in names)
    }
}
