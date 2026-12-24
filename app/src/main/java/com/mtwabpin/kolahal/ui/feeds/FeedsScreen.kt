// LAST_UPDATED: [2026-12-24 Thu 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.feeds.FeedInfo
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.feeds.FeedTags
import com.mtwabpin.kolahal.feeds.FeedUrl
import com.mtwabpin.kolahal.feeds.FeedWords
import com.mtwabpin.kolahal.feeds.exportOpml
import com.mtwabpin.kolahal.script.Files
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.TabTitle
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.onHandle
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.rememberReveal
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.DragEdgeScroll
import com.mtwabpin.kolahal.ui.keepPlace
import com.mtwabpin.kolahal.ui.launchPicker
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.FeatureTabs
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.IntervalSelector
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.SwitchRow
import com.mtwabpin.kolahal.ui.TagsRow
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.relative
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.settings.FEEDS_CATEGORY
import com.mtwabpin.kolahal.ui.settings.applies
import com.mtwabpin.kolahal.ui.settings.categorySettings
import com.mtwabpin.kolahal.ui.settings.undoMessage
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlin.math.abs
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Refresh interval presets for a feed, in minutes. */
private val FEED_INTERVALS = listOf(
    15 to "15 minutes",
    30 to "30 minutes",
    60 to "1 hour",
    180 to "3 hours",
    360 to "6 hours",
    720 to "12 hours",
    1440 to "24 hours"
)

/**
 * The start of a feed's row where a drag moves the feed: the list's and the row's padding and the
 * handle (16 + 16 + 24 dp), with a little room, not the feed's icon after it.
 */
private val HANDLE_WIDTH = 64.dp

/** What the test tags of the tags on a feed's sheet start with ([TagsRow]). */
internal const val FEED_TAGS_ID = "feed-sheet"

/** The index in the list of the first feed's row: after the Subscriptions heading. */
private const val FIRST_FEED_ROW = 1

/** [feeds] in [order] (ids), when there is one; a feed it doesn't have (just added) comes last. */
private fun arranged(feeds: List<FeedInfo>?, order: List<Long>?): List<FeedInfo>? {
    if (feeds == null || order == null) return feeds
    val at = order.withIndex().associate { (i, id) -> id to i }
    return feeds.sortedBy { at[it.id] ?: Int.MAX_VALUE }
}

/**
 * The feed manager (Material 3 Expressive), the Feeds tab: subscriptions and settings. Reading is the
 * Feeds window's ([FeedReaderScreen]), which "Open feeds" opens ([openFeeds]). It shows:
 * - each subscription with its schedule and a switch that turns it on or off; a tap on one opens its
 *   settings in a bottom sheet, whose Show items opens the Feeds window on that feed; a handle at its
 *   start moves it in the order every list of feeds follows ([FeedRepository.move]);
 * - OPML import and export, and the feeds settings. With Lab's Feeds page they are there, behind a gear in the title row.
 * A feed's sheet has its tags ([TagsRow]), by which the Feeds window can show several feeds together.
 * Mark all read, on a feed's sheet, says what it marked, with Undo.
 *
 * Reads and writes go to [FeedRepository] on [Dispatchers.IO]. Lists query again whenever
 * [FeedRepository.version] changes. The fetch worker runs in this process, so new items show up live.
 *
 * [openFeeds] opens the Feeds window ([FeedReaderScreen]), on one feed's items or on all of them
 * (null); a test passes its own.
 */
