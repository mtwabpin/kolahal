// LAST_UPDATED: [2026-12-21 Mon 13:57]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/**
 * One of the things to do on a sheet (a plugin's, a feed item's, a shader's). [says] is what a screen reader hears, when
 * it is more than [label]. [filled]: the first one, in the theme's color. [error]: one that removes, in the error color.
 */
internal class SheetAction(
    val label: String,
    val icon: Int,
    val says: String = label,
    val filled: Boolean = false,
    val error: Boolean = false,
    val run: () -> Unit,
)

/**
 * Whether [count] buttons with their words fit side by side in [room]: all are as wide as the one with
 * the longest word ([widest], the width of its button with its icon and padding), with [gap] between
 * two. A pressed button widens by [grows] of its width and takes that from a neighbor, which must
 * still hold its word. All in dp.
 */
internal fun wordsFit(room: Float, widest: Float, count: Int, gap: Float, grows: Float): Boolean {
    if (count <= 0) return true
    val each = (room - gap * (count - 1)) / count
    return each * (1f - grows) >= widest
}

/**
 * [actions] in an Expressive button group: the pressed one widens, and its neighbors give way. Each has
 * its icon and its word. Where the words don't fit on the line ([wordsFit]: four of them on a phone),
 * each is its icon alone, and says its word in a bubble on a long-press and to a screen reader.
 */
@Composable
internal fun SheetActions(actions: List<SheetAction>) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val labels = actions.map { it.label }
    // The widest word, as a button draws it.
    val widest = remember(labels, style, measurer, density) {
        with(density) { labels.maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }?.toDp() ?: 0.dp }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // A button's own parts beside its word: the padding at both ends, the icon and the room after it.
        val words = wordsFit(
            room = maxWidth.value,
            widest = (widest + WORD_PADDING * 2 + ButtonDefaults.IconSize + WORD_GAP).value,
            count = actions.size,
            gap = ButtonGroupDefaults.HorizontalArrangement.spacing.value,
            grows = ButtonGroupDefaults.ExpandedRatio,
        )
        ButtonGroup(
            overflowIndicator = { menu -> ButtonGroupDefaults.OverflowIndicator(menu) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            for (a in actions) customItem(
                buttonGroupContent = {
                    val source = remember { MutableInteractionSource() }
                    if (words) FilledTonalButton(
                        onClick = a.run,
                        shapes = ButtonDefaults.shapes(),
                        colors = when {
                            a.filled -> ButtonDefaults.buttonColors()
                            a.error -> ButtonDefaults.filledTonalButtonColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer)
                            else -> ButtonDefaults.filledTonalButtonColors()
                        },
                        contentPadding = PaddingValues(horizontal = WORD_PADDING),
                        interactionSource = source,
                        modifier = Modifier
                            .weight(1f)
                            .animateWidth(source)
                            .then(if (a.says != a.label) Modifier.semantics { contentDescription = a.says } else Modifier),
                    ) {
                        Icon(painterResource(a.icon), null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(WORD_GAP))
                        Text(a.label, maxLines = 1, softWrap = false)
                    } else Box(
                        Modifier
                            .weight(1f)
                            .animateWidth(source)
                    ) {
                        // The bubble's own box takes no weight from the group: the box around it does.
                        Labeled(a.says, Modifier.fillMaxWidth()) {
                            FilledTonalIconButton(
                                onClick = a.run,
                                shapes = IconButtonDefaults.shapes(),
                                colors = when {
                                    a.filled -> IconButtonDefaults.filledIconButtonColors()
                                    a.error -> IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer)
                                    else -> IconButtonDefaults.filledTonalIconButtonColors()
                                },
                                interactionSource = source,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Icon(painterResource(a.icon), a.says, Modifier.size(ButtonDefaults.IconSize)) }
                        }
                    }
                },
                menuContent = { state ->
                    DropdownMenuItem(text = { Text(a.says) }, onClick = { a.run(); state.dismiss() })
                },
            )
        }
    }
}

/** The padding at each end of a button with its word, and the room between its icon and the word. */
private val WORD_PADDING = 8.dp
private val WORD_GAP = 6.dp
