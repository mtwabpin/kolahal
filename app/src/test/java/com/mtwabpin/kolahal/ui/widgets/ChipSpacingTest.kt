// LAST_UPDATED: [2026-12-12 Sat 09:26]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.text.buildAnnotatedString
import com.mtwabpin.kolahal.ui.home.TAG_CHIP
import org.junit.Assert.assertEquals
import org.junit.Test

/** The room a list row's text keeps around its tags' chips ([spacedChips]). */
class ChipSpacingTest {
    /** "words" then each of [tags] as a chip, straight after the one before, as `fmt.tag` makes them. */
    private fun text(words: String, vararg tags: String) = buildAnnotatedString {
        append(words)
        for (tag in tags) {
            val start = length
            append(tag)
            addStringAnnotation(TAG_CHIP, "-1", start, length)
        }
    }

    private fun chips(text: androidx.compose.ui.text.AnnotatedString) =
        text.getStringAnnotations(TAG_CHIP, 0, text.length).map { text.text.substring(it.start, it.end) }

    /** A chip right after a word, or after another chip, gets an en space before it; the chips keep their words. */
    @Test
    fun aChipKeepsClearOfWhatIsBeforeIt() {
        val spaced = spacedChips(text("2 h", "nix", "devops"))
        assertEquals("2 h nix devops", spaced.text)
        assertEquals(listOf("nix", "devops"), chips(spaced))
    }

    /** A plain space before a chip becomes the en space: the gap is the same with or without it. */
    @Test
    fun aSpaceBeforeAChipBecomesTheWiderOne() {
        assertEquals("Every 7 days 4 days over", spacedChips(text("Every 7 days ", "4 days over")).text)
    }

    /** A text that starts with a chip starts with a thin space, so the chip's edge lines up with the column. */
    @Test
    fun aChipAtTheStartIsInset() {
        val spaced = spacedChips(text("", "v0.11.5"))
        assertEquals(" v0.11.5", spaced.text)
        assertEquals(listOf("v0.11.5"), chips(spaced))
        // No chip: the text as it was.
        assertEquals("Plain", spacedChips(text("Plain")).text)
    }
}
