// LAST_UPDATED: [2026-12-24 Thu 20:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim

/**
 * The bar at the bottom of a page of its own ([GuiListPage], [CommandScreen]), within reach of a
 * thumb: one row with [field] (a search or add field, with what belongs to it), then [actions], then
 * [end] (the page's floating button, when it sits in the bar). A field takes the room it is given
 * with `weight`; without one, [end] goes to the row's end. The four tab pages have the navigation
 * bar instead ([FeatureTabs]).
 *
 * A page whose list has one button at its foot (Setup, the haptics test) gives it as [end] alone, at the row's end. A button in
 * a plain box there has no ground: the rows scroll on behind it, and it covers what they have at their end.
 *
 * In the bottom app bars' color, as the Feeds window's bar, over the navigation bar. With three-button
 * navigation the page's color is behind the buttons, as under every list ([navigationBarScrim]), and
 * the bar ends above them; the gesture handle has the bar's color behind it. The page makes room for
 * the keyboard around it, so the bar sits on the keyboard while one is up.
 *
 * When the row turns into another, a field taking the place of actions or the reverse (an open
 * search), the two cross-fade ([fadeSwap]). A change within the same kind of row shows at once.
 */
@Composable
internal fun PageBar(
    field: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = BottomAppBarDefaults.containerColor,
        modifier = modifier.fillMaxWidth().navigationBarScrim(),
    ) {
        // The kinds of row, and each one's parts as last given: the one going shows what it showed.
        val kind = RowKind(field != null, actions != null)
        val parts = remember { HashMap<RowKind, RowParts>() }
        val now = RowParts(field, actions, end)
        parts[kind] = now
        AnimatedContent(
            targetState = kind,
            transitionSpec = fadeSwap(),
            label = "page bar",
            modifier = Modifier
                .bottomBarRoom()
                .fillMaxWidth()
                .testTag("page-bar"),
        ) { shown ->
            val row = if (shown == kind) now else parts[shown] ?: return@AnimatedContent
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.field?.invoke(this)
                row.actions?.invoke(this)
                if (row.end != null) {
                    if (row.field == null) Spacer(Modifier.weight(1f))
                    row.end.invoke()
                }
            }
        }
    }
}

/**
 * The room around what a page's bottom bar holds, a field or buttons: clear of the navigation bar, the page's margin
 * at the sides, and 8 dp over and under it. [sides]: the margin of a page that has another.
 */
@Composable
internal fun Modifier.bottomBarRoom(sides: Dp = PAGE_MARGIN): Modifier =
    windowInsetsPadding(BottomAppBarDefaults.windowInsets).padding(horizontal = sides, vertical = 8.dp)

/** Which parts a [PageBar]'s row has: a field, actions. */
private data class RowKind(val field: Boolean, val actions: Boolean)

/** A [PageBar] row's parts. */
private class RowParts(
    val field: (@Composable RowScope.() -> Unit)?,
    val actions: (@Composable RowScope.() -> Unit)?,
    val end: (@Composable () -> Unit)?,
)
