// LAST_UPDATED: [2026-12-11 Fri 23:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.WidgetFeed
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetPage
import kotlin.math.roundToInt

/** The tag of the frame of Arrange widgets: the page being arranged, for tests. */
internal const val ARRANGE_FRAME_TAG = "arrange-frame"

/** The tag of the shader behind the cards in the frame, while it is drawn, for tests. */
internal const val FRAME_SHADER_TAG = "arrange-frame-shader"

/**
 * Home's page as Arrange widgets shows it: the page [pageWidth] by [pageHeight] pixels, as home's
 * window is, drawn at [scale] ([ArrangeFrame.scale]) in a frame [width] by [height] pixels.
 */
internal class FrameSize(val pageWidth: Int, val pageHeight: Int, val scale: Float) {
    val width: Int get() = (pageWidth * scale).roundToInt()
    val height: Int get() = (pageHeight * scale).roundToInt()
}

/**
 * The room a widgets page keeps on home, in pixels of the page: [top] for the strip ([belowWidgetsStrip]),
 * [bottom] for the navigation bar, and [left] and [right] for the insets at the sides.
 */
internal class PageInsets(val top: Int, val bottom: Int, val left: Int, val right: Int) {
    /** This room as padding, then the cards' side margin, and [vertical] above and below the cards. */
    @Composable
    fun Modifier.aroundCards(vertical: Dp = 0.dp): Modifier = with(LocalDensity.current) {
        absolutePadding(left.toDp(), top.toDp(), right.toDp(), bottom.toDp())
            .padding(horizontal = WidgetLayout.GAP_DP.dp, vertical = vertical)
    }
}

/** The room a widgets page keeps on home now ([PageInsets]): the strip, the navigation bar, the insets at the sides. */
@Composable
internal fun rememberPageInsets(): PageInsets {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val sides = sideInsets()
    return PageInsets(
        top = rememberStripSpan().bottom,
        bottom = WindowInsets.navigationBars.getBottom(density),
        left = sides.getLeft(density, direction),
        right = sides.getRight(density, direction),
    )
}

/**
 * One page in Arrange widgets, as home draws it, scaled down to the frame ([frame]): [page] is laid out
 * at home's size, from the top left corner, and drawn at the frame's scale, so a touch reaches it where
 * it shows. [ground], when given, is drawn under it the same way, and [under] between the two at the
 * screen's own size: the page's cards cover it. [overlay] is drawn over the page at the screen's own
 * size. Its corners are rounded; [round], when given, says how much, from 0 (square, as home's page)
 * to 1, and is read while drawing.
 */
