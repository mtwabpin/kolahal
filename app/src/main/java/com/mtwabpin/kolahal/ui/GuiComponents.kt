// LAST_UPDATED: [2026-12-11 Fri 20:09]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.animation.ValueAnimator
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.terminal.Notice
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

/**
 * [produceState] for a read that runs on [Dispatchers.IO] and may fail, such as a database query.
 * - [read] runs again whenever one of [keys] changes.
 * - A failure is logged through [Quietly] as "[what] failed: …", at most once a day, and the value
 *   stays as it was: [initial], or the last read that worked.
 * - The value is set on the main thread, where composition reads it. Where the effect resumes off it (a
 *   test's effects run unconfined, so the code goes on on the IO thread), a write there while a frame is
 *   composed could be missed, and the value never shown.
 */
@Composable
fun <T> produceIo(initial: T, vararg keys: Any?, what: String, read: suspend () -> T): State<T> {
    val context = LocalContext.current.applicationContext
    return produceState(initial, *keys) {
        val result = withContext(Dispatchers.IO) {
            try {
                Result.success(read())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Quietly.report(context, what, e)
                Result.failure(e)
            }
        }
        withContext(Dispatchers.Main.immediate) { result.onSuccess { value = it } }
    }
}

/**
 * Single-select connected button group (Material 3 Expressive). [label] gives the words shown for a choice; the test tag keeps the choice itself.
 * [lines]: how many lines a choice's words may take, centered, before they are cut (a header module's page has longer ones).
 */
