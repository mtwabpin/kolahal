/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim

/**
 * The bar at the bottom of a page ([GuiListPage], [CommandScreen]), within reach of a thumb. At most two rows:
 * - a row with [field] (a search field, with what belongs to it), then [actions], then [end] (the
 *   page's floating button, when it sits in the bar). A field takes the room it is given with `weight`;
 *   without one, [end] goes to the row's end.
 * - under it, [tabs]: the Settings | Scripts | Shaders | Feeds row ([FeatureTabs]).
 *
 * In the bottom app bars' color, as the Feeds window's bar, over the navigation bar. With three-button
 * navigation the page's color is behind the buttons, as under every list ([navigationBarScrim]), and
 * the bar ends above them; the gesture handle has the bar's color behind it. The page makes room for
 * the keyboard around it, so the bar sits on the keyboard while one is up. A page with none of these
 * has no bar.
 */
@Composable
internal fun PageBar(
    field: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
    tabs: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = BottomAppBarDefaults.containerColor,
        modifier = modifier.fillMaxWidth().navigationBarScrim(),
    ) {
        Column(
            Modifier
                .windowInsetsPadding(BottomAppBarDefaults.windowInsets)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("page-bar"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (field != null || actions != null || end != null) Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                field?.invoke(this)
                actions?.invoke(this)
                if (end != null) {
                    if (field == null) Spacer(Modifier.weight(1f))
                    end()
                }
            }
            tabs?.invoke()
        }
    }
}
