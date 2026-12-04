/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim

/** The screens behind the gear, in tab order. */
internal val FEATURE_TABS = listOf(Screen.SETTINGS, Screen.SCRIPTS, Screen.SHADERS, Screen.FEEDS)

/**
 * The Settings | Scripts | Shaders | Feeds navigation bar at the bottom of each of these four screens
 * ([GuiListPage]'s tabs): Material's short navigation bar, each section an icon over its word.
 * - The open section's icon is in the accent's pill, filled where its icon has a filled form.
 * - Each item is a tab to a screen reader: "Selected" on the open one, "1 of 4" and so on.
 * - Switching sections replaces the screen ([TerminalViewModel.switchTab]), so one Back leaves all four.
 * - With three-button navigation the page's color is behind the buttons ([navigationBarScrim]) and
 *   the items end above them; the gesture handle has the bar's color behind it.
 * - At a large font size, a word that doesn't fit shrinks to fit its item, down to the usual font
 *   size's 10 sp, then ends in "…".
 */
@Composable
internal fun FeatureTabs(vm: TerminalViewModel, current: Screen, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelMedium
    // The smallest size is 10 sp at the usual font size, at every font size: four words fit a narrow phone at 2×.
    val smallest = (10f / LocalDensity.current.fontScale).sp
    val autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = style.fontSize, stepSize = 1.sp)
    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedIndicatorColor = colors.primary,
        selectedIconColor = colors.onPrimary,
    )
    ShortNavigationBar(
        modifier
            .navigationBarScrim()
            .testTag("feature-tabs"),
    ) {
        for (screen in FEATURE_TABS) {
            val on = screen == current
            val (label, icon) = when (screen) {
                Screen.FEEDS -> "Feeds" to R.drawable.ic_nav_rss_feed
                Screen.SCRIPTS -> "Scripts" to R.drawable.ic_nav_code
                Screen.SHADERS -> "Shaders" to if (on) R.drawable.ic_nav_gradient_fill else R.drawable.ic_nav_gradient
                else -> "Settings" to if (on) R.drawable.ic_nav_settings_fill else R.drawable.ic_nav_settings
            }
            ShortNavigationBarItem(
                selected = on,
                onClick = { if (!on) vm.switchTab(screen) },
                // The word under it names the item.
                icon = { Icon(painterResource(icon), contentDescription = null) },
                label = {
                    Text(
                        label,
                        style = style,
                        autoSize = autoSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = itemColors,
            )
        }
    }
}