@Composable
fun ConnectedChoices(
    choices: List<String>,
    selected: String,
    tagPrefix: String = "choice ",
    label: (String) -> String = { it },
    lines: Int = 1,
    onPick: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        modifier = Modifier.fillMaxWidth(),
    ) {
        choices.forEachIndexed { i, choice ->
            ToggleButton(
                checked = choice == selected,
                onCheckedChange = { onPick(choice) },
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag(tagPrefix + choice),
            ) {
                Text(label(choice), maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

data class Action(
    val icon: Int,
    val title: String,
    val subtitle: String,
    val chevron: Boolean = false,
    val onClick: () -> Unit
)

/** A segmented group of clickable rows. [leading], when given, takes the place of each row's icon: a picture, by the row's index. */
@Composable
fun ActionGroup(actions: List<Action>, leading: (@Composable (Int) -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        actions.forEachIndexed { i, a ->
            SegmentedListItem(
                colors = segColors(),
                onClick = a.onClick,
                shapes = segShapes(i, actions.size),
                leadingContent = {
                    if (leading != null) leading(i)
                    else Icon(
                        painterResource(a.icon),
                        null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                supportingContent = { Text(a.subtitle) },
                trailingContent = if (a.chevron) {
                    {
                        Icon(
                            painterResource(R.drawable.ic_chevron_right),
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else null,
            ) { Text(a.title) }
        }
    }
}

/** The title over a group of rows on a page. A screen reader can move from one to the next as headings. */
@Composable
fun GroupHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

/** The title over a group of rows on a sheet, a heading for a screen reader. A page uses [GroupHeader]. */
@Composable
internal fun SectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
fun BackButton(onClick: () -> Unit) {
    LabeledIconButton(R.drawable.ic_arrow_back, "Back", onClick = onClick)
}

/**
 * A Material screen page with a top bar and a list. The top bar has [title], Back (calls [onBack])
 * and, on a tab page, [actions]; on a page of its own, [barActions].
 * - A page of its own has a large top bar, with [subtitle], that collapses as the list scrolls. Its
 *   [actions] go in a bar at the bottom, within reach of a thumb ([PageBar]); [floatingActionButton]
 *   then sits at the end of their row, so the bar is one short row. A page without actions has no bar.
 * - A tab page ([tabs]: Settings, Scripts, Shaders, Feeds) has one line at the top, Back, the title
 *   and the [actions], and the navigation bar ([FeatureTabs]) at the bottom. [search] is behind a
 *   button that floats at the bottom end: a standard one alone, or a small one over the page's
 *   floating button ([SearchButton]). The button puts the search field in the navigation bar's
 *   place, focused, with the keyboard up ([OpenSearch]); the navigation bar and the floating buttons
 *   are hidden while it is open. Its ✕, or Back once the keyboard is down, empties it and closes it.
 *   A page with a [search] is laid out as a tab page, with or without [tabs].
 * - [barActions]: on a page of its own, controls in the top bar beside the title, for what changes
 *   the whole list (a filter). Not on a tab page, whose top bar has [actions].
 * - [bottomBar]: other controls at the bottom, under the actions. A page with no tabs, search,
 *   actions or bottom bar has nothing at its bottom: its floating button and snackbar sit above the
 *   navigation bar.
 * - The list keeps the page's side margins, adds [top] and [bottom] padding beyond the bars, and
 *   spaces its rows with [verticalArrangement]. It also leaves room at its end for the floating
 *   buttons and for the navigation bar, also on a page with nothing else at the bottom, so the last
 *   row scrolls clear of them.
 * - Without [imePadding], the page stays full screen height while a keyboard shows. With it, the
 *   bottom bar sits on the keyboard.
 * - [fade] (1 to 0) fades the page background, its bars and navigation bar scrim. Settings uses it
 *   while home shows through.
 * - [pinned] stays between the top bar and the list. The list scrolls under it.
 * - [state] and [listModifier] go to the list. A page uses them to follow its rows, for example
 *   while the user drags one.
 * - [page]: which of the pages that this one GuiListPage shows in turn is open (Settings' main page,
 *   its categories, About). When it changes, the title, the subtitle, [pinned] and the list move:
 *   the open page's come in and the last page's go out ([PageMotion]). The rest of the page stays
 *   still. The title and subtitle are then [ListPage.title] and [ListPage.subtitle] in a [Text].
 *   With Android's animations off, or without [page], the page changes at once.
 * - [reach] (with [state]): a drag down at the top, once the top bar is open, brings the list down
 *   until its first row is at the middle of the list's area, for one hand ([ListReach]). A drag up
 *   takes that room away before the top bar collapses. Each list starts at rest: a page opened, or
 *   the page come back to. While the search is open the list doesn't come down. Settings uses it.
 * - [onTabSwipe] (with [tabs]): a sideways swipe over the page that none of its parts takes goes to
 *   the tab beside it ([tabSwipes]): next true toward the start side. Not while the search is open,
 *   where the tabs are hidden.
 */
// [listModifier] goes to the list, not the page, so it isn't named `modifier`.
@Suppress("ModifierParameter")
@Composable
internal fun GuiListPage(
    title: @Composable () -> Unit,
    subtitle: (@Composable () -> Unit)?,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    barActions: (@Composable RowScope.() -> Unit)? = null,
    search: PageSearch? = null,
    tabs: (@Composable () -> Unit)? = null,
    floatingActionButton: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    imePadding: Boolean = true,
    fade: (() -> Float)? = null,
    top: Dp = 8.dp,
    bottom: Dp = 32.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    pinned: (@Composable () -> Unit)? = null,
    state: LazyListState? = null,
    listModifier: Modifier = Modifier,
    page: ListPage? = null,
    reach: Boolean = false,
    onTabSwipe: ((next: Boolean) -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    // What each page draws, kept for while it moves out ([PageParts]). Only with [page], and only
    // while Android's animations are on.
    val pages = remember { HashMap<Any?, PageParts>() }
    val openPage = page?.takeIf { ValueAnimator.areAnimatorsEnabled() }?.let { p ->
        pages.getOrPut(p.key, ::PageParts).also {
            it.depth = p.depth
            it.pageTitle = p.title
            it.pageSubtitle = p.subtitle
            it.pinned = pinned
            it.state = state
            it.content = content
        }
    }
    val turn = if (page != null && openPage != null) updateTransition(page.key, label = "page") else null
    val motion = rememberPageMotion()
    // Forward to a deeper page, back to a shallower one.
    val pageSpec: AnimatedContentTransitionScope<Any?>.() -> ContentTransform = {
        val from = pages[initialState]?.depth ?: 0
        val to = pages[targetState]?.depth ?: 0
        motion.transform(if (to < from) PageWay.BACK else PageWay.FORWARD)
    }
    // The title and subtitle line up with the bar's start, also while two of them are drawn.
    val start = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Alignment.TopEnd else Alignment.TopStart
    // A tab page; a page with a search (the Shaders tab in a test, without the tabs) is laid out as one.
    val tabPage = tabs != null || search != null
    // Only actions in the bar: the floating button joins their row, at its end.
    val fabInBar = !tabPage && actions != null && floatingActionButton != null
    // A tab page's search: open, and whether the field takes the focus as it shows (after the button).
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var focusSearch by remember { mutableStateOf(false) }
    val searching = searchOpen && search != null
    val keyboard = LocalSoftwareKeyboardController.current
    val closeSearch: () -> Unit = {
        search?.onQuery?.invoke("")
        searchOpen = false
        keyboard?.hide()
    }
    // With the keyboard up, Back hides it first (the keyboard takes it); then Back closes the search.
    BackHandler(enabled = searching) { closeSearch() }
    // The list's room to come down for one hand ([reach]). A new one, at rest, for each list's state:
    // a page opened, or the page come back to. The page going out keeps its own while it moves out.
    val density = LocalDensity.current
    val comesDown = if (reach && state != null) remember(state, density, top) { ListReach(state, density, top) } else null
    SideEffect { comesDown?.enabled = !searching }
    // A swipe to the tab beside, only where the tabs show. The newest one is read when a swipe acts,
    // so the gesture isn't started again on each composition.
    val tabSwipe = rememberUpdatedState(if (tabs != null && !searching) onTabSwipe else null)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipes = if (tabs != null && onTabSwipe != null) remember(tabSwipe, rtl) { Modifier.tabSwipes(rtl) { tabSwipe.value } } else Modifier
    // A large bar that collapses as the list scrolls, or on a tab page a medium one kept collapsed, at a small bar's height.
    val large = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val fold = with(LocalDensity.current) {
        (TopAppBarDefaults.MediumFlexibleAppBarWithoutSubtitleExpandedHeight - TopAppBarDefaults.MediumAppBarCollapsedHeight).toPx()
    }
    val small = TopAppBarDefaults.pinnedScrollBehavior(
        rememberTopAppBarState(initialHeightOffsetLimit = -fold, initialHeightOffset = -fold)
    )
    val scroll = if (tabPage) small else large
    val surface = MaterialTheme.colorScheme.surface
    val faded = if (fade != null) Modifier.graphicsLayer { alpha = fade() } else Modifier
    // How tall the floating buttons are, for the room the list leaves under its last row. A tab page
    // and a page without tabs each keep their own: one screen may show both in turn (Settings and its
    // categories), and coming back, the list has its room from the first frame. Without it a list
    // at its end would be pushed back by that much.
    val tabFabHeight = remember { mutableIntStateOf(0) }
    val pageFabHeight = remember { mutableIntStateOf(0) }
    val fabHeight by (if (tabPage) tabFabHeight else pageFabHeight)
    // Whether this page has floating buttons at all: the last ones measured stay measured while they fade out.
    val hasFab = if (tabPage) search != null || floatingActionButton != null else floatingActionButton != null
    val fabRoom = with(LocalDensity.current) {
        if (hasFab && !searching && !fabInBar && fabHeight > 0) fabHeight.toDp() + FAB_SPACING else 0.dp
    }
    // The tabs slide down out of view on a page opened from a tab page (a Settings category), and back
    // up on the way back, as Material's navigation bar does for a page that goes deeper. They are kept,
    // with the tab page's floating buttons, to be drawn while they go.
    val tabsShown = remember { MutableTransitionState(tabPage) }
    tabsShown.targetState = tabPage
    val kept = remember { KeptBarParts() }
    if (tabPage) {
        kept.tabs = tabs
        kept.tabFab = floatingActionButton
        kept.search = search
    } else if (floatingActionButton != null) kept.pageFab = floatingActionButton
    // Something at the bottom: the tabs or the open search (also while they go), the actions, or the caller's bar.
    val hasBar = tabPage || !tabsShown.isIdle || actions != null || bottomBar != null
    // While pages change, each title and subtitle is drawn for its own page.
    val barTitle: @Composable () -> Unit = if (turn == null) title else {
        {
            turn.AnimatedContent(transitionSpec = pageSpec, contentAlignment = start) { shown ->
                pages[shown]?.let { Text(it.pageTitle) }
            }
        }
    }
    val barSubtitle: (@Composable () -> Unit)? = if (turn == null) subtitle else if (openPage?.pageSubtitle == null) null else {
        {
            turn.AnimatedContent(transitionSpec = pageSpec, contentAlignment = start) { shown ->
                pages[shown]?.pageSubtitle?.let { Text(it) }
            }
        }
    }
    Scaffold(
        modifier = (if (imePadding) Modifier.imePadding() else Modifier)
            .then(if (fade != null) Modifier.drawBehind { drawRect(surface.copy(alpha = fade())) } else Modifier)
            // The reach is the top bar's parent. A drag down reaches the parent after the child, so the
            // bar opens before the list comes down; a drag up reaches it before the child, so the list
            // goes back up before the bar collapses.
            .then(if (comesDown != null) Modifier.nestedScroll(comesDown) else Modifier)
            .nestedScroll(scroll.nestedScrollConnection)
            .then(swipes),
        // When fading, the page draws its own background. A transparent container has no content color, so set it here.
        containerColor = if (fade != null) Color.Transparent else surface,
        contentColor = if (fade != null) MaterialTheme.colorScheme.onSurface else contentColorFor(
            surface
        ),
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
        // The bar's height follows from a tab page's small bar to a page's large one, and back.
        topBar = {
            val swap = Modifier.heightSwap(tabPage)
            if (tabPage) MediumFlexibleTopAppBar(
                title = barTitle,
                navigationIcon = { BackButton(onBack) },
                actions = actions ?: {},
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = surface),
                modifier = swap.then(faded),
            ) else LargeFlexibleTopAppBar(
                title = barTitle,
                subtitle = barSubtitle,
                actions = barActions ?: {},
                navigationIcon = { BackButton(onBack) },
                scrollBehavior = scroll,
                modifier = swap.then(faded),
            )
        },
        // A page with nothing at the bottom emits nothing there. An empty column would be a bar 0 dp
        // tall, and the scaffold would then put the floating button, the snackbar and the content's
        // end on the window's edge, under the navigation bar, instead of above it.
        bottomBar = {
            if (hasBar) Column(faded) {
                val motion = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visibleState = tabsShown,
                    enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
                    exit = slideOutVertically(motion.defaultSpatialSpec()) { it } + fadeOut(motion.defaultEffectsSpec()),
                ) {
                    AnimatedContent(
                        targetState = searching,
                        transitionSpec = { fadeIn(tween(SEARCH_SWAP_MS)) togetherWith fadeOut(tween(SEARCH_SWAP_MS)) },
                        label = "search",
                    ) { open ->
                        val shown = search
                        if (open && shown != null) OpenSearch(shown, focusSearch, onClose = closeSearch)
                        else (tabs ?: kept.tabs)?.invoke()
                    }
                }
                if (!tabPage && actions != null) PageBar(
                    actions = actions,
                    end = if (fabInBar) floatingActionButton else null,
                )
                bottomBar?.invoke()
            }
        },
        // A tab page's floating buttons fade out as a page opened from it comes in, and that page's own
        // button (the eye) fades and grows in; the other way back the same.
        floatingActionButton = {
            Box(contentAlignment = Alignment.BottomEnd) {
                AnimatedVisibility(
                    visible = tabPage && !searching,
                    enter = fadeIn(tween(SEARCH_SWAP_MS)),
                    exit = fadeOut(tween(SEARCH_SWAP_MS)),
                ) {
                    Column(
                        Modifier.onSizeChanged { tabFabHeight.intValue = it.height },
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val shownSearch = if (tabPage) search else kept.search
                        val tabFab = if (tabPage) floatingActionButton else kept.tabFab
                        if (shownSearch != null) SearchButton(
                            shownSearch.label,
                            small = tabFab != null,
                            onClick = {
                                focusSearch = true
                                searchOpen = true
                            },
                            modifier = faded,
                        )
                        tabFab?.invoke()
                    }
                }
                val motion = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visible = !tabPage && !fabInBar && floatingActionButton != null,
                    enter = fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.6f),
                    exit = fadeOut(motion.defaultEffectsSpec()) + scaleOut(motion.defaultEffectsSpec(), targetScale = 0.6f),
                ) {
                    val pageFab = if (tabPage) kept.pageFab else floatingActionButton ?: kept.pageFab
                    Box(Modifier.onSizeChanged { pageFabHeight.intValue = it.height }) { pageFab?.invoke() }
                }
            }
        },
    ) { padding ->
        // With a pinned item, the bar padding goes above that item instead of inside the list.
        val frame = if (pinned != null) 0.dp else padding.calculateTopPadding()
        // Clear of the bars at the bottom (or the navigation bar, on a page without one) and the floating buttons over them.
        val listBottom = padding.calculateBottomPadding() + fabRoom + bottom
        val listPadding = if (comesDown != null) {
            remember(comesDown, frame, listBottom) { comesDown.padding(start = 16.dp, end = 16.dp, bottom = listBottom, frame = frame) }
        } else PaddingValues(start = 16.dp, end = 16.dp, top = frame + top, bottom = listBottom)
        if (turn != null && openPage != null) {
            // The open page's room, as the list below works it out. A page going out keeps the room it had.
            openPage.pinnedTop = padding.calculateTopPadding()
            openPage.listPadding = listPadding
            // The bar scrim is the page's frame: it stays still while the lists move under it.
            turn.AnimatedContent(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarScrim(fade ?: { 1f }),
                transitionSpec = pageSpec,
            ) { shown ->
                val parts = pages[shown] ?: return@AnimatedContent
                Column(Modifier.fillMaxSize()) {
                    val pinnedPart = parts.pinned
                    if (pinnedPart != null) Box(Modifier.padding(top = parts.pinnedTop)) { pinnedPart() }
                    LazyColumn(
                        state = parts.state ?: rememberLazyListState(),
                        contentPadding = parts.listPadding,
                        verticalArrangement = verticalArrangement,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            // The open page's list follows its height; a page going out keeps its room.
                            .onSizeChanged { if (parts.state === state) comesDown?.fit() }
                            .then(listModifier),
                        content = parts.content,
                    )
                }
            }
        } else Column(Modifier.fillMaxSize()) {
            // With a pinned item, the bar padding goes above that item instead of inside the list.
            if (pinned != null) Box(Modifier.padding(top = padding.calculateTopPadding())) { pinned() }
            LazyColumn(
                state = state ?: rememberLazyListState(),
                contentPadding = listPadding,
                verticalArrangement = verticalArrangement,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    // A list brought down follows its height: a shorter window doesn't leave it below.
                    .onSizeChanged { comesDown?.fit() }
                    .navigationBarScrim(fade ?: { 1f })
                    .then(listModifier),
                content = content,
            )
        }
    }
}

/**
 * One of the pages that a [GuiListPage] shows in turn, as Settings shows its main page, its
 * categories and About. [key] tells the pages apart. [depth] is how deep the page is: Settings' main
 * page 0, a category 1. Going to a deeper page goes forward, to a shallower one back.
 *
 * [title] and [subtitle] are the page's, as text. The page's title slot can't be kept for the page
 * going out: Compose keeps one instance of a composable lambda where it is written and updates it in
 * place, so the page going out would show the new page's title.
 */
@Immutable
internal class ListPage(val key: Any?, val depth: Int, val title: String, val subtitle: String?)

/**
 * What one [ListPage] draws in a [GuiListPage]. The open page's parts are set each time the page is
 * composed; once another page is open, they stay as they were, so the page going out still draws
 * what it showed, with its own scroll position.
 * - Each lambda is kept by identity: a new one holds the caller's values of its time, even where it
 *   equals the one before.
 * - [content] is a plain lambda, so the one kept holds the values of the page it was made for.
 *   [pinned] is a composable lambda, which Compose updates in place (see [ListPage]): it draws what
 *   its caller drew there last. Settings pins one item on one page, so that is the page's own.
 */
@Stable
private class PageParts {
    var depth by mutableIntStateOf(0)
    var pageTitle by mutableStateOf("")
    var pageSubtitle by mutableStateOf<String?>(null)
    var pinned by mutableStateOf<(@Composable () -> Unit)?>(null, referentialEqualityPolicy())
    var state by mutableStateOf<LazyListState?>(null, referentialEqualityPolicy())
    var content by mutableStateOf<LazyListScope.() -> Unit>({}, referentialEqualityPolicy())

    /** The list's padding, and the top of the pinned item: as they were while the page was open. */
    var listPadding by mutableStateOf(PaddingValues(0.dp))
    var pinnedTop by mutableStateOf(0.dp)
}

/** How far a floating button sits above the bar under it, as Material's scaffold places it. */
private val FAB_SPACING = 16.dp

/** How long the navigation bar and the open search take to swap, fading. */
private const val SEARCH_SWAP_MS = 150

/** What a [GuiListPage] drew in its tab page's bars and its page's floating button, kept to draw while they go. */
private class KeptBarParts {
    var tabs: (@Composable () -> Unit)? = null
    var tabFab: (@Composable () -> Unit)? = null
    var pageFab: (@Composable () -> Unit)? = null
    var search: PageSearch? = null
}

/**
 * Shows [TerminalViewModel.notice] as a snackbar. Each new notice shows once.
 * A notice with Undo stays 10 seconds, longer than others, because it is about changes to scripts.
 */
@Composable
internal fun rememberNoticeSnackbar(vm: TerminalViewModel): SnackbarHostState =
    rememberNoticeSnackbar(vm.notice)

/** The same, for a page that has only the [notices]. */
@Composable
internal fun rememberNoticeSnackbar(notices: StateFlow<Notice?>): SnackbarHostState {
    val notice by notices.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        val n = notice ?: return@LaunchedEffect
        val undo = n.undo
        if (undo == null) snackbar.showSnackbar(n.text)
        else if (snackbar.showSnackbar(
                n.text,
                actionLabel = "Undo",
                duration = SnackbarDuration.Long
            ) == SnackbarResult.ActionPerformed
        ) undo()
    }
    return snackbar
}

/** A modal sheet state that is either fully open or closed. It has no half-open stop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberExpandedSheetState(): SheetState =
    rememberBottomSheetState(
        SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

/**
 * A bottom sheet over a GUI page. It is fully open or closed ([rememberExpandedSheetState]), in
 * the sheets' color, and its content is a column with 24 dp at each side. It hides the bars that
 * home hides ([DialogBars]).
 * - [scroll]: the column scrolls. For a sheet that can be taller than the screen.
 * - [scrimColor]: what dims the page behind it. Transparent leaves the page as it is.
 * - [foot]: the sheet's main actions, pinned at its bottom edge, near the thumb, with 24 dp at each
 *   side ([SHEET_FOOT_TAG]). The content above it takes the rest of the room and scrolls there
 *   (with [scroll]), so the foot stays in view; on a short sheet it sits right under the content.
 *   It comes last for keys, D-pad and a screen reader too.
 * - [closer]: the content and the foot get it. A button that closes the sheet calls its
 *   [SheetCloser.close], so the sheet slides down as with Back before the button's action runs. A
 *   caller that closes it from outside them makes its own ([rememberSheetCloser], with [onDismiss]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GuiSheet(
    onDismiss: () -> Unit,
    scroll: Boolean = false,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    /** How much of the sheet shows, 0 to 1: it clears while home is looked at through it. */
    alpha: () -> Float = { 1f },
    /** The space at the sides: 0 for content that goes from edge to edge. */
    sides: Dp = 24.dp,
    closer: SheetCloser = rememberSheetCloser(onDismiss),
    foot: (@Composable ColumnScope.(SheetCloser) -> Unit)? = null,
    content: @Composable ColumnScope.(SheetCloser) -> Unit,
) {
    val shown = alpha()
    ModalBottomSheet(
        onDismissRequest = closer::dismissRequest,
        sheetState = closer.state,
        scrimColor = scrimColor.copy(alpha = scrimColor.alpha * shown),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = shown),
        dragHandle = { Box(closer.top.graphicsLayer { this.alpha = shown }) { BottomSheetDefaults.DragHandle() } },
    ) {
        DialogBars()
        if (foot == null) Column(
            (if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .navigationBarsPadding()
                .padding(start = sides, end = sides, bottom = 16.dp),
        ) { content(closer) } else {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(start = sides, end = sides),
            ) { content(closer) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { this.alpha = alpha() }
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp)
                    .testTag(SHEET_FOOT_TAG),
            ) { foot(closer) }
        }
    }
}

/**
 * Closes a modal sheet from one of its own buttons the way Back and a drag do: [close] slides the
 * sheet down, then calls its dismiss and the action once the sheet is out of sight, without waiting
 * for its motion to settle. So what the action opens, a page or a dialog, comes after the sheet has
 * gone instead of over it. The first close wins: the sheet takes no other tap while it slides down.
 * With Android's animations off, it acts at once.
 * - [state]: the sheet's state, for its `ModalBottomSheet`.
 * - [top]: goes on the sheet's topmost part (its drag handle), to tell when it is out of sight.
 * - [dismissRequest]: the sheet's `onDismissRequest`. Back or a drag while it slides down adds nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
internal class SheetCloser(
    val state: SheetState,
    private val scope: CoroutineScope,
    private val onDismiss: State<() -> Unit>,
) {
    private var leaving = false
    private var outOfSight by mutableStateOf(false)

    val top: Modifier = Modifier.onGloballyPositioned {
        outOfSight = it.positionInRoot().y >= it.findRootCoordinates().size.height
    }

    fun dismissRequest() {
        if (!leaving) onDismiss.value()
    }

    /** Slides the sheet down, then calls its dismiss and [then]. */
    fun close(then: () -> Unit = {}) = slideDown {
        onDismiss.value()
        then()
    }

    /**
     * Slides the sheet down, then runs [then] alone, without the sheet's dismiss: for an action that
     * takes the sheet away itself, or puts a dialog in its place. [then] must take it away.
     */
    fun slideDown(then: () -> Unit) {
        if (leaving) return
        leaving = true
        if (!ValueAnimator.areAnimatorsEnabled()) {
            scope.launch { state.hide() }
            then()
            return
        }
        scope.launch {
            // Out of sight, or settled where the window still shows its edge: whichever comes first.
            val hiding = launch { state.hide() }
            val watching = launch { snapshotFlow { outOfSight }.first { it } }
            select {
                hiding.onJoin {}
                watching.onJoin {}
            }
            watching.cancel()
            then()
        }
    }
}

/** A [SheetCloser] for a sheet that [onDismiss] takes away, fully open or closed ([rememberExpandedSheetState]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberSheetCloser(onDismiss: () -> Unit): SheetCloser =
    rememberSheetCloser(onDismiss, rememberExpandedSheetState())

/** A [SheetCloser] for a sheet that [onDismiss] takes away, with its own [state]. */
@ExperimentalMaterial3Api
@Composable
internal fun rememberSheetCloser(onDismiss: () -> Unit, state: SheetState): SheetCloser {
    val scope = rememberCoroutineScope()
    val dismiss = rememberUpdatedState(onDismiss)
    return remember(state) { SheetCloser(state, scope, dismiss) }
}

/** The test tag of a [GuiSheet]'s pinned foot. */
internal const val SHEET_FOOT_TAG = "sheet-foot"

/**
 * Asks for confirmation before an action that cannot be undone.
 * - [confirm] uses the error color and runs [onConfirm].
 * - [dismiss] (Cancel unless given), Back and a tap outside run [onDismiss].
 * - [icon], if given, shows above the [title].
 * - It hides the bars that home hides ([DialogBars]).
 */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    icon: Int? = null,
    dismiss: String = "Cancel",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = if (icon != null) {
            { Icon(painterResource(icon), null) }
        } else null,
        title = { DialogBars(); Text(title) },
        text = { Text(text) },
        confirmButton = { ErrorTextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) {
                Text(
                    dismiss
                )
            }
        },
    )
}

