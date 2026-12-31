// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.time.ZoneOffset
import kotlin.math.roundToInt

// ---- shared by buttons and toggles ----------------------------------------------------------

/** A button or a switch grows with its cell up to this height. A taller cell leaves room around it. */
private val MAX_CONTROL = 64.dp

/** The widest a button or a switch gets beside others, and one alone with [cardLayouts]: it fills a 4×1 card on a phone, but not a tablet's. */
private val MAX_CONTROL_WIDTH = 200.dp
private val MAX_LONE_WIDTH = 400.dp

/** From this width, a button has its icon and its label side by side. */
private val SIDE_BY_SIDE = 104.dp

/** From this height, a button has a label of two lines, or a second line under its label. */
internal val TWO_LINES = 56.dp

/**
 * From this height, a button has its icon over its label: 50 dp, and more with a large font. It is
 * the line of an emoji, the line of the label, and a little room.
 */
private val iconOverLabel: Dp
    @Composable get() = with(LocalDensity.current) { 44.sp.toDp() } + 6.dp

/**
 * What a Material button inside a card does with a press that is held. A Material button takes the
 * press before the card does and has no long-press of its own. So a long-press on a card full of
 * buttons would do nothing.
 * - [held] is true after a press was held for the long-press time. The card's long-press has run
 *   then, and the click that follows the release must do nothing: [click] swallows it.
 */
internal class CardPress {
    var held = false

    /** Runs [action] for a click, unless the click ends a long-press. */
    fun click(action: () -> Unit) {
        if (held) held = false else action()
    }
}

/**
 * Watches the presses of the button that uses [source]. A press held for the long-press time opens
 * what the card's long-press opens ([LocalCardLongPress]), as a long-press on a list's row does.
 * Nothing runs until a finger is on the button, and the wait ends when the finger lifts or leaves.
 */
@Composable
internal fun cardPress(source: InteractionSource): CardPress {
    val press = remember { CardPress() }
    val longPress = LocalCardLongPress.current
    if (longPress != null) {
        val onLongPress by rememberUpdatedState(longPress)
        val timeout = LocalViewConfiguration.current.longPressTimeoutMillis
        val haptics = currentHaptics()
        LaunchedEffect(source, timeout) {
            // collectLatest: a release or a cancel arrives as the next interaction, and ends the wait.
            source.interactions.collectLatest { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        press.held = false
                        delay(timeout)
                        press.held = true
                        haptics.play(Haptic.PRESS)
                        onLongPress()
                    }
                    // The press ended with no click (the finger left, or another screen opened): there is no click to swallow.
                    is PressInteraction.Cancel -> press.held = false
                    else -> {}
                }
            }
        }
    }
    return press
}

/** What a screen reader says a tap does ("double-tap to …"), from the action's `label`. The button keeps its own click. */
private fun Modifier.tapLabel(label: String?): Modifier =
    if (label == null) this else semantics { onClick(label = label, action = null) }

/**
 * Lays [count] buttons or switches out as a grid ([WidgetWords.grid]): fewer of them in a small
 * box, never smaller ones, and as many rows as a tall box holds. [cell] draws item `index` to fill a cell `width` by `height`.
 * - The grid sits in the middle of the box. A cell is at most [MAX_CONTROL_WIDTH] wide; with
 *   [cardLayouts] one item alone fills its row, as in Split, up to [MAX_LONE_WIDTH].
 * - A box lower than one row (a large font makes the card's title line taller) does not press the
 *   row under 48 dp. The row keeps its height and reaches down into the card's padding.
 * - With nothing to lay out it says "Nothing to show": a built-in card can have no buttons yet.
 * - A button held down widens, and the ones beside it in its row narrow ([giveWayWeight]).
 */
@Composable
private fun ControlGrid(
    count: Int,
    maxColumns: Int,
    small: Boolean,
    cell: @Composable (index: Int, width: Dp, height: Dp) -> Unit
) {
    if (count <= 0) {
        QuietLine(WidgetWords.NOTHING, small)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val grid =
            WidgetWords.grid(count, maxWidth.value.toInt(), maxHeight.value.toInt(), maxColumns)
        val gap = WidgetWords.CONTROL_GAP_DP.dp
        val width =
            ((maxWidth - gap * (grid.columns - 1)) / grid.columns).coerceAtMost(if (count == 1 && cardLayouts) MAX_LONE_WIDTH else MAX_CONTROL_WIDTH)
        val rowWidth = width * grid.columns + gap * (grid.columns - 1)
        val height = ((maxHeight - gap * (grid.rows - 1)) / grid.rows).coerceIn(
            WidgetWords.CONTROL_DP.dp,
            MAX_CONTROL
        )
        val all = height * grid.rows + gap * (grid.rows - 1)
        val giveWay = remember { GiveWay() }
        // Measured with no limit on its height, and kept at the top when it is taller than the box.
        Column(
            Modifier
                .width(rowWidth)
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .height(all),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            for (row in 0 until grid.rows) {
                val first = row * grid.columns
                val inRow = (grid.shown - first).coerceIn(0, grid.columns)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(height),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    for (column in 0 until grid.columns) {
                        val index = first + column
                        // An empty cell keeps the last row's buttons as wide as the others. A held button widens.
                        Box(
                            Modifier
                                .weight(giveWayWeight(giveWay, first, inRow, column))
                                .fillMaxHeight()
                        ) { if (index < grid.shown) key(index) { GiveWayCell(giveWay, index) { cell(index, width, height) } } }
                    }
                }
            }
        }
    }
}

/**
 * The inside of a button or a switch, by the room its cell has:
 * - No icon: the label, on two lines in a tall cell.
 * - A wide cell: the icon and the label side by side.
 * - A cell tall enough for both ([iconOverLabel]): the icon over the label.
 * - Any other cell: the icon alone. A screen reader still hears the label.
 * The label gets smaller, down to 10 sp, before it is cut with "…".
 *
 * A switch's [state] ("On" or "Off") is under its label in a tall cell, when the label is alone or
 * beside the icon. A screen reader hears the state from the switch itself, so not from these words.
 * A [value] ("21°", [WidgetSpec.Button.value], [WidgetSpec.Toggle.value]) takes that line, in place
 * of the state; a screen reader hears it after the label. Other cells leave it out.
 *
 * With [working], a sign that something is going on takes the icon's place ([SignInPlace]): a
 * switch waits for its script, or a button's run goes on. A button without an icon shows it in its
 * label's place, and a switch without one before its label. Nothing else moves for it. With
 * [labelStays] the button shows it as a switch does, and a cell too small for both has the label only.
 *
 * The icon is in [iconColor] where a look gives it one (Tonal and Split: the accent), else in the text's color.
 */