@Composable
fun FeedsScreen(
    vm: TerminalViewModel,
    openFeeds: ((feed: Long?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val repo = remember { FeedRepository.get(context) }
    // Subscribing, removing and scheduling go through FeedSubscriptions, as the `feed` command's do.
    val subscriptions = remember { com.mtwabpin.kolahal.feeds.FeedSubscriptions(context) }
    val repoVersion by repo.version.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val feeds by produceIo(
        null,
        repoVersion,
        what = "Reading the feeds"
    ) { repo.all() }
    // The feeds settings, shown under the subscriptions. They are read here, not inside the list's content.
    val configVersion = vm.config.version.collectAsStateWithLifecycle()
    val applicable by remember {
        derivedStateOf {
            configVersion.value; Keys.ALL.filterTo(HashSet()) {
            applies(
                it,
                vm.config
            )
        }
        }
    }
    val showFeeds = openFeeds ?: { feed -> GuiWindows.open(context, GuiWindow.FEEDS, feed = feed) }
    var sheetFeedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingFeedId by rememberSaveable { mutableStateOf<Long?>(null) }

    PageBack { vm.closeScreen() }

    /** Runs [block] off the main thread and shows its result, or its failure, in a snackbar. */
    fun io(label: String, block: suspend () -> String?) {
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching { block() }.getOrElse { "$label failed: ${it.message ?: it.javaClass.simpleName}" }
            }
            msg?.let { snackbar.showSnackbar(it) }
        }
    }

    /**
     * Marks [feed]'s unread items read and says so, "Marked <feed> read", with Undo, which marks
     * those same items unread again, also any of them opened since.
     */
    fun markFeedRead(feed: FeedInfo) {
        scope.launch {
            val ids =
                withContext(Dispatchers.IO) { runCatching { repo.markFeedRead(feed.id) } }.getOrElse {
                    snackbar.showSnackbar("Mark all read failed: ${it.message ?: it.javaClass.simpleName}")
                    return@launch
                }
            snackbar.currentSnackbarData?.dismiss()
            if (ids.isEmpty()) {
                snackbar.showSnackbar("No unread items"); return@launch
            }
            val r = snackbar.showSnackbar(
                "Marked ${feed.displayTitle()} read",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long
            )
            if (r == SnackbarResult.ActionPerformed) withContext(Dispatchers.IO) {
                runCatching {
                    repo.markUnread(
                        ids
                    )
                }
            }
        }
    }

    val importOpml =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) io("Import") {
                val added = subscriptions.importOpml(Files.readText(context, uri))
                if (added == 0) "No new feeds in that file" else "Imported $added new feed${if (added == 1) "" else "s"} — fetching…"
            }
        }
    val exportOpml =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
            if (uri != null) io("Export") {
                Files.writeText(context, uri, repo.exportOpml())
                val n = repo.feeds().size
                "Exported $n feed${if (n == 1) "" else "s"}"
            }
        }

    GuiTheme {
        FeedListPage(
            vm = vm,
            configVersion = configVersion,
            applicable = applicable,
            feeds = feeds,
            snackbar = snackbar,
            onBack = vm::closeScreen,
            onAdd = { adding = true },
            onRefreshAll = { io("Refresh") { FeedScheduler.fetchNow(context); "Refreshing all feeds…" } },
            onImport = { launchPicker(context) { importOpml.launch(arrayOf("*/*")) } },
            onExport = { launchPicker(context) { exportOpml.launch("kolahal-feeds.opml") } },
            onOpenFeeds = { showFeeds(null) },
            onFeed = { sheetFeedId = it.id },
            onEnabled = { f, on -> io("Update") { subscriptions.setEnabled(f.id, on); null } },
            // One write at a time, in the order asked: quick moves one after another land in that order.
            onMove = { id, to -> repo.later { repo.move(id, to) } },
        )

        val sheetFeed = sheetFeedId?.let { id -> feeds?.firstOrNull { it.id == id } }
        if (sheetFeed != null) {
            FeedSheet(
                feed = sheetFeed,
                // The tags of every feed, most used first; those this one has already aren't offered.
                known = remember(feeds) { FeedTags.byUse(feeds.orEmpty()) },
                onDismiss = { sheetFeedId = null },
                onRefresh = {
                    io("Refresh") {
                        FeedScheduler.fetchNow(
                            context,
                            sheetFeed.id
                        ); "Fetching ${sheetFeed.displayTitle()}…"
                    }
                },
                onNotify = { on ->
                    if (on) vm.requestNotificationPermission()
                    io("Notifications") { repo.setNotify(sheetFeed.id, on); null }
                },
                onHistory = { on -> io("Update") { repo.setHistory(sheetFeed.id, on); null } },
                // Only what a tap changed, so two quick taps both count.
                onTags = { tags ->
                    // On the repository's own scope: a tag typed is added also as the window closes.
                    repo.later { repo.changeTags(sheetFeed.id, add = tags - sheetFeed.tags.toSet(), remove = sheetFeed.tags - tags.toSet()) }
                },
                onEnabled = { on ->
                    io("Update") { subscriptions.setEnabled(sheetFeed.id, on); null }
                },
                onInterval = { minutes ->
                    io("Update") {
                        subscriptions.setInterval(
                            sheetFeed.id,
                            minutes
                        ); null
                    }
                },
                onMarkAllRead = { markFeedRead(sheetFeed) },
                onShowItems = { sheetFeedId = null; showFeeds(sheetFeed.id) },
                onEditAddress = { editingFeedId = sheetFeed.id },
                onRemove = {
                    sheetFeedId = null
                    io("Remove") { subscriptions.remove(sheetFeed.id); "Removed ${sheetFeed.displayTitle()}" }
                },
            )
        }

        if (adding) FeedAddressDialog(
            title = "Add feed",
            confirm = "Subscribe",
            initial = "",
            askInterval = true,
            onDismiss = { adding = false },
            onSubmit = { url, minutes ->
                // The address as stored (normalized), so a known feed typed another way is found too.
                val (feed, isNew) = subscriptions.subscribe(url, minutes)
                if (!isNew) throw IllegalArgumentException("Already subscribed to ${feed.url}")
                "Subscribed to ${feed.shortName} — fetching…"
            },
        ) { message ->
            adding = false
            scope.launch { snackbar.showSnackbar(message) }
        }

        val editing = editingFeedId?.let { id -> feeds?.firstOrNull { it.id == id } }
        if (editing != null) FeedAddressDialog(
            title = "Edit address",
            confirm = "Save",
            initial = editing.url,
            onDismiss = { editingFeedId = null },
            onSubmit = { url, _ ->
                val feed = subscriptions.moveTo(editing.id, url)
                "${editing.displayTitle()} is at ${hostOf(feed.url)} now — fetching…"
            },
        ) { message ->
            editingFeedId = null
            scope.launch { snackbar.showSnackbar(message) }
        }
    }
}

