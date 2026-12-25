// LAST_UPDATED: [2026-12-25 Fri 06:52]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FlexibleBottomAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.WidgetsStart
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.WidgetScript
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.RowEndIconButton
import com.mtwabpin.kolahal.ui.keptStatusBars
import com.mtwabpin.kolahal.ui.lastShown
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.widgets.ArrangeUndo
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.ProviderEntry
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetOrder
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages
import com.mtwabpin.kolahal.widgets.WidgetPlacement
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shows the messages of [WidgetHost] in a snackbar: each waiting message once, oldest first.
 * It works on whichever widget screen is open.
 */
@Composable
internal fun rememberWidgetMessages(widgets: WidgetHost): SnackbarHostState {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        widgets.messages.collect {
            if (it.isNotEmpty()) widgets.takeMessage()?.let { m -> snackbar.showSnackbar(m) }
        }
    }
    return snackbar
}

/**
 * The name of a widget Kolahal draws itself, from its source ([WidgetSource]). Null for an app's widget.
 * - `script:weather`: the script's `@title`, else its name.
 * - `script:weather#2`, a further widget of the script: the same, then its id: "Weather 2".
 * - `builtin:battery`: the built-in widget's name ([WidgetSource.builtinTitle]), "Battery and network".
 * - A script that is gone, and a built-in widget this version does not know: the name in the source.
 *
 * [scripts] are the scripts as the view model has read them, by name ([WidgetScript]). No code is
 * read here.
 */
internal fun sourceTitle(provider: String, scripts: Map<String, WidgetScript>): String? {
    if (!WidgetSource.isSource(provider)) return null
    WidgetSource.builtinId(provider)?.let { return WidgetSource.builtinTitle(it) ?: it }
    WidgetSource.scriptRef(provider)
        ?.let { ref -> return ref.titled(scripts[ref.script]?.title ?: ref.script) }
    // A script's source whose id can't be one: the text as it is stored.
    return provider.substringAfter(':')
}

/**
 * Whether Arrange widgets offers "Widget settings" for [w]: an app's widget, placed, whose setup can
 * run again ([setUpAgain], from [WidgetHost.canSetUpAgain]). Only while its profile is listed and
 * neither paused nor locked ([running], [isRunning]): a locked private space names no app, and nothing
 * there opens one, also when Android leaves it out of the list while it is locked.
 */
internal fun offersWidgetSettings(w: PlacedWidget, running: Boolean, setUpAgain: Boolean): Boolean =
    w.source == null && w.id != null && running && setUpAgain


/**
 * The Widgets screen (Material 3 Expressive): Arrange widgets. It shows the widgets page being
 * arranged as home draws it, scaled down in a frame in the middle ([ArrangeFrame], [FramedPage]): its
 * ground (the phone's wallpaper through the window under the theme's color as `widgets.wallpaper` has
 * it, or the page's shader), and each widget live, where it was put ([WidgetGrid]), in the same place
 * on the page as on home. The frame keeps its place and size while the screen is open.
 * - The pages are in home's order (`home.pages`, [ArrangeFrame.slots]), so the page left of one on
 *   home is left of it here. The pages before and after it show at its sides, still ([PagePeek]); a
 *   swipe sideways, or a tap on one, arranges that page. Where a new page would appear on home, while
 *   there are fewer than [WidgetPages.MAX], a dashed card adds a page and arranges it ([AddPageCard]). The screen opens on
 *   the page the person came from ([WidgetHost.addTo]) or on the page of the widget it is asked to
 *   choose.
 * - Under the frame, the page's name is a button that opens the page's options in a sheet
 *   ([PageOptionsSheet]): its name, its background (a shader behind its cards, shown in the frame as
 *   soon as it is picked), whether home opens on it (widgets.start, [WidgetsStart]) and its removal.
 *   A house before the name marks the page home opens on.
 * - A tap chooses a widget: an outline, handles on its end and bottom edges, and its toolbar under the
 *   frame, in the room the frame leaves. Dragging a handle resizes the widget, by columns and 8 dp
 *   steps. A handle's touch target is 48 dp on the screen, however small the page is drawn.
 * - A long-press lifts a widget. It is drawn above the pager, under the finger, at the frame's size
 *   ([HeldCard]). Column guides show, a dashed box shows where it lands, and widgets in the way show
 *   where they will move down to. While it is held, a Remove target takes the bottom bar's place;
 *   dropping it there asks first. The pages at the sides are drop targets: over one, it is lit with
 *   "Move to" and its name, and a drop moves the widget there, the screen with it, with Undo in the
 *   snackbar. Held there for a moment ([ArrangeFrame.TURN_MS]), the pager turns to that page, which is
 *   then arranged, the widget still held: page after page either way, but never onto the card that
 *   adds a page. Let go over the frame, it lands on the page in it; over the card that adds a page
 *   too, at the frame page's edge, where the dashed box shows it. Undo puts back every page as it
 *   was when the widget was lifted.
 * - The toolbar of one of Kolahal's own widgets sets its look, one tap each. Either kind is resized
 *   by its handles; its settings page has the preset sizes.
 * - The toolbar of one of Kolahal's own widgets has Settings, which opens its settings page
 *   ([WidgetSettingsScreen]): its options, color, shape and what shows. An app's widget's toolbar
 *   has Widget settings when its setup can run again ([onSettings]).
 * - With more than one page, the toolbar's Move to… moves the widget to another page, in a menu of
 *   the others. The screen goes with it, the widget still chosen.
 * - With nothing chosen, the bottom bar has Add widget, Close gaps and Done, within reach of a thumb.
 *   Done and Back close the screen; Back puts a chosen widget's toolbar away first. After Close gaps,
 *   a drop that moved a widget and a resize, the snackbar offers Undo, which puts the page back as it
 *   was ([ArrangeUndo]).
 * - A screen reader has actions on each widget: move it, resize it, move it to each other page
 *   ("Move to Travel"), the toolbar's Settings or Widget settings, remove it.
 * - An empty page other than page 1 says so, and stays until it is removed. An empty page with a
 *   background shows its background.
 * - Opened by a long-press on a widgets page of home, home's page zooms out into the frame: it starts
 *   where and as large as home shows it, with home's strip, and the pages beside it and the controls
 *   under it come in. Done and Back zoom it back, then home shows that page. Opened from the log (the
 *   `widgets` command, the Widgets quick action, a log line's action), home first turns to the page it
 *   opens on, and it zooms out of that page the same way ([TerminalViewModel.arrangeTurns]). Opened
 *   from elsewhere, or with Android's animations off, the screen comes and goes at once.
 * Entries restored from a backup show an "Add again" row under the page's name.
 */
