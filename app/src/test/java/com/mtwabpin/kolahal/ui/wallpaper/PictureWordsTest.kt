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

    /** A passage is as large as it fits, in steps of a half. */
    @Test
    fun aPassageTakesTheLargestSizeThatFits() {
        fun size(limit: Float, most: Float = 100f) = PictureWords.textSize(most) { it <= limit }
        assertEquals("a short one isn't larger than this", 25f, size(200f))
        assertEquals(20.5f, size(20.9f))
        assertEquals("a long word holds it back", 17f, size(200f, most = 17.4f))
        assertEquals(14f, size(14f))
        assertEquals("a word too long even for the smallest is broken there", 14f, size(200f, most = 9f))
        assertEquals("too long at every size", null, size(13f))
    }

    /** One too long for its room ends at a whole sentence, with … after it. */
    @Test
    fun aPassageTooLongEndsAtAWholeSentence() {
        val text = "It is not down in any map. True places never are! So we go on, and look for them."
        fun cut(end: Int, of: String = text) = PictureWords.cut(of, end).let { PictureWords.ended(of.take(it) + "…", of, it) }
        assertEquals("It is not down in any map. True places never are! …", cut(60))
        assertEquals("the sentence that just fits stays", "It is not down in any map. True places never are! …", cut(49))
        assertEquals("It is not down in any map. …", cut(48))
        assertEquals("with no sentence's end in the second half, a whole word", "It is not down in…", cut(17))
        assertEquals("half a word goes", "It is not down…", cut(16))
        assertEquals("a comma before the … goes", "One, two…", cut(9, "One, two, three, four"))
        assertEquals("It is so. …", cut(12, "It is so.\n\nThen it was not."))
        assertEquals("letters without spaces", "我".repeat(20) + "…", cut(20, "我".repeat(50)))
        // Each cut is shorter than the last, down to nothing: the drawing ends.
        for (end in text.length - 1 downTo 1) assertTrue("$end", PictureWords.cut(text, end) in 1..end)
    }

    @Test
    fun aLineBreaksBetweenWords() {
        assertEquals(listOf("Such", "are", "thy", "thoughts."), PictureWords.pieces("Such are\nthy  thoughts."))
        assertTrue("no spaces, and still many pieces", PictureWords.pieces("我去森林是因为").size > 3)
        assertEquals(emptyList<String>(), PictureWords.pieces(" "))
    }

    /** Under the clock, and clear of the padlock, at both of the sizes Android shows it. */
    @Test
    fun aPassagesRoomIsUnderTheClock() {
        assertTrue(PictureWords.TALL_TOP < PictureWords.TEXT_TOP)
        assertTrue("the clock ends at a quarter", 0.5f + (PictureWords.TALL_TOP - 0.5f) * PictureWords.ZOOM >= 0.25f)
        assertTrue(PictureWords.TEXT_TOP < 1f - PictureWords.BOTTOM)
    }

    /** Each role is one of the colors a shader has, which the picture is made with. */
    @Test
    fun eachColorRoleHasItsColor() {
        val names = setOf("bg", "surface", "fg", "dim", "accent", "error", "warn", "good", "info", "link")
        for (role in StyledText.ColorRole.entries) assertTrue(role.name, PictureWords.colorName(role) in names)
    }
}