/** A text button in the error color, for an action that removes or replaces something. */
@Composable
internal fun ErrorTextButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        content = content,
    )
}

/** The text a page shows when it has nothing to list. It is centered, with [top] and [bottom] space from the rows around it. */
@Composable
internal fun EmptyNote(
    text: String,
    modifier: Modifier = Modifier,
    top: Dp = 32.dp,
    bottom: Dp = top
) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = top, bottom = bottom),
    )
}

/**
 * The line a page's search shows when it finds nothing. It starts where the rows' text starts, under
 * the search field. A page with nothing to list uses [EmptyNote].
 */
@Composable
internal fun NoMatchNote(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(16.dp)
    )
}

/** Small text under a page's rows. It explains how they work and names the terminal commands that do the same. */
@Composable
internal fun PageHint(text: String, modifier: Modifier = Modifier, top: Dp = 16.dp) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.outline,
        modifier = modifier.padding(start = 16.dp, top = top, end = 16.dp),
    )
}

/** A button's icon and label, with Material's icon size and spacing. Use it inside a button. */
@Composable
internal fun IconLabel(icon: Int, text: String) {
    Icon(painterResource(icon), null, Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(text)
}

/** "5 minutes ago"; [short] gives "5 min. ago" for one-line rows. */
internal fun relative(time: Long, short: Boolean = false): String =
    if (System.currentTimeMillis() - time < DateUtils.MINUTE_IN_MILLIS) "just now" else relativeSpan(
        time,
        short
    )

private fun relativeSpan(time: Long, short: Boolean = false): String =
    DateUtils.getRelativeTimeSpanString(
        time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
        // The same flags as the three-argument form, plus the short form when [short] is true.
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH or
                (if (short) DateUtils.FORMAT_ABBREV_RELATIVE else 0),
    ).toString()

/**
 * A full-width row (56 dp or more). A tap anywhere on it toggles the switch, and a screen reader
 * hears it as a checkbox, on or off. [color] is the background it sits on.
 */
@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onChange: (Boolean) -> Unit,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onChange,
        shapes = rowShapes(),
        colors = rowColors(color),
        contentPadding = ROW_PADDING,
        supportingContent = {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) { Text(title, style = MaterialTheme.typography.bodyLarge) }
}