@Composable
fun WidgetsScreen(
    vm: TerminalViewModel,
    onSettings: (PlacedWidget) -> Unit = {},
    onReAdd: (ProviderEntry, PlacedWidget) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val widgets = remember { WidgetHost.get(context) }
    // Opened by a long-press on a widgets page of home: home's page zooms out into the frame, and Done or
    // Back zooms it back before home shows ([ArrangeFrame.zoom]). Opened from the log, home turns to the page
    // first and it zooms the same way. Opened from elsewhere, or with Android's animations off, the screen
    // comes and goes at once.
    val zoomIn = remember { widgets.takeFromHome() && ValueAnimator.areAnimatorsEnabled() }
    val fromHome = rememberSaveable { zoomIn }
    // How far the frame has come from home's page: 0 is home's page, 1 the frame at rest. [shown]: how far
    // the controls under the frame and the screen around it have come in, and home's strip gone.
    val move = remember { Animatable(if (zoomIn) 0f else 1f) }
    val shown = remember { Animatable(if (zoomIn) 0f else 1f) }
    // The zoom from home has ended; and the zoom back to home has begun, which takes no more taps.
    var zoomed by remember { mutableStateOf(!zoomIn) }
    var leaving by remember { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme
    LaunchedEffect(Unit) {
        if (!zoomIn) return@LaunchedEffect
        launch { shown.animateTo(1f, motion.defaultEffectsSpec()) }
        move.animateTo(1f, motion.defaultSpatialSpec())
        zoomed = true
    }
    val all by widgets.widgets.collectAsStateWithLifecycle()
    val providersVersion by widgets.providersVersion.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val version by vm.config.version.collectAsStateWithLifecycle()
    // With widgets.show off, no page next to the terminal shows the widgets, so this screen says so.
    val pageOff = remember(version) { !vm.config[Keys.WIDGETS_SHOW] }
    // How faint the page's color is over the phone's wallpaper, as on home.
    val wallpaper = remember(version) { vm.config[Keys.WIDGETS_WALLPAPER] }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    // The page being arranged, by its location: at first the page the person came from.
    val pages by widgets.pages.collectAsStateWithLifecycle()
    var arranging by rememberSaveable { mutableStateOf(widgets.addTo) }
    val pageIndex = WidgetPages.indexOf(pages, arranging).coerceAtLeast(0)
    val location = pages[pageIndex].location
    // The page home opens on (widgets.start), by its index; null for the log. It needs the app selector.
    val startIndex = remember(version, pages) { WidgetsStart.index(vm.config[Keys.WIDGETS_START], pages) }
    val canStart = remember(version) { vm.config[Keys.SELECTOR_RAIL] }
    val title = WidgetPages.title(pages, pageIndex)
    // The shader behind this page's cards, if it has one.
    val backdrop = rememberPageBackground(pages[pageIndex])
    // A widget added now goes on this page.
    LaunchedEffect(location) { widgets.addTo = location }
    // A widget just placed, or long-pressed on the widgets page, is chosen as the screen shows, on its page.
    val toChoose by widgets.toChoose.collectAsStateWithLifecycle()
    LaunchedEffect(toChoose) {
        toChoose?.let { key ->
            widgets.widgets.value.firstOrNull { it.key == key }?.let { arranging = it.location }
            selected = key
            widgets.chosen()
        }
    }
    // The page's options are open, from the button with its name.
    var pageOptions by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<PlacedWidget?>(null) }
    // The Shortcuts widget's editor is open: from the toolbar of that widget, or because a tap on its card asked for it.
    var shortcutsEditor by rememberSaveable { mutableStateOf(false) }
    val editorAsked by vm.shortcutsEditorAsked.collectAsStateWithLifecycle()
    LaunchedEffect(editorAsked) {
        if (editorAsked) {
            shortcutsEditor = true
            vm.shortcutsEditorOpened()
        }
    }
    // The picker just placed a further widget of a script and asked for its options: its settings
    // page opens, with the widget chosen here for when Back comes to this screen.
    val optionsAsked by vm.widgetOptionsAsked.collectAsStateWithLifecycle()
    LaunchedEffect(optionsAsked) {
        optionsAsked?.let { ref ->
            vm.widgetOptionsOpened()
            val key = PlacedWidget(null, WidgetSource.script(ref), 0L, 0, 0).key
            selected = key
            vm.openWidgetSettings(key)
        }
    }
    val snackbar = rememberWidgetMessages(widgets)

    val panel = remember(all, location) {
        WidgetPlacement.readingOrder(
            WidgetOrder.inLocation(
                all,
                location
            )
        )
    }
    val pending = remember(all) { WidgetOrder.sorted(all.filter { it.pending }) }
    // A widget removed from the page fades out where it was, also the page's last one.
    val goneWidgets = rememberLeaving(location, panel, all)
    // Each label needs a binder call and a load from the other app, so they load off the main thread
    // ([WidgetHost.label]), again only when widgets are added or removed, not on every resize step.
    // Until then, the labels loaded before, or the provider's last part.
    val placed = remember(all) { all.map { Triple(it.key, it.id, it.provider) } }
    val labels by produceState(placed.associate { (key, id, provider) ->
        key to widgets.loadedLabel(
            id,
            provider
        )
    }, placed, providersVersion) {
        value = withContext(Dispatchers.IO) {
            placed.associate { (key, id, provider) ->
                key to widgets.label(
                    id,
                    provider
                )
            }
        }
    }
    // A widget Kolahal draws itself is named by its script's title. The view model has read the titles
    // from the code, off the main thread, and its answer changes only when a title does: not at
    // every run. They are apart from the labels above, which cost a call to another app each.
    val scripts by vm.widgetScripts.collectAsStateWithLifecycle()
    val titles = remember(placed, scripts) {
        placed.mapNotNull { (key, _, provider) ->
            sourceTitle(
                provider,
                scripts.orEmpty()
            )?.let { key to it }
        }.toMap()
    }

    // The app widgets whose setup can run again, by key. Each needs the widget's details, read off the
    // main thread, again when widgets are added or removed, or apps change.
    val setUpAgain by produceState(emptySet<String>(), placed, providersVersion) {
        value = withContext(Dispatchers.IO) {
            all.filter(widgets::canSetUpAgain).map { it.key }.toSet()
        }
    }

    // Each app widget's profile: paused or locked, and its kind. Android is asked only for a profile
    // the list misses, which may be a private space it hides while it is locked.
    val pausedKinds = remember(profiles, placed) {
        all.filter { it.source == null }.associate { it.key to profiles.pausedKind(it.profileSerial, widgets::isLockedPrivate) }
    }
    val kinds = remember(profiles, placed) {
        all.filter { it.source == null }.associate { it.key to profiles.kindOf(it.profileSerial, widgets::isLockedPrivate) }
    }

    // A locked private space hides its apps: its widget is named by what the page says of it, not by its app.
    fun lockedPrivate(w: PlacedWidget): Boolean =
        w.source == null && pausedKinds[w.key] == ProfileKind.PRIVATE

    // What opens what the widget itself holds, for the toolbar and a screen reader:
    // - one of Kolahal's own widgets: its settings page, with its options (a script's), its list of
    //   commands (Shortcuts), its color, shape and what shows;
    // - an app's widget whose setup can run again: its setup screen. Not while its profile is
    //   paused or its private space locked: then it opens no app.
    fun editOf(w: PlacedWidget): ToolbarEdit? {
        return when {
            w.source != null -> ToolbarEdit("Settings", R.drawable.ic_tune) {
                vm.openWidgetSettings(w.key)
            }

            offersWidgetSettings(
                w,
                profiles.isRunning(w.profileSerial),
                w.key in setUpAgain
            ) -> ToolbarEdit("Widget settings", R.drawable.ic_settings) { onSettings(w) }

            else -> null
        }
    }

    fun labelOf(w: PlacedWidget): String? = when {
        lockedPrivate(w) -> "Private space locked"
        else -> titles[w.key] ?: labels[w.key]
    }

    // The widget held after a long-press, and the one whose handle is held. Neither outlives the screen.
    var dragged by remember { mutableStateOf<Dragged?>(null) }
    var resizing by remember { mutableStateOf<String?>(null) }
    // The widget let go a moment ago, settling onto its place or fading ([HeldCard]): drawn until it has.
    var settling by remember { mutableStateOf<Dragged?>(null) }
    val chosen = panel.firstOrNull { it.key == selected }
    // How far the page being arranged is scrolled, inside the frame. Zooming out of home, where home had it.
    val page = rememberScrollState(if (zoomIn) vm.widgetsScroll[location] ?: 0 else 0)
    val scope = rememberCoroutineScope()

    // Undo after Close gaps, a drop that moved a widget, and a resize ([ArrangeUndo]): in the page's
    // snackbar, for as long as Settings offers it after a reset. Only the last change goes back.
    val undo = remember { ArrangeUndo() }
    // How high the snackbar over the frame's foot is on the screen, in pixels: 0 while none shows.
    // Any snackbar (Undo, a widget's message): the page makes room under its widgets for it, so the
    // lowest widget's bottom handle is never under it.
    var snackHeight by remember { mutableIntStateOf(0) }
    // That room, in the page's own pixels (the frame draws the page smaller). It comes at once, as
    // it is only space under the widgets; it goes with the screen's motion, so the page never jumps.
    val snackRoom = remember { Animatable(0f) }

    // A change that can't be taken back: an Undo still showing would take it back too, so it goes.
    fun noUndo() {
        undo.forget()
        snackbar.currentSnackbarData?.takeIf { it.visuals.actionLabel == "Undo" }?.dismiss()
    }

    // The [change] to the widget [key] (null for Close gaps) is done; [before] is the page before it.
    fun arranged(change: ArrangeUndo.Change, key: String?, before: List<PlacedWidget>) {
        val now = widgets.widgets.value
        val step = undo.record(change, key, before, now)
        if (step == null) {
            if (before != now) noUndo()
            return
        }
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(change.done, actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (r != SnackbarResult.ActionPerformed) undo.expire(step)
            else if (undo.take(step)) {
                widgets.putBack(step.before)
                // A move may have taken the widget to another page: the screen goes back with it.
                step.key?.let { k -> widgets.widgets.value.firstOrNull { it.key == k } }?.let { arranging = it.location }
            }
        }
    }

    // The pages in home's order, from the left (home.pages, [ArrangeFrame.slots]): each a page's index, or
    // the card that adds a page, where that page would appear on home.
    val slots = remember(version, pages) {
        ArrangeFrame.slots(
            HomeOrder.listed(vm.config[Keys.HOME_PAGES]),
            pages,
            BuildConfig.ASSISTANT && vm.config[Keys.ASSISTANT_PAGE],
        )
    }
    val latestSlots by rememberUpdatedState(slots)
    // Home's pages, and whether its strip names the page: for home's strip while its page zooms.
    val homeOrder = remember(version, pages) { HomeOrder.of(vm.config, pages) }
    val showName = remember(version) { vm.config[Keys.WIDGETS_PAGE_NAME] }
    // Each place's key in the pager, from the same pages as [slots]: `pages` is read again whenever it is asked, and
    // a page just removed would leave a place with no page, a second "add".
    val slotKeys = remember(slots) { slots.map { i -> pages.getOrNull(i)?.location ?: "add" } }
    // The page being arranged, by its place in the pager.
    val frameSlot = slots.indexOf(pageIndex).coerceAtLeast(0)

    // The other pages [w] can move to, in home's order, for the toolbar's Move to… and a screen reader.
    // The widget moves, and the screen goes with it to that page, still chosen.
    fun movesOf(w: PlacedWidget): List<PageMove> = slots.mapNotNull { i ->
        val p = pages.getOrNull(i)
        if (p == null || p.location == w.location) null
        else PageMove(WidgetPages.title(pages, i)) {
            widgets.moveToPage(w.key, p.location)
            noUndo()
            arranging = p.location
            selected = w.key
        }
    }

    // The frame and the pages beside it, in home's order ([slots]): one page of the pager each, and the
    // card that adds a page.
    val pager = rememberPagerState(initialPage = frameSlot) { slots.size }
    // The page being arranged changed here (a widget moved to another page, a page added or removed):
    // the pager goes there. After a frame, once the pager has laid out the new places: a page added before
    // the one shown moves that one along, and the pager with it, without a scroll. While a widget is held,
    // the pager turns where the widget is held ([ArrangeFrame.turnSlot]); let go, it comes to the page
    // being arranged, also from the card that adds a page.
    val dragging = dragged != null
    LaunchedEffect(frameSlot, slots, dragging) {
        if (dragging) return@LaunchedEffect
        withFrameNanos { }
        if (pager.currentPage == frameSlot && pager.currentPageOffsetFraction == 0f) return@LaunchedEffect
        if (ValueAnimator.areAnimatorsEnabled()) pager.animateScrollToPage(frameSlot) else pager.scrollToPage(frameSlot)
    }
    // Whether the pager moves because the user turned it: a swipe on it, or a tap on a page beside the frame.
    var turned by remember { mutableStateOf(false) }
    LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) turned = true }
    }
    val latestFrameSlot by rememberUpdatedState(frameSlot)
    // The pager came to rest on another page, after a swipe or a tap on it: that page is arranged, from its
    // top, with nothing chosen. Not the card that adds a page. Only the end of a scroll counts: a page added
    // before the one shown moves it to another place with no scroll, and the screen is on its way elsewhere.
    // Anything else that moved it, such as a request to bring something into view, never changes the page
    // arranged: the pager goes back to the frame. While a widget is held, the pager turns only where it is
    // held, and the page it turns to is arranged at once.
    LaunchedEffect(pager) {
        snapshotFlow { pager.isScrollInProgress }.collect { moving ->
            if (moving || dragged != null) return@collect
            val byUser = turned
            turned = false
            if (!byUser) {
                val back = latestFrameSlot
                if (pager.settledPage == back && pager.currentPageOffsetFraction == 0f) return@collect
                if (ValueAnimator.areAnimatorsEnabled()) pager.animateScrollToPage(back) else pager.scrollToPage(back)
                return@collect
            }
            val i = latestSlots.getOrNull(pager.settledPage) ?: return@collect
            val to = widgets.pages.value.getOrNull(i)?.location ?: return@collect
            if (to == arranging) return@collect
            arranging = to
            selected = null
            page.scrollTo(0)
        }
    }
    // The pager rests on the card that adds a page: there is no page to arrange in the frame's place.
    val onAddCard = slots.getOrNull(pager.settledPage) == ArrangeFrame.ADD && slots.getOrNull(pager.currentPage) == ArrangeFrame.ADD

    // Done and Back. Opened from home by a long-press, and on the way back there, the frame first grows back
    // into home's page, and home shows that page, scrolled as the frame has it. Not while the pager is away
    // from the frame (a swipe, the card that adds a page): then the screen closes at once, as from elsewhere.
    fun close() {
        if (leaving) return
        val atFrame = pager.currentPage == frameSlot && pager.currentPageOffsetFraction == 0f && !pager.isScrollInProgress
        if (!fromHome || !atFrame || onAddCard || !ValueAnimator.areAnimatorsEnabled() || !vm.closesToHome()) {
            vm.closeScreen()
            return
        }
        leaving = true
        vm.homePageShown = HomeOrder.idOf(location)
        vm.widgetsScroll[location] = page.value
        scope.launch {
            val fading = launch { shown.animateTo(0f, motion.defaultEffectsSpec()) }
            move.animateTo(0f, motion.defaultSpatialSpec())
            fading.join()
            vm.closeScreen()
        }
    }
    BackHandler {
        when {
            leaving -> Unit
            selected != null -> selected = null
            else -> close()
        }
    }

    // The page just added from the card that adds one: it fades in where the card was.
    var addedPage by remember { mutableStateOf<String?>(null) }

    fun addPage() {
        widgets.addPage()?.let { added ->
            if (ValueAnimator.areAnimatorsEnabled()) addedPage = added
            arranging = added
            selected = null
            scope.launch { page.scrollTo(0) }
        }
    }

    GuiTheme {
        val surface = MaterialTheme.colorScheme.surface
        // Where the Remove target is in the window while a widget is held.
        var removeAt by remember { mutableStateOf(Rect.Zero) }
        val overRemove by remember { derivedStateOf { dragged?.let { removeAt.contains(it.window) } == true } }
        // Where the frame is in the window: held near its top or bottom, a widget scrolls the page.
        var frameAt by remember { mutableStateOf(Rect.Zero) }
        // The side of the frame a held widget is over ([ArrangeFrame.dropStep]): -1, 1, or 0 over the frame,
        // above or below it, and over Remove.
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val heldStep by remember(rtl) {
            derivedStateOf {
                val d = dragged ?: return@derivedStateOf 0
                if (removeAt.contains(d.window)) return@derivedStateOf 0
                val f = frameAt
                ArrangeFrame.dropStep(d.window.x, d.window.y, f.left, f.top, f.right, f.bottom, rtl)
            }
        }
        // The page beside the frame a held widget is over, by its index: a drop there moves the widget to it.
        // Beside the slot the pager is at or turning to. Not the card that adds a page.
        val dropPage by remember(slots) {
            derivedStateOf {
                if (dragged == null) null else ArrangeFrame.dropPage(pager.targetPage, heldStep, slots)
            }
        }
        // Held over a page beside the frame, not the card that adds a page, the widget turns the pager there
        // after a moment ([ArrangeFrame.TURN_MS]): that page is arranged, and the widget stays held. Only
        // once the pager rests: the next turn waits for this one. Moved off first, nothing turns.
        val turnTo by remember(slots) {
            derivedStateOf {
                if (dragged == null || pager.isScrollInProgress) null
                else ArrangeFrame.turnSlot(pager.currentPage, heldStep, slots)
            }
        }
        val haptics = currentHaptics()
        // A threshold as a held widget comes over a page beside the frame, where a drop moves it, and back under it as it
        // moves off while still held; a step as the pager turns to it, so the turn is felt as well as seen.
        LaunchedEffect(dropPage != null) {
            if (dropPage != null) haptics.play(Haptic.THRESHOLD) else if (dragged != null) haptics.play(Haptic.UNTHRESHOLD)
        }
        LaunchedEffect(turnTo) {
            val to = turnTo ?: return@LaunchedEffect
            delay(ArrangeFrame.TURN_MS)
            haptics.play(Haptic.STEP)
            // In the screen's scope: the turn goes on after this waits again for the next one.
            scope.launch {
                if (dragged == null) return@launch
                latestSlots.getOrNull(to)?.let { widgets.pages.value.getOrNull(it) }?.let { p ->
                    if (p.location != arranging) {
                        arranging = p.location
                        page.scrollTo(0)
                    }
                }
                if (ValueAnimator.areAnimatorsEnabled()) pager.animateScrollToPage(to, animationSpec = motion.defaultSpatialSpec())
                else pager.scrollToPage(to)
            }
        }

        // Let go, a held widget lands: on Remove, Remove asks first; on a page beside the frame, it moves
        // there and the screen goes with it; over the frame, it lands on the page in it where the dashed box
        // is, from whichever page it came ([Dragged.landing]). Over the card that adds a page it lands the same
        // way, at the frame page's edge, where the dashed box shows it.
        // Undo puts back every page as it was when it was lifted.
        fun letGo(d: Dragged) {
            haptics.play(Haptic.DROP)
            val w = widgets.widgets.value.firstOrNull { it.key == d.key }
            val onRemove = removeAt.contains(d.window)
            val to = dropPage?.let { pages.getOrNull(it) }?.location
            val landing = d.landing?.invoke()
            dragged = null
            if (w == null) return
            // The held card settles: onto the place where it lands, or fading where it is let go.
            if (ValueAnimator.areAnimatorsEnabled()) {
                d.settleAt = if (!onRemove && to == null) landing?.at else null
                d.letGo = true
                settling = d
            }
            when {
                onRemove -> confirmRemove = w
                to != null -> {
                    widgets.moveToPage(w.key, to)
                    arranging = to
                    arranged(ArrangeUndo.Change.MOVE, w.key, d.before)
                }
                landing != null -> {
                    if (landing.location == w.location) widgets.moveTo(w.key, landing.column, landing.topDp)
                    else widgets.moveToPageAt(w.key, landing.location, landing.column, landing.topDp)
                    arranged(ArrangeUndo.Change.MOVE, w.key, d.before)
                }
            }
            selected = w.key
        }
        val latestLetGo by rememberUpdatedState { d: Dragged -> letGo(d) }
        // The pages drawn in the pager, by their place: the screen's color is drawn around them, so the
        // window's wallpaper shows through them as it does on home.
        val holes = remember { mutableStateMapOf<Int, LayoutCoordinates>() }
        var screen by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val corner = with(density) { ArrangeFrame.CORNER_DP.dp.toPx() }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .onPlaced { screen = it }
                // A held widget, from its lift ([ArrangedPage]) to its drop: the finger is followed here, above
                // the pager, so the drag goes on while the pages turn under it.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var held: Dragged? = null
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val d = dragged
                                held = d
                                if (d == null) {
                                    if (event.changes.none { it.pressed }) break
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == d.pointer } ?: break
                                change.consume()
                                screen?.takeIf { it.isAttached }?.let { d.window = it.localToWindow(change.position) }
                                if (!change.pressed) {
                                    held = null
                                    latestLetGo(d)
                                    break
                                }
                            }
                        } finally {
                            // Taken away without a drop: the widget stays where it was.
                            if (held != null && dragged === held) dragged = null
                        }
                    }
                }
                .drawBehind {
                    // Read here, so a swipe draws the holes again where the pages are.
                    pager.currentPage + pager.currentPageOffsetFraction
                    // And so does the zoom from home and back: the holes move with the pages, and the color comes in.
                    val zoom = move.value
                    val root = screen?.takeIf { it.isAttached }
                    val around = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(Rect(Offset.Zero, size))
                        if (root != null) holes.forEach { (slot, c) ->
                            if (!c.isAttached) return@forEach
                            val box = root.localBoundingBoxOf(c, clipBounds = false)
                            // Each page's corners as it is drawn now: larger while zoomed, and the frame's square as home's page.
                            val drawn = if (c.size.width > 0) box.width / c.size.width else 1f
                            val round = if (slot == frameSlot) zoom.coerceIn(0f, 1f) else 1f
                            addRoundRect(RoundRect(box, CornerRadius(corner * drawn * round)))
                        }
                    }
                    drawPath(around, surface, alpha = shown.value)
                },
        ) {
            val window = LocalWindowInfo.current.containerSize
            // Clear of the status bar as the window keeps it (none while it is hidden) and of the camera.
            val top = keptStatusBars().union(WindowInsets.displayCutout).getTop(density) + with(density) { ArrangeFrame.TOP_DP.dp.roundToPx() }
            val room = with(density) { ArrangeFrame.ROOM_DP.dp.roundToPx() } + WindowInsets.navigationBars.getBottom(density)
            val side = with(density) { (ArrangeFrame.PEEK_DP + ArrangeFrame.GAP_DP).dp.toPx() }
            val pageWidth = window.width.takeIf { it > 0 } ?: constraints.maxWidth
            val pageHeight = window.height.takeIf { it > 0 } ?: constraints.maxHeight
            val scale = ArrangeFrame.scale(
                constraints.maxWidth.toFloat(),
                constraints.maxHeight.toFloat(),
                pageWidth.toFloat(),
                pageHeight.toFloat(),
                top.toFloat(),
                room.toFloat(),
                side,
            )
            val frame = remember(pageWidth, pageHeight, scale) { FrameSize(pageWidth, pageHeight, scale) }
            val snackRoomTo = ArrangeFrame.pagePx(snackHeight.toFloat(), frame.scale)
            LaunchedEffect(snackRoomTo) {
                if (snackRoomTo >= snackRoom.value || !ValueAnimator.areAnimatorsEnabled()) snackRoom.snapTo(snackRoomTo)
                else snackRoom.animateTo(snackRoomTo, motion.defaultSpatialSpec())
            }
            val insets = rememberPageInsets()
            // The page's foot as home shows it, until home has measured it: under the strip, above the navigation bar.
            val footDp = with(density) { (pageHeight - insets.top - insets.bottom).toDp().value.toInt() } - 2 * 4
            val sidePad = with(density) { ((constraints.maxWidth - frame.width) / 2).coerceAtLeast(0).toDp() }
            // What shows of a page beside the frame.
            val peek = sidePad - ArrangeFrame.GAP_DP.dp
            val frameBottom = top + frame.height
            // The frame's left side in the pager, in pixels: the same in a right-to-left layout.
            val frameLeft = ((constraints.maxWidth - frame.width) / 2).coerceAtLeast(0).toFloat()

            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = sidePad),
                pageSpacing = ArrangeFrame.GAP_DP.dp,
                userScrollEnabled = dragged == null && resizing == null,
                key = { slot -> slotKeys.getOrNull(slot) ?: "slot $slot" },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = with(density) { top.toDp() })
                    .height(with(density) { frame.height.toDp() })
                    // Zooming from home's page into the frame, or back: drawn larger, read while drawing. At rest, as laid out.
                    .graphicsLayer {
                        val z = ArrangeFrame.zoom(move.value, frameLeft, top.toFloat(), frame.scale)
                        scaleX = z.scale
                        scaleY = z.scale
                        translationX = z.x
                        translationY = z.y
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
            ) { slot ->
                // The page in this place, by its index; the card that adds a page has none.
                val i = slots.getOrNull(slot) ?: ArrangeFrame.ADD
                val p = pages.getOrNull(i)
                if (p == null) {
                    // How far the card is in the frame's place, read from the pager's scroll while laying out and drawing:
                    // its words move with a swipe or a held widget's turn of the page.
                    val centered = { 1f - kotlin.math.abs(pager.currentPage + pager.currentPageOffsetFraction - slot) }
                    AddPageCard(centered = centered, peek = peek, onAdd = ::addPage, side = if (slot < frameSlot) -1 else 1)
                    return@HorizontalPager
                }
                DisposableEffect(slot) { onDispose { holes.remove(slot) } }
                val hole = Modifier.onPlaced { if (holes[slot] !== it) holes[slot] = it }
                if (i != pageIndex) {
                    // A held widget is drawn above the pager, not on the page it came from.
                    val heldKey = dragged?.key
                    val peekPanel = remember(all, p.location, heldKey) {
                        WidgetPlacement.readingOrder(WidgetOrder.inLocation(all, p.location).filter { it.key != heldKey })
                    }
                    PagePeek(
                        p,
                        WidgetPages.title(pages, i),
                        peekPanel,
                        vm.widgetFeed,
                        frame,
                        insets,
                        wallpaper,
                        onClick = { turned = true; scope.launch { pager.animateScrollToPage(slot) } },
                        modifier = hole,
                        target = dropPage == i,
                        side = if (slot < frameSlot) -1 else 1,
                        peek = peek,
                    )
                    return@HorizontalPager
                }
                FramedPage(
                    frame,
                    hole
                        // Where the frame is at rest: not a page on its way in while the pager turns.
                        .onGloballyPositioned {
                            if (pager.currentPage == slot && pager.currentPageOffsetFraction == 0f) frameAt = it.boundsInWindow()
                        }
                        .testTag(ARRANGE_FRAME_TAG)
                        // A page just added comes in where the card that added it was.
                        .then(if (p.location == addedPage) Modifier.appearing { addedPage = null } else Modifier),
                    round = { move.value },
                    ground = { PageGround(p, wallpaper, moves = true, shaderTag = FRAME_SHADER_TAG) },
                    under = {
                        // An empty page says so, over its ground and under the cards, at the screen's size.
                        val empty = when {
                            panel.isNotEmpty() || backdrop != null -> null
                            // A later page, or page 1 while other pages hold widgets: it says it is empty.
                            pageIndex > 0 || (pending.isEmpty() && all.any(WidgetPlacement::onPage)) ->
                                "Nothing on $title yet" to "Add a widget, or move one here from another page."
                            pending.isEmpty() -> "No widgets yet" to
                                    if (pageOff) null else "They appear on the widgets page beside the terminal: swipe sideways on the home screen to reach it."
                            else -> null
                        }
                        EmptyPageMessage(empty, held = dragged != null, top = insets.top * frame.scale, shown = { shown.value })
                    },
                ) {
                    // While a widget is held, also on an empty page: it may land there.
                    if (panel.isNotEmpty() || dragged != null || goneWidgets.fading.isNotEmpty()) Column(
                        with(insets) {
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(page)
                                .aroundCards()
                        }
                    ) {
                        ArrangedPage(
                            widgets = widgets,
                            location = location,
                            all = all,
                            panel = panel,
                            // A widget long-pressed on home shows chosen once the zoom has ended.
                            selected = if (zoomed) selected else null,
                            onSelect = { selected = it },
                            dragged = dragged,
                            onDrag = {
                                dragged = it
                                if (it != null) settling = null
                            },
                            resizing = resizing,
                            onResize = { resizing = it },
                            page = page,
                            // Held near the frame's top or bottom, a widget scrolls the page.
                            shown = { frameAt },
                            overRemove = { overRemove },
                            labelOf = { labelOf(it) ?: it.provider },
                            profiles = { pausedKinds[it.key] },
                            feed = vm.widgetFeed,
                            providersVersion = providersVersion,
                            scale = frame.scale,
                            footDp = footDp,
                            guideBelow = pageHeight.toFloat(),
                            onRemove = { confirmRemove = it },
                            editOf = { editOf(it) },
                            movesOf = { movesOf(it) },
                            onArranged = { change, key, before -> arranged(change, key, before) },
                            settling = settling?.takeIf { it.settleAt != null }?.key,
                            leaving = goneWidgets,
                            covered = snackHeight,
                            snackRoom = { snackRoom.value },
                        )
                    }
                    // Home's strip, while home's page zooms into the frame or back: it fades as the frame comes.
                    if (!zoomed || leaving) ZoomStrip(homeOrder, homeOrder.placeOf(pageIndex), pages, showName) { shown.value }
                }
            }

            // Under the frame, in the room it leaves: the page's name, notes and the bottom bar; or the
            // chosen widget's toolbar in their place. The frame never moves for them.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(with(density) { (constraints.maxHeight - frameBottom).coerceAtLeast(0).toDp() })
                    // Zooming from home, they fade in and come up from the screen's foot with the frame's; back, the reverse.
                    .graphicsLayer {
                        alpha = shown.value
                        translationY = (1f - move.value) * size.height
                    },
            ) {
                // The chosen widget's toolbar comes up from the foot like a sheet, over the page's name and the
                // bar, which fade; put away, it goes back down as they come back. Choosing another widget keeps
                // the toolbar in place with that widget's name and rows.
                AnimatedContent(
                    if (chosen != null && dragged == null) chosen else null,
                    Modifier.fillMaxSize(),
                    transitionSpec = {
                        if (targetState != null) {
                            (slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()))
                                .togetherWith(fadeOut(motion.fastEffectsSpec()))
                        } else {
                            fadeIn(motion.defaultEffectsSpec())
                                .togetherWith(slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec()))
                        }
                    },
                    contentKey = { it != null },
                    label = "toolbar",
                ) { shownFor ->
                    if (shownFor != null) {
                        val chosenRef = WidgetSource.scriptRef(shownFor.source)
                        // A built-in widget's kind is fixed; a script's is the one its @widget line names.
                        val chosenKind = WidgetSource.builtinId(shownFor.source)?.let(WidgetSource::builtinKind)
                            ?: chosenRef?.let { scripts?.get(it.script)?.widget?.kind }
                        // A script's card is judged by what it shows, as the card on the page last read it.
                        val chosenSpec = chosenRef?.let { WidgetStates.lastRead(it.key)?.spec }
                        // At the bottom; a toolbar taller than the room scrolls. Another widget chosen, the toolbar
                        // takes its height in the theme's motion (an app's widget has no Look row).
                        Box(Modifier.fillMaxSize()) {
                            Column(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .animateContentSize(motion.defaultSpatialSpec())
                                    .verticalScroll(rememberScrollState())
                            ) {
                                WidgetToolbar(
                                    w = shownFor,
                                    label = labelOf(shownFor) ?: shownFor.provider,
                                    kind = chosenKind,
                                    onLook = { widgets.setLook(shownFor.key, it) },
                                    // The dot on Settings: the card's color.
                                    settingsColor = shownFor.color ?: chosenSpec?.base?.color,
                                    edit = editOf(shownFor),
                                    onRemove = { confirmRemove = shownFor },
                                    onDone = { selected = null },
                                    moveTo = movesOf(shownFor),
                                )
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            if (!onAddCard) FilledTonalButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = { pageOptions = true },
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(top = 8.dp)
                                    .heightIn(min = 48.dp)
                                    .widthIn(max = 280.dp)
                                    .testTag(PAGE_OPTIONS_TAG),
                            ) {
                                // Home opens on this page: a small house before its name.
                                if (startIndex == pageIndex && canStart && !pageOff) {
                                    Icon(painterResource(R.drawable.ic_home), "Home opens here", Modifier.size(ButtonDefaults.IconSize))
                                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                }
                                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                Icon(painterResource(R.drawable.ic_expand_more), "Page options", Modifier.size(ButtonDefaults.IconSize))
                            }
                            Column(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                    .padding(horizontal = 16.dp),
                            ) {
                                if (pageOff) {
                                    Box(Modifier.padding(top = 8.dp)) {
                                        ActionGroup(
                                            listOf(
                                                Action(
                                                    R.drawable.ic_visibility,
                                                    "Turn on the widgets page",
                                                    "Beside the terminal: swipe sideways on the home screen to reach it"
                                                ) {
                                                    vm.config.set(Keys.WIDGETS_SHOW, "on")
                                                },
                                            )
                                        )
                                    }
                                }
                                if (!onAddCard && panel.isEmpty() && backdrop != null) {
                                    // A page with a shader behind its cards and none on it shows the shader alone.
                                    PageHint("No widgets here: the page shows its background. Add widget puts one on it.", top = 8.dp)
                                }
                                if (pending.isNotEmpty()) {
                                    Spacer(Modifier.height(12.dp))
                                    GroupHeader("Restored from backup")
                                    Text(
                                        "Widgets can't be copied between installs — add each one again with one tap.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                                        pending.forEachIndexed { i, w ->
                                            PendingRow(
                                                w,
                                                i,
                                                pending.size,
                                                providersVersion,
                                                kind = kinds[w.key],
                                                onReAdd = onReAdd,
                                                onDismiss = { widgets.remove(w.key) })
                                        }
                                    }
                                }
                                if (!onAddCard && panel.isNotEmpty()) PageHint(
                                    if (pages.size > 1) "Tap a widget to change it; long-press it to move it. Hold it over the page at the side to turn to that page, or drop it there."
                                    else "Tap a widget to change it; long-press it to move it. Terminal: widget ls · widget add",
                                    top = 8.dp,
                                )
                            }
                            if (dragged != null) {
                                // While a widget is held, the Remove target takes the bar's place.
                                RemoveTarget(overRemove) { removeAt = it }
                            } else {
                                // Add widget, Close gaps and Done, within reach of a thumb, drawn as the chosen
                                // widget's actions are ([ArrangeAction]): each its icon over its name.
                                FlexibleBottomAppBar(
                                    horizontalArrangement = BottomAppBarDefaults.FlexibleFixedHorizontalArrangement,
                                    modifier = Modifier.testTag("arrange-bar"),
                                    expandedHeight = arrangeBarHeight(),
                                ) {
                                    if (!onAddCard) ArrangeAction(R.drawable.ic_add, "Add widget") {
                                        vm.openScreen(Screen.WIDGET_PICKER)
                                    }
                                    if (!onAddCard && panel.isNotEmpty()) ArrangeAction(R.drawable.ic_vertical_align_top, "Close gaps") {
                                        val before = widgets.widgets.value
                                        widgets.closeGaps(location)
                                        arranged(ArrangeUndo.Change.CLOSE_GAPS, null, before)
                                    }
                                    ArrangeAction(
                                        R.drawable.ic_check,
                                        "Done",
                                        modifier = Modifier.testTag(ARRANGE_DONE_TAG),
                                        tone = ActionTone.DONE,
                                        onClick = ::close,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // Over the foot of the frame: it never covers the toolbar or the bar. Its height makes room
            // under the page's widgets ([snackHeight]): empty, it is 0 high.
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = with(density) { (constraints.maxHeight - frameBottom).coerceAtLeast(0).toDp() })
                    .onSizeChanged { snackHeight = it.height }
                    .testTag(ARRANGE_SNACKBAR_TAG),
            )
            // The held widget, above the pager and the bars: it stays under the finger while the pages turn.
            // Let go, it settles there too.
            (dragged ?: settling)?.let { d ->
                all.firstOrNull { it.key == d.key }?.let { w ->
                    HeldCard(
                        d,
                        w,
                        labelOf(w) ?: w.provider,
                        pausedKinds[w.key],
                        vm.widgetFeed,
                        screen = { screen },
                        modifier = Modifier.align(AbsoluteAlignment.TopLeft),
                        onSettled = { if (settling === d) settling = null },
                    )
                }
            }
            // On the way back to home, over everything: a touch does nothing.
            if (leaving) Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    },
            )
        }

        confirmRemove?.let { w ->
            ConfirmDialog(
                "Remove ${(if (lockedPrivate(w)) null else labelOf(w)) ?: "widget"}?",
                "The widget is deleted; add it again from the picker any time.",
                "Remove",
                icon = R.drawable.ic_delete,
                onDismiss = { confirmRemove = null },
            ) { confirmRemove = null; selected = null; widgets.remove(w.key); noUndo() }
        }

        if (shortcutsEditor) ShortcutsEditor(vm) { shortcutsEditor = false }

        if (pageOptions) {
            val at = location
            PageOptionsSheet(
                pages,
                pageIndex,
                count = all.count { it.location == at },
                onDismiss = { pageOptions = false },
                onRename = { name -> widgets.renamePage(pageIndex, name) },
                onRemove = {
                    widgets.removePage(at)
                    noUndo()
                    arranging = WidgetLocation.PANEL
                    pageOptions = false
                },
                onBackground = { widgets.setPageShader(pageIndex, it) },
                startsHere = startIndex == pageIndex,
                canStart = canStart,
                onStartHere = { on ->
                    vm.setConfig(Keys.WIDGETS_START, if (on) WidgetsStart.of(pages[pageIndex]) else WidgetsStart.OFF)
                },
            )
        }
    }
}

