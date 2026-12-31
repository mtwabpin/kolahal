// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** The contrast of two colors, from 1 (the same) to 21 (black on white), as WCAG counts it. */
fun contrastRatio(a: Color, b: Color): Float {
    val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (hi + 0.05f) / (lo + 0.05f)
}

/**
 * The one of [first] and [second] with the more contrast on [background]: [first] unless [second]
 * has more. What a scheme's on-colors are made of ([schemeFrom]).
 */
fun readableOn(background: Color, first: Color, second: Color): Color =
    if (contrastRatio(second, background) > contrastRatio(first, background)) second else first

/** The least contrast of words with what is behind them, and of a control's edge or ground with what is around it (WCAG AA). */
const val WORDS_CONTRAST = 4.5f
const val EDGE_CONTRAST = 3f

/**
 * [color] as it reads on [background]: itself when its contrast there is at least [least], else mixed with as little white or
 * black as it takes. It goes the way it differs from the background already (a lighter color gets lighter), unless only the
 * other way gets there. For a color of the theme on a ground it wasn't made for: the muted text on a tinted card.
 */
fun legibleOn(background: Color, color: Color, least: Float): Color {
    if (contrastRatio(color, background) >= least) return color
    val own = if (color.luminance() >= background.luminance()) Color.White else Color.Black
    val other = if (own == Color.White) Color.Black else Color.White
    val end = if (contrastRatio(own, background) >= least) own else other
    return (1..STEPS).map { lerp(color, end, it / STEPS.toFloat()) }.firstOrNull { contrastRatio(it, background) >= least } ?: end
}

private const val STEPS = 50

/**
 * The scheme's word colors as they read on [ground], each with [WORDS_CONTRAST] at least ([legibleOn]): for words on a tint,
 * such as a card in the theme's color. The scheme's own are made for the page.
 * - [grey] stays quieter than [title], which goes further from the ground where the theme's own would be as near to it.
 */
internal data class WordsOn(val ground: Color, val title: Color, val grey: Color, val accent: Color, val error: Color)

internal fun wordsOn(scheme: ColorScheme, ground: Color): WordsOn {
    val grey = legibleOn(ground, scheme.onSurfaceVariant, WORDS_CONTRAST)
    return WordsOn(
        ground,
        title = legibleOn(ground, readableOn(ground, scheme.onSurface, scheme.surface), contrastRatio(grey, ground) * OVER_GREY),
        grey = grey,
        accent = legibleOn(ground, scheme.primary, WORDS_CONTRAST),
        error = legibleOn(ground, scheme.error, WORDS_CONTRAST),
    )
}

/**
 * [scheme] for what is on [ground]: its grey and its red are the ones that read there ([wordsOn]). The same scheme where
 * both read already. No other color of it changes.
 */
internal fun schemeOn(scheme: ColorScheme, ground: Color): ColorScheme {
    val words = wordsOn(scheme, ground)
    return if (words.grey == scheme.onSurfaceVariant && words.error == scheme.error) scheme
    else scheme.copy(onSurfaceVariant = words.grey, error = words.error)
}

/**
 * [color], one of the theme that [WordsOn] doesn't have, as words in it read on [ground] ([legibleOn]). Worked out again only when
 * one of the two changes.
 */
@Composable
internal fun rememberLegible(ground: Color, color: Color): Color = remember(ground, color) { legibleOn(ground, color, WORDS_CONTRAST) }

/** How many times the contrast of the grey words a title has at least. */
private const val OVER_GREY = 1.2f

/** [wordsOn] in the theme here, worked out again only when the theme or [ground] changes. */
@Composable
internal fun rememberWordsOn(ground: Color): WordsOn {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme, ground) { wordsOn(scheme, ground) }
}