@Composable
private fun ControlContent(
    icon: String?,
    label: String,
    width: Dp,
    height: Dp,
    state: String? = null,
    working: Boolean = false,
    iconColor: Color? = null,
    value: String? = null,
    labelStays: Boolean = false,
) {
    val tall = height >= TWO_LINES
    val leadColor = iconColor ?: LocalContentColor.current
    val lead: (@Composable () -> Unit)? = when {
        icon != null -> {
            {
                SignInPlace(working, leadColor) {
                    WidgetIconText(
                        icon,
                        MaterialTheme.typography.titleMedium,
                        color = leadColor
                    )
                }
            }
        }

        // Only a switch has a state.
        working && (state != null || (labelStays && (tall || width >= SIDE_BY_SIDE))) -> {
            { WorkingSign() }
        }

        else -> null
    }
    // The sign takes the label's place where there is no icon, unless the label has something to say.
    val inPlace = working && !labelStays
    // The value takes the state's line: under the label, in a tall cell.
    val shownState = (value ?: state).takeIf { tall }
    val said = value != null
    when {
        lead == null && shownState != null -> SignInPlace(inPlace) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ControlLabel(label, lines = 1)
                StateWord(shownState, said)
            }
        }

        lead == null -> SignInPlace(inPlace) { ControlLabel(label, lines = if (tall) 2 else 1) }
        width >= SIDE_BY_SIDE -> Row(verticalAlignment = Alignment.CenterVertically) {
            lead()
            Spacer(Modifier.width(6.dp))
            Column(
                Modifier.weight(1f, fill = false),
                horizontalAlignment = if (shownState != null) Alignment.Start else Alignment.CenterHorizontally
            ) {
                ControlLabel(
                    label,
                    lines = 1,
                    textAlign = if (shownState != null) TextAlign.Start else TextAlign.Center
                )
                if (shownState != null) StateWord(shownState, said)
            }
        }

        height >= iconOverLabel -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            lead()
            if (iconColor != null && tall) Spacer(Modifier.height(4.dp))
            ControlLabel(label, lines = 1)
        }

        else -> Box(Modifier.semantics { contentDescription = label }) { lead() }
    }
}

/**
 * A switch's state under its label: "On" or "Off", small and a little dim. Or a button's or a
 * switch's value in its place ("21°"), which a screen reader hears with the label: [said]. The
 * state it hears from the switch itself.
 */
@Composable
private fun StateWord(state: String, said: Boolean = false) {
    Text(
        state,
        style = MaterialTheme.typography.labelSmall,
        color = LocalContentColor.current.copy(alpha = 0.8f),
        maxLines = 1,
        softWrap = false,
        overflow = if (said) TextOverflow.Ellipsis else TextOverflow.Clip,
        modifier = if (said) Modifier else Modifier.clearAndSetSemantics {},
    )
}

private val LABEL_SIZE =
    TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 1.sp)

/** A button's or a switch's label, smaller where it must be to fit. On two lines no word of it is broken ([fitLabel]). */
@Composable
private fun ControlLabel(
    label: String,
    lines: Int,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Center
) {
    val style = MaterialTheme.typography.labelLargeEmphasized
    if (lines == 1) return ControlLabelText(label, 1, style, LABEL_SIZE, modifier, textAlign)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fit = fitLabel(label, style, maxWidth.value, lines)
        val size = remember(fit.style.fontSize) {
            TextAutoSize.StepBased(minFontSize = minOf(10f, fit.style.fontSize.value).sp, maxFontSize = fit.style.fontSize, stepSize = 1.sp)
        }
        ControlLabelText(label, fit.lines, fit.style, size, textAlign = textAlign)
    }
}

@Composable
private fun ControlLabelText(label: String, lines: Int, style: TextStyle, size: TextAutoSize, modifier: Modifier = Modifier, textAlign: TextAlign) {
    Text(
        label,
        modifier = modifier,
        style = style,
        autoSize = size,
        maxLines = lines,
        softWrap = lines > 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
    )
}

/** How much of the text color an off switch has as its fill: a little lighter than the card. */
private const val OFF_TINT = 0.10f

/** Less padding than a Material button has: a cell can be as narrow as 48 dp. */
private val CONTROL_PADDING = PaddingValues(horizontal = 6.dp, vertical = 2.dp)

// ---- shared by the looks --------------------------------------------------------------------

/** The least size of a button or a switch. */
internal val CONTROL_MIN = WidgetWords.CONTROL_DP.dp

/** The size of a Shape button's shape where its cell has room: 56 dp, as the mockup has it. */
private val SHAPE_CONTROL = 56.dp

/** The size of a Shape button's shape with its label inside: room for a word. */
private val SHAPE_TEXT_CONTROL = 80.dp

/** The outline of a whole Shape button or switch, label and all: what a press's ripple fills. */
private val SHAPE_ITEM = RoundedCornerShape(16.dp)

