// LAST_UPDATED: [2026-12-24 Thu 20:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.ui.graphics.Color
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.ui.theme.EDGE_CONTRAST
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.WORDS_CONTRAST
import com.mtwabpin.kolahal.ui.theme.contrastRatio
import com.mtwabpin.kolahal.ui.theme.legibleOn
import com.mtwabpin.kolahal.ui.theme.schemeFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pills on a plugin's card ([accessPillColors], [legibleOn]) read on the card of a plugin that is on and of one that is off. */
class CardPillColorsTest {
    /** Every theme in its dark and its light version, with both colors a card has. */
    private fun cards(check: (what: String, scheme: androidx.compose.material3.ColorScheme, card: Color) -> Unit) {
        for (name in Keys.BUILT_IN_THEMES) for (dark in listOf(true, false)) {
            val s = schemeFrom(Palettes.named(name, dark))
            for ((state, card) in listOf("on" to s.primaryContainer, "off" to s.surfaceContainerLow)) {
                check("$name, ${if (dark) "dark" else "light"}, a plugin that is $state", s, card)
            }
        }
    }

    private fun assertContrast(what: String, a: Color, b: Color, least: Float) =
        assertTrue("$what: ${contrastRatio(a, b)}", contrastRatio(a, b) >= least)

    @Test
    fun anAccessPillReadsInBothStates() = cards { what, s, card ->
        for (on in listOf(true, false)) {
            val pill = accessPillColors(s, card, on)
            val ground = if (pill.ground == Color.Transparent) card else pill.ground
            assertContrast("$what, pill $on, its words", pill.words, ground, WORDS_CONTRAST)
            // By its ground or by its edge, whichever it has.
            assertContrast("$what, pill $on, on the card", if (pill.edge == Color.Transparent) ground else pill.edge, card, EDGE_CONTRAST)
        }
    }

    /** A color that reads is left as it is; one that doesn't changes, also where only the other way is far enough. */
    @Test
    fun aColorChangesOnlyWhereItMust() {
        assertEquals(Color.White, legibleOn(Color.Black, Color.White, WORDS_CONTRAST))
        cards { what, s, card ->
            for (color in listOf(s.primary, s.outline, s.onSurfaceVariant, card)) {
                val legible = legibleOn(card, color, WORDS_CONTRAST)
                assertContrast(what, legible, card, WORDS_CONTRAST)
                if (contrastRatio(color, card) >= WORDS_CONTRAST) assertEquals(what, color, legible)
            }
        }
        // A little lighter than a light ground: white is too near, so it gets darker.
        assertContrast("light on light", legibleOn(Color(0xFFDDDDDD), Color(0xFFEEEEEE), WORDS_CONTRAST), Color(0xFFDDDDDD), WORDS_CONTRAST)
    }
}
