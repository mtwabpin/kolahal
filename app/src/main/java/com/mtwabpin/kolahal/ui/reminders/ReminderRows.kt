// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.productivity.PastReminder
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderGroups
import com.mtwabpin.kolahal.terminal.SHORT_SWIPE_DP
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.SheetCloser
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.home.detectLineSwipe
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.theme.rememberWordsOn
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.fitLabel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sign

/** The test tag of the strip under a reminder's row while it is swiped. */
internal const val REMINDER_SWIPE_STRIP = "reminder-swipe-strip"

/**
 * One reminder: its text, and under it its time ([time]) and how it repeats ("18:30 · Every Mon").
 * - A tap edits it ([onEdit]); a long press opens its actions ([onHold], [ReminderActionsSheet]).
 * - A swipe to the right snoozes it 10 minutes ([onSnooze]); one to the left deletes it
 *   ([onDelete], with Undo), as [SwipeRow] says. What [onDelete] is given brings the row back.
 * - Screen readers get both as actions.
 */
@Composable
internal fun ReminderRow(
    r: Reminder,
    time: String,
    index: Int,
    count: Int,
    modifier: Modifier,
    onEdit: () -> Unit,
    onHold: () -> Unit,
    onSnooze: () -> Unit,
    onDelete: (kept: () -> Unit) -> Unit,
) {
    val repeat = ReminderGroups.repeatLabel(r)
    SwipeRow(
        shapes = segShapes(index, count),
        right = "Snooze 10 min",
        left = "Delete",
        tag = "reminder-${r.id}",
        holdLabel = "Snooze, edit or delete",
        modifier = modifier,
        onClick = onEdit,
        onHold = onHold,
        onRight = onSnooze,
        onLeft = onDelete,
        supporting = if (repeat != null) "$time · $repeat" else time,
    ) { Text(r.text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/**
 * One past reminder, under Past: its text, and when it went off under it ([time], "Today 09:00").
 * One that was handled ([PastReminder.handled]) is dimmed, its text in the muted color as a
 * finished todo's is, without the line through it: it wasn't done, only seen to. One not handled
 * is in the text's own color.
 * - A tap opens Remind again ([onAgain], [RemindAgainSheet]); a long press opens its actions
 *   ([onHold], [PastActionsSheet]).
 * - A swipe to the right reminds again in 10 minutes ([onRemind]); one to the left removes it from
 *   the history ([onRemove], with Undo), as a reminder's row snoozes and deletes ([SwipeRow]).
 *   What [onRemove] is given brings the row back.
 */
@Composable
internal fun PastReminderRow(
    p: PastReminder,
    time: String,
    shapes: ListItemShapes,
    modifier: Modifier,
    onAgain: () -> Unit,
    onHold: () -> Unit,
    onRemind: () -> Unit,
    onRemove: (kept: () -> Unit) -> Unit,
) {
    SwipeRow(
        shapes = shapes,
        right = "Remind in 10 min",
        left = "Remove",
        tag = "reminder-past-${p.id}",
        holdLabel = "Remind again or remove",
        modifier = modifier,
        onClick = onAgain,
        onHold = onHold,
        onRight = onRemind,
        onLeft = onRemove,
        supporting = time,
        state = if (p.handled) "Handled" else null,
    ) {
        Text(
            p.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = if (p.handled) rowWords().grey else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * A row of the Reminders page that swipes both ways: [content] over [supporting], and a tap
 * ([onClick]) and a long press ([onHold], said as [holdLabel]).
 * - A swipe to the right acts ([onRight], said as [right]) once past a short way
 *   ([SHORT_SWIPE_DP]), and the row springs back. One to the left acts ([onLeft], said as [left])
 *   past a third of its width, and the row slides out. [onLeft] calls what it is given when the row
 *   stays (the write failed), and the row slides back. Right and left are the screen's, as the
 *   finger moves, as a log line's and a feed item's are. While the row moves, a strip under it says
 *   what letting go does.
 * - Screen readers get both as actions, and [state] when there is one.
 */
@Composable
private fun SwipeRow(
    shapes: ListItemShapes,
    right: String,
    left: String,
    tag: String,
    holdLabel: String,
    modifier: Modifier,
    onClick: () -> Unit,
    onHold: () -> Unit,
    onRight: () -> Unit,
    onLeft: (kept: () -> Unit) -> Unit,
    supporting: String,
    state: String? = null,
    content: @Composable () -> Unit,
) {
    val short = with(LocalDensity.current) { SHORT_SWIPE_DP.dp.toPx() }
    // How far the row is pulled, in the screen's pixels as the finger moves: more than 0 to the right.
    val pull = remember { Animatable(0f) }
    var rowWidth by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    val haptics = currentHaptics()
    val toRight by rememberUpdatedState(onRight)
    val toLeft by rememberUpdatedState(onLeft)
    // The way the row is pulled, or 0: what is under the row changes with it, not with every pixel.
    val pulled by remember { derivedStateOf { sign(pull.value) } }

    /** Whether letting go at [p] acts: a short way to the right, a third of the width to the left. */
    fun acts(p: Float): Boolean = if (p > 0f) p >= short else -p >= rowWidth / 3f

    Box(modifier.onSizeChanged { rowWidth = it.width.coerceAtLeast(1) }) {
        if (pulled != 0f) {
            val leftward = pulled < 0f
            val colors = MaterialTheme.colorScheme
            val (strip, color) = if (leftward) colors.errorContainer to colors.onErrorContainer
            else colors.secondaryContainer to colors.onSecondaryContainer
            Row(
                horizontalArrangement = if (leftward) Arrangement.Absolute.Right else Arrangement.Absolute.Left,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .matchParentSize()
                    .clip(shapes.shape)
                    .background(strip)
                    .padding(horizontal = 24.dp)
                    .testTag(REMINDER_SWIPE_STRIP),
            ) {
                Icon(painterResource(if (leftward) R.drawable.ic_delete else R.drawable.ic_schedule), null, tint = color)
                Spacer(Modifier.width(8.dp))
                Text(if (leftward) left else right, style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
        SegmentedListItem(
            onClick = onClick,
            onLongClick = onHold,
            onLongClickLabel = holdLabel,
            shapes = shapes,
            colors = segColors(),
            supportingContent = { Text(supporting) },
            modifier = Modifier
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(right) { onRight(); true },
                        CustomAccessibilityAction(left) { onLeft {}; true },
                    )
                    if (state != null) stateDescription = state
                }
                // The pull is in the screen's pixels, as the finger moves: not mirrored in a right-to-left layout.
                .absoluteOffset { IntOffset(pull.value.roundToInt(), 0) }
                .pointerInput(Unit) {
                    // Whether letting go now acts: a threshold as the row passes it, and back under it.
                    var armed = false
                    detectLineSwipe(
                        takes = { true },
                        onDragEnd = {
                            scope.launch {
                                armed = false
                                val p = pull.value
                                when {
                                    !acts(p) -> pull.animateTo(0f)
                                    p < 0f -> {
                                        haptics.play(Haptic.DONE)
                                        // Asked for as the finger lifts, not once the row is out of sight: the
                                        // slide waits for frames, which don't come while the window is stopped
                                        // (the screen off, another app on top), and a window closed first would
                                        // lose it. Then the row slides out the way it was swiped.
                                        toLeft { scope.launch { pull.animateTo(0f) } }
                                        pull.animateTo(-rowWidth.toFloat())
                                    }

                                    else -> {
                                        haptics.play(Haptic.DONE)
                                        toRight()
                                        pull.animateTo(0f)
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                armed = false
                                pull.animateTo(0f)
                            }
                        },
                    ) { dx ->
                        scope.launch {
                            pull.snapTo(pull.value + dx)
                            armed = haptics.cross(armed, acts(pull.value))
                        }
                    }
                }
                .fillMaxWidth()
                .testTag(tag),
        ) { content() }
    }
}

/**
 * A reminder's actions, on a long press: its text and when it goes off ([time], "Tomorrow 07:30 ·
 * once") over four big buttons, Snooze 10 min, Snooze 1 hour, Edit, and Delete last, in the error
 * color. A button slides the sheet down, then acts.
 */
@Composable
internal fun ReminderActionsSheet(
    r: Reminder,
    time: String,
    onDismiss: () -> Unit,
    onSnooze: (minutes: Int) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    ActionsSheet(r.text, time, onDismiss) { closer ->
        BigActionRow(
            BigAction(R.drawable.ic_schedule, "Snooze 10 min", "reminder-action-snooze10") { closer.close { onSnooze(10) } },
            BigAction(R.drawable.ic_schedule, "Snooze 1 hour", "reminder-action-snooze60") { closer.close { onSnooze(60) } },
        )
        BigActionRow(
            BigAction(R.drawable.ic_edit, "Edit", "reminder-action-edit") { closer.close(onEdit) },
            BigAction(R.drawable.ic_delete, "Delete", "reminder-action-delete", danger = true) { closer.close(onDelete) },
        )
    }
}

/**
 * A past reminder's actions, on a long press: its text and when it went off ([time], "Today
 * 09:00") over four big buttons, as a reminder's: Remind in 10 min, Remind in 1 hour (each a new
 * reminder, [onRemind]), Remind again… ([onAgain], the sheet), and Remove last, in the error color
 * ([onRemove], with Undo).
 */
@Composable
internal fun PastActionsSheet(
    p: PastReminder,
    time: String,
    onDismiss: () -> Unit,
    onRemind: (minutes: Int) -> Unit,
    onAgain: () -> Unit,
    onRemove: () -> Unit,
) {
    ActionsSheet(p.text, time, onDismiss) { closer ->
        BigActionRow(
            BigAction(R.drawable.ic_schedule, "Remind in 10 min", "reminder-past-action-in10") { closer.close { onRemind(10) } },
            BigAction(R.drawable.ic_schedule, "Remind in 1 hour", "reminder-past-action-in60") { closer.close { onRemind(60) } },
        )
        BigActionRow(
            BigAction(R.drawable.ic_edit, "Remind again…", "reminder-past-action-again") { closer.close(onAgain) },
            BigAction(R.drawable.ic_delete, "Remove", "reminder-past-action-remove", danger = true) { closer.close(onRemove) },
        )
    }
}

/**
 * The frame of the actions sheets: [text] and [time] over the rows of [buttons]. The Rules page's has a rule's
 * command in place of the time, in [style]. A button slides the sheet down, then acts.
 * It scrolls where a large font makes it taller than the screen.
 */
@Composable
internal fun ActionsSheet(
    text: String,
    time: String,
    onDismiss: () -> Unit,
    style: TextStyle = LocalTextStyle.current,
    buttons: @Composable ColumnScope.(SheetCloser) -> Unit,
) {
    val closer = rememberSheetCloser(onDismiss)
    GuiSheet(onDismiss = onDismiss, scroll = true, closer = closer) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetTitle(text, maxLines = 2)
            Text(time, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            buttons(closer)
        }
    }
}

/** One of the actions sheets' buttons ([BigActionRow]): its icon, its [label], and its test [tag]. In the error color with [danger]. */
internal class BigAction(val icon: Int, val label: String, val tag: String, val danger: Boolean = false, val onClick: () -> Unit)

/**
 * A row of the actions sheets: its [actions] as buttons of one width, 56 dp tall, each with its icon and words at its
 * start. Words too long for a line go on under each other, and the row's buttons all grow with them, so at a large font
 * none is cut. A single word wider than its button is drawn smaller ([fitLabel]).
 */
@Composable
internal fun BigActionRow(vararg actions: BigAction) {
    // The row asks its buttons for their height, which a layout that waits for its width can't say: the words are fitted from here.
    BoxWithConstraints {
        val wordsDp = ((maxWidth - BIG_ACTION_GAP * (actions.size - 1)) / actions.size - BIG_ACTION_SIDE * 2 - BIG_ACTION_ICON - BIG_ACTION_ICON_GAP).value
        Row(
            horizontalArrangement = Arrangement.spacedBy(BIG_ACTION_GAP),
            modifier = Modifier.height(IntrinsicSize.Min),
        ) {
            for (action in actions) BigActionButton(action, wordsDp)
        }
    }
}

/** The room between two of [BigActionRow]'s buttons, and in one: its sides, its icon, and the room after the icon. */
private val BIG_ACTION_GAP = 8.dp
private val BIG_ACTION_SIDE = 16.dp
private val BIG_ACTION_ICON = 24.dp
private val BIG_ACTION_ICON_GAP = 12.dp

/** The most lines of a button's words: one for each word of the longest, Remind in 10 min. */
private const val BIG_ACTION_LINES = 4

/** One of [BigActionRow]'s buttons, with [wordsDp] of width for its words. */
@Composable
private fun RowScope.BigActionButton(action: BigAction, wordsDp: Float) {
    FilledTonalButton(
        // Fully round at 56 dp. A taller one keeps these corners, so they stay clear of its words.
        shapes = ButtonDefaults.shapes(shape = RoundedCornerShape(28.dp)),
        onClick = action.onClick,
        colors = if (action.danger) ButtonDefaults.filledTonalButtonColors(contentColor = rememberWordsOn(MaterialTheme.colorScheme.secondaryContainer).error)
        else ButtonDefaults.filledTonalButtonColors(),
        contentPadding = PaddingValues(horizontal = BIG_ACTION_SIDE, vertical = 6.dp),
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .heightIn(min = 56.dp)
            .testTag(action.tag),
    ) {
        Icon(painterResource(action.icon), null, Modifier.size(BIG_ACTION_ICON))
        Spacer(Modifier.width(BIG_ACTION_ICON_GAP))
        // Lines of about one length: "Snooze" over "1 hour", not "Snooze 1" over "hour".
        val fit = fitLabel(action.label, LocalTextStyle.current.copy(lineBreak = LineBreak.Heading), wordsDp, BIG_ACTION_LINES)
        Text(action.label, style = fit.style, maxLines = fit.lines, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
    }
}