/**
 * A [SwitchRow] with its own [supporting] content under the title, such as a list of lines, in the
 * subtitle's style. The whole row is still the one tap, and the switch keeps its place at the end.
 */
@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    supporting: @Composable () -> Unit,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onChange,
        shapes = rowShapes(),
        colors = rowColors(MaterialTheme.colorScheme.surfaceContainerLow),
        contentPadding = ROW_PADDING,
        supportingContent = {
            ProvideTextStyle(
                MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                supporting
            )
        },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) { Text(title, style = MaterialTheme.typography.bodyLarge) }
}

/**
 * A full-width row like [SwitchRow], with a value at its end instead of a switch. A tap opens what
 * changes the value. [name] is in the code font: it is a name from a script.
 * - [detail] shows under the name, unless it is blank.
 * - [value] is in [valueColor]. With [valueMaxWidth], it stays on one line of at most that width,
 *   and a longer one is cut with "…".
 */
@Composable
internal fun ValueRow(
    name: String,
    detail: String,
    value: String,
    valueColor: Color,
    valueMaxWidth: Dp? = null,
    onClick: () -> Unit
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = rowShapes(),
        colors = rowColors(MaterialTheme.colorScheme.surfaceContainerLow),
        contentPadding = ROW_PADDING,
        supportingContent = if (detail.isNotBlank()) {
            {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else null,
        trailingContent = {
            Text(
                value,
                style = MaterialTheme.typography.labelLarge,
                color = valueColor,
                // Without a width limit, these are the defaults of Text: as many lines as it needs.
                maxLines = if (valueMaxWidth != null) 1 else Int.MAX_VALUE,
                overflow = if (valueMaxWidth != null) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = if (valueMaxWidth != null) Modifier.widthIn(max = valueMaxWidth) else Modifier,
            )
        },
        // A row without a detail is one line: 48 dp, the touch size, not a list's 56 dp.
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
        )
    }
}

