// LAST_UPDATED: [2026-12-11 Fri 23:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * The rows of a card's list (a list, a checklist, the Todos card, an agenda) and of the Shortcuts
 * editor move when rows come, go or change places: each row is kept by what it shows rather than by
 * its place ([rowKeys]), and slides from where it was to its new place in the theme's motion
 * ([moving]). Only the place moves: a row's size, and a row that comes or goes, change at once, so the
 * card keeps its height rules. With Android's animations off, every row is in its place at once.
 */

/**
 * A key for each of a list's rows, from [ids], what each row shows (its words, an event's title and
 * start): the id, and how many rows before it have the same id. A row keeps its key when rows before
 * it come, go or move, and two rows with the same words still have keys of their own.
 */
internal fun <T> rowKeys(ids: List<T>): List<Pair<T, Int>> {
    val seen = HashMap<T, Int>()
    return ids.map { id ->
        val n = seen[id] ?: 0
        seen[id] = n + 1
        id to n
    }
}

/**
 * This row slides from where it was in its column to its new place, on the theme's default spatial
 * spring, when the rows around it change. Its place is taken within its parent, so the card's own
 * moves (a page swipe, Arrange widgets) move the row with it at once. Its first place is taken as it is.
 * It reads its place while it is placed, so Compose places the row again whenever a layout above it
 * moves: on every frame of a page swipe or a scroll. For a handful of rows in a plain column, not for
 * a long list or a lazy list's items.
 */
@Composable
internal fun Modifier.moving(): Modifier {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val scope = rememberCoroutineScope()
    val place = remember { RowPlace() }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            val at = coordinates?.positionInParent()?.round()
            placeable.place(if (at == null) IntOffset.Zero else place.shift(at, scope, spec))
        }
    }
}

/** A row drawn by [content] that moves as [moving] says; [content] takes the row's size. */
@Composable
internal fun MovingRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.moving(), propagateMinConstraints = true) { content() }
}

/** Where a row is drawn in its parent ([moving]), as it goes from one place to the next. */
private class RowPlace {
    private var drawn: Animatable<IntOffset, AnimationVector2D>? = null
    private var target: IntOffset? = null

    /**
     * How far from [at], its place now, the row is drawn: where it was drawn, on its way to [at].
     * A new place starts a move there; the first place is taken at once, as is every place while
     * Android's animations are off.
     */
    fun shift(at: IntOffset, scope: CoroutineScope, spec: FiniteAnimationSpec<IntOffset>): IntOffset {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            drawn = null
            return IntOffset.Zero
        }
        val anim = drawn ?: Animatable(at, IntOffset.VectorConverter).also {
            drawn = it
            target = at
        }
        if (at != target) {
            target = at
            scope.launch { anim.animateTo(at, spec) }
        }
        return anim.value - at
    }
}