// ---- feed list ----------------------------------------------------------------------------------

@Composable
private fun FeedListPage(
    vm: TerminalViewModel,
    configVersion: State<Int>,
    applicable: Set<ConfigKey<*>>,
    feeds: List<FeedInfo>?,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onRefreshAll: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onOpenFeeds: () -> Unit,
    onFeed: (FeedInfo) -> Unit,
    onEnabled: (FeedInfo, Boolean) -> Unit,
    /** Moves feed `id` to index `to` among the feeds ([FeedRepository.move]); done when the write is. */
    onMove: (id: Long, to: Int) -> Deferred<Unit>,
) {
    val scope = rememberCoroutineScope()
    // Lab's Feeds page has the settings: the gear, last in the title row as on the other tabs, opens it.
    val gear = Lab.has(Lab.Feature.FEEDS_PAGE)
    // "Reset …" with Undo, after a feed setting is reset to its default.
    val undo = undoMessage(scope, snackbar)

    // The drag works as in Page order ([com.mtwabpin.kolahal.ui.settings.HomePagesScreen]), with the
    // handle at the start of a row, as the switch is at its end. The gesture reads these through
    // states: it lives as long as the list, not one composition.
    val latestFeeds by rememberUpdatedState(feeds)
    val move by rememberUpdatedState(onMove)
    // The order on the screen, by id, from a drag or a screen reader's move until the feeds are read
    // again in it; null: the feeds' own order.
    var order by remember { mutableStateOf<List<Long>?>(null) }
    // Moves still being written.
    var writing by remember { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    // The feed being dragged, and its offset from the position where the list lays it out.
    var dragging by remember { mutableStateOf<Long?>(null) }
    val offset = remember { mutableFloatStateOf(0f) }
    val haptics = currentHaptics()

    fun shownIds(): List<Long> = arranged(latestFeeds, order).orEmpty().map { it.id }

    // The feeds read again after a move are in its order: the screen follows them again.
    LaunchedEffect(feeds) { if (dragging == null && writing == 0) order = null }

    /** Writes the move of feed [id] to [to] that the screen shows already. */
    fun save(id: Long, to: Int) {
        writing++
        val write = move(id, to)
        scope.launch {
            val failed = runCatching { write.await() }.exceptionOrNull()
            writing--
            if (failed != null) {
                order = null
                snackbar.showSnackbar("Move failed: ${failed.message ?: failed.javaClass.simpleName}")
            } else if (writing == 0 && latestFeeds?.map { it.id } == order) order = null
        }
    }

    /** A screen reader's Move up or Move down: feed [from] to [to], shown and saved at once. */
    fun moveNow(from: Int, to: Int) {
        val ids = shownIds()
        if (from !in ids.indices || to !in ids.indices || from == to) return
        val id = ids[from]
        order = ids.toMutableList().apply { add(to, removeAt(from)) }
        save(id, to)
    }

    /**
     * Moves the dragged feed past the row under its middle, once it is past that row's middle. Until
     * the list lays out the last move, its rows are still in their old places, so this waits for that.
     */
    fun follow() {
        val key = dragging ?: return
        val ids = shownIds()
        val items = list.layoutInfo.visibleItemsInfo
        val item = items.firstOrNull { it.key == key } ?: return
        val from = ids.indexOf(key)
        if (from < 0 || item.index != FIRST_FEED_ROW + from) return
        val middle = item.offset + offset.floatValue + item.size / 2f
        val under = items.firstOrNull {
            it.key != key && it.key is Long && middle >= it.offset && middle < it.offset + it.size
        } ?: return
        val half = under.offset + under.size / 2f
        if (if (under.index < item.index) middle > half else middle < half) return
        val to = ids.indexOf(under.key as Long)
        if (to < 0) return
        list.keepPlace(item.index, under.index)
        order = ids.toMutableList().apply { add(to, removeAt(from)) }
        offset.floatValue += item.offset - under.offset
        haptics.play(Haptic.STEP)
    }

    // While a feed is held near the top or bottom of the list, the list scrolls.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    DragEdgeScroll(list, { dragging }, offset) { follow() }

    val rows = arranged(feeds, order)
    val reveal = rememberReveal(feeds != null && rows != null)
    val sides = pageSides()
    GuiListPage(
        title = { if (gear) TabTitle("Feeds") else Text("Feeds") },
        subtitle = null,
        onBack = onBack,
        snackbar = snackbar,
        state = list,
        // A drag up or down that starts on a handle (the start of a feed's row: the left, or the right
        // in a right-to-left language) moves the feed; it drops where it is let go. A swipe sideways
        // from there still changes the tab, and a tap still opens the feed's sheet: the feed lifts only
        // once the finger has gone a touch slop, more up or down than sideways. Anywhere else, the list
        // scrolls and the switch works. Tracked on the list, as in Page order: the list stays while the
        // row moves.
        // The rows fade in once read, the first time the page opens.
        listModifier = Modifier.graphicsLayer { alpha = reveal.value }.pointerInput(rtl, sides) {
            awaitEachGesture {
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                if (!onHandle(down.position.x, sides, reach = HANDLE_WIDTH, rtl = rtl, atStart = true)) return@awaitEachGesture
                val info = list.layoutInfo
                val y = down.position.y + info.viewportStartOffset
                val item = info.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
                    ?: return@awaitEachGesture
                val key = item.key as? Long ?: return@awaitEachGesture
                val ids = shownIds()
                val start = ids.indexOf(key)
                if (start < 0) return@awaitEachGesture
                // Until the finger has gone a touch slop nothing is taken: a tap, or a swipe sideways
                // for the tabs ([com.mtwabpin.kolahal.ui.tabSwipes]), goes on as it would.
                val slop = viewConfiguration.touchSlop
                var lifting: PointerInputChange? = null
                while (lifting == null) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (!change.pressed || change.isConsumed) return@awaitEachGesture
                    val so = change.position - down.position
                    if (abs(so.y) > slop && abs(so.y) > abs(so.x)) lifting = change
                    else if (abs(so.x) > slop) return@awaitEachGesture
                }
                val first = lifting ?: return@awaitEachGesture
                // Taken before the list sees it, so the list doesn't scroll.
                first.consume()
                order = ids
                dragging = key
                offset.floatValue = first.position.y - down.position.y
                haptics.play(Haptic.LIFT)
                var last = first.position.y
                try {
                    follow()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            haptics.play(Haptic.DROP)
                            break
                        }
                        offset.floatValue += change.position.y - last
                        last = change.position.y
                        change.consume()
                        follow()
                    }
                } finally {
                    dragging = null
                    offset.floatValue = 0f
                    // The drop saves the feed's place.
                    val to = shownIds().indexOf(key)
                    if (to >= 0 && to != start) save(key, to)
                    else if (writing == 0) order = null
                }
            }
        },
        // Refresh all in the title row; Import and Export OPML, used rarely, in its menu.
        actions = {
            LabeledIconButton(
                R.drawable.ic_refresh,
                "Refresh all",
                onClick = onRefreshAll,
                enabled = !feeds.isNullOrEmpty()
            )
            var menu by remember { mutableStateOf(false) }
            Box {
                LabeledIconButton(R.drawable.ic_more_vert, "More options", onClick = { menu = true })
                MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            text = { Text("Import OPML") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_upload), null) },
                            shape = MenuDefaults.itemShape(0, 2).shape,
                            onClick = {
                                menu = false
                                onImport()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Export OPML") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_download), null) },
                            shape = MenuDefaults.itemShape(1, 2).shape,
                            enabled = !feeds.isNullOrEmpty(),
                            onClick = {
                                menu = false
                                onExport()
                            },
                        )
                    }
                }
            }
            if (gear) LabeledIconButton(R.drawable.ic_settings, "Feed settings", onClick = { vm.openSettingsCategory(FEEDS_CATEGORY) })
        },
        floatingActionButton = {
            SmallExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(painterResource(R.drawable.ic_add), "Add feed") },
                text = { Text("Add feed") },
            )
        },
        tabs = { FeatureTabs(vm, Screen.FEEDS) },
        onTabSwipe = { next -> vm.swipeTab(Screen.FEEDS, next) },
    ) {
        // First load: nothing until the feeds are read, a frame or two. Settings shown alone first would
        // be the list's first row, and the list keeps its first row in place as rows come in above it,
        // so the page would open scrolled past the subscriptions.
        if (feeds == null || rows == null) return@GuiListPage
        when {
            rows.isEmpty() -> {
                animatedItem(key = "empty") {
                    EmptyPage(EmptyPicture.FEEDS, "No feeds yet", "Add a site, or import an OPML file")
                }
                animatedItem(key = "import") {
                    ActionGroup(
                        listOf(
                            Action(
                                R.drawable.ic_add,
                                "Add a feed",
                                "Paste a site or feed address (RSS or Atom)",
                                onClick = onAdd
                            ),
                            Action(
                                R.drawable.ic_upload,
                                "Import OPML",
                                "Subscriptions exported from another feed reader",
                                onClick = onImport
                            ),
                        )
                    )
                }
            }

            else -> {
                // The list's first row: the feeds' rows follow it ([FIRST_FEED_ROW]).
                item(key = "h:subs") {
                    // The reading is in the Feeds window; its link sits at the end of the heading.
                    Row(verticalAlignment = Alignment.Bottom) {
                        Box(Modifier.weight(1f)) { GroupHeader("Subscriptions") }
                        TextButton(
                            shapes = ButtonDefaults.shapes(),
                            onClick = onOpenFeeds,
                            modifier = Modifier.padding(bottom = 2.dp),
                        ) { Text("Open feeds") }
                    }
                }
                itemsIndexed(rows, key = { _, f -> f.id }) { i, f ->
                    val held = dragging == f.id
                    val actions = buildList {
                        if (i > 0) add(CustomAccessibilityAction("Move up") { moveNow(i, i - 1); true })
                        if (i < rows.lastIndex) add(CustomAccessibilityAction("Move down") { moveNow(i, i + 1); true })
                    }
                    FeedRow(
                        f,
                        i,
                        rows.size,
                        onClick = { onFeed(f) },
                        onEnabled = { onEnabled(f, it) },
                        modifier = Modifier
                            .then(
                                if (held) Modifier
                                    .zIndex(1f)
                                    .graphicsLayer { translationY = offset.floatValue }
                                    .shadow(6.dp, MaterialTheme.shapes.large) else Modifier.animateItem()
                            )
                            .testTag("feed-${f.id}")
                            .semantics { customActions = actions },
                    )
                }
                animatedItem(key = "hint") {
                    PageHint("Tap a feed for its settings. Drag it by its handle to change the order. Terminal: feed add <url> · feed read · feed fetch")
                }
            }
        }
        // The feed settings are here, next to the feeds. Settings search finds them too.
        if (!gear) {
            animatedItem(key = "h:settings") { GroupHeader("Settings") }
            categorySettings(vm, FEEDS_CATEGORY, configVersion, applicable, undo)
        }
    }
}