/**
 * The space inside [SwitchRow], [ValueRow] and [IntervalSelector]: none at the sides, so their words
 * line up with the titles and buttons of the sheet or dialog they are on.
 */
private val ROW_PADDING = PaddingValues(vertical = 8.dp)

/** The rows' shape: the large corners, in every state. */
@Composable
private fun rowShapes() = ListItemDefaults.shapes(
    shape = MaterialTheme.shapes.large,
    selectedShape = MaterialTheme.shapes.large,
    pressedShape = MaterialTheme.shapes.large,
)

/**
 * The rows' colors: [color] behind them, on or off. A list's switch row turns another color while it
 * is on; these rows look like the sheet they are on.
 */
@Composable
private fun rowColors(color: Color) = ListItemDefaults.segmentedColors(
    containerColor = color,
    selectedContainerColor = color,
    selectedContentColor = MaterialTheme.colorScheme.onSurface,
    selectedTrailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/**
 * Material's Expressive text field colors, but with the container color of the tonal buttons
 * beside it. The default container (`surfaceContainer`) is barely visible on a sheet in these themes.
 */
@Composable
internal fun fieldColors() = TextFieldDefaults.tonalColors().copy(
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
)

/**
 * A page's search field: one line, with the search icon in front and [placeholder] while it is empty.
 * - [clear]: the name of the × button. It shows while there is text, and empties the field. Null: no button.
 * - [onClear]: what × does instead. It then shows even while the field is empty: an open search's ×
 *   closes it ([OpenSearch]).
 * - [keyboardOptions]: for example, a Search key on the keyboard.
 */
@Composable
internal fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    clear: String? = null,
    onClear: (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    TextField(
        shape = TextFieldDefaults.roundedShape,
        colors = fieldColors(),
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        // The × fades in with the first letter and out when the field is emptied.
        trailingIcon = popInSlot(clear != null && (query.isNotEmpty() || onClear != null)) {
            LabeledIconButton(R.drawable.ic_close, clear.orEmpty(), onClick = onClear ?: { onQuery("") })
        },
        keyboardOptions = keyboardOptions,
        modifier = modifier,
    )
}

/**
 * A filter chip with the number of rows it keeps after its name: "Widget 18".
 * - [on]: the chip is chosen. It is then filled. It has no check mark: the fill already shows it.
 * - A chip that keeps no row (0) is grayed while it is off. A tap on it still works.
 */
@Composable
internal fun CountChip(
    label: String,
    count: Int,
    on: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val muted = count == 0 && !on
    FilterChip(
        selected = on,
        onClick = onClick,
        shapes = FilterChipDefaults.shapes(),
        label = {
            Text(buildAnnotatedString {
                append(label)
                append(" ")
                withStyle(SpanStyle(color = if (muted) colors.outline else colors.onSurfaceVariant)) {
                    append(
                        "$count"
                    )
                }
            })
        },
        colors = FilterChipDefaults.filterChipColors(labelColor = if (muted) colors.outline else colors.onSurfaceVariant),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = on,
            borderColor = if (muted) colors.outlineVariant else colors.outline
        ),
        modifier = modifier,
    )
}

