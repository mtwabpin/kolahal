// LAST_UPDATED: [2026-12-22 Tue 21:48]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A tall, narrow card: about one cell wide and two rows or more high. Its height makes it a large card
 * ([com.mtwabpin.kolahal.widgets.WidgetSizes.box]), but a large card's layout puts things side by side, and here
 * nothing fits beside anything. A body asks [isNarrow] with the room it measured, and puts them one under the other.
 */
internal object NarrowCard {
    /** A body under this width has no room for two things side by side. One cell leaves 56 to 88 dp, two cells 152 or more. */
    private val WIDTH = 120.dp

    /** From this height there is room to stack. A card of one row stays as it is. */
    private val HEIGHT = 120.dp

    /** Whether a body [width] by [height], inside the card's padding, is tall and narrow. */
    fun isNarrow(width: Dp, height: Dp): Boolean = width < WIDTH && height >= HEIGHT
}

/**
 * [first] with [second] after it on one line, [gap] apart; or under it, at
 * the start, when the two are wider than the room. For a number and its unit, or a word and a short value.
 */
@Composable
internal fun BesideOrUnder(
    modifier: Modifier = Modifier,
    gap: Dp = 4.dp,
    centered: Boolean = false,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
) {
    Layout(contents = listOf(first, second), modifier = modifier) { (firsts, seconds), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val between = gap.roundToPx()
        val wanted = firsts.sumOf { it.maxIntrinsicWidth(constraints.maxHeight) } + between +
                seconds.sumOf { it.maxIntrinsicWidth(constraints.maxHeight) }
        val a = firsts.map { it.measure(loose) }
        val b = seconds.map { it.measure(loose) }
        val aWidth = a.maxOfOrNull { it.width } ?: 0
        val bWidth = b.maxOfOrNull { it.width } ?: 0
        val aHeight = a.maxOfOrNull { it.height } ?: 0
        val bHeight = b.maxOfOrNull { it.height } ?: 0
        if (wanted <= constraints.maxWidth) {
            val height = maxOf(aHeight, bHeight)
            layout(constraints.constrainWidthTo(aWidth + between + bWidth), height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
                a.forEach { it.placeRelative(0, Alignment.CenterVertically.align(it.height, height)) }
                b.forEach { it.placeRelative(aWidth + between, Alignment.CenterVertically.align(it.height, height)) }
            }
        } else {
            val width = constraints.constrainWidthTo(maxOf(aWidth, bWidth))
            layout(width, (aHeight + bHeight).coerceIn(constraints.minHeight, constraints.maxHeight)) {
                a.forEach { it.placeRelative(if (centered) (width - it.width) / 2 else 0, 0) }
                b.forEach { it.placeRelative(if (centered) (width - it.width) / 2 else 0, aHeight) }
            }
        }
    }
}

private fun androidx.compose.ui.unit.Constraints.constrainWidthTo(width: Int) = width.coerceIn(minWidth, maxWidth)
