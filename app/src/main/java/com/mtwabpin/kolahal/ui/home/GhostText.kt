// LAST_UPDATED: [2026-12-27 Sun 14:39]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.terminal.Ghost
import com.mtwabpin.kolahal.terminal.Scramble
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.tty.TtyPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The ghost text to show in the prompt now ([TerminalViewModel.ghost]): worked out again with the line and with the lists behind the suggestions. */
@Composable
internal fun rememberGhost(vm: TerminalViewModel, configVersion: Int, scramble: Scramble?): Ghost? {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val commandNames by vm.commandNames.collectAsStateWithLifecycle()
    val prefsVersion by vm.appPrefsVersion.collectAsStateWithLifecycle()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val loaded by vm.suggestionsLoaded.collectAsStateWithLifecycle()
    val input = vm.input
    return remember(input, configVersion, scramble, apps, commandNames, prefsVersion, contacts, loaded) { vm.ghost() }
}

/** How far a swipe right goes, as a share of the prompt's width, before letting go takes the ghost text: about 50 dp on a phone. A third was too long. */
private const val TAKE_SHARE = 0.4f / 3

/** The swipe that takes the ghost text, and whether the text has room to show. */
@Stable
internal class GhostPull {
    /** How far the swipe is: 0 at rest, 1 once letting go takes the text. */
    var part by mutableFloatStateOf(0f)

    /** Whether letting go takes it: then it shows in the typed text's color. */
    val armed: Boolean get() = part >= 1f

    /** False when what is typed leaves no room for it: then the swipe turns the page. Set as the line is laid out, and read as a finger moves. */
    var fits = false
}

/**
 * A swipe right on the prompt while [ghost] shows calls [onTake] when it is let go past [TAKE_SHARE]. Any other
 * sideways drag is left to what is under the prompt, home's pager, which turns the page. It is right in a right-to-left
 * layout too: a command is written left to right there.
 */
@Composable
internal fun Modifier.ghostSwipe(ghost: Ghost?, pull: GhostPull, onTake: (Ghost) -> Unit): Modifier {
    val current by rememberUpdatedState(ghost)
    val take by rememberUpdatedState(onTake)
    val haptics = currentHaptics()
    val scope = rememberCoroutineScope()
    return pointerInput(pull) {
        var moved = 0f
        var armed = false
        var back: Job? = null
        fun rest() {
            armed = false
            back = scope.launch { animate(pull.part, 0f) { value, _ -> pull.part = value } }
        }
        detectLineSwipe(
            takes = { dx ->
                (dx > 0 && pull.fits && current != null).also {
                    if (it) {
                        back?.cancel()
                        moved = 0f
                        armed = false
                    }
                }
            },
            onDragEnd = {
                val shown = current
                if (armed && shown != null) {
                    haptics.play(Haptic.DONE)
                    pull.part = 0f
                    take(shown)
                } else rest()
            },
            onDragCancel = ::rest,
        ) { dx ->
            moved += dx
            pull.part = (moved / (size.width * TAKE_SHARE)).coerceIn(0f, 1f)
            armed = haptics.cross(armed, pull.armed)
        }
    }
}

/** The swipe's action for a screen reader, on the prompt's field: "Run todo add milk". The ghost text itself isn't read as typed. */
internal fun Modifier.ghostAction(ghost: Ghost?, onTake: (Ghost) -> Unit): Modifier = if (ghost == null) this else semantics {
    val verb = if (ghost.app != null) "Open" else if (ghost.runs) "Run" else "Complete to"
    customActions = listOf(CustomAccessibilityAction("$verb ${ghost.line}") { onTake(ghost); true })
}

/**
 * The GUI prompt's field ([field]) with [ghost]'s text after what is typed, in [style] but faint: the muted color as faded
 * as the log's dimmed lines, so it doesn't pass for typed text. It gets stronger as the swipe goes on, and has the typed
 * text's color once letting go takes it. It is cut short with `…` at the field's end.
 * - [textEnd]: where the typed text ends in the field, in pixels, as the field was last laid out.
 * - It doesn't show where what is typed leaves less than about three letters for it, nor in a right-to-left layout, where
 *   the field keeps the typed text at its right end.
 */
@Composable
internal fun GhostLine(ghost: Ghost?, pull: GhostPull, style: TextStyle, textEnd: () -> Float, field: @Composable () -> Unit) {
    val faint = Term.dim.copy(alpha = TtyPalette.DIM_ALPHA)
    val full = style.color
    Layout(
        content = {
            Box(propagateMinConstraints = true) { field() }
            if (ghost != null) BasicText(
                ghost.rest,
                style = style,
                color = { if (pull.armed) full else lerp(faint, full, pull.part / 2) },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics { testTag = "prompt-ghost" },
            )
        },
        // A new one for each line, so the field is measured first and the ghost text goes after it.
        measurePolicy = remember(ghost, pull, style) {
            MeasurePolicy { measurables, constraints ->
                val typed = measurables[0].measure(constraints)
                val rest = measurables.getOrNull(1)
                val x = textEnd().roundToInt()
                val room = typed.width - x
                val least = (style.fontSize.toPx() * 2).roundToInt()
                val placed = rest?.takeIf { layoutDirection == LayoutDirection.Ltr && x >= 0 && room >= minOf(least, it.maxIntrinsicWidth(typed.height)) }
                    ?.measure(Constraints(maxWidth = room.coerceAtLeast(0)))
                pull.fits = placed != null
                layout(typed.width, typed.height) {
                    typed.place(0, 0)
                    placed?.place(x, (typed.height - placed.height) / 2)
                }
            }
        },
    )
}
