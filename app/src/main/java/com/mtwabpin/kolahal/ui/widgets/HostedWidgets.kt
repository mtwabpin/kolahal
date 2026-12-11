// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.animation.ValueAnimator
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.WidgetCardActions
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.ActionSheet
import com.mtwabpin.kolahal.ui.home.HomeAppSelector
import com.mtwabpin.kolahal.ui.home.SheetShown
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.cutoutSafePadding
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.widgets.KolahalWidgetView
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.WidgetDrag
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetOrder
import com.mtwabpin.kolahal.widgets.WidgetPages
import com.mtwabpin.kolahal.widgets.WidgetPlacement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull


/**
 * Returns the kind of the profile with [serial] if it is paused/locked, else null. A paused/locked
 * profile's widget shows a placeholder instead. A private space that Android hides while it is
 * locked isn't listed: for a profile the list misses, [lockedPrivate] asks Android
 * ([WidgetHost.isLockedPrivate]).
 */
internal fun List<Profile>.pausedKind(serial: Long, lockedPrivate: (Long) -> Boolean): ProfileKind? {
    val p = firstOrNull { it.serial == serial }
        ?: return ProfileKind.PRIVATE.takeIf { lockedPrivate(serial) }
    return p.kind.takeIf { p.quiet }
}

/**
 * The kind of the profile with [serial]: as listed, else a private space when [lockedPrivate] says
 * it is one Android hides while it is locked. Null when it can't be found.
 */
internal fun List<Profile>.kindOf(serial: Long, lockedPrivate: (Long) -> Boolean): ProfileKind? =
    firstOrNull { it.serial == serial }?.kind ?: ProfileKind.PRIVATE.takeIf { lockedPrivate(serial) }

/**
 * [kindOf] and [pausedKind] together, for a placeholder: Android ([lockedPrivate]) is asked at most
 * once, and only for a profile the list misses.
 */
internal fun List<Profile>.kindAndPaused(serial: Long, lockedPrivate: (Long) -> Boolean): Pair<ProfileKind?, ProfileKind?> {
    val locked by lazy { lockedPrivate(serial) }
    val asked = { _: Long -> locked }
    return kindOf(serial, asked) to pausedKind(serial, asked)
}

/**
 * Whether what stands for an app's widget names the app (its package, class or label), by its
 * profile's [kind] ([kindOf]): not in a private space, whether listed or hidden while it is locked.
 * A profile that can't be found (null), such as a work profile not on this phone, keeps the name.
 */
internal fun namesApp(kind: ProfileKind?): Boolean = kind != ProfileKind.PRIVATE

/** The widgets page's line for an app's widget that can't show: "[why]", then its package when it [names] the app. */
internal fun placeholderLine(why: String, packageName: String, names: Boolean): String =
    if (names) "[$why] $packageName" else "[$why]"

/**
 * What a row under "Restored from backup" calls its widget, by its profile's [kind] ([kindOf]): the
 * provider's [label], or "Private space widget" where it doesn't name the app ([namesApp]).
 */
internal fun pendingTitle(label: String, kind: ProfileKind?): String = when {
    namesApp(kind) -> label
    else -> "Private space widget"
}

/**
 * True when the profile with [serial] is listed and neither paused nor locked. A private space that
 * Android hides while it is locked isn't listed, so its widget counts as not running.
 */
internal fun List<Profile>.isRunning(serial: Long): Boolean =
    any { it.serial == serial && !it.quiet }

/**
 * What one card on the widgets page can ask for: as [actions], but a long-press calls [arrange],
 * which knows the card, and a menu ([CardMenu]) goes to [show] as the page's long-press sheet: its
 * entries, each a tap on the card, then Arrange widgets ([WidgetMenus.actions]).
 */
