// LAST_UPDATED: [2026-12-27 Sun 14:02]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.WidgetLayout
import kotlin.math.roundToInt

/** How the card shows on its settings page ([CardPreview]). Heights in dp. */
internal object PreviewFit {
    /** The space over and under the card, together. */
    const val AROUND_DP = 24

    /** What shows of the settings under a card as tall as the page: the line under it and the first heading. */
    const val PEEK_DP = 72

    /** The least height a card is scaled down to, for want of room or by the scroll. */
    const val LEAST_DP = 88f

    /** The card's share of the page's room, with the space around it, once the page is scrolled. */
    const val SCROLLED_SHARE = 0.32f

    /**
     * How much the card, [width] by [height] dp, is drawn scaled down so all of it shows in a room [roomWidth]
     * by [roomHeight] dp: 1 when it fits at its real size, less when it doesn't. It keeps the card's shape.
     */
    fun scale(width: Float, height: Float, roomWidth: Float, roomHeight: Float): Float {
        if (width <= 0f || height <= 0f) return 1f
        return minOf(1f, roomWidth / width, roomHeight / height).coerceAtLeast(0f)
    }

    /** The line under the card, with the space it needs: all that is under a card in a [short window][SHORT_WINDOW]. */
    const val LINE_DP = 32

    /**
     * The height a card may have at the page's top, in a page with [room] between its bars. In a [short] window the
     * card scrolls with the page and may take all of it but its line.
     */
    fun atTop(room: Float, short: Boolean): Float =
        maxOf(room - AROUND_DP - (if (short) LINE_DP else PEEK_DP), LEAST_DP)

    /** What a card drawn [height] tall at the top loses while the page scrolls: 0 for a low one, which keeps its size. */
    fun loss(height: Float, room: Float): Float = maxOf(height - maxOf(room * SCROLLED_SHARE - AROUND_DP, LEAST_DP), 0f)
}

/**
 * The card's height as the page [scroll]s: each pixel scrolled takes one off the card, up to [most]. The card
 * ([CardPreview]) and the list under it ([underShrinking]) read the same number, so the settings move with the
 * finger from the first pixel on, and the end of the scroll stays where it is.
 */
@Stable
internal class CardShrink(val scroll: ScrollState) {
    /** What the card loses at most, in pixels. */
    var most by mutableIntStateOf(0)

    /** What it has lost now, in pixels. Read it while measuring, not while composing. */
    val now: Int get() = minOf(scroll.value, most)
}

/**
 * For the content of the list under a card that shrinks, inside its scroll. The list begins higher by what the card
 * has lost, so its content begins lower by as much: it moves by the scroll alone.
 */
internal fun Modifier.underShrinking(shrink: CardShrink): Modifier = layout { measurable, constraints ->
    val content = measurable.measure(constraints)
    val lost = shrink.now
    layout(content.width, content.height + lost) { content.place(0, lost) }
}

/**
 * The card [w] on a page [pageDp] wide, live, on the page's ground. It is at its real size, or, taller than [fitDp],
 * drawn scaled down to that height ([PreviewFit]), laid out at its real size, so it looks as on the page.
 * With [shrink], it shrinks as the page scrolls, down to its share of the page's [roomDp], and a drag on it scrolls
 * the page. It takes no taps; a screen reader hears it as the card says itself.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // motionScheme
@Composable
internal fun CardPreview(w: PlacedWidget, pageDp: Int, fitDp: Float, roomDp: Float, shrink: CardShrink?, vm: TerminalViewModel) {
    // A new size grows or shrinks the card with the theme's spatial motion; at once with animations off.
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
    val width by animateDpAsState(WidgetLayout.widthDp(pageDp, w.span).dp, spatial, label = "card width")
    val height by animateDpAsState(w.heightDp.dp, spatial, label = "card height")
    val fit = PreviewFit.scale(width.value, height.value, pageDp.toFloat(), fitDp)
    val most = with(LocalDensity.current) { PreviewFit.loss(height.value * fit, roomDp).dp.roundToPx() }
    if (shrink != null) SideEffect { shrink.most = most }
    val drag = if (shrink == null) Modifier else Modifier.scrollable(
        shrink.scroll,
        Orientation.Vertical,
        reverseDirection = true, // as verticalScroll: a drag up shows what is further down
    )
    // The card alone on the page, no stage around it: its corners are the ones widgets.corners gives every
    // card ([rememberCardCorners]), and a frame of other corners around it would say otherwise.
    Box(
        Modifier
            .fillMaxWidth()
            .then(drag)
            .testTag("widget-preview")
            .padding(horizontal = WidgetLayout.GAP_DP.dp, vertical = (PreviewFit.AROUND_DP / 2).dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier
                .testTag("widget-preview-card")
                .layout { measurable, _ ->
                    val card = measurable.measure(Constraints.fixed(width.roundToPx().coerceAtLeast(0), height.roundToPx().coerceAtLeast(0)))
                    val shown = ((card.height * fit).roundToInt() - (shrink?.now ?: 0)).coerceAtLeast(0)
                    val scale = if (card.height == 0) 1f else shown.toFloat() / card.height
                    layout((card.width * scale).roundToInt(), shown) {
                        card.placeWithLayer(0, 0) {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                    }
                }
        ) {
            // A shape or a color chosen below settles here as on the widgets page.
            CompositionLocalProvider(LocalArranging provides true) {
                SourceWidget(w, height, actions = null, feed = vm.widgetFeed)
            }
        }
    }
}

/** The line under the card. It scrolls with the settings, as a card that has shrunk isn't at its size any more. */
@Composable
internal fun PreviewLine() {
    Text(
        WidgetSettingsWords.PREVIEW,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    )
}
