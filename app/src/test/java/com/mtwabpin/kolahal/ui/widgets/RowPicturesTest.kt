// LAST_UPDATED: [2026-12-04 Fri 16:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.data.StyledText
import org.junit.Assert.assertEquals
import org.junit.Test

/** A list row's picture: its size in a Plain or Tonal row, and the letter that stands in. */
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
