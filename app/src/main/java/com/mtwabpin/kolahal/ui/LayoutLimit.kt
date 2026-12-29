// REVIEWED: no
package com.mtwabpin.kolahal.ui

/**
 * The largest fixed width or height a part of a screen gets, in pixels. Compose keeps a size in 18 bits
 * and throws for one of 262,143 or more, so what grows with its text (a log line, a card on a plugin's page)
 * ends here.
 */
internal const val MAX_LAYOUT_PX = 250_000
