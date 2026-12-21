// LAST_UPDATED: [2026-12-21 Mon 20:10]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.lastShown
import com.mtwabpin.kolahal.ui.narrowOut
import com.mtwabpin.kolahal.ui.widenIn
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.delay

/*
 * What starts a list's row with `done` ([WidgetSpec.Row.done]), and what a tick does to it.
 * - [DoneMark.CHECK], every plugin's list: a checkbox ([RowCheck]) that shows the row's state.
 * - [DoneMark.DOT], Kolahal's own Todos card: a small dot, and a tap on it, the row's start, marks
 *   its todo done ([WidgetSpec.Row.markTap], [rowPress]); a tap on the todo's words opens its page.
 *   The row is struck through and dimmed at once ([struck]), fades out after a moment, and the card
 *   shows Undo for a few seconds ([LocalListUndo]).
 * The Todos card sets it for what it draws ([LocalDoneMark]); the list code reads it, so the looks
 * share their rows with the plugins' lists.
 */

/** What starts a list's row with `done` ([LocalDoneMark]). */
internal enum class DoneMark {
    /** A checkbox, ticked when the row is done: a plugin's list. */
    CHECK,

    /** A small dot; a done row is struck through, then leaves: the Todos card. */
    DOT,
}

/** The [DoneMark] of the list drawn inside: [DoneMark.CHECK] but in the Todos card. */
internal val LocalDoneMark = staticCompositionLocalOf { DoneMark.CHECK }

/** How long the Todos card's rows take after a tick, and how its dot is drawn. */
internal object DoneDots {
    /** A ticked row stays, struck through, this long before it fades out. */
    const val STRUCK_MS = 2_000L

    /** How long it takes to fade out. */
    const val FADE_MS = 300

    /** A ticked row is off the card this long after its tick: it has faded out, and the rows under it move up. */
    const val GONE_MS = STRUCK_MS + FADE_MS

    /** Undo stays on the card this long after the last tick. */
    const val UNDO_MS = 5_000L

    /** How much of a struck row shows while it waits to fade. */
    const val STRUCK_ALPHA = 0.55f

    /** The dot, across, in dp: a row's color's dot ([rowLeadDp]). */
    const val DOT_DP = 8f

    /** The room after the dot, in dp. */
    const val GAP_DP = 10f

    /** The room the dot takes in front of a title, in dp: the dot and the room after it. */
    const val LEAD_DP = DOT_DP + GAP_DP
}

/** Whether [row] starts with a checkbox: a row with `done` in a list of [mark] [DoneMark.CHECK]. Pure. */
internal fun checked(row: WidgetSpec.Row, mark: DoneMark): Boolean = row.done != null && mark == DoneMark.CHECK

/**
 * Whether [row], without a checkbox, has a dot at its start: its color's, or with [DoneMark.DOT] a
 * row with `done`, in its color or the quiet text color. Pure.
 */
internal fun dotted(row: WidgetSpec.Row, mark: DoneMark): Boolean =
    !checked(row, mark) && (row.color != null || (mark == DoneMark.DOT && row.done != null))

/** Whether a row that is [done] is drawn struck through, as it waits to leave ([DoneMark.DOT]). */
@Composable
internal fun isStruck(done: Boolean?): Boolean = done == true && LocalDoneMark.current == DoneMark.DOT

/** [this] struck through when [on] ([isStruck]). */
internal fun TextStyle.struck(on: Boolean): TextStyle = if (on) copy(textDecoration = TextDecoration.LineThrough) else this

/** A row's dot, [DoneDots.DOT_DP] across, in [color]. */
@Composable
internal fun RowDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(DoneDots.DOT_DP.dp)
            .clip(CircleShape)
            .background(color)
            .testTag(ROW_DOT_TAG)
    )
}

/** The test tag of a row's dot ([RowDot]). */
internal const val ROW_DOT_TAG = "row-dot"

/**
 * What starts a row that has `done`, as [LocalDoneMark] says: its checkbox ([RowCheck]) in [color]
 * or the card's [role], or its dot ([RowDot]) in [color] or the quiet text color.
 */
@Composable
internal fun RowDone(done: Boolean, color: Color?, role: Color, modifier: Modifier = Modifier) {
    if (LocalDoneMark.current == DoneMark.DOT) RowDot(color ?: lookColors().muted, modifier)
    else RowCheck(done, color ?: role, modifier)
}

/**
 * A row that is [done] in the Todos card ([isStruck]): dimmed at once ([DoneDots.STRUCK_ALPHA]),
 * and after [DoneDots.STRUCK_MS] it fades out. The card takes it off then ([DoneDots.GONE_MS]).
 * Opened again (Undo, or a second tap), it shows in full at once. Nothing for any other row.
 */