private class ArrangeOnLongPress(
    actions: WidgetCardActions,
    private val arrange: () -> Unit,
    private val show: (ActionMenu) -> Unit,
) : WidgetCardActions by actions {
    override fun longPress() = arrange()

    override fun menu(widget: String, menu: CardMenu) = show(
        ActionMenu(menu.title, WidgetMenus.actions(menu, { tap(widget, it) }, arrange), null, detail = menu.detail)
    )
}

/**
 * Renders an app's placed widget [w] at [height] via the shared AppWidgetHost. A long-press anywhere
 * on it calls [onLongPress]. When its profile is paused, [placeholder] is shown instead. Its view is
 * visible only while some of it is in the window, so a widget nobody sees doesn't tick.
 *
 * [arranged]: it shows in Arrange widgets, where the card over it speaks for it. Its own buttons are
 * hidden from a screen reader there. The same view comes back to the widgets page, where they are not.
 *
 * A widget Kolahal draws itself ([PlacedWidget.source]) has no app widget id, and is not drawn here.
 * The widgets page and the Widgets screen draw its card themselves ([SourceWidget]).
 */
@Composable
internal fun HostedWidget(
    w: PlacedWidget,
    height: Dp,
    pausedKind: ProfileKind?,
    onLongPress: () -> Unit,
    arranged: Boolean = false,
    placeholder: @Composable (String) -> Unit,
) {
    val id = w.id ?: return
    val context = LocalContext.current
    val widgets = remember { WidgetHost.get(context) }
    val providersVersion by widgets.providersVersion.collectAsStateWithLifecycle()
    if (pausedKind != null) {
        placeholder(if (pausedKind == ProfileKind.PRIVATE) "Private space locked" else "${pausedKind.label.replaceFirstChar { it.titlecase() }} profile paused")
        return
    }
    val info = remember(id, providersVersion) { widgets.cachedInfo(id) }
    // Dark mode or the wallpaper's colors changed: the view is made again, in the new colors.
    val redrawn by widgets.redrawn.collectAsStateWithLifecycle()
    if (info == null) {
        placeholder(WidgetWords.UNAVAILABLE)
        return
    }
    val longPress by rememberUpdatedState(onLongPress)
    key(id, redrawn) {
        // The view is visible only while some of it is in the window. The widgets page is composed
        // beside the log, and the page scrolls: a hidden view's clocks, timers and spinners stop
        // (Android tells them through onVisibilityAggregated), so they don't ask home for frames.
        // Its visibility is set during layout, before the frame is drawn: a page that slides in shows its
        // widgets from its first pixel. The page's own signals are too late for that, or not true
        // there: LocalWidgetsShown is false during a swipe and on the Widgets screen, and
        // LocalCardOnScreen changes on the next frame.
        val hosted = remember { arrayOfNulls<View>(1) }
        AndroidView(
            factory = { ctx ->
                // Built again in the same window (after Arrange widgets), the page reuses the widget's view; another
                // window, or a configuration change, gets a view of its own (WidgetHost.view).
                widgets.view(ctx, id, info).apply {
                    (this as? KolahalWidgetView)?.onLongPress = { longPress() }
                    // Hidden until its first layout says it is in the window.
                    visibility = View.INVISIBLE
                    importantForAccessibility =
                        if (arranged) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    hosted[0] = this
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .onVisibilityChanged(minFractionVisible = 0f) { seen ->
                    hosted[0]?.visibility = if (seen) View.VISIBLE else View.INVISIBLE
                },
        )
    }
}


/** Where a child of [WidgetGrid] sits: its first [column], its width in columns ([span]) and its top in dp. */
private data class GridPlace(val column: Int, val span: Int, val topDp: Int) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@GridPlace
}

/**
 * Places this child of a [WidgetGrid] at [column] (of [WidgetLayout.COLUMNS], from the start edge),
 * [span] columns wide, with its top [topDp] from the top of the grid. A column or top below 0 (no
 * place yet) puts it under everything else.
 */
internal fun Modifier.gridPlace(column: Int, span: Int, topDp: Int): Modifier =
    this.then(GridPlace(column, span, topDp))

/** [w] placed in a [WidgetGrid] where its column and top say. */
internal fun Modifier.gridPlace(w: PlacedWidget): Modifier = gridPlace(w.column, w.span, w.topDp)

/**
 * The widgets that just left a page's [shown] widgets because they are gone ([all] has them no more:
 * removed, not moved to another page), kept for a moment so the grid draws them fading out where they
 * were ([leaving]). A widget that comes back is no longer leaving. [rememberLeaving] keeps them.
 */
internal class LeavingWidgets {
    /** The page's widgets as last seen. */
    var last: List<PlacedWidget>? = null

    /** The widgets fading out, each drawn where it was until [gone] says it has faded. */
    val fading = mutableStateListOf<PlacedWidget>()

    /** [w] has faded out: the grid draws it no more. */
    fun gone(w: PlacedWidget) {
        fading.remove(w)
    }
}

/**
 * The widgets leaving the page at [location] ([LeavingWidgets]), from its widgets [shown] now and every
 * widget placed now ([all]). Another page starts with none leaving. With Android's animations off,
 * a widget removed is gone at once.
 */
@Composable
internal fun rememberLeaving(location: String, shown: List<PlacedWidget>, all: List<PlacedWidget>): LeavingWidgets {
    val leaving = remember(location) { LeavingWidgets() }
    remember(leaving, shown) {
        val before = leaving.last
        leaving.last = shown
        leaving.fading.removeAll { f -> shown.any { it.key == f.key } }
        if (before != null && ValueAnimator.areAnimatorsEnabled()) before
            .filter { b -> shown.none { it.key == b.key } && all.none { it.key == b.key } && leaving.fading.none { it.key == b.key } }
            .forEach { leaving.fading.add(it) }
    }
    return leaving
}

/**
 * A widget that was removed, fading out where it was and shrinking a little, in the theme's fast
 * effects motion; then [onGone].
 */
@Composable
internal fun Modifier.leaving(onGone: () -> Unit): Modifier {
    val spec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val shown = remember { Animatable(1f) }
    val gone by rememberUpdatedState(onGone)
    LaunchedEffect(Unit) {
        shown.animateTo(0f, spec)
        gone()
    }
    return graphicsLayer {
        alpha = shown.value
        val scale = 0.9f + 0.1f * shown.value
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lays out widgets where they are placed ([gridPlace]): each child at its column and top, as wide as
 * its columns, as tall as it is. Widgets keep [gap] between them, so a column is a twelfth of the
 * width and the gap ([WidgetDrag]).
 * - Columns count from the start edge, so they run right to left in a right-to-left language.
 * - The grid is as tall as its lowest child: [WidgetPlacement.pageHeightDp] for the page's widgets.
 * - A child without a place goes under everything else, at the start edge.
 * - Give the children in reading order ([WidgetPlacement.readingOrder]), so a screen reader goes
 *   through them from the top, then from the start.
 */
@Composable
internal fun WidgetGrid(gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val page = constraints.maxWidth
        val gapPx = gap.roundToPx()
        val grid = WidgetDrag(page, gapPx, density)
        val places = measurables.map {
            it.parentData as? GridPlace ?: GridPlace(
                WidgetPlacement.UNPLACED,
                WidgetLayout.COLUMNS,
                WidgetPlacement.UNPLACED
            )
        }
        val placeables = measurables.mapIndexed { i, m ->
            val width = grid.widthPx(places[i].span.coerceIn(1, WidgetLayout.COLUMNS))
            m.measure(Constraints(minWidth = width, maxWidth = width))
        }
        val placed = places.map { it.column >= 0 && it.topDp >= 0 }
        val tops =
            IntArray(measurables.size) { if (placed[it]) places[it].topDp.dp.roundToPx() else 0 }
        // Those without a place go one under the other, under the lowest placed one.
        var next = placeables.indices.filter { placed[it] }
            .maxOfOrNull { tops[it] + placeables[it].height + gapPx } ?: 0
        placeables.indices.filter { !placed[it] }.forEach { i ->
            tops[i] = next
            next += placeables[i].height + gapPx
        }
        val height = placeables.indices.maxOfOrNull { tops[it] + placeables[it].height } ?: 0
        layout(page, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            placeables.forEachIndexed { i, p ->
                val column =
                    if (placed[i]) places[i].column.coerceAtMost(WidgetLayout.COLUMNS - 1) else 0
                p.placeRelative(grid.startPx(column), tops[i])
            }
        }
    }
}

/**
 * A widgets page beside the terminal (`widgets.show`): the page at [location], page 1 unless said.
 * It shows every widget placed on that page where it was put, at its width and height
 * ([WidgetGrid]), on a page that scrolls, in the terminal's colors. Its top is left free for the
 * strip home draws over all its widgets pages ([WidgetsStrip]): the page's name and the marks. A page with
 * no widgets shows [EmptyWidgetsPage], unless it has a shader behind its cards: then it shows the shader alone.
 * That shader ([rememberPageShader]) fills the page from edge to edge, under the cards and the app selector,
 * in place of the page's ground, and follows the touches on the page as home's does. A long-press on
 * a widget opens Arrange widgets with that widget chosen, and so does one on the line that stands for
 * a widget of a paused profile, a locked private space or a gone app. A long-press on the page where no
 * widget is opens Arrange widgets on this page, with nothing chosen. A long-press on a script's card,
 * row or event that has a menu opens that menu in the long-press sheet, with Arrange widgets last.
 */
@Composable
fun WidgetPanel(vm: TerminalViewModel, location: String = WidgetLocation.PANEL) {
    val context = LocalContext.current
    val widgets = remember { WidgetHost.get(context) }
    val all by widgets.widgets.collectAsStateWithLifecycle()
    val pages by widgets.pages.collectAsStateWithLifecycle()
    val index = WidgetPages.indexOf(pages, location).coerceAtLeast(0)
    val panel = remember(all, location) {
        WidgetPlacement.readingOrder(
            WidgetOrder.inLocation(
                all,
                location
            )
        )
    }
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val version by vm.config.version.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf<ActionMenu?>(null) }
    val menuScope = rememberCoroutineScope()
    // A widget's menu (a card's, a row's, an event's) shows in the same sheet as an app's.
    val showMenu = remember { { shown: ActionMenu -> menu = shown } }
    // The page's own shader, behind its cards. Home's shader stays on the log.
    val backdrop = rememberPageBackground(pages.firstOrNull { it.location == location })
    val shader = rememberPageShader(backdrop)
    Box(
        Modifier
            .fillMaxSize()
            // Sees every touch on the page and takes none, so the shader follows the finger as on home.
            .then(shader?.touches ?: Modifier)
            .page(wallpaper = remember(version) { vm.config[Keys.WIDGETS_WALLPAPER] })
            .testTag(if (index == 0) "widgets-page" else "widgets-page-${index + 1}")
    ) {
        // Under everything, as the page's ground: over the theme's color, as home has it under its shader.
        if (shader != null) Box(
            Modifier
                .fillMaxSize()
                .background(Term.bg)
                .then(shader.look)
                // The shader reads this page: marked, as on home ([ShaderMeta.PAGE_ALPHA]).
                .page(marked = true)
                .testTag(PAGE_SHADER_TAG)
        )
        // A long-press on a widget opens the screen to arrange widgets. While the app selector is open, the
        // widgets fade out, so only the page's background shows behind the list, as the log does on its page.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - vm.widgetsSelectorFade.floatValue }) {
            WidgetPanelContent(
                vm, widgets, panel, profiles, density, location = location, onMenu = showMenu, backdrop = backdrop != null,
            )
        }
        // The app selector is on this page too, whenever it is on (selector.rail): HomeAppSelector shows nothing otherwise.
        run {
            // The list uses the whole page, from under the status bar (the clock stays clear) to above the
            // navigation bar: there is no header or prompt here. The strip stays where the log has it, between
            // the header and the prompt, so selector.position and selector.height put it under the same thumb
            // on both pages.
            var top by remember { mutableFloatStateOf(0f) }
            val area = vm.selectorArea
            Box(
                Modifier
                    .fillMaxSize()
                    .cutoutSafePadding()
                    .navigationBarsPadding()
                    .onGloballyPositioned { top = it.positionInWindow().y }) {
                HomeAppSelector(
                    vm,
                    fade = vm.widgetsSelectorFade,
                    stripArea = area?.let { (it.top - top)..(it.bottom - top) },
                    onLongPress = { app ->
                        // An app's shortcuts come from the system. Build them off the main thread and show them when
                        // ready, set on the main thread (as HomeState.showMenu).
                        menuScope.launch {
                            val actions = withContext(Dispatchers.IO) { vm.appActions(app) }
                            withContext(Dispatchers.Main.immediate) { menu = ActionMenu(app.label, actions, null) }
                        }
                    },
                )
            }
            menu?.let {
                SheetShown(vm)
                ActionSheet(it, onDismiss = { menu = null })
            }
        }
    }
    // A Home press closes the app's menu, and one still being made doesn't open.
    LaunchedEffect(Unit) {
        vm.sheetCloses.drop(1).collect {
            menuScope.coroutineContext.cancelChildren()
            menu = null
        }
    }
}

