// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.script.ComingData
import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.terminal.GuiScreens
import com.mtwabpin.kolahal.terminal.Navigation
import com.mtwabpin.kolahal.terminal.PageAge
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.terminal.PluginPageState
import com.mtwabpin.kolahal.terminal.SetupShown
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.WidgetScript
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.ActionSheet
import com.mtwabpin.kolahal.ui.BackButton
import com.mtwabpin.kolahal.ui.ChangesInPlace
import com.mtwabpin.kolahal.ui.ComingBar
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.PAGE_WIDTH
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageStack
import com.mtwabpin.kolahal.ui.PopIn
import com.mtwabpin.kolahal.ui.StayAtTop
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.clearOfSides
import com.mtwabpin.kolahal.ui.closeOut
import com.mtwabpin.kolahal.ui.crossFade
import com.mtwabpin.kolahal.ui.fadeSwap
import com.mtwabpin.kolahal.ui.forms.FormHost
import com.mtwabpin.kolahal.ui.home.rememberZoneChanges
import com.mtwabpin.kolahal.ui.lastShown
import com.mtwabpin.kolahal.ui.openIn
import com.mtwabpin.kolahal.ui.rememberLasting
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.tabSwipes
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.widgets.PageCard
import com.mtwabpin.kolahal.widgets.PageTurn
import com.mtwabpin.kolahal.widgets.PageView
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import java.text.Normalizer
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** The test tag of a plugin page's card [index], from 0. */
internal fun pageCardTag(index: Int) = "plugin-page-card-$index"

/** The test tag of the list a plugin page's cards are in. */
internal const val PAGE_CARDS_TAG = "plugin-page-cards"

/** The test tag of a plugin page's button [index], from 0. */
internal fun pageButtonTag(index: Int) = "plugin-page-button-$index"

/** The test tag of the loading indicator of a plugin page whose first run is on. */
internal const val PAGE_LOADING_TAG = "plugin-page-loading"

/** The test tag of what a plugin page shows in place of the loading mark when its run showed no page. */
internal const val PAGE_FAILURE_TAG = "plugin-page-failure"

/** The start of the test tag of each of a plugin page's views ([PageViews]): then the view's place, from 0. */
internal const val PAGE_VIEW_TAG = "plugin-page-view-"

/** The test tag of the mark for a link out on a plugin page's button that opens a link ([PageSlot.link]). */
internal const val PAGE_LINK_MARK_TAG = "plugin-page-link-mark"

/** The test tag of the loading indicator in a plugin page's button whose run is on ([PageButtonRow.answering]). */
internal const val PAGE_BUTTON_RUN_TAG = "plugin-page-button-run"

/** The test tag of what a screen reader is told when a tap's run changes a plugin page ([PageSaid.changed]). */
internal const val PAGE_SAID_TAG = "plugin-page-said"

/** What a screen reader hears of a plugin page by itself, beside its parts. Pure. */
internal object PageSaid {
    /** What the loading indicator of a page whose first run is on says. */
    const val LOADING = "Loading"

    /**
     * What is said once a run that a tap started shows [page]: its title and its subtitle, "Mood,
     * November 2026". The top bar has them; this says that they are new.
     */
    fun changed(page: PluginPage): String = listOfNotNull(page.title, page.subtitle?.takeIf { it.isNotBlank() }).joinToString(", ")
}

/**
 * The page of the plugin [script], in its window ([com.mtwabpin.kolahal.ui.PluginPageActivity]): what `page.show`
 * gave ([com.mtwabpin.kolahal.widgets.PluginPage]). [onClose] closes the window.
 * - The top bar has Back, the page's title and, under it, the plugin's title, before the page's
 *   subtitle ([PluginOwner.subtitle]); a plugin whose title reads as Kolahal's is named by its file
 *   there, and a page titled as its plugin, without a subtitle, has no line there until it is old. While the first run loads, the title is the plugin's. The bar folds as the cards scroll, and starts folded in a window under
 *   [SHORT_WINDOW] high (a phone on its side). Open, its subtitle line may take two lines ([PageSubtitle]).
 * - The column of cards and the row of buttons are [PAGE_WIDTH] wide at most, in the middle of a
 *   wider window.
 * - A page's views are the app's connected choices under its title, staying as the bar folds
 *   ([PageViews]). Another view's page starts at its top.
 * - A page with a refresh ([PluginPage.refreshTap]) has Refresh in the title row and refreshes on a
 *   drag down at its top, as Feeds does; the indicator follows the drag and goes as the finger lifts,
 *   and the wavy line shows the run. An old page says its age after its subtitle ([PageSubtitleLine]),
 *   and one with a refresh runs it once as it comes back to the front ([PageAge.due]).
 * - The cards, top to bottom at the page's width, in the Plain look. A card's size gives its height,
 *   the same at any width ([WidgetSizes.pageHeightDp]). A list is no card but a heading over a group of rows, as the
 *   app's own lists are ([pageList]). A table is as tall as its rows ([pageTableDp]), a text as tall as its lines, and a stat and an agenda as tall as
 *   what they hold, with their size as the least; a chart grows with a larger font ([pageChartDp]).
 *   The page scrolls. A tap on a card with an action, or on a row or a button inside it, runs the
 *   plugin again ([TerminalViewModel.pluginPageTap]).
 * - A long-press on a card, a row or an event with a menu opens it in the long-press sheet, as on the
 *   widgets page but without Arrange widgets ([CardMenus]); a screen reader has its entries as
 *   actions. An entry runs as a tap on the page does.
 * - A tap on a shader's card opens its scene over the whole screen ([FullScene]).
 * - The buttons at the bottom, within reach of a thumb ([PageButtons]). One with a form opens its
 *   sheet over the page ([FormHost]); one with a link opens it, with the mark for a link out. A
 *   page's previous and next are beside or over its button ([PluginPage.Pager]), and a sideways swipe
 *   over the page does the same ([tabSwipes]).
 * - While the first run loads, a loading indicator in the middle. While a run the page started is
 *   on, the button that started it shows it in its icon's place, where the thumb is ([PageButtonRow.answering]);
 *   a run any other tap started shows as a wavy line under the top bar, once it has lasted a moment. Quick taps count, as on a
 *   card: a second waits and runs, but one on previous, next or a view does nothing ([TerminalViewModel.pluginPageTap]).
 * - A plugin that was never set up shows that in the middle, with Download, Cancel or Try again where the buttons go ([PageSetup]).
 * - A run that ends without a page: on a page still loading, what it wrote to the log takes the
 *   loading indicator's place, and Try again the buttons' ([TerminalViewModel.pluginPageAgain]); on a
 *   page with its cards, a snackbar says its first line (the window's notices).
 * - The loading indicator cross-fades into the cards, or into what the run wrote. A run that
 *   changes the page leaves its bars, cards and buttons where they are and changes what is in them
 *   ([ChangesInPlace]); a card of another kind fades in over the one before. A card that comes or
 *   goes fades, and the others slide to their places.
 * - A tap with `page = "plugin"` opens the run's page over this one, loading at once, and it comes in
 *   from the side as Settings' pages do ([PageStack]). Back returns to the page under it as it was,
 *   scrolled where it was ([TerminalViewModel.leavePluginPage]). Each page of the plugin's is drawn on
 *   its own ([PluginPageBody]), so the one going out draws itself until it is gone.
 * - Back on the first page leaves it, and a run it waits for doesn't open it again.
 * - For a screen reader the page's title is a heading, which no card repeats ([PageCards]); the
 *   loading indicator says "Loading"; and once a run that a tap on the page started shows its page,
 *   its title and subtitle are said ([PageSaid]). A page that changes by itself stays quiet.
 */
@Composable
internal fun PluginPageScreen(vm: TerminalViewModel, script: String, onClose: () -> Unit = {}) {
    val state = vm.pluginPage(script).value
    // With a page under this one, or busy on the first page, Back is the page's: the page under comes
    // back, or the run the page waits for doesn't open it again.
    PageBack(own = state?.busy == true || !state?.under.isNullOrEmpty()) { if (vm.leavePluginPage(state)) onClose() }
    // An old page with a refresh runs it once as it comes back to the front: its window returns from
    // Recents. (A page over it that closes runs it as Back takes that page away.) It shows as it was meanwhile.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        val shown = vm.pluginPage(script).value ?: return@LifecycleEventEffect
        if (PageAge.due(shown, System.currentTimeMillis())) shown.page?.refreshTap?.let { vm.pluginPageTap(shown, it) }
    }
    GuiTheme {
        // A run that ends without a page says its first line here, as the pages' window says its notices.
        val snackbar = rememberNoticeSnackbar(vm.pluginWindows.notice(script))
        // The plugin's pages by how deep each is, the one on top as it is now, the others as they were
        // last: the one Back took away draws itself from here while it goes.
        val depth = state?.under?.size ?: 0
        val drawn = remember { HashMap<Int, PluginPageState>() }
        state?.under?.forEachIndexed { i, under -> drawn[i] = under }
        if (state != null) drawn[depth] = state
        val surface = MaterialTheme.colorScheme.surface
        val close by rememberUpdatedState(onClose)
        val does = remember(vm) { WindowPageDoes(vm, close = { close() }) }
        PageStack(key = depth.toString(), depth = depth, under = { drawRect(surface) }, opening = state?.opening ?: 0) { key ->
            val at = key.toInt()
            val one = if (at == depth) state else drawn[at]
            val scripts by vm.widgetScripts.collectAsStateWithLifecycle()
            PluginPageBody(does, one, PluginOwner.title(script, scripts), snackbar)
        }
        FormHost(vm, Navigation.Window.Plugin(script))
    }
}