@Composable
internal fun Modifier.struck(done: Boolean?): Modifier {
    val on = isStruck(done)
    val fade = remember { Animatable(DoneDots.STRUCK_ALPHA) }
    LaunchedEffect(on) {
        fade.snapTo(DoneDots.STRUCK_ALPHA)
        if (on) {
            delay(DoneDots.STRUCK_MS)
            if (ValueAnimator.areAnimatorsEnabled()) fade.animateTo(0f, tween(DoneDots.FADE_MS)) else fade.snapTo(0f)
        }
    }
    return if (on) graphicsLayer { alpha = fade.value } else this
}

/**
 * Undo on a card: [said] is what it brings back, for a screen reader ("Undo: Buy milk"), and [tap]
 * what a tap sends, through [onTap]; null where the card takes no taps (the Widgets screen).
 */
@Immutable
internal class ListUndo(val said: String, val tap: WidgetTap, val onTap: ((WidgetTap) -> Unit)?)

/**
 * The Todos card's Undo while it has one ([DoneDots.UNDO_MS] after a tick), for its list's looks to
 * draw: at the end of the name line over the rows ([NameLine], Bold's and Split's title), else in a
 * corner over the rows ([UndoCorner]). Null everywhere else.
 */
internal val LocalListUndo = compositionLocalOf<ListUndo?> { null }

/**
 * Undo, in the card's [role] where it reads on the card ([smallInk]), in [style]: a button that
 * brings back what [undo] says, on [ground], with [inside] around its word within its touch. Its
 * touches reach 48 dp (Compose's minimum), more than its line is tall, as [opensList]'s do.
 */
@Composable
internal fun UndoText(
    undo: ListUndo,
    role: Color,
    style: TextStyle = MaterialTheme.typography.labelLargeEmphasized,
    modifier: Modifier = Modifier,
    // Split's card is see-through: its words are on its tiles.
    ground: Color = lookColors().let { if (it.card.alpha < 1f) it.tile else it.card },
    inside: PaddingValues = PaddingValues(0.dp),
) {
    Text(
        "Undo",
        style = style,
        color = smallInk(role, ground),
        maxLines = 1,
        modifier = modifier
            .then(
                undo.onTap?.let { go ->
                    Modifier.clickable(onClickLabel = undo.tap.label, role = Role.Button) { go(undo.tap) }
                } ?: Modifier
            )
            .semantics { contentDescription = "Undo: ${undo.said}" }
            .testTag(UNDO_TAG)
            .padding(inside)
    )
}

/** The test tag of Undo ([UndoText]). */
internal const val UNDO_TAG = "todo-undo"

/**
 * [undo] in a line of words ([UndoText]): it fades in as its room opens, and out as it closes, so
 * what is beside it moves along. Nothing while there is none.
 */
@Composable
internal fun RowScope.FadingUndo(
    undo: ListUndo?,
    role: Color,
    style: TextStyle = MaterialTheme.typography.labelLargeEmphasized,
    modifier: Modifier = Modifier,
) {
    // The Undo there was, kept while it fades out.
    val last = lastShown(undo)
    AnimatedVisibility(undo != null, enter = widenIn(), exit = narrowOut(quickFade = true)) {
        last?.let { UndoText(it, role, style, modifier) }
    }
}

/**
 * [content], a list with no name line over it (a small or a wide card), with the card's Undo
 * ([LocalListUndo]) over its bottom end corner while there is one, on a chip of the role's container
 * so it reads over a row.
 */
@Composable
internal fun UndoCorner(role: Color, content: @Composable BoxScope.() -> Unit) {
    val undo = LocalListUndo.current
    val last = lastShown(undo)
    Box(Modifier.fillMaxSize()) {
        content()
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            undo != null,
            Modifier.align(Alignment.BottomEnd),
            enter = fadeIn(motion.defaultEffectsSpec()),
            exit = fadeOut(motion.fastEffectsSpec()),
        ) {
            val chip = roleContainer(role)
            last?.let {
                UndoText(
                    it,
                    role,
                    MaterialTheme.typography.labelLargeEmphasized,
                    Modifier
                        .clip(CircleShape)
                        .background(chip),
                    ground = chip,
                    inside = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** [content] in an [UndoCorner] when [on] (a list whose name line is hidden, so Undo has no place there), else as it is. */
@Composable
internal fun UndoCornerIf(on: Boolean, role: Color, content: @Composable () -> Unit) {
    if (on) UndoCorner(role) { content() } else content()
}
