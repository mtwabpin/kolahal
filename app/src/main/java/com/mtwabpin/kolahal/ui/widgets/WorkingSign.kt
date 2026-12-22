// LAST_UPDATED: [2026-12-22 Tue 14:16]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.terminal.TapRuns
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/*
 * How a widget's button or switch shows that the run a tap started goes on: the loading shape in its
 * icon's place, and "working" for a screen reader. A switch shows it from the tap ([TogglesBody]); a
 * button only once its run takes a while ([tapWorking]).
 */

/** When a button shows its run ([tapWorking]). Pure: times in milliseconds, on one clock that never goes back. */
internal object WorkingTimes {
    /** A run shorter than this shows no sign, so a quick plugin's button doesn't flicker. */
    const val AFTER_MS = 300L

    /** The least time the sign stays once it shows, so it doesn't flash. */
    const val LEAST_MS = 500L

    /** How long until the sign shows at [now], for a run that goes on [since]. 0: at once. */
    fun showIn(since: Long, now: Long): Long = (since + AFTER_MS - now).coerceIn(0L, AFTER_MS)

    /** How long the sign that shows since [shownAt] stays at [now], when its run has ended. 0: it goes at once. */
    fun hideIn(shownAt: Long, now: Long): Long = (shownAt + LEAST_MS - now).coerceIn(0L, LEAST_MS)
}

/** The runs that taps on the card of the widget [widget] (its key) started and that go on: [going], with every widget's. */
@Immutable
internal class CardRuns(val widget: String, val going: StateFlow<Map<TapRuns.Item, TapRuns.Going>>)

/** The card's runs, for its buttons ([tapWorking]). Null where a button shows none: the Widgets screen, a plugin's page. */
internal val LocalCardRuns = compositionLocalOf<CardRuns?> { null }

/**
 * Whether the button with the action [tap] shows that its run goes on. It does from
 * [WorkingTimes.AFTER_MS] after the tap until the run ends, and for [WorkingTimes.LEAST_MS] at
 * least. On a page opened again during a run it shows at once.
 */
@Composable
internal fun tapWorking(tap: WidgetTap): Boolean {
    val runs = LocalCardRuns.current ?: return false
    val going by runs.going.collectAsStateWithLifecycle()
    val since = going[TapRuns.Item(runs.widget, tap)]?.since
    // When the sign came up; null while it doesn't show.
    var shownAt by remember {
        val now = SystemClock.elapsedRealtime()
        mutableStateOf(now.takeIf { since != null && WorkingTimes.showIn(since, now) == 0L })
    }
    LaunchedEffect(since) {
        val shown = shownAt
        if (since != null && shown == null) {
            delay(WorkingTimes.showIn(since, SystemClock.elapsedRealtime()))
            shownAt = SystemClock.elapsedRealtime()
        } else if (since == null && shown != null) {
            delay(WorkingTimes.hideIn(shown, SystemClock.elapsedRealtime()))
            shownAt = null
        }
    }
    return shownAt != null
}

/** A screen reader hears "working" for a button or a switch whose run goes on ([working]). */
internal fun SemanticsPropertyReceiver.saysWorking(working: Boolean) {
    if (working) stateDescription = "working"
}

/**
 * [content] (an icon, or the label of a button without one), and while [working] the loading shape
 * in its place ([WorkingSign]). The content keeps its room and is only not drawn, so nothing moves
 * and a screen reader still finds its words.
 */
@Composable
internal fun SignInPlace(working: Boolean, color: Color = LocalContentColor.current, content: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.drawWithContent { if (!working) drawContent() }) { content() }
        // The shape may be a little larger than an icon: it reaches past the icon's room and takes none.
        if (working) WorkingSign(
            Modifier
                .matchParentSize()
                .wrapContentSize(unbounded = true),
            color
        )
    }
}

/**
 * The sign of a button or a switch whose run goes on: the loading shape, as tall as an icon.
 * - The shape changes form for as long as it is drawn. So it is drawn only while the widgets page
 *   is in view, and only until the run ends, or its wait does ([TogglesBody], [tapWorking]).
 * - It is no item for a screen reader: the button or the switch says "working" itself ([saysWorking]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WorkingSign(modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    Box(modifier.size(24.dp), contentAlignment = Alignment.Center) {
        if (cardSeen()) LoadingIndicator(
            Modifier
                .fillMaxSize()
                .clearAndSetSemantics {},
            color = color
        )
        else Text("…", color = color, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}