/**
 * The first screen of the page of [state] for a picture of it (`plugin pictures`), as [PluginPageScreen] draws it but without a
 * window's view model: nothing takes a tap. [title] is the plugin's.
 */
@Composable
internal fun PluginPageStill(state: PluginPageState, title: String) = GuiTheme {
    PluginPageBody(NoPageDoes, state, title, remember { SnackbarHostState() })
}

/** What a tap on a plugin's page does, for [PluginPageBody]: its window's runs, or nothing for a picture. */
private interface PageDoes {
    fun tap(state: PluginPageState, tap: WidgetTap)
    fun webTap(state: PluginPageState, tap: WidgetTap)
    fun again(state: PluginPageState)
    fun setUp(state: PluginPageState)
    fun cancelSetUp(state: PluginPageState)

    /** Where the next data of the page's plugin is, while it has one to come ([ComingData.flow]). */
    fun coming(state: PluginPageState): Flow<ComingData?>
    fun nextData(state: PluginPageState)
    fun dataCame(state: PluginPageState)
    fun leave(state: PluginPageState?)
}

private class WindowPageDoes(private val vm: TerminalViewModel, private val close: () -> Unit) : PageDoes {
    override fun tap(state: PluginPageState, tap: WidgetTap) = vm.pluginPageTap(state, tap)
    override fun webTap(state: PluginPageState, tap: WidgetTap) = vm.pluginPageWebTap(state, tap)
    override fun again(state: PluginPageState) = vm.pluginPageAgain(state)
    override fun setUp(state: PluginPageState) = vm.pluginPageSetUp(state)
    override fun cancelSetUp(state: PluginPageState) = vm.pluginPageCancelSetUp(state)
    override fun coming(state: PluginPageState) = vm.pluginPageComing(state)
    override fun nextData(state: PluginPageState) = vm.pluginPageNextData(state)
    override fun dataCame(state: PluginPageState) = vm.pluginPageDataCame(state)
    override fun leave(state: PluginPageState?) {
        if (vm.leavePluginPage(state)) close()
    }
}

private object NoPageDoes : PageDoes {
    override fun tap(state: PluginPageState, tap: WidgetTap) = Unit
    override fun webTap(state: PluginPageState, tap: WidgetTap) = Unit
    override fun again(state: PluginPageState) = Unit
    override fun setUp(state: PluginPageState) = Unit
    override fun cancelSetUp(state: PluginPageState) = Unit
    override fun coming(state: PluginPageState) = emptyFlow<ComingData?>()
    override fun nextData(state: PluginPageState) = Unit
    override fun dataCame(state: PluginPageState) = Unit
    override fun leave(state: PluginPageState?) = Unit
}