/** How long an empty page being removed waits for home to turn to the page before it, in milliseconds. */
private const val TURN_WAIT_MS = 1_000L

/**
 * A widgets page's content, under the strip ([belowWidgetsStrip]): the widgets; or, when there are none, the empty page ([EmptyWidgetsPage]) with its
 * Add a widget, and Remove page while there is another page. They work on this page ([location]): a new widget
 * goes on it, Arrange widgets opens on it, and Remove page removes it. With a shader behind the cards ([backdrop]),
 * a page with none shows nothing over the shader: its long-press still opens Arrange widgets.
 */
@Composable
private fun WidgetPanelContent(
    vm: TerminalViewModel,
    widgets: WidgetHost,
    panel: List<PlacedWidget>,
    profiles: List<Profile>,
    density: Density,
    location: String,
    onMenu: (ActionMenu) -> Unit,
    backdrop: Boolean = false,
) {
    // Home is laid out again when a screen closes: the page opens scrolled where it was (vm.widgetsScroll).
    val scroll = rememberScrollState(vm.widgetsScroll[location] ?: 0)
    LaunchedEffect(scroll, location) { snapshotFlow { scroll.value }.collect { vm.widgetsScroll[location] = it } }
    val onAdd = remember(location) { { widgets.addTo = location; vm.openScreen(Screen.WIDGET_PICKER) } }
    // An empty page can be removed from here while there is another. Home then opens on the widgets page
    // before it; page 1 removed, on page 2, which takes page 1's place and id.
    val pages by widgets.pages.collectAsStateWithLifecycle()
    // Home slides to the page before first, then this page goes: the pager doesn't jump to another page.
    val removing = rememberCoroutineScope()
    val onRemove: (() -> Unit)? = remember(location, pages.size > 1) {
        if (pages.size < 2) null else {
            {
                val pages = widgets.pages.value
                val index = WidgetPages.indexOf(pages, location)
                val before = pages.getOrNull(index - 1)
                if (before == null) widgets.removePage(location)
                else removing.launch {
                    val id = HomeOrder.idOf(before.location)
                    if (ValueAnimator.areAnimatorsEnabled()) {
                        vm.showWidgetsPage(index)
                        // Home tells which page it rests on once the turn ends; the page goes after [TURN_WAIT_MS] at most.
                        withTimeoutOrNull(TURN_WAIT_MS) { while (vm.homePageShown != id) withFrameNanos { } }
                    }
                    vm.homePageShown = id
                    widgets.removePage(location)
                }
            }
        }
    }
    val haptics = currentHaptics()
    val onArrange = remember(location) { { widgets.addTo = location; widgets.openingFromHome(); vm.openScreen(Screen.WIDGETS) } }
    Column(
        Modifier
            .fillMaxSize()
            // A long-press where no card takes it (between and below the cards, under the strip, an empty page)
            // opens Arrange widgets on this page. A card's own long-press comes first: it claims the press, and
            // opens Arrange widgets with that card chosen. A scroll or a swipe to another page cancels it.
            .pointerInput(onArrange) {
                detectTapGestures(onLongPress = {
                    haptics.play(Haptic.PRESS)
                    onArrange()
                })
            }
            .belowWidgetsStrip()
            .navigationBarsPadding()
            // How tall the widgets show without scrolling, less the grid's 4 dp above and below: in Arrange
            // widgets, a widget can be dropped down to there (WidgetHost.measuredPageHeightDp).
            .onSizeChanged {
                widgets.measuredPageHeightDp = with(density) { it.height.toDp().value.toInt() } - 2 * 4
            },
    ) {
        val leaving = rememberLeaving(location, panel, widgets.widgets.value)
        if (panel.size == 0 && leaving.fading.isEmpty()) {
            if (!backdrop) EmptyWidgetsPage(onAdd, onRemove = onRemove)
            return@Column
        }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
        ) {
            WidgetGrid(
                WidgetLayout.GAP_DP.dp,
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = WidgetLayout.GAP_DP.dp, vertical = 4.dp)
                    // The page width in dp. The sizes reported to widgets are based on it.
                    .onSizeChanged {
                        widgets.measuredPageDp = with(density) { it.width.toDp().value.toInt() }
                    },
            ) {
                // A widget removed while the page is in view (`widget rm`) fades out where it was.
                (panel + leaving.fading).forEach { w ->
                    key(w.key) {
                        val going = w !in panel
                        // A long-press opens the Widgets screen with this widget chosen, or its menu where it has one.
                        val arrange =
                            remember(w.key) { { widgets.choose(w.key); widgets.openingFromHome(); vm.openScreen(Screen.WIDGETS) } }
                        val actions = remember(w.key, vm.widgetActions, onMenu) {
                            ArrangeOnLongPress(
                                vm.widgetActions,
                                arrange,
                                onMenu
                            )
                        }
                        // Give the grid exactly one child per widget, whatever HostedWidget shows.
                        Box(Modifier.gridPlace(w).then(if (going) Modifier.leaving { leaving.gone(w) } else Modifier)) {
                            OnScreenCard {
                                // A script's widget is a card that Kolahal draws. Its taps go to the view model.
                                if (w.source != null) SourceWidget(
                                    w,
                                    w.heightDp.dp,
                                    actions,
                                    vm.widgetFeed
                                )
                                else {
                                    // Android is asked once, and only for a profile the list misses.
                                    val (kind, paused) = remember(profiles, w.profileSerial) {
                                        profiles.kindAndPaused(w.profileSerial, widgets::isLockedPrivate)
                                    }
                                    val haptics = currentHaptics()
                                    HostedWidget(
                                        w = w,
                                        height = w.heightDp.dp,
                                        pausedKind = paused,
                                        onLongPress = arrange,
                                    ) { why ->
                                        // A private space hides its apps: its widget doesn't name one, also
                                        // where Android hides the space while it is locked ([namesApp]).
                                        // A long-press opens Arrange widgets, as on a card. A tap does nothing.
                                        Text(
                                            placeholderLine(why, w.packageName, namesApp(kind)),
                                            style = Term.text.copy(color = Term.dim),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .semantics { onLongClick(label = "arrange widgets") { arrange(); true } }
                                                .pointerInput(arrange) {
                                                    detectTapGestures(onLongPress = {
                                                        haptics.play(Haptic.PRESS)
                                                        arrange()
                                                    })
                                                }
                                                .alpha(0.7f)
                                                .padding(vertical = 6.dp, horizontal = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
