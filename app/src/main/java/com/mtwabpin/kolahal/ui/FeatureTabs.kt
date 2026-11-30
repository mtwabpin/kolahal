/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The screens behind the gear, in tab order. */
internal val FEATURE_TABS = listOf(Screen.SETTINGS, Screen.SCRIPTS, Screen.SHADERS, Screen.FEEDS)

/** How much wider the open tab is than the others. */
private const val OPEN_WEIGHT = 1.3f

/**
 * The Settings | Scripts | Shaders | Feeds tab row at the top of each of these four screens.
 * - A connected button group of toggle buttons: the open screen's button is wider, fully round,
 *   filled with the accent, and has a check and bolder words; the others are in the rows' color.
 *   A pressed button grows a little, as in other button groups.
 * - Each button is a tab to a screen reader: "Selected" on the open one, "1 of 4" and so on.
 * - Switching tabs replaces the screen ([TerminalViewModel.switchTab]), so one Back leaves all four.
 * - The Feeds tab shows the unread count.
 * - At a large font size, a word that doesn't fit shrinks to fit its button, down to the usual font
 *   size's 10 sp, then ends in "…".
 */
@Composable
internal fun FeatureTabs(vm: TerminalViewModel, current: Screen, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val feeds = remember { FeedRepository.get(context) }
    val feedVersion by feeds.version.collectAsStateWithLifecycle()
    val unread by produceState(0, feedVersion) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                feeds.all().filter { it.enabled }.sumOf { it.unread }
            }.getOrDefault(0)
        }
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    // The smallest size is 10 sp at the usual font size, at every font size: four words fit a narrow phone at 2×.
    val smallest = (10f / LocalDensity.current.fontScale).sp
    val autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = type.labelLarge.fontSize, stepSize = 1.sp)
    val toggleColors = ToggleButtonDefaults.colors(
        containerColor = colors.surfaceContainerHigh,
        contentColor = colors.onSurfaceVariant,
        checkedContainerColor = colors.primary,
        checkedContentColor = colors.onPrimary,
    )
    val labels = FEATURE_TABS.map { screen ->
        when (screen) {
            Screen.FEEDS -> if (unread > 0) "Feeds · $unread" else "Feeds"
            Screen.SCRIPTS -> "Scripts"
            Screen.SHADERS -> "Shaders"
            else -> "Settings"
        }
    }
    // Every button has a weight, so the four always fit and the overflow menu never shows.
    ButtonGroup(
        overflowIndicator = { menu -> ButtonGroupDefaults.OverflowIndicator(menu) },
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .selectableGroup()
            .testTag("feature-tabs"),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        FEATURE_TABS.forEachIndexed { i, screen ->
            val on = screen == current
            val label = labels[i]
            customItem(
                buttonGroupContent = {
                    val source = remember { MutableInteractionSource() }
                    val padding = 6.dp
                    // Role and selection set before the toggle button's own: a screen reader hears a tab.
                    ToggleButton(
                        checked = on,
                        onCheckedChange = { if (!on) vm.switchTab(screen) },
                        shapes = when (i) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            FEATURE_TABS.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        colors = toggleColors,
                        contentPadding = PaddingValues(horizontal = padding, vertical = 4.dp),
                        interactionSource = source,
                        modifier = Modifier
                            .semantics {
                                role = Role.Tab
                                selected = on
                            }
                            .weight(if (on) OPEN_WEIGHT else 1f)
                            .animateWidth(source, compressionLimit = padding)
                            .heightIn(min = 48.dp),
                    ) {
                        if (on) {
                            Icon(
                                painterResource(R.drawable.ic_check),
                                null,
                                Modifier.size(ToggleButtonDefaults.IconSize),
                            )
                            Spacer(Modifier.width(ToggleButtonDefaults.IconSpacing))
                        }
                        Text(
                            label,
                            style = if (on) type.labelLargeEmphasized else type.labelLarge,
                            autoSize = autoSize,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                menuContent = { state ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            state.dismiss()
                            if (!on) vm.switchTab(screen)
                        },
                    )
                },
            )
        }
    }
}