/**
 * The shapes Shape's buttons take, one after the other, as the mockup draws a card of eight:
 * a cookie, a clover, a sunny, a wavy circle, a four-sided cookie, a circle, a burst and a square.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val BUTTON_SHAPES: List<RoundedPolygon> by lazy {
    listOf(
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Clover4Leaf,
        MaterialShapes.Sunny,
        MaterialShapes.Cookie12Sided,
        MaterialShapes.Cookie4Sided,
        MaterialShapes.Circle,
        MaterialShapes.SoftBurst,
        MaterialShapes.Square,
    )
}

/** A button's shape into the one it takes while pressed: a circle, or a square for a circle. Made once for each shape. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun pressMorph(shape: RoundedPolygon): Morph = PRESS_MORPHS.getOrPut(shape) {
    Morph(
        shape,
        if (shape == MaterialShapes.Circle) MaterialShapes.Square else MaterialShapes.Circle
    )
}

private val PRESS_MORPHS = HashMap<RoundedPolygon, Morph>()

/** A Shape switch: a circle while off into a cookie while on. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val TOGGLE_MORPH: Morph by lazy {
    Morph(
        MaterialShapes.Circle,
        MaterialShapes.Cookie12Sided
    )
}

/** Shape's play or pause: a cookie while playing into a rounded square while paused. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal val PLAY_MORPH: Morph by lazy { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Square) }

/**
 * Fills the space behind with [morph] at [progress] (0 its first shape, 1 its second), centered and
 * stretched to the size, as `toShape` draws a Material shape. The color goes from [from] to [to]
 * with it. The progress is read while drawing: a morph that runs draws again and composes nothing,
 * and the path is made again only when the progress or the size has changed. With an [image], the
 * shape is the square picture stretched to the size and darkened ([ART_SCRIM]), not the color.
 * With [settles], a progress on [settleSpec] past either end makes the shape a little larger, not
 * more of a morph: the shape settles, as a card's shape does ([settledShape]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun Modifier.morphFill(
    morph: Morph,
    from: Color,
    to: Color = from,
    image: ImageBitmap? = null,
    settles: Boolean = false,
    progress: () -> Float
): Modifier = drawWithCache {
    val path = Path()
    val stretch = Matrix().apply { scale(size.width, size.height) }
    val grow = Matrix()
    var made = Float.NaN
    onDrawBehind {
        val p = progress()
        if (p != made) {
            morph.toPath(if (settles) ShapeSteps.settleMorph(p) else p, path)
            path.transform(stretch)
            path.translate(size.center - path.getBounds().center)
            if (settles) {
                // Larger about the middle while the spring swings past its end.
                val scale = ShapeSteps.settleScale(p)
                path.translate(-size.center)
                grow.reset()
                grow.scale(scale, scale)
                path.transform(grow)
                path.translate(size.center)
            }
            made = p
        }
        if (image == null) {
            drawPath(path, if (from == to) from else lerp(from, to, p.coerceIn(0f, 1f)))
        } else {
            clipPath(path) {
                drawImage(
                    image,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                )
                drawRect(ART_SCRIM)
            }
        }
    }
}

/**
 * The grid of Split and Shape: as [WidgetWords.grid], but three or more in a box tall enough for
 * two rows go in two rows or more. A 2×2 card then has tiles of a sensible shape, not three tall
 * thin ones, and a tall card two cells wide ([listForm]) has two in a row. The cells are [gapDp] apart.
 */
private fun lookGrid(
    count: Int,
    widthDp: Int,
    heightDp: Int,
    maxColumns: Int,
    gapDp: Int = WidgetWords.CONTROL_GAP_DP
): WidgetWords.Grid {
    val twoRows = count >= 3 && heightDp >= 2 * WidgetWords.CONTROL_DP + gapDp
    return WidgetWords.grid(
        count,
        widthDp,
        heightDp,
        when {
            !twoRows -> maxColumns
            listForm(widthDp.dp, heightDp.dp, page = false) == ListForm.TALL -> minOf(maxColumns, 2)
            else -> minOf(maxColumns, (count + 1) / 2)
        },
        gapDp
    )
}

/**
 * Split's grid of buttons or switches:[count] tiles that fill the box, 4 dp apart, with the card's
 * corners where they touch its edge and smaller ones inside ([SplitCorners.inGrid]). The rows are
 * as [WidgetWords.grid] lays them out; a short last row has wider tiles, so the grid stays a
 * rectangle. [cell] draws item `index` in its `tile` shape, `width` by `height`. A tile held down
 * widens, and the ones beside it narrow ([giveWayWeight]).
 */