/**
 * One of a plugin's pages, [state], as [PluginPageScreen] draws it: its bars, its cards, its buttons
 * and the menu a long-press opens. Its taps are its own ([TerminalViewModel.pluginPageTap]): those on
 * a page going out do nothing. [plugin] is the plugin's title, [does] what its taps do, and [snackbar] its window's notices.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PluginPageBody(does: PageDoes, state: PluginPageState?, plugin: String, snackbar: SnackbarHostState) {
    // A plugin that has to be set up shows only that, whatever its page had ([PluginPageState.setup]).
    val setup = state?.setup
    val shownSetup = lastShown(setup)
    val page = state?.page?.takeIf { setup == null }
    val busy = state?.busy == true
    // The next data of a plugin that goes on with what it has: a bar under the title says where it is. Once it is in use, the page shows it.
    val coming by remember(does, state?.script) { if (state == null) emptyFlow() else does.coming(state) }.collectAsStateWithLifecycle(null)
    val shownComing = lastShown(coming)
    var came by remember { mutableStateOf(false) }
    LaunchedEffect(coming) {
        if (coming == null && came && state != null) does.dataCame(state)
        // Whatever it said last: a small one is done before the bar says that it goes on.
        came = coming != null
    }
    // The tap of the button whose run is on: that button shows the run in its icon's place
    // ([PageButtonRow.answering]), where the thumb is. Any other tap (a card, a row, Refresh, a view, a
    // swipe) leaves it to the wavy line under the top bar. It is forgotten once no run is on.
    var pressed by remember { mutableStateOf<WidgetTap?>(null) }
    LaunchedEffect(busy) { if (!busy) pressed = null }
    // A screen reader says the page's title and subtitle once a run that a tap on it started shows
    // its page ([PageSaid.changed]), the first page of one a tap opened too: [asked] is set by a tap,
    // and its run's end clears it. A page that changes by itself (its refresh as it comes back) stays quiet.
    var asked by remember { mutableStateOf(page == null) }
    var said by remember { mutableStateOf("") }
    val shownAt = state?.shownAt ?: 0L
    var heard by remember { mutableLongStateOf(shownAt) }
    LaunchedEffect(shownAt, busy) {
        if (page != null && asked && shownAt != heard) said = PageSaid.changed(page)
        heard = shownAt
        if (!busy) asked = false
    }
    val onTap: (WidgetTap) -> Unit = { t ->
        pressed = null
        asked = t.args != null && !t.toPage
        if (state != null) does.tap(state, t)
    }
    // What a web card's page asks for after a tap in it.
    val onWebTap: (WidgetTap) -> Unit = { t ->
        pressed = null
        asked = t.args != null
        if (state != null) does.webTap(state, t)
    }
    val onButton: (WidgetTap) -> Unit = { t ->
        pressed = PageButtonRow.pressed(t)
        asked = t.args != null && !t.toPage
        if (state != null) does.tap(state, t)
    }
    // The menu a long-press opened, shown in the sheet the widgets page uses. Its entries are taps on the page.
    var menu by remember { mutableStateOf<CardMenu?>(null) }
    val menus = remember(onTap) { CardMenus(open = { menu = it }, arrange = null, run = onTap) }
    // A short run changes the page and nothing else: no line comes and goes, and Refresh isn't dimmed for a moment.
    val lasting = rememberLasting(busy, RUN_SHOWS_MS)
    val answering = page?.takeIf { busy }?.let { p -> PageButtonRow.answering(PageButtonRow.slots(p.buttons, p.previous, p.next, p.main), pressed) }
    // What a run that ended without a page wrote, kept while it fades out after Try again.
    val failure = state?.failure
    val shownFailure = lastShown(failure)
    val stage = when {
        setup != null -> PageStage.SETUP
        page != null -> PageStage.SHOWN
        failure != null -> PageStage.FAILED
        else -> PageStage.LOADING
    }
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    // The bar folds as the cards scroll, as a CommandScreen's large bar does. In a short window it
    // starts folded: open, it would take a third of a phone on its side.
    val density = LocalDensity.current
    val short = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } < SHORT_WINDOW
    val fold = with(density) {
        (TopAppBarDefaults.MediumFlexibleAppBarWithSubtitleExpandedHeight - TopAppBarDefaults.MediumAppBarCollapsedHeight).toPx()
    }
    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState(initialHeightOffsetLimit = -fold, initialHeightOffset = if (short) -fold else 0f)
    )
    val opening = state?.opening ?: 0
    val lastOpening = remember { intArrayOf(opening) }
    SideEffect {
        if (lastOpening[0] != opening) {
            bar.state.heightOffset = if (short) -fold else 0f
            bar.state.contentOffset = 0f
        }
        lastOpening[0] = opening
    }
    // The page's own refresh, as Feeds has it: Refresh in the title row, and a drag down at the top.
    val refresh = page?.refreshTap
    val shownRefresh = lastShown(refresh)
    val pull = rememberPullToRefreshState()
    // A sideways swipe turns the page as its previous and next do: toward the start side to the next,
    // as the tabs go. The newest is read when a swipe acts, so the gesture isn't started again.
    val turn: ((Boolean) -> Unit)? = page?.takeIf { it.previous != null || it.next != null }?.let { p ->
        fun(toNext: Boolean) {
            val to = if (toNext) p.next else p.previous
            if (to != null) onTap(to.tap)
        }
    }
    val turns = rememberUpdatedState(turn)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipes = remember(turns, rtl) { Modifier.tabSwipes(rtl) { turns.value } }
    // The line under the title: none for a page titled as its plugin's title and file name without a
    // subtitle, until it is old and says its age ([PluginOwner.subtitle]).
    val owned = if (state != null && page != null) PluginOwner.subtitle(plugin, page.title, page.subtitle, state.script) else null
    val aged = if (state != null && page != null && owned == null) rememberOld(state) else false
    // The page's views, null for none; what they showed last while they go.
    val views = page?.views?.takeIf { it.isNotEmpty() }
    val shownViews = lastShown(views)
    Scaffold(
        // The pull is the bar's parent: a drag down opens the bar first, then pulls; a drag up takes
        // the pull back before the bar folds. The swipe sees a drag after the page's parts: a card
        // that takes a sideways drag first (one that reads a value under the finger) keeps it.
        modifier = Modifier
            .pullToRefresh(
                isRefreshing = false,
                state = pull,
                enabled = refresh != null && state?.busy != true,
                onRefresh = { refresh?.let(onTap) },
            )
            .nestedScroll(bar.nestedScrollConnection)
            .then(swipes),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column {
                MediumFlexibleTopAppBar(
                    // The page's title is its heading, for a screen reader: no card repeats it.
                    title = {
                        Box(Modifier.semantics(mergeDescendants = true) { heading() }) { PageTitle(page?.title, plugin) }
                    },
                    subtitle = if (state != null && page != null && (owned != null || aged)) {
                        { PageSubtitleLine(state, page, plugin) }
                    } else null,
                    navigationIcon = { BackButton { does.leave(state) } },
                    actions = {
                        PopIn(refresh != null) {
                            LabeledIconButton(
                                R.drawable.ic_refresh,
                                PluginPage.REFRESH,
                                onClick = { if (!busy) shownRefresh?.let(onTap) },
                                enabled = !lasting,
                            )
                        }
                    },
                    scrollBehavior = bar,
                    // One color, folded or open, as a CommandScreen's medium bar has, and as the views under it.
                    colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                )
                // The page's views, under its title: they stay as the bar folds. They come and go as a row does.
                AnimatedVisibility(views != null, enter = openIn(), exit = closeOut(), label = "views") {
                    shownViews?.let { PageViews(it, onTap) }
                }
                AnimatedVisibility(page != null && coming != null, enter = openIn(), exit = closeOut(), label = "coming") {
                    shownComing?.let { PageComing(it) { if (state != null) does.nextData(state) } }
                }
            }
        },
        bottomBar = {
            when {
                setup != null && state != null -> SetupButton(setup, onSetUp = {
                    asked = true
                    does.setUp(state)
                }, onCancel = { does.cancelSetUp(state) })
                page != null -> if (page.buttons.isNotEmpty() || page.previous != null || page.next != null) {
                    PageButtons(page.buttons, page.previous, page.next, page.pager, page.main, running = pressed.takeIf { answering != null }, onTap = onButton)
                }
                // Try again sits where the page's buttons go, within reach of a thumb.
                failure != null && state != null -> PageButtons(listOf(TRY_AGAIN)) {
                    asked = true
                    does.again(state)
                }
                else -> Unit
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            Crossfade(stage, animationSpec = fade, label = "loaded") { shown ->
                Box(Modifier.fillMaxSize()) {
                    when (shown) {
                        // The indicator stays while it fades out over the cards, or the run's lines, coming in.
                        PageStage.LOADING -> if (state?.busy == true || page != null || failure != null || setup != null) LoadingIndicator(
                            Modifier
                                .align(Alignment.Center)
                                .testTag(PAGE_LOADING_TAG)
                                .semantics { contentDescription = PageSaid.LOADING }
                        )

                        PageStage.SETUP -> shownSetup?.let { PageSetup(it, plugin, padding) }
                        PageStage.FAILED -> shownFailure?.let { PageFailure(it, padding) }
                        PageStage.SHOWN -> if (state != null && page != null) PageColumn {
                            CompositionLocalProvider(
                                LocalFullScenePage provides FullScenePage(turns, page.previous?.label, page.next?.label, lasting, snackbar)
                            ) { PageCards(state, page.cards, padding, onTap, onWebTap, menus) }
                        }
                    }
                }
            }
            // The wavy line shows a run that no button answers for, once it has lasted a moment.
            AnimatedVisibility(
                page != null && lasting && answering == null,
                enter = fadeIn(fade),
                exit = fadeOut(fade),
            ) {
                LinearWavyProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = padding.calculateTopPadding())
                )
            }
            // It follows a drag down, and goes back as the finger lifts: then the wavy line shows the run.
            PullToRefreshDefaults.LoadingIndicator(
                state = pull,
                isRefreshing = false,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = padding.calculateTopPadding()),
            )
            // Said by a screen reader as it changes: the page a tap's run showed.
            Box(
                Modifier
                    .size(1.dp)
                    .testTag(PAGE_SAID_TAG)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        if (said.isNotEmpty()) contentDescription = said
                    },
            )
        }
    }
    menu?.let { m ->
        ActionSheet(
            ActionMenu(m.title, WidgetMenus.actions(m, onTap, arrange = null), null, detail = m.detail),
            onDismiss = { menu = null },
        )
    }
}

/**
 * The page's [cards], top to bottom, between the bars' [padding]. A list is a heading over its rows, whatever its
 * size, each row an item of the page's own list, so only the rows in view are made ([pageList]); so are a contents card's
 * sections and their items ([pageContents]). A text is as tall as its lines ([pageTextDp]); a stat and an agenda
 * show every value and event, at least as tall as their size ([pageStatDp], [pageAgendaDp]); a chart
 * grows with a larger font ([pageChartDp]); a web card is as tall as its page says ([WebArea.heightDp]); any other card is
 * as tall as its size. A card's own `title` is its name, and a card without one has none: no line,
 * and nothing a screen reader says, repeats the page's title. A long-press on one with a menu, or on a
 * row or an event with one, opens it ([menus]).
 *
 * A run that changes the page changes the card in each place, which stays where it is ([ChangesInPlace]); the
 * list stays where it was scrolled to, and at its top it stays there as rows come over the others ([StayAtTop]).
 * Another view of the page starts at the top, and so does a page opened anew, which can come before the one it replaces has faded.
 */
