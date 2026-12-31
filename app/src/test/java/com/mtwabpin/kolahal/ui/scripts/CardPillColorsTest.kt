// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.ui.reminders.timeColors
import com.mtwabpin.kolahal.ui.theme.EDGE_CONTRAST
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.WORDS_CONTRAST
import com.mtwabpin.kolahal.ui.theme.contrastRatio
import com.mtwabpin.kolahal.ui.theme.legibleOn
import com.mtwabpin.kolahal.ui.theme.schemeFrom
import com.mtwabpin.kolahal.ui.theme.schemeOn
import com.mtwabpin.kolahal.ui.theme.wordsOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The pills ([accessPillColors]) and the words ([wordsOn]) on a plugin's card read on the card of a plugin that is on and of one
 * that is off, and words in the theme's colors read on the app's other tints.
 */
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

    /** A filled pill has the words of the theme's other filled buttons: its ground moves, so light words never turn dark. */
    @Test
    fun aFilledPillKeepsItsWords() = cards { what, s, card ->
        val pill = accessPillColors(s, card, on = true)
        assertEquals(what, s.onPrimary, pill.words)
        assertEquals(what, s.onPrimary.luminance() > s.primary.luminance(), pill.words.luminance() > pill.ground.luminance())
    }

    /** Words on a tint stay on the side of it they were made for: what is darker than its ground doesn't turn light, nor the other way. */
    @Test
    fun noWordChangesSides() {
        val turned = mutableListOf<String>()
        grounds { what, s, ground ->
            val on = wordsOn(s, ground)
            for ((word, from, to) in listOf(
                Triple("grey", s.onSurfaceVariant, on.grey), Triple("accent", s.primary, on.accent), Triple("error", s.error, on.error),
            )) {
                val far = contrastRatio(from, ground) >= 1.5f
                if (far && (from.luminance() > ground.luminance()) != (to.luminance() > ground.luminance())) turned += "$what, $word"
            }
        }
        assertEquals("", turned.joinToString("\n"))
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

    /** Every theme with each ground that words in the theme's own colors are on. */
    private fun grounds(check: (what: String, scheme: androidx.compose.material3.ColorScheme, ground: Color) -> Unit) {
        cards(check)
        for (name in Keys.BUILT_IN_THEMES) for (dark in listOf(true, false)) {
            val palette = Palettes.named(name, dark)
            val s = schemeFrom(palette)
            for ((where, ground) in listOf(
                "the Assistant's problem" to s.errorContainer,
                "a tonal button and a chosen chip" to s.secondaryContainer,
                "a row, a dialog or a box" to s.surfaceContainerHigh,
                "a sheet or a menu" to s.surfaceContainerLow,
                "the panel over a picture" to s.surfaceContainer,
                "a chip on a todo's row" to s.surfaceContainerHighest,
                "the long-press sheet" to palette.surface,
                "a time in a reminder" to timeColors(s).second.compositeOver(s.surfaceContainerHigh),
            )) check("$name, ${if (dark) "dark" else "light"}, $where", s, ground)
        }
    }

    @Test
    fun wordsReadOnEveryGround() = grounds { what, s, ground ->
        val on = wordsOn(s, ground)
        for ((word, color) in listOf("title" to on.title, "grey" to on.grey, "accent" to on.accent, "error" to on.error)) {
            assertContrast("$what, $word", color, ground, WORDS_CONTRAST)
        }
    }

    /** On a sheet, a dialog, a menu or a box only a grey or a red that doesn't read there changes; every other color is the theme's. */
    @Test
    fun aGroundChangesOnlyItsGreyAndItsRed() = grounds { what, s, ground ->
        val on = schemeOn(s, ground)
        for ((from, to) in listOf(s.onSurfaceVariant to on.onSurfaceVariant, s.error to on.error)) {
            assertContrast(what, to, ground, WORDS_CONTRAST)
            if (contrastRatio(from, ground) >= WORDS_CONTRAST) assertEquals(what, from, to)
        }
        for ((from, to) in listOf(s.primary to on.primary, s.onSurface to on.onSurface, s.outline to on.outline, s.onError to on.onError)) {
            assertEquals(what, from, to)
        }
    }

    /** The default theme's dark version reads on every sheet, dialog, menu and box as it is. */
    @Test
    fun rosePineDarkStaysAsItIs() {
        val palette = Palettes.named("rose-pine", true)
        val s = schemeFrom(palette)
        for (ground in listOf(s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh, palette.surface)) assertSame(s, schemeOn(s, ground))
    }

    @Test
    fun greyIsQuieterThanTheTitle() = grounds { what, s, ground ->
        val on = wordsOn(s, ground)
        val title = contrastRatio(on.title, ground)
        val grey = contrastRatio(on.grey, ground)
        assertTrue("$what: title $title, grey $grey", title >= grey * 1.15f)
    }

    /** The accent keeps its hue and most of its color, and so does an error; a theme without a color of its own (mono) has none to keep. */
    @Test
    fun theAccentStaysTheAccent() = grounds { what, s, ground ->
        val on = wordsOn(s, ground)
        for ((from, to) in listOf(s.primary to on.accent, s.error to on.error)) {
            val (hue, strength) = hueAndStrength(from)
            if (strength < 0.03) continue
            val (hueNow, strengthNow) = hueAndStrength(to)
            assertTrue("$what: hue $hue, now $hueNow", abs((hue - hueNow + 540) % 360 - 180) < 5)
            assertTrue("$what: strength $strength, now $strengthNow", strengthNow >= strength * 0.3)
        }
        val accent = hueAndStrength(on.accent).second
        if (hueAndStrength(s.primary).second >= 0.03) {
            assertTrue("$what: accent $accent beside grey", accent > hueAndStrength(on.grey).second)
        }
    }

    /** The words of a time in a reminder's field are the accent, read on its own tint. */
    @Test
    fun aTimeInAReminderReads() = cards { what, s, _ ->
        val (words, tint) = timeColors(s)
        assertContrast(what, words, tint.compositeOver(s.surfaceContainerHigh), WORDS_CONTRAST)
    }

    /** [color]'s hue in degrees and how far it is from grey, in Oklab. */
    private fun hueAndStrength(color: Color): Pair<Double, Double> {
        val c = color.convert(ColorSpaces.Oklab)
        return Math.toDegrees(atan2(c.blue.toDouble(), c.green.toDouble())) to hypot(c.green.toDouble(), c.blue.toDouble())
    }
}
