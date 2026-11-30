package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A list row's picture: its size for each row, which looks and sizes draw it, and the letter that stands in. */
class RowPicturesTest {
    /** The row's height less 12 dp, from 24 to 40 dp; 24 under 200 dp wide. */
    @Test
    fun aPlainPictureFollowsTheRowsHeight() {
        assertEquals(32, RowPictures.plainDp(44f, 360f))
        assertEquals(24, RowPictures.plainDp(32f, 360f))
        assertEquals(24, RowPictures.plainDp(20f, 360f))
        assertEquals(40, RowPictures.plainDp(56f, 360f))
        assertEquals(40, RowPictures.plainDp(80f, 360f))
        assertEquals(37, RowPictures.plainDp(49.5f, 360f))
        // A narrow list keeps its words.
        assertEquals(24, RowPictures.plainDp(56f, 199f))
        assertEquals(44 - 12, RowPictures.plainDp(44f, 200f))
    }

    /** Every look in a large card: Plain and Tonal by the row, Split 28, Shape its rank's size, Bold its first row 40. */
    @Test
    fun whichLooksDrawAPicture() {
        val large = WidgetSizes.Box.LARGE
        fun side(look: WidgetLook, box: WidgetSizes.Box = large, first: Boolean = false) =
            RowPictures.sideDp(look, box, rowDp = 44f, widthDp = 360f, rankDp = 32, first = first)
        assertEquals(32, side(WidgetLook.PLAIN))
        assertEquals(32, side(WidgetLook.TONAL))
        assertEquals(28, side(WidgetLook.SPLIT))
        assertEquals(32, side(WidgetLook.SHAPE))
        assertEquals(40, side(WidgetLook.BOLD, first = true))
        // Bold's lines have no icons, and no pictures.
        assertNull(side(WidgetLook.BOLD))
        // 1×1 and wide cards: no pictures in any look.
        for (look in WidgetLook.entries) for (box in listOf(WidgetSizes.Box.SMALL, WidgetSizes.Box.WIDE)) {
            assertNull("$look $box", side(look, box, first = true))
        }
    }

    /** The first letter or digit as the title reads, in capitals; else its first character as seen. */
    @Test
    fun theLetterThatStandsIn() {
        assertEquals("R", RowPictures.letter("rail line extension"))
        assertEquals("L", RowPictures.letter("  “Library” adds late hours"))
        assertEquals("4", RowPictures.letter("#42 in the queue"))
        assertEquals("É", RowPictures.letter("école"))
        assertEquals("Ж", RowPictures.letter("журнал"))
        assertEquals("ß", RowPictures.letter("ßtraße"))
        // A letter beyond the first 65,536.
        assertEquals("𝐀", RowPictures.letter("𝐀bc"))
        // Styles are no letters.
        assertEquals("B", RowPictures.letter(StyledText.wrap(StyledText.Style.BOLD, "big") + " news"))
        // No letter at all: the first emoji, with its parts.
        assertEquals("👍🏽", RowPictures.letter("👍🏽👍🏽"))
        assertEquals("", RowPictures.letter("   "))
    }
}