@Composable
private fun PageCards(
    state: PluginPageState,
    cards: List<PageCard>,
    padding: PaddingValues,
    onTap: (WidgetTap) -> Unit,
    onWebTap: (WidgetTap) -> Unit,
    menus: CardMenus,
) {
    val clock24 = rememberClock24()
    val zone = remember(rememberZoneChanges()) { ZoneId.systemDefault() }
    // A picture that shows whole makes its card as tall as its shape ([PagePictures]).
    val pictures = remember { PagePictures() }
    val stamp = remember { RunStamp() }.at(state.busy, state.shownAt, state.answered)
    val list = rememberLazyListState()
    val view = Triple(state.script, state.opening, state.page?.views?.firstOrNull { it.on }?.label)
    val lastView = remember { arrayOf(view) }
    SideEffect {
        if (lastView[0] != view) list.requestScrollToItem(0)
        lastView[0] = view
    }
    StayAtTop(list, cards)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pageDp = (maxWidth - SIDE * 2).value.toInt()
        // Pictures are fetched as on the widgets page, from the hosts the plugin may reach. The cards
        // draw as a page's ([LocalOnPage]): a chart and its dots draw for the room a page has, and a
        // picture that shows whole tells the page its height ([LocalPagePictures]).
        CompositionLocalProvider(
            LocalWidgetsShown provides true,
            LocalPictureScript provides state.script,
            LocalOnPage provides true,
            LocalPagePictures provides pictures,
            LocalPageKey provides PageKey(state.turn, state.page?.title, state.opening),
        ) {
            // How each list draws its rows, worked out once for all of them.
            val plans = cards.mapIndexed { i, c -> key(i) { (c.spec as? WidgetSpec.Rows)?.let { rememberPageList(it, pageDp) } } }
            // Which sections of each contents card are open, read here and not in the list, as [StayAtTop] asks.
            val contents = cards.mapIndexed { i, c -> key(i) { (c.spec as? WidgetSpec.Contents)?.let { rememberPageContents(it) } } }
            LazyColumn(
                Modifier.fillMaxSize().testTag(PAGE_CARDS_TAG),
                state = list,
                contentPadding = PaddingValues(
                    start = SIDE,
                    end = SIDE,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            ) {
                cards.forEachIndexed { i, shownCard ->
                    val rows = shownCard.spec as? WidgetSpec.Rows
                    val plan = plans[i]
                    if (rows != null && plan != null) {
                        pageList(i, rows, plan, rows.base.title ?: state.page?.title.orEmpty(), menus, onTap)
                        return@forEachIndexed
                    }
                    val folds = contents[i]
                    if (shownCard.spec is WidgetSpec.Contents && folds != null) {
                        pageContents(i, shownCard.spec, folds, onTap)
                        return@forEachIndexed
                    }
                    // A card's place is its key. It has the room over it, as the rows of a list have less.
                    animatedItem(key = i, contentType = shownCard.spec::class) {
                        if (i > 0) Spacer(Modifier.height(GAP))
                        ChangesInPlace(
                            state.script to shownCard,
                            // A web card is the same one while its page is: new data goes to it, and nothing loads again.
                            kind = Triple(state.script, shownCard.spec::class, (shownCard.spec as? WidgetSpec.Web)?.let { it.file ?: it.html }),
                            label = "card",
                            // A web card is as tall as its page says at each moment.
                            resizes = shownCard.spec !is WidgetSpec.Web,
                        ) { (plugin, card) ->
                            // One that fades out as another plugin's page comes asks for nothing any more.
                            val web = (card.spec as? WidgetSpec.Web)?.let { rememberWebArea(it, plugin, state.id) { t -> if (plugin == state.script) onWebTap(t) } }
                            // A phone that can't show a web card has its words, as a text.
                            val spec = card.spec.let { s ->
                                if (s is WidgetSpec.Web && web?.state == WebArea.State.ABSENT) WidgetSpec.Text(s.base, s.alt) else s
                            }
                            // The card draws its own title alone ([LocalOnPage]). One without a title has the
                            // page's in its menu, whose sheet needs a name. A screen reader hears only the card's
                            // own: the top bar says the page's once, and no card repeats it.
                            val own = spec.base.title
                            val title = own ?: state.page?.title.orEmpty()
                            val now = remember(spec) { System.currentTimeMillis() / 1000 }
                            val lastIsToday = rememberLastIsToday(spec, LocalContentSetAt.current)
                            val description = remember(spec, own, zone, clock24, lastIsToday) {
                                // Switches are items of their own, and a card with nothing more to say is no item, unless it takes a press.
                                (spec as? WidgetSpec.Toggles)?.let { pageTogglesWords(own, it) }?.ifEmpty { null }
                                    ?: if (spec is WidgetSpec.Toggles && spec.base.menu.isEmpty() && spec.base.button == null && spec.cardTap == null) ""
                                    else WidgetWords.description(own, spec, now, zone, clock24, lastIsToday = lastIsToday)
                            }
                            val tap = spec.cardTap
                            // A table is as tall as its rows, and a text as its lines, whatever their size. A
                            // stat and an agenda show every value and event, and their size is their least height. A chart grows
                            // with a larger font. Any other card is as tall as its size, and a picture that shows whole as
                            // its own shape.
                            val sizeDp = WidgetSizes.pageHeightDp(card.size)
                            val heightDp = when (spec) {
                                is WidgetSpec.Table -> pageTableDp(spec, widthDp = pageDp)
                                is WidgetSpec.Text -> pageTextDp(spec, pageDp)
                                is WidgetSpec.Stat -> pageStatDp(spec, pageDp, sizeDp)
                                is WidgetSpec.Agenda -> pageAgendaDp(spec, pageDp, sizeDp)
                                is WidgetSpec.Chart -> pageChartDp(spec, sizeDp)
                                is WidgetSpec.Toggles -> pageTogglesDp(spec, pageDp)
                                is WidgetSpec.Web -> web?.heightDp ?: sizeDp
                                else -> pictures.heightDp(spec, sizeDp)
                            }
                            // A shader's sliders are under its card, and change its scene with no run ([SceneControls]).
                            val controls = if (spec is WidgetSpec.Shader) rememberSceneControls(spec) else null
                            // A tap on a scene opens it over the whole screen, unless the card has a tap of its own.
                            val full = if (spec is WidgetSpec.Shader) rememberFullScene(description) else null
                            val opens = full?.takeIf { it.opens(tap) }
                            CompositionLocalProvider(LocalSceneControls provides controls, LocalFullScene provides full, LocalWebArea provides web) {
                                Column {
                                    WidgetCard(
                                        title = title,
                                        height = heightDp.dp,
                                        spec = spec,
                                        note = null,
                                        description = description,
                                        modifier = Modifier.testTag(pageCardTag(i)),
                                        onClick = tap?.let { t -> { onTap(t) } } ?: opens?.let { it::show },
                                        onClickLabel = if (opens != null) FullScene.OPEN else tap?.label,
                                        onTap = onTap,
                                        menus = menus,
                                        stamp = stamp,
                                    )
                                    if (controls != null) SceneSliders(controls)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * What a page's cards watch to know that the runs they wait for are over ([WidgetCard]'s stamp). It moves once no run
 * is on, in the frame that has what the last one showed, and also after one that showed nothing or couldn't start
 * (it may begin and end between two frames). Until then a page that another run brings moves nothing.
 */
internal class RunStamp {
    private var stamp = 0L
    private var ran = false
    private var shown = 0L
    private var ended = 0

    /** The stamp of a page shown at [shownAt], [busy] while a run it waits for is on; [answered] of its runs have ended. */
    fun at(busy: Boolean, shownAt: Long, answered: Int): Long {
        if (!busy && (ran || shownAt != shown || answered != ended)) {
            stamp++
            shown = shownAt
            ended = answered
        }
        ran = busy
        return stamp
    }
}

/** How long a run goes on before the page shows it apart from the button that started it, in milliseconds. */
private const val RUN_SHOWS_MS = 400L

/** What a plugin page shows in its middle: the plugin's setup, its first run loading, what a run wrote when it showed no page, or the cards. */
private enum class PageStage { SETUP, LOADING, FAILED, SHOWN }

/** The page's [content], the whole window's height and [PAGE_WIDTH] wide at most, in the middle of a wider window. */
@Composable
private fun PageColumn(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().clearOfSides(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .fillMaxHeight()
                .widthIn(max = PAGE_WIDTH)
        ) { content() }
    }
}

/**
 * A page's [views] under its title, as the app's own connected choices (Usage's Day, Week, Month,
 * Year), [PAGE_WIDTH] wide at most as the cards are. The one on is checked; a tap on another runs it
 * as a tap on the page does ([PageView.tap]), and a tap on the one on does nothing. A label takes
 * two lines where one is too short, and no word is broken: all get smaller where one doesn't fit ([fitChoices]).
 */
@Composable
internal fun PageViews(views: List<PageView>, onTap: (WidgetTap) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            BoxWithConstraints(
                Modifier
                    .widthIn(max = PAGE_WIDTH)
                    .fillMaxWidth()
                    .padding(start = SIDE, end = SIDE, bottom = 8.dp)
            ) {
                val each = (maxWidth - ButtonGroupDefaults.ConnectedSpaceBetween * (views.size - 1)) / views.size
                val fitted = fitChoices(views.map { it.label }, ButtonDefaults.textStyleFor(ButtonDefaults.MinHeight), each.value)
                ConnectedChoices(
                    choices = views.indices.map { it.toString() },
                    selected = views.indexOfFirst { it.on }.toString(),
                    tagPrefix = PAGE_VIEW_TAG,
                    label = { views[it.toInt()].label },
                    fits = fitted.labels,
                    contentPadding = PaddingValues(
                        horizontal = fitted.sideDp.dp,
                        vertical = ToggleButtonDefaults.contentPaddingFor(ToggleButtonDefaults.size).calculateTopPadding(),
                    ),
                ) { pick ->
                    val view = views[pick.toInt()]
                    if (!view.on) onTap(view.tap)
                }
            }
        }
    }
}

/** Where the plugin's next data is, under the page's title and its views, as wide as the cards. */
@Composable
private fun PageComing(data: ComingData, onStart: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) { ComingBar(data, Modifier.widthIn(max = PAGE_WIDTH).padding(start = TITLE, end = TITLE, bottom = 12.dp), onStart) }
    }
}

/** Where the page's title begins. */
private val TITLE = 16.dp

/**
 * The line under the title of [page], which [state] shows: the [plugin]'s title and the page's
 * subtitle ([PluginOwner.subtitle]), then, once the page is old ([PageAge.old]), when it was shown, as
 * an old widget says it: "Hacker News · 24 stories · Updated 2 h ago". It reads the time itself, so a
 * minute's tick draws this line alone.
 */
@Composable
private fun PageSubtitleLine(state: PluginPageState, page: PluginPage, plugin: String) {
    val now by rememberMillis(seconds = false)
    val zone = remember(rememberZoneChanges()) { ZoneId.systemDefault() }
    val age = if (PageAge.old(state, now)) WidgetWords.updated(state.shownAt, now, zone) else null
    PageSubtitle(listOfNotNull(PluginOwner.subtitle(plugin, page.title, page.subtitle, state.script), age).joinToString(" · "))
}

/** Whether the page [state] shows is old ([PageAge.old]): it reads the time, and changes once. */
@Composable
private fun rememberOld(state: PluginPageState): Boolean {
    val now = rememberMillis(seconds = false)
    val old by remember(state) { derivedStateOf { PageAge.old(state, now.value) } }
    return old
}

/** The page's [title], which a run changes in place, or the [plugin]'s until the first run has shown the page. */
@Composable
private fun PageTitle(title: String?, plugin: String) {
    AnimatedContent(title, contentKey = { it != null }, transitionSpec = crossFade(resize = true), label = "title") {
        Text(it ?: plugin, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The line under a page's title ([text]), which a run changes in place. The top bar draws its subtitle twice: in the folded bar, in the small style, where it keeps
 * to one line; and in the open bar, where it may take two, so a month and a count both show at a
 * large font. The open bar grows to fit them.
 */
@Composable
private fun PageSubtitle(text: String) {
    val folded = LocalTextStyle.current.fontSize == MaterialTheme.typography.labelMedium.fontSize
    Text(text, maxLines = if (folded) 1 else 2, overflow = TextOverflow.Ellipsis)
}

/** The test tag of what a plugin's page shows while the plugin has to be set up ([PageSetup]). */
internal const val PAGE_SETUP_TAG = "plugin-page-setup"

/** The words of a plugin's setup on its page. Pure. */
internal object SetupWords {
    const val SET_UP = "Set up"
    const val DOWNLOAD = "Download"
    const val CANCEL = "Cancel"
    const val TRY_AGAIN = "Try again"
    const val STARTING = "Starting"

    /** The heading in the middle of the page of [plugin]. */
    fun title(stage: SetupShown.Stage, plugin: String): String = when (stage) {
        SetupShown.Stage.ASK -> "Set up $plugin"
        SetupShown.Stage.WORKING -> "Setting up $plugin"
        SetupShown.Stage.FAILED -> "$plugin couldn't be set up"
        SetupShown.Stage.DONE -> "$plugin is set up"
    }

    /** What is under it: what the setup downloads, what it is at, or what went wrong. Null for nothing. */
    fun text(setup: SetupShown): String? = when (setup.stage) {
        SetupShown.Stage.ASK -> if (setup.bytes > 0) "Downloads ${PluginData.bytes(setup.bytes)}" else null
        SetupShown.Stage.WORKING -> setup.step ?: STARTING
        SetupShown.Stage.FAILED -> setup.why
        SetupShown.Stage.DONE -> null
    }

    /** The one button of the page, or null for none: Download under how much that is, Set up when there is nothing to download any more. */
    fun button(setup: SetupShown): String? = when (setup.stage) {
        SetupShown.Stage.ASK -> if (setup.bytes > 0) DOWNLOAD else SET_UP
        SetupShown.Stage.WORKING -> CANCEL
        SetupShown.Stage.FAILED -> TRY_AGAIN
        SetupShown.Stage.DONE -> null
    }
}

/**
 * The setup of [plugin] in the middle of its page, between the bars' [padding]: its icon, what goes on, and under it the
 * step it is at with the app's wavy progress, which runs along while the share isn't known. In the place and the room of
 * [PageFailure]; it scrolls when it is longer than the page. A screen reader says each step as it changes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PageSetup(setup: SetupShown, plugin: String, padding: PaddingValues) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .testTag(PAGE_SETUP_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = PAGE_WIDTH)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val color = MaterialTheme.colorScheme.primary
            if (setup.icon != null) WidgetIconText(setup.icon, MaterialTheme.typography.displaySmall, color, SETUP_ICON)
            else Icon(painterResource(R.drawable.ic_extension), null, Modifier.size(SETUP_ICON), tint = color)
            Spacer(Modifier.height(16.dp))
            Text(
                SetupWords.title(setup.stage, plugin),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            SetupWords.text(setup)?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (setup.amount.isNotEmpty()) Text(
                setup.amount,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (setup.stage == SetupShown.Stage.WORKING) {
                Spacer(Modifier.height(24.dp))
                val wide = Modifier.widthIn(max = SETUP_PROGRESS).fillMaxWidth()
                val share = setup.share
                if (share == null) LinearWavyProgressIndicator(wide)
                else {
                    val drawn by animateFloatAsState(share, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "share")
                    LinearWavyProgressIndicator(progress = { drawn }, modifier = wide)
                }
            }
        }
    }
}

private val SETUP_ICON = 48.dp
private val SETUP_PROGRESS = 320.dp

/** The one button of a page that shows a setup, in the place and the size of a page's own ([PageButtons]): filled for Download and Try again, tonal for Cancel. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SetupButton(setup: SetupShown, onSetUp: () -> Unit, onCancel: () -> Unit) {
    val label = SetupWords.button(setup) ?: return
    val size = ButtonDefaults.MediumContainerHeight
    val modifier = Modifier.fillMaxWidth().heightIn(min = size).testTag(pageButtonTag(0))
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().windowInsetsPadding(BottomAppBarDefaults.windowInsets), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = PAGE_WIDTH).padding(horizontal = PageButtonRow.SIDE_DP.dp, vertical = PageButtonRow.BAR_DP.dp)) {
                val text: @Composable () -> Unit = { Text(label, style = ButtonDefaults.textStyleFor(size)) }
                if (setup.stage == SetupShown.Stage.WORKING) FilledTonalButton(onCancel, shapes = ButtonDefaults.shapesFor(size), modifier = modifier) { text() }
                else Button(onSetUp, shapes = ButtonDefaults.shapesFor(size), modifier = modifier) { text() }
            }
        }
    }
}

/** The button that runs again what a page's run that showed no page ran ([TerminalViewModel.pluginPageAgain]). */
private val TRY_AGAIN = WidgetSpec.Button(label = "Try again", tap = WidgetTap(label = "Try again"), icon = "refresh")

/**
 * What the run a loading page waited for wrote to the log when it ended without a page ([lines],
 * [PluginPageState.failure]), between the bars' [padding]: each line's first line, and what is
 * under it muted, as the log draws them; "Nothing to show" when it wrote nothing. In the middle of the
 * page, as a page with nothing to list says so; it scrolls when it is longer than the room.
 */
@Composable
private fun PageFailure(lines: List<String>, padding: PaddingValues) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .testTag(PAGE_FAILURE_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            lines.ifEmpty { listOf(WidgetWords.NOTHING) }.forEach { line ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        line.substringBefore('\n'),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    line.substringAfter('\n', "").takeIf { it.isNotBlank() }?.let { under ->
                        Text(
                            under,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/**
 * One place in a page's row of buttons ([PageButtons]): a button of the page's, or its previous or
 * next ([turn]). [tap] is null for a previous or next the page doesn't have (it is at an end): the
 * place stays, dimmed, with its arrow and no [label]. A button whose tap is a link ([link]) shows the
 * app's mark for a link out in its icon's place, as the app's own Open buttons do. [main]: the page's
 * main button, wide and filled, beside which the others show only their icons.
 */
internal data class PageSlot(
    val label: String?,
    val icon: String?,
    val tap: WidgetTap?,
    val turn: Turn? = null,
    val link: Boolean = false,
    val main: Boolean = false,
) {
    /** Previous or next: its arrow, and what a screen reader says for the arrow. */
    enum class Turn(val icon: String, val words: String) {
        PREVIOUS("chevron_left", "Previous"),
        NEXT("chevron_right", "Next"),
    }
}

/** The places of a page's row of buttons ([PageSlot]). Pure. */
internal object PageButtonRow {
    /** The room at each side of the row, and between two buttons. */
    const val SIDE_DP = 16f
    const val GAP_DP = 8f

    /** The room over and under the row, as in every bar at the bottom (docs/alignment.org). */
    const val BAR_DP = 8f

    /** How the row draws its places ([PageButtons]). */
    enum class Layout { EVEN, ARROWS, NAMES, MAIN }

    /**
     * The layout of [slots]: the page's [pager] where it has previous or next and a button of its own, one main
     * button beside the others' icons where the page has one, else even buttons.
     */
    fun layout(slots: List<PageSlot>, pager: PluginPage.Pager): Layout = when {
        slots.size > 1 && slots.none { it.turn != null } && slots.any { it.main } -> Layout.MAIN
        slots.none { it.turn != null } || slots.none { it.turn == null } -> Layout.EVEN
        pager == PluginPage.Pager.NAMES -> Layout.NAMES
        else -> Layout.ARROWS
    }

    /**
     * How wide an arrow is in a row [rowDp] wide with its sides: Material's medium icon button, or its
     * narrow one on a narrow phone or with a large font. It is not measured from the button's label, so
     * the arrows keep their places as the pages turn.
     */
    fun arrowDp(rowDp: Float, fontScale: Float): Float = if (rowDp < 360f || fontScale > 1.3f) 48f else 56f

    /** How wide the wide button is beside [icons] arrows or icon buttons, two of them for a page with previous and next. */
    fun betweenDp(rowDp: Float, fontScale: Float, icons: Int = 2): Float = rowDp - 2 * SIDE_DP - icons * (arrowDp(rowDp, fontScale) + GAP_DP)

    /** What a screen reader says for an arrow with no words beside it: "Previous, Chlorine", "Previous" at an end. */
    fun said(turn: PageSlot.Turn, label: String?): String = listOfNotNull(turn.words, label).joinToString(", ")

    /** How wide each of [count] buttons is in a row [rowDp] wide with its sides. */
    fun widthDp(rowDp: Float, count: Int): Float = (rowDp - 2 * SIDE_DP - GAP_DP * (count - 1)) / count.coerceAtLeast(1)

    /**
     * The page's [buttons] in order. With a [previous] or a [next], previous is first and next last,
     * each in its place also where the page has none, so the page's own button never moves under the
     * thumb as the pages turn. [main]: the place of the main one in [buttons].
     */
    fun slots(buttons: List<WidgetSpec.Button>, previous: PageTurn?, next: PageTurn?, main: Int? = null): List<PageSlot> {
        val own = buttons.mapIndexed { i, b ->
            val link = b.tap.url != null
            PageSlot(b.label, b.icon.takeUnless { link }, b.tap, link = link, main = i == main)
        }
        if (previous == null && next == null) return own
        return listOf(turn(previous, PageSlot.Turn.PREVIOUS)) + own + turn(next, PageSlot.Turn.NEXT)
    }

    /** What makes a row another one: its [layout], its places and their icons. New labels change in the row as it is. */
    fun shape(slots: List<PageSlot>, layout: Layout): Any = layout to slots.map { listOf(it.turn, it.icon, it.link, it.main) }

    private fun turn(turn: PageTurn?, which: PageSlot.Turn) = PageSlot(turn?.label, which.icon, turn?.tap, which)

    /**
     * What a button's [tap] leaves for its button to answer: a run that starts with the tap and fills
     * this page. Null for a link, a form (its run waits for Save) and a page opened over this one.
     */
    fun pressed(tap: WidgetTap): WidgetTap? = tap.takeIf { it.args != null && it.form == null && !it.toPage }

    /**
     * The place in [slots] that shows the run of [pressed] ([PageButtonRow.pressed]) in its icon's place: the
     * button with that tap and an icon to give way. Null when there is none, and the page's wavy
     * line shows the run instead.
     */
    fun answering(slots: List<PageSlot>, pressed: WidgetTap?): Int? {
        if (pressed == null) return null
        return slots.indexOfFirst { it.tap == pressed && (it.icon != null || it.link) }.takeIf { it >= 0 }
    }
}

/**
 * The page's [buttons] at the bottom, with its [previous] and its [next] when it has either
 * ([PageButtonRow.slots]), in one of four layouts ([PageButtonRow.layout]):
 * - The page's own buttons alone, or previous and next alone: even buttons ([EvenButtons]).
 * - The page's own with a [main] one: that one wide between the others' icons, on one line of 56 dp ([IconsRow]).
 * - Both, with [pager] arrows: one line of 56 dp ([IconsRow]).
 * - Both, with [pager] names: previous and next over the page's button ([NamesRow]).
 *
 * A button with a link has the app's mark for a link out in its icon's place ([PageSlot.link]). The
 * button whose tap is [running], a run that is on, shows a loading indicator in its icon's place until
 * the run ends ([PageButtonRow.answering]); it can still be tapped again. As wide as the column of
 * cards at most, under it.
 */
@Composable
internal fun PageButtons(
    buttons: List<WidgetSpec.Button>,
    previous: PageTurn? = null,
    next: PageTurn? = null,
    pager: PluginPage.Pager = PluginPage.Pager.ARROWS,
    main: Int? = null,
    running: WidgetTap? = null,
    onTap: (WidgetTap) -> Unit,
) {
    val slots = PageButtonRow.slots(buttons, previous, next, main)
    val layout = PageButtonRow.layout(slots, pager)
    // The row that goes keeps its layout too.
    ChangesInPlace(slots to layout, kind = PageButtonRow.shape(slots, layout), label = "buttons") { (shown, layout) ->
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            val answer = PageButtonRow.answering(shown, running)
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(BottomAppBarDefaults.windowInsets),
                contentAlignment = Alignment.TopCenter,
            ) {
                val rowDp = minOf(maxWidth, PAGE_WIDTH).value
                Box(
                    Modifier
                        .widthIn(max = PAGE_WIDTH)
                        .fillMaxWidth()
                ) {
                    when (layout) {
                        PageButtonRow.Layout.EVEN -> EvenButtons(shown, answer, rowDp, onTap)
                        PageButtonRow.Layout.ARROWS, PageButtonRow.Layout.MAIN -> IconsRow(shown, answer, rowDp, onTap)
                        PageButtonRow.Layout.NAMES -> NamesRow(shown, answer, rowDp, onTap)
                    }
                }
            }
        }
    }
}

/**
 * The [slots] as tonal buttons of one width and one height in a row [rowDp] wide with its sides.
 * - One or two: Material's medium buttons, the icon before the label; next's arrow after it. A label
 *   takes two lines when one is too short, and ends in "…" past them. A word too long for its line makes
 *   the label smaller and is never broken ([fitLabel]).
 * - Previous and next alone: their labels are in one size, on one line where that takes no less than the
 *   usual font size, and stay in 56 dp ([ActionFit]), so "1969 to 1942" keeps its arrow beside it.
 * - Three ([STACKED_FROM]): each icon over its label, as the long-press sheet's row of icons puts its words.
 *   Beside its icon a label would have room for two or three letters. The row is always [STACKED_HEIGHT] tall:
 *   the labels are on one line, all in one size, which gets smaller until the longest fits, and one too
 *   long even then ends in "…". Without icons they are as previous and next alone, on up to two lines.
 * - Previous or next at an end is disabled, dimmed in its place. A screen reader says "Previous" or
 *   "Next" for the arrow, before the label.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EvenButtons(slots: List<PageSlot>, answer: Int?, rowDp: Float, onTap: (WidgetTap) -> Unit) {
    val many = slots.size >= STACKED_FROM
    val stacked = many && slots.any { it.icon != null || it.link }
    val size = if (many) ButtonDefaults.MinHeight else ButtonDefaults.MediumContainerHeight
    val style = ButtonDefaults.textStyleFor(size)
    // Each button's width. Its label is fitted from it: the row asks the buttons for their height, which a layout that waits for its width can't say.
    val each = PageButtonRow.widthDp(rowDp, slots.size)
    val turns = if (stacked || !many && slots.any { it.turn == null }) null else {
        val small = ButtonDefaults.textStyleFor(ButtonDefaults.MinHeight)
        val iconDp = if (many) 0f else (ButtonDefaults.iconSizeFor(size) + ButtonDefaults.iconSpacingFor(size)).value
        actionFits(slots.map { it.label.orEmpty() }, if (many) small else style, small, each - iconDp, oneLine = !many)
    }
    // With spaces and hyphens that don't break, a label is one word, which is fitted to one line.
    val under = if (!stacked) null else evenFits(
        slots.map { fitLabel(it.label.orEmpty().replace(' ', '\u00a0').replace('-', '\u2011'), style, each - 2 * STACKED_SIDE_DP, lines = 1) }
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(PageButtonRow.GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
        // As tall as the tallest button, which each fills: at a large font, two lines may need more than the usual height.
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = PageButtonRow.SIDE_DP.dp, vertical = PageButtonRow.BAR_DP.dp),
    ) {
        slots.forEachIndexed { i, b ->
            val tap = b.tap
            // Next's arrow follows its label, as a way onward does.
            val iconAfter = b.turn == PageSlot.Turn.NEXT
            val hasIcon = b.icon != null || b.link
            val beside = hasIcon && !stacked
            val turn = turns?.get(i)
            val padding = when {
                turn != null -> PaddingValues(horizontal = turn.sideDp.dp)
                stacked -> PaddingValues(horizontal = STACKED_SIDE_DP.dp)
                else -> ButtonDefaults.contentPaddingFor(size, hasStartIcon = beside && !iconAfter, hasEndIcon = beside && iconAfter)
            }
            val direction = LocalLayoutDirection.current
            val taken = padding.calculateLeftPadding(direction) + padding.calculateRightPadding(direction) +
                if (beside) ButtonDefaults.iconSizeFor(size) + ButtonDefaults.iconSpacingFor(size) else 0.dp
            FilledTonalButton(
                onClick = { if (tap != null) onTap(tap) },
                enabled = tap != null,
                shapes = ButtonDefaults.shapesFor(size),
                contentPadding = padding,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = if (stacked) STACKED_HEIGHT else ButtonDefaults.MediumContainerHeight)
                    .testTag(pageButtonTag(i)),
            ) {
                val label = @Composable {
                    val words = b.label
                    if (words != null && turn != null) ActionLabel(words, turn)
                    else if (words != null) {
                        val fit = under?.get(i) ?: fitLabel(words, style, each - taken.value)
                        Text(words, style = fit.style, textAlign = TextAlign.Center, maxLines = fit.lines, overflow = TextOverflow.Ellipsis)
                    }
                }
                val icon = @Composable {
                    SlotIcon(b, i == answer, ButtonDefaults.iconSizeFor(size), style, says = b.turn?.words)
                }
                val both = hasIcon && b.label != null
                if (stacked) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    icon()
                    if (both) Spacer(Modifier.height(2.dp))
                    label()
                } else if (iconAfter) {
                    label()
                    if (both) Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(size)))
                    icon()
                } else {
                    icon()
                    if (both) Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(size)))
                    label()
                }
            }
        }
    }
}

/**
 * The [slots] on one line of 56 dp: previous and next as Material's medium icon buttons at the ends
 * ([PageButtonRow.arrowDp]), the page's own button filled between them ([ActionButton]). A page with a main
 * button and no previous or next has its other buttons as those icon buttons, each in its place. At an end the
 * arrow is disabled, dimmed in its place, so nothing moves under the thumb as the pages turn. A
 * long-press on an arrow or an icon shows its words, and a screen reader says them ([PageButtonRow.said]).
 */
@Composable
private fun IconsRow(slots: List<PageSlot>, answer: Int?, rowDp: Float, onTap: (WidgetTap) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    val arrow = PageButtonRow.arrowDp(rowDp, fontScale).dp
    val wide = slots.indexOfFirst { it.main }.takeIf { it >= 0 } ?: slots.indexOfFirst { it.turn == null }
    Row(
        horizontalArrangement = Arrangement.spacedBy(PageButtonRow.GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageButtonRow.SIDE_DP.dp, vertical = PageButtonRow.BAR_DP.dp),
    ) {
        slots.forEachIndexed { i, b ->
            val turn = b.turn
            if (i == wide) {
                ActionButton(b, i == answer, PageButtonRow.betweenDp(rowDp, fontScale, slots.size - 1), Modifier.weight(1f).testTag(pageButtonTag(i)), onTap)
            } else {
                val said = if (turn != null) PageButtonRow.said(turn, b.label) else b.label.orEmpty()
                Labeled(said) {
                    FilledTonalIconButton(
                        onClick = { b.tap?.let(onTap) },
                        enabled = b.tap != null,
                        shapes = IconButtonDefaults.shapes(IconButtonDefaults.mediumRoundShape, IconButtonDefaults.mediumPressedShape),
                        modifier = Modifier
                            .size(arrow, ACTION_HEIGHT)
                            .testTag(pageButtonTag(i)),
                    ) {
                        SlotIcon(b, i == answer, IconButtonDefaults.mediumIconSize, LocalTextStyle.current, says = said)
                    }
                }
            }
        }
    }
}

/**
 * The [slots] on two lines: previous and next as text buttons of 48 dp, each with its arrow and its
 * label, and the page's own button under them ([ActionButton]). At an end the place stays empty. A
 * label has up to half of the line; it gets smaller before it ends in "…".
 */
@Composable
private fun NamesRow(slots: List<PageSlot>, answer: Int?, rowDp: Float, onTap: (WidgetTap) -> Unit) {
    val style = ButtonDefaults.textStyleFor(ButtonDefaults.MinHeight)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = PageButtonRow.SIDE_DP.dp, end = PageButtonRow.SIDE_DP.dp, top = 4.dp, bottom = PageButtonRow.BAR_DP.dp)
    ) {
        Row(Modifier.fillMaxWidth()) {
            slots.forEachIndexed { i, b ->
                val turn = b.turn ?: return@forEachIndexed
                val onward = turn == PageSlot.Turn.NEXT
                Box(
                    Modifier
                        .weight(1f)
                        .height(NAMES_HEIGHT),
                    contentAlignment = if (onward) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    val tap = b.tap
                    val words = b.label
                    if (tap != null && words != null) TextButton(
                        onClick = { onTap(tap) },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(start = if (onward) 12.dp else 8.dp, end = if (onward) 8.dp else 12.dp),
                        modifier = Modifier
                            .height(NAMES_HEIGHT)
                            .testTag(pageButtonTag(i)),
                    ) {
                        // Half of the line, less the button's sides, the arrow and the gap after it.
                        val room = rowDp / 2 - PageButtonRow.SIDE_DP - 20 - NAME_ICON.value - 4
                        val icon = @Composable { SlotIcon(b, i == answer, NAME_ICON, style, says = turn.words) }
                        val label = @Composable {
                            Text(words, style = oneLineStyle(words, style, room) ?: style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        }
                        if (onward) label() else icon()
                        Spacer(Modifier.width(4.dp))
                        if (onward) icon() else label()
                    }
                }
            }
        }
        slots.forEachIndexed { i, b ->
            if (b.turn == null) ActionButton(b, i == answer, rowDp - 2 * PageButtonRow.SIDE_DP, Modifier.fillMaxWidth().testTag(pageButtonTag(i)), onTap)
        }
    }
}

/** The height of a page's own button beside or under its previous and next: Material's medium button. */
private val ACTION_HEIGHT = 56.dp

/** The height of the line of previous and next over a page's own button. */
private val NAMES_HEIGHT = 48.dp

/** The arrow's size in that line. */
private val NAME_ICON = 20.dp

/**
 * The page's own button [slot] beside or under its previous and next: filled, [widthDp] wide and always
 * 56 dp tall, the icon before the label, which is fitted to the room ([ActionFit]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActionButton(slot: PageSlot, runs: Boolean, widthDp: Float, modifier: Modifier, onTap: (WidgetTap) -> Unit) {
    val size = ButtonDefaults.MediumContainerHeight
    val icon = slot.icon != null || slot.link
    val iconDp = if (icon) (ButtonDefaults.iconSizeFor(size) + ButtonDefaults.iconSpacingFor(size)).value else 0f
    val words = slot.label.orEmpty()
    val fit = actionFits(listOf(words), ButtonDefaults.textStyleFor(size), ButtonDefaults.textStyleFor(ButtonDefaults.MinHeight), widthDp - iconDp).single()
    Button(
        onClick = { slot.tap?.let(onTap) },
        shapes = ButtonDefaults.shapesFor(size),
        contentPadding = PaddingValues(horizontal = fit.sideDp.dp),
        modifier = modifier.height(ACTION_HEIGHT),
    ) {
        if (icon) {
            SlotIcon(slot, runs, ButtonDefaults.iconSizeFor(size), fit.style)
            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(size)))
        }
        ActionLabel(words, fit)
    }
}

/** The label [words] of a button of 56 dp, as [fit] has it. */
@Composable
private fun ActionLabel(words: String, fit: FittedAction) = Text(
    words,
    style = fit.style,
    textAlign = TextAlign.Center,
    maxLines = fit.lines,
    overflow = TextOverflow.Ellipsis,
    // As wide as its longer line, so the icon stays beside the words.
    modifier = fit.widthDp?.let { Modifier.width(it.dp) } ?: Modifier,
)

/** How a label goes on a button of a set height: a page's own ([ActionButton]), and its previous and next alone ([EvenButtons]). */
internal object ActionFit {
    /** The room at each side of the label, and the least it gets. */
    const val SIDE_DP = 24f
    const val NARROW_SIDE_DP = 16f

    /** One way to draw the label: its room at each side, its size in sp and how many lines it takes. */
    data class Step(val sideDp: Float, val sp: Float, val lines: Int)

    /**
     * The ways to draw a label, best first: at [fullSp] on one line, with narrower sides, at [smallSp] and
     * smaller down to [oneLineSp], then on two lines, smaller and smaller down to [leastSp].
     */
    fun steps(fullSp: Float, smallSp: Float, leastSp: Float, oneLineSp: Float = smallSp): List<Step> = buildList {
        add(Step(SIDE_DP, fullSp, 1))
        add(Step(NARROW_SIDE_DP, fullSp, 1))
        var line = smallSp
        while (line > oneLineSp) {
            add(Step(NARROW_SIDE_DP, line, 1))
            line -= 1f
        }
        add(Step(NARROW_SIDE_DP, oneLineSp, 1))
        var sp = smallSp
        while (sp >= leastSp) {
            add(Step(NARROW_SIDE_DP, sp, 2))
            sp -= 1f
        }
    }

    /** The first of [steps] that [fits]. Null where none does: the label is then cut with "…" on one line. */
    fun choose(steps: List<Step>, fits: (Step) -> Boolean): Step? = steps.firstOrNull(fits)
}

/** A label as [actionFits] has it. [widthDp]: the width of the longer of two lines, null for one line. */
private data class FittedAction(val style: TextStyle, val sideDp: Float, val lines: Int, val widthDp: Float?)

/**
 * The labels [texts], each in a button of 56 dp with [roomDp] for it and its sides: [full] or [small], by [ActionFit],
 * all by the first step that fits every one. No word is broken. With [oneLine] they get as small as the usual font size
 * draws them before they take two lines.
 */
@Composable
private fun actionFits(texts: List<String>, full: TextStyle, small: TextStyle, roomDp: Float, oneLine: Boolean = false): List<FittedAction> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, full, small, roomDp, oneLine, measurer, density) {
        val words = texts.flatMap { text -> wordRanges(text).map { text.substring(it.first, it.last + 1) } }
        fun styleOf(step: ActionFit.Step) = (if (step.sp == full.fontSize.value) full else small).let {
            if (it.fontSize.value == step.sp) it else it.sized(step.sp)
        }
        fun roomPx(step: ActionFit.Step) = with(density) { (roomDp - 2 * step.sideDp).coerceAtLeast(0f).dp.toPx() }
        fun laidOut(text: String, step: ActionFit.Step) = measurer.measure(text, styleOf(step), constraints = Constraints(maxWidth = roomPx(step).toInt()))
        val least = LABEL_LEAST_SP / density.fontScale
        val line = if (oneLine) small.fontSize.value / density.fontScale.coerceAtLeast(1f) else small.fontSize.value
        val steps = ActionFit.steps(full.fontSize.value, small.fontSize.value, least, line)
        val step = ActionFit.choose(steps) { step ->
            val style = styleOf(step)
            if (step.lines == 1) texts.all { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width <= roomPx(step) }
            else words.all { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width <= roomPx(step) } &&
                texts.all { text -> laidOut(text, step).let { it.lineCount <= step.lines && it.size.height <= with(density) { ACTION_HEIGHT.toPx() } } }
        }
        texts.map { text ->
            when {
                step == null -> FittedAction(small.sized(least), ActionFit.NARROW_SIDE_DP, 1, null)
                step.lines == 1 -> FittedAction(styleOf(step), step.sideDp, 1, null)
                else -> {
                    val drawn = laidOut(text, step)
                    val px = (0 until drawn.lineCount).maxOf { drawn.getLineRight(it) - drawn.getLineLeft(it) }
                    FittedAction(styleOf(step), step.sideDp, step.lines, with(density) { (px + 1f).toDp().value })
                }
            }
        }
    }
}

/**
 * What [slot] has in its icon's place, [size] across: its icon, the mark for a link out, or the
 * loading indicator while its run is on ([runs]). [says] is what a screen reader says for it. An arrow
 * points the other way in a right-to-left language.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SlotIcon(slot: PageSlot, runs: Boolean, size: Dp, style: TextStyle, says: String? = null) {
    val words = if (says != null) Modifier.semantics { contentDescription = says } else Modifier
    // The run this button started shows in its icon's place, the same size.
    AnimatedContent(runs, transitionSpec = fadeSwap(), label = "run") { loading ->
        val name = slot.icon
        if (loading) LoadingIndicator(
            modifier = Modifier
                .size(size)
                .testTag(PAGE_BUTTON_RUN_TAG)
                .then(words),
            color = LocalContentColor.current,
        ) else if (slot.link) Icon(
            painterResource(R.drawable.ic_open_in_new),
            contentDescription = says,
            modifier = Modifier
                .size(size)
                .testTag(PAGE_LINK_MARK_TAG),
        ) else if (name != null) {
            val mirrored = slot.turn != null && LocalLayoutDirection.current == LayoutDirection.Rtl
            WidgetIconText(name, style, size = size, modifier = if (mirrored) words.scale(-1f, 1f) else words)
        }
    }
}

/** From how many buttons the row takes the smaller size, each icon over its label ([EvenButtons]). */
private const val STACKED_FROM = 3

/** How tall such a row's buttons are, and the room at each side of a label in them: with less it would reach the button's round end. */
private val STACKED_HEIGHT = 64.dp
private const val STACKED_SIDE_DP = 8f

/**
 * Whose page or form it is, in words the plugin can't set: a page's top bar and a form's sheet name
 * the plugin, so a page titled "Settings" doesn't pass for one of Kolahal's. Pure.
 */
internal object PluginOwner {
    /** The plugin [name]'s title, as the Plugins tab shows it: its `@title`, else its name. [scripts] as the view model reads them. */
    fun title(name: String, scripts: Map<String, WidgetScript>?): String =
        scripts?.get(name)?.title?.takeIf { it.isNotBlank() } ?: name

    /**
     * The name of the plugin [name]'s window, on its card in Recents: its title, or its [name] when the title passes
     * for one of Kolahal's screens.
     */
    fun window(name: String, scripts: Map<String, WidgetScript>?): String =
        title(name, scripts).takeUnless(::passesForKolahal) ?: name

    /**
     * The line under a page's [title]: the [plugin]'s title, a middle dot and the page's [subtitle]
     * ("Habit streak · December 2026"). The plugin's title alone when there is no subtitle, or the
     * subtitle is the plugin's title; the subtitle alone when the page's title already is the
     * plugin's. A plugin whose title passes for one of Kolahal's screens is named by its [name]
     * instead ([owner]). Null when the page's title says whose it is and there is no other
     * subtitle: the title says it all.
     */
    fun subtitle(plugin: String, title: String, subtitle: String?, name: String): String? {
        val owner = owner(plugin, title, name)
        return when {
            subtitle.isNullOrBlank() || same(subtitle, plugin) || (owner != null && same(subtitle, owner)) -> owner
            owner == null -> subtitle
            else -> "$owner · $subtitle"
        }
    }

    /**
     * The line under a form's [title] when a page or a widget opened it: the [plugin]'s title. Null
     * when the form's title is the plugin's, unless that title passes for one of Kolahal's screens:
     * then its [name] ([owner]).
     */
    fun formLine(plugin: String, title: String, name: String): String? = owner(plugin, title, name)

    /**
     * Who to name under [title]: the [plugin]'s title when the title is another, and none when the
     * title is the plugin's: the title says whose it is. A plugin writes its `@title` itself, so one
     * titled as Kolahal or one of its screens ("Settings", [passesForKolahal]) is named by its file
     * [name] instead, which can't be a built-in command's. Null too when the title reads as the name.
     */
    private fun owner(plugin: String, title: String, name: String): String? = when {
        passesForKolahal(plugin) -> name.takeUnless { same(title, it) }
        !same(title, plugin) -> plugin
        else -> null
    }

    /**
     * Whether [title] reads as Kolahal's own: a `gui` screen's name, a window's title, or anything
     * with "Kolahal" in it. Only its letters and digits count ([read]), so "Settings" with a space of
     * no width in it, or an accent, still reads as "Settings".
     */
    private fun passesForKolahal(title: String): Boolean {
        val said = read(title)
        return "kolahal" in said || said in KOLAHAL_READS
    }

    /** What a person reads in [title]: its letters and digits alone, small, without accents, and fancy letters as plain ones. */
    private fun read(title: String): String =
        Normalizer.normalize(title, Normalizer.Form.NFKD).filter { it.isLetterOrDigit() && it !in BLANK_LETTERS }.lowercase()

    /** Letters to Unicode that show as nothing: the Korean fillers. */
    private const val BLANK_LETTERS = "\u115F\u1160"

    /** The titles of Kolahal's windows and pages that no `gui` screen's name says. */
    private val KOLAHAL_TITLES = listOf("2FA codes", "Arrange widgets", "Assistant", "Apps")

    /** Every title of Kolahal's own, as [read] gives it. */
    private val KOLAHAL_READS: Set<String> = (GuiScreens.ALL.flatMap { it.names } + KOLAHAL_TITLES).map(::read).toSet()

    /** Two names that read the same: with other spaces around them, or other capitals. */
    private fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)
}

/** A window lower than this is short (a phone on its side): a page's top bar starts folded there. */
internal val SHORT_WINDOW = 480.dp

/** The room at the page's sides, and between two cards: the widgets page's. */
private val SIDE = 16.dp
private val GAP = WidgetLayout.GAP_DP.dp
