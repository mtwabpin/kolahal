// LAST_UPDATED: [2026-12-21 Mon 13:42]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.ProfileWords
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.ActionMenu
import com.mtwabpin.kolahal.ui.ActionSheet
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The A–Z strip's width, as the app selector's. */
private val STRIP_W = 36.dp

/** The letter beside the thumb while it slides on the strip. */
private val BUBBLE = 40.dp

/** An app's icon in a row of the list, and in the grid. */
private val ROW_ICON = 40.dp
private val CELL_ICON = 48.dp

/**
 * The Apps page (`apps.page`), a page of home in the GUI style: every app that can open, A–Z, in the
 * app selector's order, hidden apps and a locked private space's left out ([AppsPageMath]).
 * - From the top: `#` and A, down to Z, then the work profile's apps and the private space's under headings of their
 *   own. It opens with its first letter (`#` or A) at the top. Above it is room ([AppsItem.Room]): the page can be
 *   pulled down until its first rows are about the middle of the screen, in thumb reach, and stays where the finger
 *   leaves it.
 * - `apps.layout` lays them out: a row for each under its letter, a grid under each letter, or one grid.
 * - The A–Z strip at the edge (`selector.side`'s), in the lower part of the page, A at its top, glides the page to a
 *   letter: its heading comes to about the middle of the screen, its apps under it toward the field ([LetterStrip]).
 * - Search apps, at the bottom, keeps the apps whose names match as one types, in a list of their own that runs
 *   bottom-up: the best right above the field. Enter opens it. The keyboard comes up only for a tap on the field.
 *   Clearing it shows the page again; leaving the page empties it and takes the page back to its top.
 * - The page's ground is the log's: the phone's wallpaper shows through it as much as `log.wallpaper` says. Rows,
 *   headings and grid places draw nothing under them, as the log's lines; only the search field has its pill.
 * - A tap opens an app; a long-press opens the menu an app has everywhere ([TerminalViewModel.appActions]).
 * [shown] is whether home has settled on this page.
 */
@Composable
internal fun AppsPage(vm: TerminalViewModel, shown: Boolean) {
    val version by vm.config.version.collectAsStateWithLifecycle()
    val layout = remember(version) { AppsLayout.of(vm.config[Keys.APPS_LAYOUT]) }
    val left = remember(version) { vm.config[Keys.SELECTOR_SIDE] == "left" }
    // As faint as the log's page draws its color over the wallpaper.
    val wallpaper = remember(version) { vm.config[Keys.LOG_WALLPAPER] }
    // The apps the selector lists: without a locked private space's (AppRepository.apps), and without hidden ones.
    val all by vm.apps.collectAsStateWithLifecycle()
    val apps = remember(all) { all.filter { !it.hidden } }
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(apps, query) {
        AppsPageMath.search(apps, query, { it.lower }, { it.words }, { it.profile.kind })
    }
    val plan = remember(apps, layout) { AppsPageMath.plan(apps, { it.label }, { it.key }, { it.profile.kind }, layout) }
    val results = remember(found, layout) { found?.let { AppsPageMath.found(it, { app -> app.key }, layout) } }
    // The page, from the top; it opens past its room, with its first letter (`#` or A) at the top.
    val list = rememberLazyListState(initialFirstVisibleItemIndex = 1)
    // The search's matches, bottom-up: item 0, the best, at the bottom.
    val resultList = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // What is typed shows its best match at the bottom, above the field.
    LaunchedEffect(query) { resultList.scrollToItem(0) }
    // The apps come after the page is first drawn: then it goes past its room, once.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(plan.items.isEmpty()) {
        if (!opened && plan.items.isNotEmpty()) {
            list.scrollToItem(plan.start)
            opened = true
        }
    }
    // The glide to the letter under the thumb. A newer letter stops the one under way, so a fast slide never queues.
    var glide by remember { mutableStateOf<Job?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    // The keyboard up on the log stays there for the prompt: coming here, it goes down until the field is tapped.
    // Leaving, the field lets go of the focus and empties, and the page goes back to its top.
    LaunchedEffect(shown) {
        if (shown) {
            if (!focused) keyboard?.hide()
        } else {
            if (focused) focusManager.clearFocus()
            query = ""
            if (plan.items.isNotEmpty()) list.scrollToItem(plan.start)
        }
    }

    fun launch(app: AppEntry) {
        vm.launchApp(app)
        if (focused) focusManager.clearFocus()
        keyboard?.hide()
        query = ""
    }

    // An app's menu, as on a widgets page: its shortcuts come from the system, built off the main thread.
    var menu by remember { mutableStateOf<ActionMenu?>(null) }
    val menuScope = rememberCoroutineScope()
    fun openMenu(app: AppEntry) {
        menuScope.launch {
            val actions = withContext(Dispatchers.IO) { vm.appActions(app) }
            withContext(Dispatchers.Main.immediate) { menu = ActionMenu(app.label, actions, null) }
        }
    }
    // A Home press closes the menu, and one still being made doesn't open.
    LaunchedEffect(Unit) {
        vm.sheetCloses.drop(1).collect {
            menuScope.coroutineContext.cancelChildren()
            menu = null
        }
    }

    GuiTheme {
        // No color of its own: the ground is the log's, over the wallpaper (Modifier.page).
        Surface(
            Modifier
                .fillMaxSize()
                .page(wallpaper = wallpaper)
                .testTag("apps-page"),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()
            ) {
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    // Room on the strip's side, so no name runs under it.
                    val padding = PaddingValues.Absolute(
                        left = if (left) STRIP_W else 12.dp,
                        right = if (left) 12.dp else STRIP_W,
                        top = 8.dp,
                        bottom = 8.dp,
                    )
                    val room = maxHeight / 2
                    val shownPlan = results ?: plan
                    LazyColumn(
                        state = if (results != null) resultList else list,
                        // The matches run bottom-up, the best by the field; the page runs from the top.
                        reverseLayout = results != null,
                        contentPadding = padding,
                        // A few matches sit at the bottom, above the field, not at the top.
                        verticalArrangement = Arrangement.spacedBy(
                            ListItemDefaults.SegmentedGap,
                            if (results != null) Alignment.Bottom else Alignment.Top,
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(if (results != null) "apps-results" else "apps-list"),
                    ) {
                        items(shownPlan.items, key = { it.key }, contentType = { it::class }) { item ->
                            when (item) {
                                AppsItem.Room -> Spacer(Modifier.height(room).testTag("apps-room"))
                                is AppsItem.Heading -> AppsHeading(item)
                                is AppsItem.Row -> AppRow(item.app, item.index, item.count, { launch(item.app) }, { openMenu(item.app) })
                                is AppsItem.Cells -> AppCells(item.apps, ::launch, ::openMenu)
                            }
                        }
                    }
                    if (found?.isEmpty() == true) Box(Modifier.align(Alignment.BottomStart)) { NoMatchNote("No apps match") }
                    // Only while nothing is typed: a search's matches have no letters.
                    if (found == null && plan.letters.size > 1) LetterStrip(
                        plan.letters.map { it.first },
                        left,
                        onLetter = { i ->
                            glide?.cancel()
                            glide = scope.launch { list.glideToMiddle(plan.letters[i].second) }
                        },
                    )
                }
                SearchField(
                    query,
                    { query = it },
                    "Search apps",
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .onFocusChanged { focused = it.isFocused }
                        .testTag("apps-search"),
                    clear = "Clear",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { found?.firstOrNull()?.let(::launch) }),
                )
            }
        }
        menu?.let {
            SheetShown(vm)
            ActionSheet(it, onDismiss = { menu = null })
        }
    }
}