/**
 * A subscription: a handle that moves it ([FeedListPage]), its icon and name, how often it is
 * fetched ("every 1 h · notifications on"), and a switch that turns it on or off. A tap on the row
 * opens its settings. A feed whose last fetch failed says so in the error color; its sheet says why.
 */
@Composable
private fun FeedRow(
    f: FeedInfo,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val failed = f.lastStatus?.startsWith("error") == true
    val schedule = buildList {
        add("every ${CommandParsing.formatInterval(f.intervalMin)}")
        if (f.notify) add("notifications on")
        if (!f.history) add("log only")
    }.joinToString(" · ")
    SegmentedListItem(
        onClick = onClick,
        shapes = segShapes(index, count),
        colors = segColors(),
        modifier = modifier,
        // The handle first, always shown; the list takes a drag that starts on it ([HANDLE_WIDTH]).
        leadingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_drag_handle),
                    contentDescription = "Drag ${f.displayTitle()}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("drag-feed-${f.id}"),
                )
                FeedIcon(f.icon, f.displayTitle(), 32.dp, f.enabled)
            }
        },
        supportingContent = {
            Text(
                buildAnnotatedString {
                    append(schedule)
                    if (failed) withStyle(SpanStyle(color = MaterialTheme.colorScheme.error)) { append(" · last fetch failed") }
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Switch(
                checked = f.enabled,
                onCheckedChange = onEnabled,
                modifier = Modifier.semantics { contentDescription = f.displayTitle() },
            )
        },
    ) {
        Text(f.displayTitle(), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// ---- per-feed sheet -----------------------------------------------------------------------------

@Composable
private fun FeedSheet(
    feed: FeedInfo,
    known: List<String>,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onNotify: (Boolean) -> Unit,
    onHistory: (Boolean) -> Unit,
    onTags: (List<String>) -> Unit,
    onEnabled: (Boolean) -> Unit,
    onInterval: (Int) -> Unit,
    onMarkAllRead: () -> Unit,
    onShowItems: () -> Unit,
    onEditAddress: () -> Unit,
    onRemove: () -> Unit,
) {
    var confirmRemove by remember(feed.id) { mutableStateOf(false) }
    // Show items and Remove slide the sheet down first.
    val closer = rememberSheetCloser(onDismiss)
    GuiSheet(onDismiss, scroll = true, closer = closer) {
        SheetTitle(feed.displayTitle(), maxLines = 2)
        Text(
            feed.url,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            listOfNotNull(
                "${feed.unread} unread of ${feed.total}",
                feed.lastFetch?.let { "fetched ${relative(it)}" } ?: "never fetched",
                feed.lastStatus,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = if (feed.lastStatus?.startsWith("error") == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
        )

        Spacer(Modifier.height(16.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(shapes = ButtonDefaults.shapes(), onClick = onRefresh) {
                IconLabel(R.drawable.ic_refresh, "Refresh now")
            }
            FilledTonalButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onMarkAllRead,
                enabled = feed.unread > 0
            ) {
                IconLabel(R.drawable.ic_done_all, "Mark all read")
            }
            // Its items, in the Feeds window with its chip picked.
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { closer.close(onShowItems) }) {
                IconLabel(R.drawable.ic_rss, "Show items")
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "Tags",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(bottom = 8.dp)
                .semantics { heading() },
        )
        TagsRow(feed.tags, known, id = FEED_TAGS_ID, fieldOpen = true, onChange = onTags)

        Spacer(Modifier.height(8.dp))
        SwitchRow(
            "Notifications",
            "Post a notification for new items",
            feed.notify,
            onChange = onNotify
        )
        // Off: new items go to the log only. The items it has stay as they are.
        SwitchRow(
            "Add to Unread",
            "Off: new items show only in the log",
            feed.history,
            onChange = onHistory
        )
        SwitchRow("Enabled", "Fetch this feed on its schedule", feed.enabled, onChange = onEnabled)

        Spacer(Modifier.height(12.dp))
        IntervalSelector("Refresh every", feed.intervalMin, onInterval, FEED_INTERVALS)

        // Actions that change the subscription itself are grouped at the end:
        // - Edit address, to fix a typo or follow a feed that moved, without removing and adding it again.
        // - Remove feed.
        Spacer(Modifier.height(16.dp))
        Row {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onEditAddress) {
                IconLabel(R.drawable.ic_edit, "Edit address")
            }
            ErrorTextButton(onClick = { confirmRemove = true }) {
                IconLabel(R.drawable.ic_delete, "Remove feed")
            }
        }
    }

    if (confirmRemove) {
        ConfirmDialog(
            "Remove ${feed.displayTitle()}?",
            FeedWords.removeNote(feed.total, feed.saved),
            "Remove",
            icon = R.drawable.ic_delete,
            onDismiss = { confirmRemove = false },
        ) { confirmRemove = false; closer.close(onRemove) }
    }
}

// ---- address dialog -----------------------------------------------------------------------------

/**
 * A dialog for a feed's address, to add a feed or to change its address ([initial] is filled in).
 * With [askInterval], how often to refresh the feed is chosen under the address, starting at
 * [FeedScheduler.DEFAULT_INTERVAL_MIN].
 * [onSubmit] runs off the main thread with the normalized address and the minutes chosen, and returns
 * the message to show.
 * If it throws, the error shows under the field.
 */
@Composable
private fun FeedAddressDialog(
    title: String,
    confirm: String,
    initial: String,
    askInterval: Boolean = false,
    onDismiss: () -> Unit,
    onSubmit: (url: String, minutes: Int) -> String,
    onDone: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf(initial) }
    var minutes by rememberSaveable { mutableIntStateOf(FeedScheduler.DEFAULT_INTERVAL_MIN) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val normalized = remember(url) { FeedUrl.normalize(url) }
    val invalid = url.isNotBlank() && normalized == null

    fun submit() {
        if (normalized == null || busy) return
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { onSubmit(normalized, minutes) } }
            busy = false
            result.onSuccess(onDone).onFailure { error = it.message ?: "Couldn't use that address" }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_rss), null) },
        title = { DialogBars(); Text(title) },
        text = {
            Column {
                TextField(
                    shape = TextFieldDefaults.roundedShape,
                    colors = fieldColors(),
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text("Feed URL") },
                    placeholder = { Text("example.com/feed.xml") },
                    singleLine = true,
                    isError = invalid || error != null,
                    supportingText = {
                        Text(
                            error
                                ?: if (invalid) "Enter an http(s) address" else "RSS or Atom; https:// is added if missing"
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.noAutofill().fillMaxWidth(),
                )
                if (askInterval) {
                    Spacer(Modifier.height(8.dp))
                    IntervalSelector(
                        "Refresh every",
                        minutes,
                        { minutes = it },
                        FEED_INTERVALS,
                        container = Color.Transparent,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = normalized != null && !busy,
                onClick = ::submit
            ) { Text(confirm) }
        },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onDismiss
            ) { Text("Cancel") }
        },
    )
}