@Composable
private fun SplitGrid(
    count: Int,
    maxColumns: Int,
    small: Boolean,
    cell: @Composable (index: Int, tile: Shape, width: Dp, height: Dp) -> Unit
) {
    if (count <= 0) {
        QuietLine(WidgetWords.NOTHING, small)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = SplitCorners.GAP
        val grid = lookGrid(count, maxWidth.value.toInt(), maxHeight.value.toInt(), maxColumns, gap.value.toInt())
        val boxWidth = maxWidth
        val height = ((maxHeight - gap * (grid.rows - 1)) / grid.rows).coerceAtLeast(CONTROL_MIN)
        val giveWay = remember { GiveWay() }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in 0 until grid.rows) {
                val first = row * grid.columns
                val inRow = minOf(grid.columns, grid.shown - first)
                val width = (boxWidth - gap * (inRow - 1)) / inRow
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(height),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    for (column in 0 until inRow) {
                        val index = first + column
                        // A held tile widens, and the ones beside it narrow.
                        Box(
                            Modifier
                                .weight(giveWayWeight(giveWay, first, inRow, column))
                                .fillMaxHeight()
                        ) {
                            key(index) {
                                GiveWayCell(giveWay, index) {
                                    cell(
                                        index,
                                        SplitCorners.inGrid(index, grid.shown, grid.columns),
                                        width,
                                        height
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
 * Shape's grid of buttons or switches: as [ControlGrid] lays them out, but a cell may be as tall as
 * its share of the box, for a shape with a label under it, and each item sits in the middle of its cell.
 * A tall card one cell wide ([NarrowCard]) has as many as fit with their labels, from its top.
 */
@Composable
private fun ShapeGrid(
    count: Int,
    maxColumns: Int,
    small: Boolean,
    cell: @Composable (index: Int, width: Dp, height: Dp) -> Unit
) {
    if (count <= 0) {
        QuietLine(WidgetWords.NOTHING, small)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val narrow = NarrowCard.isNarrow(maxWidth, maxHeight)
        val gap = if (narrow) NARROW_SHAPE_GAP else WidgetWords.CONTROL_GAP_DP.dp
        val labeled = ((maxHeight + gap) / (CONTROL_MIN + LABEL_UNDER + gap)).toInt().coerceAtLeast(1)
        val grid = lookGrid(
            if (narrow) minOf(count, labeled) else count,
            maxWidth.value.toInt(),
            maxHeight.value.toInt(),
            if (narrow) 1 else maxColumns,
            gap.value.toInt()
        )
        val width = (maxWidth - gap * (grid.columns - 1)) / grid.columns
        val height = ((maxHeight - gap * (grid.rows - 1)) / grid.rows).coerceIn(
            CONTROL_MIN,
            SHAPE_CONTROL + labelUnder() + 8.dp
        )
        Column(
            if (narrow) Modifier.align(Alignment.TopCenter) else Modifier,
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            for (row in 0 until grid.rows) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(height),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    for (column in 0 until grid.columns) {
                        val index = row * grid.columns + column
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) { if (index < grid.shown) key(index) { cell(index, width, height) } }
                    }
                }
            }
        }
    }
}

// ---- buttons --------------------------------------------------------------------------------

/**
 * `buttons`: a grid of buttons, each with a label and an icon.
 * - 2 fit in a card of 2×1, 4 in 2×2 and in 4×1, 8 in 4×2. A taller card has more rows: 8 fit two
 *   cells wide and four high, and 6 or 7 one cell wide and four high. A button is never under
 *   48 dp, so a smaller card shows the first ones only.
 * - A button's own color wins over the card's. With neither, it is tinted with the accent.
 * - A tap hands the button's action to [onTap]. A long-press is the card's long-press.
 * - Tonal: the buttons are a light tint of the text color on the card's color, the icon in the accent.
 * - Split: the buttons are the card's tiles ([SplitGrid]).
 * - Shape: each button is a Material shape with its label under it ([ShapeButton]).
 * - A button's value ("21°") is under its label where a switch would say "On" or "Off"
 *   ([ControlContent]), and in Shape's shape when it is short ([ControlValues.inShape]).
 * - A button whose run takes a while shows the loading shape in its icon's place, or in its label's
 *   without an icon, until the run ends ([tapWorking]). It still takes taps, and several can show it at once.
 *   Once the run has set the card's content, a label is no longer covered ([labelStays]).
 */
@Composable
internal fun ButtonsBody(spec: WidgetSpec.Buttons, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) {
    val small = box == WidgetSizes.Box.SMALL
    when (LocalWidgetLook.current) {
        WidgetLook.SPLIT -> SplitGrid(
            spec.items.size,
            maxColumns = 4,
            small = small
        ) { index, tile, width, height ->
            val button = spec.items[index]
            CardButton(
                button,
                (button.color ?: spec.base.color)?.let { colorOf(it) },
                width,
                height,
                onTap,
                tile
            )
        }

        WidgetLook.SHAPE -> ShapeGrid(spec.items.size, maxColumns = 4, small = small) { index, width, height ->
            val button = spec.items[index]
            // With no color of their own, the shapes take the theme's three colors in turn, as the mockup has them.
            val role = (button.color ?: spec.base.color)?.let { colorOf(it) } ?: shapeRole(index)
            ShapeButton(button, role, index, width, height, onTap)
        }

        else -> ControlGrid(spec.items.size, maxColumns = 4, small = small) { index, width, height ->
            val button = spec.items[index]
            CardButton(
                button,
                (button.color ?: spec.base.color)?.let { colorOf(it) },
                width,
                height,
                onTap
            )
        }
    }
}

/** A Tonal button's corners: squarer than Plain's pill, as the mockup draws them. */
private val TONAL_BUTTON = RoundedCornerShape(20.dp)

/**
 * One button. With a null [onTap] it takes no tap, and looks as it does on the page: the Widgets
 * screen shows the card as it is. With a [tile] shape it is one of Split's tiles.
 */
@Composable
private fun CardButton(
    button: WidgetSpec.Button,
    color: Color?,
    width: Dp,
    height: Dp,
    onTap: ((WidgetTap) -> Unit)?,
    tile: Shape? = null
) {
    val source = remember { MutableInteractionSource() }
    val press = cardPress(source)
    ReportPress(source)
    val working = tapWorking(button.tap)
    val tonal = ButtonDefaults.filledTonalButtonColors()
    val look = LocalWidgetLook.current
    val looks = lookColors(look)
    val plain = tile == null && look != WidgetLook.TONAL
    // With no color of its own, a button is tinted with the card's color (the accent unless the card has one),
    // and its text keeps the text color.
    // Tonal and Split put it on the look's tile, with the icon in the button's color or the card's.
    val container = if (plain) (color ?: cardRoleColor()).copy(alpha = 0.2f) else looks.tile
    val content = if (plain) color ?: MaterialTheme.colorScheme.onSurface else looks.content
    val shapes = when {
        tile != null -> ButtonDefaults.shapes(shape = tile, pressedShape = SplitCorners.pressed())
        look == WidgetLook.TONAL -> ButtonDefaults.shapes(shape = TONAL_BUTTON)
        else -> ButtonDefaults.shapes()
    }
    FilledTonalButton(
        onClick = { press.click { onTap?.invoke(button.tap) } },
        shapes = shapes,
        modifier = Modifier
            .fillMaxSize()
            .tapLabel(button.tap.label)
            .semantics { saysWorking(working) },
        enabled = onTap != null,
        colors = tonal.copy(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container,
            disabledContentColor = content
        ),
        contentPadding = CONTROL_PADDING,
        interactionSource = source,
    ) {
        ControlContent(
            button.icon,
            button.label,
            width,
            height,
            working = working,
            iconColor = if (plain) null else color ?: cardRoleColor(),
            value = button.value,
            labelStays = labelStays(working),
        )
    }
}

/** The theme's colors that Shape's buttons take in turn: primary, tertiary, secondary. */
@Composable
private fun shapeRole(index: Int): Color {
    val scheme = MaterialTheme.colorScheme
    return when (index % 3) {
        0 -> scheme.primary
        1 -> scheme.tertiary
        else -> scheme.secondary
    }
}

/** The least room a label takes under a Shape button or switch. */
private val LABEL_UNDER = 18.dp

/** The room a label takes under a Shape button or switch: [LABEL_UNDER], or its line where a larger font size makes that taller. */
@Composable
private fun labelUnder(): Dp = maxOf(LABEL_UNDER, linesDp(MaterialTheme.typography.labelMedium).dp)

/**
 * The room for the shape over its label in a cell [height] tall, with [label] for the label ([labelUnder]), or null where the
 * cell has no room for a label. With a label taller than [LABEL_UNDER] the shape gets smaller, down to [SHAPE_STATED].
 */
internal fun shapeOverLabel(height: Dp, label: Dp): Dp? =
    (height - label).takeIf { height >= CONTROL_MIN + LABEL_UNDER && it >= SHAPE_STATED }

/** The room between two shapes in a tall card one cell wide: five fit four cells high with their labels ([ShapeGrid]). */
private val NARROW_SHAPE_GAP = 4.dp

/** A value inside a Shape button's or switch's shape, in place of its icon, in [color]. It is said with the label. */
@Composable
private fun ShapeValue(value: String, color: Color) {
    Text(
        value,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.clearAndSetSemantics {},
    )
}

/**
 * One button of the Shape look: a Material shape ([BUTTON_SHAPES], one after the other) in its
 * [role]'s container, with the icon in the role's color and the label under it where the cell has
 * room. Without an icon the label is inside the shape.
 * - A value of up to 4 characters ([ControlValues.inShape]) takes the icon's place in the shape; a
 *   longer one, or one on a button without an icon, is left out.
 * - The whole of it, label too, is one Material button, so a tap on the label is a tap on the button.
 * - A press morphs the shape into another one, and back on release. Only the drawing runs again.
 * - A run that goes on shows in the shape, in place of what it holds ([SignInPlace]). A label in the
 *   shape that says how far the run is ([labelStays]) stays, with the sign over it where the shape is tall enough.
 */
@Composable
private fun ShapeButton(
    button: WidgetSpec.Button,
    role: Color,
    index: Int,
    width: Dp,
    height: Dp,
    onTap: ((WidgetTap) -> Unit)?
) {
    val source = remember { MutableInteractionSource() }
    val press = cardPress(source)
    val working = tapWorking(button.tap)
    val pressed by source.collectIsPressedAsState()
    val morphed = animateFloatAsState(
        if (pressed) 1f else 0f,
        MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "press"
    )
    val morph = remember(index) { pressMorph(BUTTON_SHAPES[index % BUTTON_SHAPES.size]) }
    val fill = roleContainer(role)
    val labelRoom = labelUnder()
    val overLabel = if (button.icon == null) null else shapeOverLabel(height, labelRoom)
    val labeled = overLabel != null
    // A short value takes the icon's place in the shape ([ControlValues.inShape]); a longer one is left out.
    val inside = ControlValues.inShape(button.value)
    // A label inside the shape needs a bigger one: as big as the cell, up to 80 dp.
    val most = if (button.icon == null) SHAPE_TEXT_CONTROL else SHAPE_CONTROL
    val whole = minOf(most, width, height).coerceAtLeast(CONTROL_MIN)
    val side = if (overLabel != null) minOf(whole, overLabel) else whole
    val colors = ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = role,
        disabledContainerColor = Color.Transparent,
        disabledContentColor = role
    )
    Button(
        onClick = { press.click { onTap?.invoke(button.tap) } },
        shapes = ButtonDefaults.shapes(shape = SHAPE_ITEM),
        modifier = Modifier
            .fillMaxSize()
            .tapLabel(button.tap.label)
            .semantics { saysWorking(working) },
        enabled = onTap != null,
        colors = colors,
        contentPadding = PaddingValues(0.dp),
        interactionSource = source,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(side)
                    .morphFill(morph, fill) { morphed.value },
                contentAlignment = Alignment.Center
            ) {
                val icon = button.icon
                val stays = labelStays(working) && icon == null
                // Its run shows in the place of what the shape holds: the icon, the value or the label.
                SignInPlace(working && !stays, role) {
                    if (icon != null && inside != null) {
                        // The value in place of the icon. Without its label under it, the shape says both.
                        Box(if (labeled) Modifier else Modifier.semantics { contentDescription = ControlValues.said(button.label, inside) }) {
                            ShapeValue(inside, role)
                        }
                    } else if (icon != null) {
                        // Without its label under it, the shape says the label to a screen reader.
                        val said = if (labeled) Modifier else Modifier.semantics {
                            contentDescription = button.label
                        }
                        WidgetIconText(
                            icon,
                            MaterialTheme.typography.titleMedium,
                            color = role,
                            size = 22.dp,
                            modifier = said
                        )
                    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val signed = stays && side >= SHAPE_CONTROL
                        if (signed) WorkingSign(color = role)
                        ControlLabel(
                            button.label,
                            lines = if (signed) 1 else 2,
                            modifier = Modifier.padding(horizontal = side / 6)
                        )
                    }
                }
            }
            if (labeled) {
                Text(
                    button.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .height(labelRoom)
                        .wrapContentHeight()
                        // The value in the shape is said after the label.
                        .then(if (inside != null) Modifier.semantics { contentDescription = ControlValues.said(button.label, inside) } else Modifier),
                )
            }
        }
    }
}

// ---- toggles --------------------------------------------------------------------------------

/** A switch that waits for its script: its [label], the card's stamp when it was tapped, and the state it goes [to]. */
private data class Waiting(val label: String, val stamp: Long, val to: Boolean)

/**
 * `toggles`: switches, each with a label, an icon and a state. As a widget, Kolahal never guesses the new
 * state: the script changes the thing and reports it.
 * 1. A tap hands the switch's action to [onTap], and the switch shows "working". Its state stays
 *    as the script last reported it.
 * 2. The script runs and shows the new state. The card's [stamp] moves when the run ends, whether
 *    it showed something or failed, and the switch stops waiting. [stamp] is watched and not the
 *    description, because a run that reports the same state stores an equal description.
 * 3. With no answer in 10 seconds ([WidgetWords.WORKING_MS]) the switch stops waiting too. It
 *    shows the state it had, and a failed run is in the card's footer.
 *
 * - A switch that waits takes no second tap. And a tap that comes within 2 seconds of the last one
 *   with the same arguments does nothing here: the view model would hold it until the 2 seconds are
 *   over and run it then ([com.mtwabpin.kolahal.terminal.TapGate.runOrWait]), and a switch flips
 *   once for a quick double tap, not twice.
 * - Up to six in a row, and as many rows as the card holds, each at least 48 dp: a small card shows
 *   the first ones only.
 * - On a plugin's page ([LocalOnPage]) each is a row over the whole card ([PageToggles]), and moves with the tap,
 *   as a switch in Android's settings does: you look at the page while the run goes on, and the page itself says when
 *   a run takes long. A widget may be looked at long after a run that failed, so it shows only what is so. When no run
 *   of the page is on any more, the switch shows what the script reports, so after a run that failed it goes back. A
 *   tap that starts no run for this page (a link, a form, a page over this one) moves nothing ([PageButtonRow.pressed]).
 * - As a widget one switch waits at a time, the last one tapped. On a page each waits by itself, with 10 seconds of
 *   its own. It is the one that was tapped while the page isn't turned ([PageKey.turn]) and its place has the same
 *   label: a switch's args may be another page's too, or change with its state.
 */
@Composable
internal fun TogglesBody(spec: WidgetSpec.Toggles, box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?, stamp: Long) {
    val small = box == WidgetSizes.Box.SMALL
    val onPage = LocalOnPage.current
    val turn = LocalPageKey.current.turn
    // The switches that wait, by place.
    val waiting = remember(turn) { mutableStateMapOf<Int, Waiting>() }
    val lastTaps = remember(turn) { HashMap<String, Long>() }
    // The run ended: what waited for it waits no more.
    LaunchedEffect(waiting, stamp) { waiting.values.removeAll { it.stamp != stamp } }
    for ((index, one) in waiting.toMap()) key(index) {
        LaunchedEffect(waiting, one) {
            delay(WidgetWords.WORKING_MS)
            waiting.remove(index)
        }
    }
    fun going(index: Int): Waiting? =
        waiting[index]?.takeIf { it.stamp == stamp && (!onPage || it.label == spec.items.getOrNull(index)?.label) }
    fun clickOf(index: Int): (() -> Unit)? = onTap?.let { tap ->
        {
            val toggle = spec.items[index]
            val args = toggle.tap.args.orEmpty()
            val at = SystemClock.elapsedRealtime()
            if (going(index) == null && !WidgetWords.tooSoon(lastTaps[args], at)) {
                lastTaps[args] = at
                if (!onPage) waiting.clear()
                if (!onPage || PageButtonRow.pressed(toggle.tap) != null) waiting[index] = Waiting(toggle.label, stamp, to = !toggle.on)
                tap(toggle.tap)
            }
        }
    }

    if (onPage) {
        PageToggles(spec.items.mapIndexed { i, t -> going(i)?.let { t.copy(on = it.to) } ?: t }, ::clickOf)
        return
    }
    val role = roleColor(spec.base)
    when (LocalWidgetLook.current) {
        WidgetLook.SPLIT -> SplitGrid(
            spec.items.size,
            maxColumns = 6,
            small = small
        ) { index, tile, width, height ->
            CardToggle(
                spec.items[index],
                going(index) != null,
                width,
                height,
                clickOf(index),
                role,
                tile
            )
        }

        WidgetLook.SHAPE -> ShapeGrid(spec.items.size, maxColumns = 6, small = small) { index, width, height ->
            ShapeToggle(spec.items[index], going(index) != null, width, height, clickOf(index), role)
        }

        else -> ControlGrid(spec.items.size, maxColumns = 6, small = small) { index, width, height ->
            CardToggle(spec.items[index], going(index) != null, width, height, clickOf(index), role)
        }
    }
}

/**
 * The switches of a card on a plugin's page: a row each, as wide as the card, with the icon, the label
 * and a Material switch at the end. The whole row takes the tap.
 * - A value ([WidgetSpec.Toggle.value]) is under the label. The switch says on or off, so a value that
 *   says only that is left out ([toggleDetail]).
 * - One whose run is on is drawn as any other, in the state it goes to ([TogglesBody]).
 */
@Composable
private fun PageToggles(items: List<WidgetSpec.Toggle>, clickOf: (Int) -> (() -> Unit)?) {
    val type = MaterialTheme.typography
    val icons = items.any { it.icon != null }
    BoxWithConstraints {
        val widthDp = maxWidth.value.toInt()
        Column {
            items.forEachIndexed { index, toggle ->
                val source = remember { MutableInteractionSource() }
                val press = cardPress(source)
                val onClick = clickOf(index)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(pageToggleDp(toggle, icons, widthDp).dp)
                        .tapLabel(toggle.tap.label)
                        .toggleable(
                            value = toggle.on,
                            interactionSource = source,
                            indication = LocalIndication.current,
                            enabled = onClick != null,
                            role = Role.Switch,
                        ) { press.click { onClick?.invoke() } }
                        .padding(horizontal = CARD_SIDE_DP.dp)
                        .testTag(PAGE_TOGGLE_TAG + index),
                ) {
                    if (icons) Box(Modifier.width((TOGGLE_ICON_DP + TOGGLE_GAP_DP).dp)) {
                        toggle.icon?.let { WidgetIconText(it, type.titleMedium, size = TOGGLE_ICON_DP.dp) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(toggle.label, style = type.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        toggleDetail(toggle)?.let {
                            Text(it, style = type.bodyMedium, color = lookColors().muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.width(TOGGLE_GAP_DP.dp))
                    Switch(checked = toggle.on, onCheckedChange = null, enabled = onClick != null)
                }
            }
        }
    }
}

/** The start of the test tag of each switch on a plugin's page ([PageToggles]): then its place, from 0. */
internal const val PAGE_TOGGLE_TAG = "plugin-page-toggle-"

/** The second line of [toggle]'s row on a plugin's page: its value, unless that only says on or off. Pure. */
internal fun toggleDetail(toggle: WidgetSpec.Toggle): String? =
    toggle.value?.takeUnless { it.trim().lowercase() in setOf("on", "off") }

/** The least height of a switch's row on a plugin's page, in dp. */
internal const val PAGE_TOGGLE_DP = 72

/** A switch's row on a plugin's page: its icon's size, the room beside the label, and a Material switch's width, in dp. */
private const val TOGGLE_ICON_DP = 24
private const val TOGGLE_GAP_DP = 16
private const val SWITCH_DP = 52

/** The height of [toggle]'s row on a plugin's page in a card [widthDp] wide, in dp: taller where its words need it. [icons]: a row of the card has an icon. */
@Composable
private fun pageToggleDp(toggle: WidgetSpec.Toggle, icons: Boolean, widthDp: Int): Int {
    val type = MaterialTheme.typography
    val room = widthDp - PAGE_SIDES_DP - SWITCH_DP - TOGGLE_GAP_DP - if (icons) TOGGLE_ICON_DP + TOGGLE_GAP_DP else 0
    val label = textDp(AnnotatedString(toggle.label), type.bodyLarge, room, maxLines = 2)
    val detail = if (toggleDetail(toggle) != null) linesDp(type.bodyMedium) else 0
    return maxOf(PAGE_TOGGLE_DP, label + detail + 2 * CARD_WIDE_EDGE_DP)
}

/**
 * The height of toggles card [spec] on a plugin's page, [widthDp] wide, in dp: its rows, with no room around
 * them, under the name line and over the foot line where it has them ([PageTogglesCard]).
 */
@Composable
internal fun pageTogglesDp(spec: WidgetSpec.Toggles, widthDp: Int): Int {
    val icons = spec.items.any { it.icon != null }
    val name = pageNameDp(spec.base).let { if (it > 0) CARD_EDGE_DP + it else 0 }
    val foot = pageFootDp(spec.base).let { if (it > 0) it + CARD_EDGE_DP + PAGE_SPARE_DP else 0 }
    return name + spec.items.sumOf { pageToggleDp(it, icons, widthDp) } + foot
}

/**
 * What a screen reader says for toggles card [spec] on a plugin's page, whose rows say themselves: its [title],
 * badge, note and footer. Empty without any: the card is then no item of its own. Pure.
 */
internal fun pageTogglesWords(title: String?, spec: WidgetSpec.Toggles): String =
    WidgetWords.description(title, spec.copy(items = emptyList()), 0L, ZoneOffset.UTC).removeSuffix(": ")

/**
 * One switch: a Material toggle button, filled while on. Off, it is a light tint of the text color.
 * A tall one says "On" or "Off" under its label ([ControlContent]), or its value in their place.
 * - With [working] the loading shape takes its icon's place, and a screen reader hears "working".
 * - With a null [onClick] it takes no tap, and looks as it does on the page.
 * - A long-press is the card's long-press.
 * - Tonal: off is the look's tile on the card's color, and on is the card's [cardRole] color.
 * - With a [tile] shape it is one of Split's tiles: on in the [cardRole] color, and it says "On" or "Off".
 */
@Composable
private fun CardToggle(
    toggle: WidgetSpec.Toggle,
    working: Boolean,
    width: Dp,
    height: Dp,
    onClick: (() -> Unit)?,
    cardRole: Color,
    tile: Shape? = null
) {
    val source = remember { MutableInteractionSource() }
    val press = cardPress(source)
    ReportPress(source)
    val look = LocalWidgetLook.current
    val looks = lookColors(look, cardRole)
    val plain = tile == null && look != WidgetLook.TONAL
    val off = MaterialTheme.colorScheme.onSurface
    val colors = ToggleButtonDefaults.colors().let {
        // Off is a light tint of the text color: Material's own is darker than the card.
        val offContainer = if (plain) off.copy(alpha = OFF_TINT) else looks.tile
        val onContainer = if (plain) it.checkedContainerColor else looks.accent
        val onContent = if (plain) it.checkedContentColor else looks.onAccent
        it.copy(
            containerColor = offContainer,
            contentColor = off,
            checkedContainerColor = onContainer,
            checkedContentColor = onContent,
            // A switch that takes no tap keeps the colors of its state.
            disabledContainerColor = if (toggle.on) onContainer else offContainer,
            disabledContentColor = if (toggle.on) onContent else off,
        )
    }
    val state = if (toggle.on) "On" else "Off"
    val semantics = Modifier
        .fillMaxSize()
        .tapLabel(toggle.tap.label)
        .semantics {
            role = Role.Switch
            saysWorking(working)
        }
    if (tile != null) {
        ToggleButton(
            checked = toggle.on,
            onCheckedChange = { press.click { onClick?.invoke() } },
            modifier = semantics,
            enabled = onClick != null,
            shapes = ToggleButtonShapes(tile, SplitCorners.pressed(), tile),
            colors = colors,
            contentPadding = PaddingValues(horizontal = 12.dp),
            interactionSource = source,
        ) {
            SplitToggleContent(toggle, state, width, height, working, looks)
        }
        return
    }
    ToggleButton(
        checked = toggle.on,
        onCheckedChange = { press.click { onClick?.invoke() } },
        modifier = semantics,
        enabled = onClick != null,
        colors = colors,
        contentPadding = CONTROL_PADDING,
        interactionSource = source,
    ) {
        ControlContent(toggle.icon, toggle.label, width, height, state = state, working = working, value = toggle.value)
    }
}

/**
 * The inside of one of Split's switches, at the start of its tile: the icon, the label in bold and
 * "On" or "Off" under it, as the mockup has them, or the switch's value in its place ("21°"). A
 * low tile leaves the icon out, a narrow one ([SIDE_BY_SIDE]) is drawn as the other looks draw a
 * switch ([ControlContent]).
 */
@Composable
private fun RowScope.SplitToggleContent(
    toggle: WidgetSpec.Toggle,
    state: String,
    width: Dp,
    height: Dp,
    working: Boolean,
    looks: LookColors
) {
    if (width < SIDE_BY_SIDE && height < SPLIT_TOGGLE_TALL) {
        ControlContent(toggle.icon, toggle.label, width, height, state = state, working = working, value = toggle.value)
        return
    }
    val type = MaterialTheme.typography
    Column(
        Modifier
            .weight(1f)
            .padding(start = 4.dp), verticalArrangement = Arrangement.Center
    ) {
        if (height >= SPLIT_TOGGLE_TALL) {
            when {
                toggle.icon != null -> SignInPlace(working) { WidgetIconText(toggle.icon, type.titleMedium) }
                working -> WorkingSign()
            }
            Spacer(Modifier.height(4.dp))
        }
        Text(
            toggle.label,
            style = type.labelLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        // The switch's value takes the place of "On" or "Off". A screen reader hears it with the label.
        val value = toggle.value
        Text(
            value ?: state,
            style = type.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (toggle.on) LocalContentColor.current else looks.muted,
            maxLines = 1,
            overflow = if (value != null) TextOverflow.Ellipsis else TextOverflow.Clip,
            modifier = if (value != null) Modifier else Modifier.clearAndSetSemantics {},
        )
    }
}

/** From this height a Split switch has its icon over its label. */
private val SPLIT_TOGGLE_TALL = 76.dp

/**
 * One switch of the Shape look: a 48 dp shape with the icon, its label and "On" or "Off" beside it
 * where the cell is wide enough, or its label under it where the cell is tall enough, with "On" or "Off" under that where
 * the shape keeps [SHAPE_STATED] ([cardLayouts]).
 * - On, the shape is a cookie in the card's [cardRole] color; off, a circle a little lighter than the
 *   card. A change of state morphs one into the other and settles ([settleSpec]). Only the drawing
 *   runs again while it does.
 * - The whole of it is one Material toggle button, so a tap on the label is a tap on the switch.
 * - Without an icon, the shape has the label's first letter.
 * - A value of up to 4 characters ([ControlValues.inShape]) takes the place of the icon or the
 *   letter; a longer one is left out. "On" or "Off" beside the shape stays.
 */
@Composable
private fun ShapeToggle(
    toggle: WidgetSpec.Toggle,
    working: Boolean,
    width: Dp,
    height: Dp,
    onClick: (() -> Unit)?,
    cardRole: Color
) {
    val source = remember { MutableInteractionSource() }
    val press = cardPress(source)
    val scheme = MaterialTheme.colorScheme
    val looks = lookColors(WidgetLook.SHAPE, cardRole)
    val on = animateFloatAsState(if (toggle.on) 1f else 0f, settleSpec(), label = "toggle")
    val content = scheme.onSurface
    val clear = ToggleButtonDefaults.colors().copy(
        containerColor = Color.Transparent,
        contentColor = content,
        checkedContainerColor = Color.Transparent,
        checkedContentColor = content,
        disabledContainerColor = Color.Transparent,
        disabledContentColor = content,
    )
    val beside = width >= CONTROL_MIN + SHAPE_LABEL_MIN
    val label = MaterialTheme.typography.labelMediumEmphasized
    val stateStyle = MaterialTheme.typography.labelSmall
    // Under the shape, the label with "On" or "Off" under it: the shape gets a little smaller for the two lines.
    val shapeRoom = height - linesDp(label, stateStyle).dp
    val stated = cardLayouts && !beside && shapeRoom >= SHAPE_STATED
    val labelRoom = labelUnder()
    val overLabel = if (stated || beside) null else shapeOverLabel(height, labelRoom)
    val under = stated || overLabel != null
    val side = if (stated) minOf(CONTROL_MIN, shapeRoom) else minOf(CONTROL_MIN, overLabel ?: CONTROL_MIN)
    val stateLine: @Composable () -> Unit = {
        Text(
            if (toggle.on) "On" else "Off",
            style = stateStyle.copy(fontWeight = if (toggle.on) FontWeight.Bold else FontWeight.Normal),
            color = if (toggle.on) looks.accent else looks.muted,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
    // A short value takes the icon's place in the shape ([ControlValues.inShape]); a longer one is left out.
    val inside = ControlValues.inShape(toggle.value)
    // The label as a screen reader hears it, with the value in the shape after it.
    val labelSaid = if (inside != null) Modifier.semantics { contentDescription = ControlValues.said(toggle.label, inside) } else Modifier
    ToggleButton(
        checked = toggle.on,
        onCheckedChange = { press.click { onClick?.invoke() } },
        modifier = Modifier
            .tapLabel(toggle.tap.label)
            .semantics {
                role = Role.Switch
                saysWorking(working)
                // With no label to read, the shape says it, and the value in it.
                if (!beside && !under) contentDescription = ControlValues.said(toggle.label, inside)
            },
        enabled = onClick != null,
        shapes = ToggleButtonShapes(SHAPE_ITEM, SHAPE_ITEM, SHAPE_ITEM),
        colors = clear,
        // Room inside the ripple's round corners, so they cut no letter.
        contentPadding = if (under) PaddingValues(horizontal = 6.dp) else PaddingValues(end = if (beside) 4.dp else 0.dp),
        interactionSource = source,
    ) {
        val tint = if (toggle.on) looks.onAccent else content
        val shape: @Composable () -> Unit = {
            Box(
                Modifier
                    .size(side)
                    .morphFill(
                        TOGGLE_MORPH,
                        scheme.surfaceContainerHighest,
                        looks.accent,
                        settles = true
                    ) { on.value },
                contentAlignment = Alignment.Center
            ) {
                val icon = toggle.icon
                when {
                    working -> CompositionLocalProvider(LocalContentColor provides tint) { WorkingSign() }
                    inside != null -> ShapeValue(inside, tint)
                    icon != null -> WidgetIconText(
                        icon,
                        MaterialTheme.typography.titleMedium,
                        color = tint
                    )

                    else -> Text(
                        WidgetWords.badgeLetter(toggle.label).orEmpty(),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = tint,
                        modifier = Modifier.clearAndSetSemantics {})
                }
            }
        }
        if (under) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                shape()
                Text(
                    toggle.label,
                    style = label,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .then(if (stated) Modifier else Modifier.height(labelRoom))
                        .widthIn(max = width - 12.dp)
                        .wrapContentHeight()
                        .then(labelSaid)
                )
                if (stated) stateLine()
            }
            return@ToggleButton
        }
        shape()
        if (beside) {
            // A long label takes two lines beside the shape: "Do not" over "disturb".
            Column(
                Modifier
                    .padding(start = 8.dp)
                    .widthIn(max = width - CONTROL_MIN - 12.dp)
            ) {
                val fit = fitLabel(toggle.label, label.copy(lineHeight = 15.sp), (width - CONTROL_MIN - 12.dp).value)
                Text(
                    toggle.label,
                    style = fit.style,
                    color = content,
                    maxLines = fit.lines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = labelSaid
                )
                stateLine()
            }
        }
    }
}

/**
 * The least a Shape switch's shape gets for "On" or "Off" under its label ([ShapeToggle]), and a button's or a switch's for a
 * label in large text ([shapeOverLabel]). The whole button or switch takes the tap.
 */
private val SHAPE_STATED = 40.dp

/** The least room for a Shape switch's label beside its shape. */
private val SHAPE_LABEL_MIN = 48.dp
