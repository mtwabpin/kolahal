// LAST_UPDATED: [2026-12-24 Thu 16:49]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.annotation.DrawableRes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Icon buttons that say what they do. A long-press on one shows its label in a small bubble above
 * it, as Android's toolbars do for their icons, and a mouse pointer resting on it shows it too. The
 * same label is what TalkBack says, so the two never differ.
 *
 * Every icon button of the app is one of these (LabeledIconButtonsTest). A button with a long-press
 * of its own (a step that repeats while held, a widget's long-press) has no bubble.
 */

/** [content] (an icon button) with [label] shown in a bubble above it on a long-press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Labeled(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        modifier = modifier,
        content = content,
    )
}

/**
 * An icon button: [icon], with [label] as what TalkBack says and as the bubble on a long-press.
 * [tint]: the icon's color; without it, the button's own (dimmed while not [enabled]).
 */
@Composable
internal fun LabeledIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    iconModifier: Modifier = Modifier,
) = Labeled(label) {
    IconButton(
        shapes = IconButtonDefaults.shapes(),
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
    ) {
        if (tint == null) Icon(
            painterResource(icon),
            contentDescription = label,
            modifier = iconModifier
        )
        else Icon(
            painterResource(icon),
            contentDescription = label,
            tint = tint,
            modifier = iconModifier
        )
    }
}

/**
 * A [LabeledIconButton] at the end of a row, or of a title: its icon ends where the row's switches, chevrons and
 * values do, not the button around it. It takes the icon's room in the row, and touches on 48 dp ([touchArea]).
 */
@Composable
internal fun RowEndIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) = LabeledIconButton(icon, label, onClick, Modifier.onFirstLine().touchArea(24.dp).then(modifier), tint = tint)

/**
 * For an icon button that shows its edge, 40 dp wide, in a row of buttons: it takes that width only, so the room beside
 * it is the row's. Its 48 dp touch area goes 4 dp over it at both sides.
 */
internal fun Modifier.asWideAsShown(): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val over = 4.dp.roundToPx()
        layout((placeable.width - 2 * over).coerceAtLeast(0), placeable.height) { placeable.placeRelative(-over, 0) }
    }

/**
 * Takes [shown] (square) in the layout, but measures what follows at the 48 dp minimum touch size,
 * centered over it. A small icon button in a line of text then keeps the line's height and still has
 * a 48 dp touch area. The 10 dp or so outside [shown] can overlap what is beside it.
 */
internal fun Modifier.touchArea(shown: Dp): Modifier =
    layout { measurable, _ ->
        val touch = 48.dp.roundToPx()
        val size = shown.roundToPx()
        val placeable = measurable.measure(Constraints.fixed(touch, touch))
        layout(size, size) { placeable.place((size - touch) / 2, (size - touch) / 2) }
    }
