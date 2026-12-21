// LAST_UPDATED: [2026-12-21 Mon 11:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import com.mtwabpin.kolahal.ui.home.detectLineSwipe
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sign

/** The test tag of the strip under a reminder's row while it is swiped. */
internal const val REMINDER_SWIPE_STRIP = "reminder-swipe-strip"

/**
 * One reminder: its text, and under it its time ([time]) and how it repeats ("18:30 · Every Mon").
 * - A tap edits it ([onEdit]); a long press opens its actions ([onHold], [ReminderActionsSheet]).
 * - A swipe to the right snoozes it 10 minutes ([onSnooze]); one to the left deletes it
 *   ([onDelete], with Undo), as [SwipeRow] says.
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
    onDelete: () -> Unit,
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
    onRemove: () -> Unit,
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
            color = if (p.handled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The head of the past reminders, after the others: "Past · 5", and a chevron that turns as a tap
 * opens or folds them ([open]). It is the first row of their group, as the Todo page's Done · 3 is
 * (the same look, built here: that one is private to the Todo page).
 */
@Composable
internal fun PastHeader(count: Int, open: Boolean, shapes: ListItemShapes, modifier: Modifier, onToggle: () -> Unit) {
    SegmentedListItem(
        onClick = onToggle,
        shapes = shapes,
        colors = segColors(),
        trailingContent = {
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(if (open) 180f else 0f),
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .testTag("reminder-past-head"),
    ) { Text("Past · $count", color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/**
 * A row of the Reminders page that swipes both ways: [content] over [supporting], and a tap
 * ([onClick]) and a long press ([onHold], said as [holdLabel]).
 * - A swipe to the right acts ([onRight], said as [right]) once past a short way
 *   ([SHORT_SWIPE_DP]), and the row springs back. One to the left acts ([onLeft], said as [left])
 *   past a third of its width, and the row slides out. Right and left are the screen's, as the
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
    onLeft: () -> Unit,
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
                        CustomAccessibilityAction(left) { onLeft(); true },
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
                                        toLeft()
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
 * once") over four big buttons, Snooze 10 min, Snooze 1 h, Edit, and Delete last, in the error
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigAction(R.drawable.ic_schedule, "Snooze 10 min", "reminder-action-snooze10") { closer.close { onSnooze(10) } }
            BigAction(R.drawable.ic_schedule, "Snooze 1 h", "reminder-action-snooze60") { closer.close { onSnooze(60) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigAction(R.drawable.ic_edit, "Edit", "reminder-action-edit") { closer.close(onEdit) }
            BigAction(R.drawable.ic_delete, "Delete", "reminder-action-delete", danger = true) { closer.close(onDelete) }
        }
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigAction(R.drawable.ic_schedule, "Remind in 10 min", "reminder-past-action-in10") { closer.close { onRemind(10) } }
            BigAction(R.drawable.ic_schedule, "Remind in 1 hour", "reminder-past-action-in60") { closer.close { onRemind(60) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigAction(R.drawable.ic_edit, "Remind again…", "reminder-past-action-again") { closer.close(onAgain) }
            BigAction(R.drawable.ic_delete, "Remove", "reminder-past-action-remove", danger = true) { closer.close(onRemove) }
        }
    }
}

/** The frame of the actions sheets: [text] and [time] over the rows of [buttons]. A button slides the sheet down, then acts. */
@Composable
private fun ActionsSheet(text: String, time: String, onDismiss: () -> Unit, buttons: @Composable ColumnScope.(SheetCloser) -> Unit) {
    val closer = rememberSheetCloser(onDismiss)
    GuiSheet(onDismiss = onDismiss, closer = closer) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(time, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            buttons(closer)
        }
    }
}

/**
 * One of the actions sheets' buttons: half the row, 56 dp tall, its icon and word at its start. A
 * longer word (Remind in 1 hour) wraps on a narrow phone rather than being cut.
 */
@Composable
private fun RowScope.BigAction(icon: Int, label: String, tag: String, danger: Boolean = false, onClick: () -> Unit) {
    FilledTonalButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onClick,
        colors = if (danger) ButtonDefaults.filledTonalButtonColors(contentColor = MaterialTheme.colorScheme.error)
        else ButtonDefaults.filledTonalButtonColors(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier
            .weight(1f)
            .height(56.dp)
            .testTag(tag),
    ) {
        Icon(painterResource(icon), null)
        Spacer(Modifier.width(12.dp))
        Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
    }
}
