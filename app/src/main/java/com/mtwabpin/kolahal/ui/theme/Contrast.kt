// LAST_UPDATED: [2026-12-24 Thu 20:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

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

private const val STEPS = 20