/**
 * Picks how often something runs. It is a row like [SwitchRow]. Its button shows the interval and
 * opens a menu of presets. An interval set from the terminal (not a preset) shows as it is.
 * [container] is the row's color: the sheet's own by default, so the row doesn't show as a box. A
 * dialog, whose color differs, passes [Color.Transparent].
 */
@Composable
internal fun IntervalSelector(
    label: String,
    selected: Int,
    onPick: (Int) -> Unit,
    choices: List<Pair<Int, String>>,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(
        if (open) 180f else 0f,
        MaterialTheme.motionScheme.defaultSpatialSpec()
    )
    SegmentedListItem(
        onClick = { open = !open },
        shapes = rowShapes(),
        colors = rowColors(container),
        contentPadding = ROW_PADDING,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        trailingContent = {
            Box {
                FilledTonalToggleButton(checked = open, onCheckedChange = { open = it }) {
                    Text(
                        choices.firstOrNull { it.first == selected }?.second
                            ?: CommandParsing.formatInterval(selected)
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Icon(
                        painterResource(R.drawable.ic_expand_more),
                        null,
                        Modifier
                            .size(ButtonDefaults.IconSize)
                            .rotate(turn)
                    )
                }
                DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        // Use the theme's accent, like switches and tabs. Material's default is tertiaryContainer, which is the work profile's color here.
                        val colors = MenuDefaults.selectableItemColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.onPrimary,
                        )
                        choices.forEachIndexed { i, (minutes, name) ->
                            SelectableDropdownMenuItem(
                                selected = minutes == selected,
                                onClick = {
                                    open = false
                                    if (minutes != selected) onPick(minutes)
                                },
                                text = { Text(name) },
                                shapes = MenuDefaults.itemShape(i, choices.size),
                                colors = colors,
                            )
                        }
                    }
                }
            }
        },
    ) { Text(label, style = MaterialTheme.typography.bodyLarge) }
}