/**
 * Home's strip ([WidgetsStrip]) over the page at [place] of home's [order], drawn as home draws it, in the
 * page laid out at home's size, while home's page zooms into the frame of Arrange widgets or back. It
 * fades out as far as [shown] says, read while drawing. A screen reader doesn't hear it: the screen says
 * the page's name under the frame.
 */
@Composable
private fun ZoomStrip(order: HomeOrder, place: Int, pages: List<WidgetPage>, showName: Boolean, shown: () -> Float) {
    if (place < 0) return
    // Home's pager, still on the page: the strip reads only where it is.
    val pager = remember(order, place) { PagerState(currentPage = place) { order.count } }
    Box(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
        // Where home has it, inside the insets at the sides, wherever the frame is.
        val left = sideInsets().getLeft(LocalDensity.current, LocalLayoutDirection.current).toFloat()
        WidgetsStrip(pager, order, pages, showName = showName, fade = shown, onAdd = {}, onArrange = {}, windowX = left)
    }
}

/**
 * An empty page's message, [empty]: a line and the one under it, drawn in the frame at the screen's size,
 * across the middle. While a widget is [held] it goes up to the page's top, [top] pixels down the frame,
 * under the strip's room, where neither the finger nor the held widget covers it; the page's cards
 * still do. It moves there and back with the theme's spatial motion, and comes and goes with a fade;
 * with Android's animations off, at once. [shown] fades it with the zoom, read while drawing.
 */
