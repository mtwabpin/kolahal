// LAST_UPDATED: [2026-12-17 Thu 15:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

import androidx.compose.ui.graphics.Color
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
