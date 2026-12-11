// LAST_UPDATED: [2026-12-11 Fri 19:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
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
 * - [field] and [actions]: the page's field (Todo's add field, Notes' search) and its actions, in one
 *   short row at the bottom within reach of a thumb ([PageBar]), docked like a chat box: the list is
 *   above it, and while the keyboard is up the row sits right on it. [floatingActionButton] goes at
 *   the row's end. With neither there is no bar, and the floating button floats. With
 *   [fabFloats] it floats above the bar instead.
 * - [titleActions]: actions that stay in the top bar, beside the title. For an editor's page.
 * - [bottomBar]: other controls at the bottom, as the Feeds window has. A snackbar shows above them.
 * - [searchBar]: while it is given, it takes the top bar's place: an open search, as the Feeds
 *   window has ([SearchTopBar]). Back still calls [onBack]: the page closes its search there.
 * - The page makes room for the keyboard: the bars at the bottom sit on it. [content] gets the bars'
 *   padding, the bottom bar's too.
 * - What comes and goes moves in the theme's quick motion: the bars at the bottom open upward and
 *   close down ([openIn]), an open search and the top bar cross-fade, and the floating button grows
 *   in and shrinks away. While one goes, it shows what it showed last.
 */
@Composable
internal fun CommandScreen(
    title: @Composable () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = true,
    snackbar: SnackbarHostState? = null,
    field: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    titleActions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: (@Composable () -> Unit)? = null,
    fabFloats: Boolean = false,
    bottomBar: (@Composable () -> Unit)? = null,
    searchBar: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val bar = field != null || actions != null
    val fabInBar = bar && floatingActionButton != null && !fabFloats
    BackHandler(onBack = onBack)
    val bottom = if (bar || bottomBar != null) {
        BottomParts(bar, field, actions, if (fabInBar) floatingActionButton else null, bottomBar)
    } else null
    val floating = if (fabInBar) null else floatingActionButton
    // What the bottom bars, the floating button and the search showed last, drawn while they go.
    val kept = remember { Kept() }
    if (bottom != null) kept.bottom = bottom
    if (floating != null) kept.floating = floating
    if (searchBar != null) kept.search = searchBar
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
                // Material's search pattern: the open search and the bar cross-fade in one place.
                AnimatedContent(
                    targetState = searchBar != null,
                    transitionSpec = fadeSwap(),
                    label = "top bar",
                ) { searching ->
                    if (searching) (searchBar ?: kept.search)?.invoke()
                    else if (large) LargeFlexibleTopAppBar(
                        title = title,
                        navigationIcon = { BackButton(onBack) },
                        actions = titleActions,
                        scrollBehavior = scroll,
                    ) else MediumFlexibleTopAppBar(
                        title = title,
                        navigationIcon = { BackButton(onBack) },
                        actions = titleActions,
                        scrollBehavior = scroll,
                        colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                    )
                }
            },
            // A page with nothing at the bottom emits nothing there once its bars have gone. An empty column
            // would be a bar 0 dp tall, and the scaffold would then put the floating button, the snackbar and
            // the content's end on the window's edge, under the navigation bar, instead of above it.
            bottomBar = {
                AnimatedVisibility(visible = bottom != null, enter = openIn(), exit = closeOut(), label = "bottom bars") {
                    val shown = bottom ?: kept.bottom ?: return@AnimatedVisibility
                    Column {
                        if (shown.bar) PageBar(field = shown.field, actions = shown.actions, end = shown.end)
                        shown.other?.invoke()
                    }
                }
            },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = floating != null,
                    enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                    exit = scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                    label = "floating button",
                ) { (floating ?: kept.floating)?.invoke() }
            },
            content = content,
        )
    }
}

/** What [CommandScreen]'s bottom bars show: the [PageBar] when there is a [bar], and the [other] controls. */
private class BottomParts(
    val bar: Boolean,
    val field: (@Composable RowScope.() -> Unit)?,
    val actions: (@Composable RowScope.() -> Unit)?,
    val end: (@Composable () -> Unit)?,
    val other: (@Composable () -> Unit)?,
)

/** The bottom bars, the floating button and the search a [CommandScreen] showed last. Read only while they go. */
private class Kept {
    var bottom: BottomParts? = null
    var floating: (@Composable () -> Unit)? = null
    var search: (@Composable () -> Unit)? = null
}