@Composable
internal fun FramedPage(
    frame: FrameSize,
    modifier: Modifier = Modifier,
    round: (() -> Float)? = null,
    ground: (@Composable BoxScope.() -> Unit)? = null,
    under: @Composable BoxScope.() -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
    page: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val corners = if (round == null) Modifier.clip(RoundedCornerShape(ArrangeFrame.CORNER_DP.dp)) else Modifier.graphicsLayer {
        shape = RoundedCornerShape(ArrangeFrame.CORNER_DP.dp.toPx() * round().coerceIn(0f, 1f))
        clip = true
    }
    val scaled = Modifier
        // The page is larger than the frame: laid out from the frame's top left, in either direction.
        .wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
        .requiredSize(with(density) { frame.pageWidth.toDp() }, with(density) { frame.pageHeight.toDp() })
        .graphicsLayer {
            scaleX = frame.scale
            scaleY = frame.scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    Box(modifier.fillMaxSize().then(corners)) {
        if (ground != null) Box(scaled, content = ground)
        under()
        Box(scaled, content = page)
        overlay()
    }
}

/**
 * A widgets page's ground, as home draws it ([WidgetPanel]): the theme's color, as faint as
 * `widgets.wallpaper` ([wallpaper]) makes it over the phone's wallpaper, which the window shows; or the
 * page's own shader ([rememberPageShader]), which moves only while [moves]. [shaderTag] tags the shader.
 * Arrange widgets shows it, still or not: the shader is seen, and is proven there as on home.
 */
@Composable
internal fun PageGround(page: WidgetPage, wallpaper: Int, moves: Boolean, shaderTag: String? = null) {
    val shader = rememberPageShader(rememberPageBackground(page), moves, seen = true)
    Box(Modifier.fillMaxSize().page(wallpaper = wallpaper)) {
        if (shader != null) Box(
            Modifier
                .fillMaxSize()
                .background(Term.bg)
                .then(shader.look)
                .page(marked = true)
                .then(if (shaderTag != null) Modifier.testTag(shaderTag) else Modifier)
        )
    }
}

/**
 * A page beside the one being arranged ([page], called [title]), as home draws it, still: its ground
 * ([PageGround]) and its widgets ([panel]) where they are. Kolahal's cards are drawn as on a card's
 * settings page ([LocalArranging]): they take no taps and ask for no runs. An app's widget is a plain
 * box in its place. A tap arranges it ([onClick]); a screen reader hears its [title].
 * [target]: a held widget is over it, and a drop moves the widget there. It is lit in the accent, with
 * "Move to" and its title in the part that shows ([peek] wide): at its end edge when it is the page
 * before ([side] -1), at its start edge when it is the page after.
 */
@Composable
internal fun PagePeek(
    page: WidgetPage,
    title: String,
    panel: List<PlacedWidget>,
    feed: WidgetFeed,
    frame: FrameSize,
    insets: PageInsets,
    wallpaper: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    target: Boolean = false,
    side: Int = 1,
    peek: Dp = 0.dp,
) {
    val accent = MaterialTheme.colorScheme.primary
    FramedPage(
        frame,
        modifier,
        overlay = {
            Box(
                Modifier
                    .matchParentSize()
                    .testTag("arrange-peek $title")
                    .semantics { contentDescription = title }
                    .clickable(onClickLabel = "arrange", role = Role.Button, onClick = onClick)
            )
            if (target) Box(
                Modifier
                    .matchParentSize()
                    .background(accent.copy(alpha = 0.24f))
                    .dashedBorder(accent, 2.dp, ArrangeFrame.CORNER_DP.dp)
                    .testTag("arrange-drop $title"),
                contentAlignment = if (side < 0) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .widthIn(max = peek.coerceAtLeast(48.dp))
                        .padding(horizontal = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(
                        "Move to",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            PageGround(page, wallpaper, moves = false)
            Column(with(insets) { Modifier.fillMaxSize().aroundCards(vertical = 4.dp) }) {
                CompositionLocalProvider(LocalArranging provides true) {
                    WidgetGrid(WidgetLayout.GAP_DP.dp, Modifier.fillMaxWidth()) {
                        panel.forEach { w ->
                            key(w.key) {
                                Box(Modifier.gridPlace(w)) {
                                    if (w.source != null) SourceWidget(w, w.heightDp.dp, actions = null, feed = feed)
                                    else Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(w.heightDp.dp)
                                            .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The card where a new page would appear on home, while there are fewer than [com.mtwabpin.kolahal.widgets.WidgetPages.MAX]:
 * a dashed outline with + and "Add page". A tap adds a page ([onAdd]).
 * - [centered] says how far it is in the frame's place: 0 while it peeks at the side, 1 in the frame's
 *   place, and in between while a swipe or a held widget brings it in.
 * - Peeking, it shows the + alone, in the middle of the [peek] that shows: its end edge when it is before
 *   the frame ([side] -1), its start edge when it is after it.
 * - As it comes in, the + moves with it to the middle and "Add page" fades in under it, on one line from
 *   the start: the words never wrap at the side and then reflow, which looked jumpy. Screen readers
 *   hear "Add page" at the side too.
 */
@Composable
internal fun AddPageCard(centered: () -> Float, peek: Dp, onAdd: () -> Unit, side: Int = 1) {
    val corner = ArrangeFrame.CORNER_DP.dp
    // Read while laying out and drawing, so a swipe moves and redraws the card without composing it.
    fun c() = centered().coerceIn(0f, 1f)
    // The words come in over the second half of the way, as the card nears the frame's place.
    fun words() = ((c() - 0.5f) / 0.5f).coerceIn(0f, 1f)
    // At the side the + sits in the edge that peeks: the end before the frame, the start after it.
    val edge = if (side < 0) 1f else -1f
    val alignment = remember(edge, centered) {
        Alignment { size, space, direction -> BiasAlignment(edge * (1f - c()), 0f).align(size, space, direction) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(corner))
            .dashedBorder(MaterialTheme.colorScheme.outline, 2.dp, corner)
            .clickable(role = Role.Button, onClick = onAdd)
            .testTag("page-add"),
        contentAlignment = alignment,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            // As wide as the peek at the side, so the + is in its middle; its own width in the frame's place.
            // At least that wide, within what the card allows, as widthIn(min) would make it.
            modifier = Modifier.layout { measurable, constraints ->
                val least = (peek * (1f - c())).roundToPx().coerceAtLeast(0)
                val placeable = measurable.measure(constraints.constrain(Constraints(minWidth = least)))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
        ) {
            Icon(painterResource(R.drawable.ic_add), null, tint = MaterialTheme.colorScheme.primary)
            Text(
                "Add page",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .graphicsLayer { alpha = words() }
                    // Takes no width, so the column stays the +'s, and the words stay centered under it on
                    // one line; its height grows with [words], so the + rises from the middle as they come.
                    .layout { measurable, constraints ->
                        val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                        layout(0, (p.height * words()).roundToInt()) { p.place(-p.width / 2, 0) }
                    },
            )
        }
    }
}