@Composable
private fun BoxScope.EmptyPageMessage(empty: Pair<String, String?>?, held: Boolean, top: Float, shown: () -> Float) {
    val motion = MaterialTheme.motionScheme
    val animate = ValueAnimator.areAnimatorsEnabled()
    // How far up it is: 0 across the middle, 1 at the top. A page the pager turns to mid-drag starts at the top.
    val up = remember { Animatable(if (held) 1f else 0f) }
    LaunchedEffect(held) {
        val to = if (held) 1f else 0f
        if (animate) up.animateTo(to, motion.defaultSpatialSpec()) else up.snapTo(to)
    }
    // It fades in as it first shows, and the last message stays while it fades out.
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = empty != null
    val last = lastShown(empty)
    AnimatedVisibility(
        visible,
        Modifier.matchParentSize(),
        enter = if (animate) fadeIn(motion.defaultEffectsSpec()) else EnterTransition.None,
        exit = if (animate) fadeOut(motion.defaultEffectsSpec()) else ExitTransition.None,
    ) {
        val (line, hint) = last ?: return@AnimatedVisibility
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                // Across the middle, or as far up as [up] says: placed in the frame, moved while drawing.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val middle = (constraints.maxHeight - placeable.height) / 2f
                        val high = top.coerceAtMost(middle)
                        placeable.placeWithLayer((constraints.maxWidth - placeable.width) / 2, 0) {
                            translationY = middle + (high - middle) * up.value
                            alpha = shown()
                        }
                    }
                }
                .padding(16.dp),
        ) {
            Text(
                line,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            hint?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/** Fades in from nothing as it first shows, in the theme's effects motion; then [onShown]. */
@Composable
private fun Modifier.appearing(onShown: () -> Unit): Modifier {
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val shown = remember { Animatable(0f) }
    val done by rememberUpdatedState(onShown)
    LaunchedEffect(Unit) {
        shown.animateTo(1f, spec)
        done()
    }
    return graphicsLayer { alpha = shown.value }
}

/** The tag of the button with the page's name, under the frame, which opens the page's options. */
internal const val PAGE_OPTIONS_TAG = "page-options"

/** The tag of Done in the bottom bar, which closes Arrange widgets. */
internal const val ARRANGE_DONE_TAG = "arrange-done"

/** The tag of the snackbar's place over the foot of the frame, which offers Undo. */
internal const val ARRANGE_SNACKBAR_TAG = "arrange-snackbar"

/**
 * Where a held widget can be dropped to remove it, in place of the bottom bar and as tall as it:
 * "Remove" in a dashed outline, filled while the widget is over it ([over]). [onPlaced] gets the
 * area that counts, in the window: the bar's whole width and height, down to the screen's edge.
 * The page keeps its room above the bar, so a widget at the foot of the page is never under it.
 */
@Composable
private fun RemoveTarget(over: Boolean, onPlaced: (Rect) -> Unit) {
    val error = MaterialTheme.colorScheme.error
    FlexibleBottomAppBar(
        horizontalArrangement = BottomAppBarDefaults.FlexibleFixedHorizontalArrangement,
        modifier = Modifier
            .testTag("remove-target")
            .onGloballyPositioned { onPlaced(it.boundsInWindow()) },
        expandedHeight = arrangeBarHeight(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .height(44.dp)
                .background(
                    if (over) error.copy(alpha = 0.16f) else Color.Transparent,
                    CircleShape
                )
                .dashedBorder(error, 2.dp, 22.dp)
                .padding(horizontal = 20.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Icon(painterResource(R.drawable.ic_delete), null, tint = error)
            Text(
                "Remove",
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = error
            )
        }
    }
}

/**
 * A widget restored from a backup, to add again in one tap. Its package and name show only where
 * [kind], its profile's kind ([kindOf]), allows it ([namesApp]); else [pendingTitle] says what holds it.
 */
@Composable
private fun PendingRow(
    w: PlacedWidget,
    index: Int,
    count: Int,
    providersVersion: Int,
    kind: ProfileKind?,
    onReAdd: (ProviderEntry, PlacedWidget) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val widgets = remember { WidgetHost.get(context) }
    val entry by produceState<ProviderEntry?>(null, w.provider, w.profileSerial, providersVersion) {
        value = withContext(Dispatchers.IO) { widgets.findProvider(w.provider, w.profileSerial) }
    }
    val found = entry
    val names = namesApp(kind)
    // Loading a label reads the other app's resources: off the main thread, once per provider.
    val label by produceState(w.provider.substringAfterLast('.'), found) {
        found?.let { f ->
            value =
                withContext(Dispatchers.IO) { f.info.loadLabel(context.packageManager).toString() }
        }
    }
    SegmentedListItem(
        colors = segColors(),
        shapes = segShapes(index, count),
        leadingContent = {
            Icon(
                painterResource(R.drawable.ic_widgets),
                null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        overlineContent = if (!names) null else {
            {
                Text(
                    w.packageName,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        supportingContent = {
            Text(
                if (found == null) "App not installed" else WidgetLayout.sizeLine(
                    w.span,
                    w.heightDp
                )
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { found?.let { onReAdd(it, w) } },
                    enabled = found != null
                ) { Text("Add again") }
                // The button's own room before its icon, which it doesn't take here.
                Spacer(Modifier.width(8.dp))
                RowEndIconButton(R.drawable.ic_delete, "Forget", onClick = onDismiss)
            }
        },
    ) { Text(pendingTitle(label, kind), maxLines = 2, overflow = TextOverflow.Ellipsis) }
}
