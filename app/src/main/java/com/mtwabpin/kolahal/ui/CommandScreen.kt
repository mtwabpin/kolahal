/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import com.mtwabpin.kolahal.ui.theme.GuiTheme

/**
 * The frame of a screen that only a command opens (`gui notes`, [com.mtwabpin.kolahal.terminal.GuiScreens]):
 * a top bar with Back and [title], and [content] under it. No tab bar: these screens aren't tabs of
 * Settings.
 * - [large]: a large title that shrinks as [content] scrolls, as on Settings' pages: for a list.
 *   Without it, a small bar that stays: for a page of its own, such as an editor.
 * - Back, the bar's or the phone's, calls [onBack].
 * - [bottomBar]: controls at the bottom, within reach of a thumb, as the Feeds window has. A
 *   snackbar shows above them.
 * - The page makes room for the keyboard. [content] gets the bars' padding, the bottom bar's too.
 */
@Composable
internal fun CommandScreen(
    title: @Composable () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = true,
    snackbar: SnackbarHostState? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    BackHandler(onBack = onBack)
    GuiTheme {
        val scroll = if (large) TopAppBarDefaults.exitUntilCollapsedScrollBehavior() else {
            // A medium bar kept collapsed, at a small bar's height, as the reference page's.
            val fold = with(LocalDensity.current) {
                (TopAppBarDefaults.MediumFlexibleAppBarWithoutSubtitleExpandedHeight - TopAppBarDefaults.MediumAppBarCollapsedHeight).toPx()
            }
            TopAppBarDefaults.pinnedScrollBehavior(
                rememberTopAppBarState(initialHeightOffsetLimit = -fold, initialHeightOffset = -fold)
            )
        }
        Scaffold(
            modifier = modifier
                .imePadding()
                .nestedScroll(scroll.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
            topBar = {
                if (large) LargeFlexibleTopAppBar(
                    title = title,
                    navigationIcon = { BackButton(onBack) },
                    actions = actions,
                    scrollBehavior = scroll,
                ) else MediumFlexibleTopAppBar(
                    title = title,
                    navigationIcon = { BackButton(onBack) },
                    actions = actions,
                    scrollBehavior = scroll,
                    colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                )
            },
            bottomBar = bottomBar,
            floatingActionButton = floatingActionButton,
            content = content,
        )
    }
}