/** A heading of the page: a letter in the theme's primary color, or a profile's name in that profile's color. */
@Composable
private fun AppsHeading(item: AppsItem.Heading) {
    val profile = item.profile
    Text(
        if (profile != null) ProfileWords.title(profile) else item.letter.toString(),
        style = MaterialTheme.typography.titleSmall,
        color = if (profile != null) Term.profileColor(profile) else MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 16.dp, bottom = 6.dp)
            .semantics { heading() }
            .testTag(if (profile != null) "apps-heading-${profile.label}" else "apps-heading-letter ${item.letter}"),
    )
}

/**
 * One app's row: its icon and name. A paused work profile's apps are faded, as in the app selector. It draws no
 * container of its own: the page's ground shows through, as behind the log's lines. Its shape is kept for the ripple of
 * a press.
 */
@Composable
private fun AppRow(app: AppEntry, index: Int, count: Int, onClick: () -> Unit, onLongClick: () -> Unit) {
    SegmentedListItem(
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = "Show the menu",
        shapes = segShapes(index, count),
        colors = ListItemDefaults.segmentedColors(containerColor = Color.Transparent),
        leadingContent = { AppIcon(app, ROW_ICON) },
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (app.profile.quiet) 0.45f else 1f }
            .testTag("apps-app ${app.key}"),
    ) { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** A row of the grid: [AppsPageMath.COLUMNS] places of the same width, the last row's empty ones left empty. */
@Composable
private fun AppCells(apps: List<AppEntry>, onClick: (AppEntry) -> Unit, onLongClick: (AppEntry) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        for (app in apps) AppCell(app, Modifier.weight(1f), { onClick(app) }, { onLongClick(app) })
        repeat(AppsPageMath.COLUMNS - apps.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** One app in the grid: its icon, its name under it. */
@Composable
private fun AppCell(app: AppEntry, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Show the menu")
            .graphicsLayer { alpha = if (app.profile.quiet) 0.45f else 1f }
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .testTag("apps-app ${app.key}"),
    ) {
        AppIcon(app, CELL_ICON)
        Spacer(Modifier.height(6.dp))
        Text(
            app.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Glides the page so the item at [index] (a letter's heading) comes to about the middle of the list, its apps under
 * it toward the search field: with the app selector's spring ([GLIDE]) when it is in view; else Compose's own animated
 * scroll takes it to the top first, which jumps close on the way, and the spring brings it down to the middle. The
 * room above the first heading lets A and B come to the middle too; the last letters stop where the page ends. A
 * scroll started later (the next letter) stops this one: the page follows the newest.
 */
private suspend fun LazyListState.glideToMiddle(index: Int) {
    val middle = layoutInfo.viewportSize.height / 2
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (item != null) {
        animateScrollBy((item.offset - middle).toFloat(), GLIDE)
    } else {
        animateScrollToItem(index)
        animateScrollBy(-middle.toFloat(), GLIDE)
    }
}

/** The share of the page's height the A–Z strip takes, from the bottom up: the part the thumb reaches. */
private const val STRIP_SHARE = 0.55f

/** The A–Z strip is never shorter than this, while there is room for it. */
private val STRIP_MIN = 200.dp

/**
 * The A–Z strip at the page's edge, on the side `selector.side` puts the app selector, in thumb reach: in the lower
 * part of the page ([STRIP_SHARE]), from just above the search field up. It runs as the page does, from the top: the
 * first of the [letters] (`#` or A) at its top, Z at its bottom, each with the same stretch, as
 * `selector.browse letters` has them ([SelectorMath.letterMiddles]). Sliding on it glides the page to the letter
 * ([onLetter], the letter's index), with a tick at each letter and the letter big in a bubble beside the thumb.
 * It takes every touch it gets, so home never turns the page under it. Simpler than the app selector's strip, which
 * also opens and moves its own list: only its maths and its spring are shared.
 */
@Composable
private fun LetterStrip(letters: List<Char>, left: Boolean, onLetter: (Int) -> Unit) {
    val haptics = currentHaptics()
    val pick by rememberUpdatedState(onLetter)
    var active by remember { mutableIntStateOf(-1) }
    // Where the thumb is on the strip, from its top.
    var touchY by remember { mutableFloatStateOf(0f) }
    val count = letters.size
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp)
    val letterPx = with(density) { 13.sp.toPx() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pageH = constraints.maxHeight.toFloat()
        val stripH = maxOf(pageH * STRIP_SHARE, with(density) { STRIP_MIN.toPx() }).coerceAtMost(pageH)
        val stripTop = pageH - stripH
        // Each letter at its stretch's middle, the first at the top; on a short strip (the keyboard up), letters that
        // don't fit are left out.
        val ys = remember(count, stripH, letterPx) {
            val wanted = SelectorMath.letterMiddles(count).map { it * stripH }.toFloatArray()
            SelectorMath.labelPositions(wanted, letterPx, letterPx / 2, stripH - letterPx / 2)
        }
        Box(
            Modifier
                .align(if (left) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight)
                .width(STRIP_W)
                .height(with(density) { stripH.toDp() })
                // With gesture navigation Android keeps the back swipe on most of the edge; it gives the strip what it can.
                .systemGestureExclusion()
                .testTag("apps-strip")
                .semantics { contentDescription = "A to Z: slide to a letter" }
                .pointerInput(count) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var current = -1
                        fun at(y: Float) {
                            touchY = y
                            val pos = SelectorMath.alongLetters(y / size.height, count)
                            val next = SelectorMath.letterAt(pos, current, count)
                            if (next != current && next >= 0) {
                                current = next
                                active = next
                                haptics.play(Haptic.STEP)
                                pick(next)
                            }
                        }
                        at(down.position.y)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            at(change.position.y)
                        }
                        active = -1
                    }
                },
        ) {
            letters.forEachIndexed { i, letter ->
                val y = ys[i]
                if (y.isNaN()) return@forEachIndexed
                Text(
                    letter.toString(),
                    style = style,
                    color = if (i == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(0, (y - letterPx / 2).roundToInt()) }
                        // The strip is one stop for a screen reader, with its own description; a letter alone does nothing.
                        .semantics { hideFromAccessibility() }
                        .testTag("apps-strip-letter $letter"),
                )
            }
        }
        if (active in letters.indices) {
            val bubblePx = with(density) { BUBBLE.toPx() }
            val gapPx = with(density) { (STRIP_W + 8.dp).toPx() }
            val widthPx = constraints.maxWidth.toFloat()
            // Placed from the absolute left, as the strip is: in a right-to-left language it stays beside the strip.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset {
                        val x = if (left) gapPx else widthPx - gapPx - bubblePx
                        val y = (stripTop + touchY - bubblePx / 2).coerceIn(0f, (pageH - bubblePx).coerceAtLeast(0f))
                        IntOffset(x.roundToInt(), y.roundToInt())
                    }
                    .size(BUBBLE)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .testTag("apps-letter-bubble"),
            ) {
                Text(
                    letters[active].toString(),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}
