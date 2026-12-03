/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.ui.feeds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FlexibleBottomAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkManager
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.feeds.FeedInfo
import com.mtwabpin.kolahal.feeds.FeedItem
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.produceIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A feed the Feeds window is asked to show alone. A new one each time, so asking twice picks it again. */
internal class FeedPick(val feed: Long)

/** How many items are read at a time: more as the list nears its end. */
private const val PAGE = 100

/** The rows left below the last one shown when the next [PAGE] is read. */
private const val LOAD_AHEAD = 20

/** How long the refresh indicator waits for a fetch, at most: a fetch waiting for a network waits on. */
private const val REFRESH_WAIT_MS = 30_000L

/** The height of the row of feed chips: a chip's touch target. */
private val CHIPS_HEIGHT = 48.dp

/** The height of the bar of buttons under the chips. With [CHIPS_HEIGHT], 100 dp over the navigation bar. */
private val BUTTONS_HEIGHT = 52.dp

/** What was read for [pick] (null: every feed that is on): its [items], newest first. */
private class Loaded(val pick: Long?, val items: List<FeedItem>)

/**
 * Feeds (`gui feeds`), in its window of its own ([FeedReaderActivity]): the items of every feed that
 * is on, newest first, in the rows of a feed's page ([ItemRow]), each line led by its feed's icon and
 * name. Back closes the window ([onClose]).
 * - The newest unread item with a picture leads, as a larger card ([leadOf]), from what is shown.
 * - A tap on an item opens it and marks it read; a swipe either way marks it read or unread.
 * - Pull down refreshes what is shown: every feed, or the picked one.
 * - At the bottom, within reach of a thumb: the feed chips ("All · 12", then each feed that is on),
 *   one picked at a time, and Refresh, Mark all read (with Undo) and Settings ([onSettings]: the
 *   Feeds tab in home), docked in a [FlexibleBottomAppBar] with the chips above its buttons.
 * - [asked]: a feed to show alone, its chip picked (a feed's row on the Feeds tab). A feed turned off
 *   or removed since isn't shown: All is.
 * - Items are read [PAGE] at a time, and more as the list nears its end, so a long list of feeds
 *   isn't read at once.
 *
 * Reads and writes go to [FeedRepository] on [Dispatchers.IO]; the lists query again whenever
 * [FeedRepository.version] changes, so items fetched while the window is open show up.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FeedReaderScreen(asked: FeedPick?, onClose: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { FeedRepository.get(context) }
    val version by repo.version.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val feeds by produceIo<List<FeedInfo>?>(null, version, what = "Reading the feeds") { repo.all() }
    val on = feeds?.filter { it.enabled }
    val byId = remember(feeds) { feeds.orEmpty().associateBy { it.id } }
    // The picked feed's id; null: All.
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(asked) {
        if (asked != null) {
            picked = asked.feed
            listState.scrollToItem(0)
        }
    }
    val feed = picked?.let { id -> on?.firstOrNull { it.id == id } }
    // Until the feeds are read, the picked one is taken as it is.
    val pick = if (on == null) picked else feed?.id

    var limit by rememberSaveable(pick) { mutableIntStateOf(PAGE) }
    val loaded by produceIo<Loaded?>(null, pick, limit, version, what = "Reading the feeds' items") {
        Loaded(pick, repo.items(feedId = pick, limit = limit, enabledOnly = pick == null))
    }
    // While another pick is read, a feed's own items are already in what All read.
    val items = loaded?.let { l ->
        when {
            l.pick == pick -> l.items
            pick != null -> l.items.filter { it.feedId == pick }
            else -> null
        }
    }
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - LOAD_AHEAD
        }
    }
    val more = loaded?.let { it.pick == pick && it.items.size >= limit } == true
    LaunchedEffect(nearEnd, more) { if (nearEnd && more) limit += PAGE }

    // The items' ages ("12 min") move on while the page is open.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }

    /** Runs [block] off the main thread; its failure shows in a snackbar. */
    fun io(label: String, block: suspend () -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { block() } }.onFailure {
                snackbar.showSnackbar("$label failed: ${it.message ?: it.javaClass.simpleName}")
            }
        }
    }

    var refreshing by remember { mutableStateOf(false) }

    /** Fetches what is shown now, and shows the indicator until the fetch is over. */
    fun refresh() {
        if (refreshing) return
        refreshing = true
        val what = pick
        scope.launch {
            val id = withContext(Dispatchers.IO) { runCatching { FeedScheduler.fetchNow(context, what) } }
                .onFailure { snackbar.showSnackbar("Refresh failed: ${it.message ?: it.javaClass.simpleName}") }
                .getOrNull()
            if (id != null) withTimeoutOrNull(REFRESH_WAIT_MS) {
                WorkManager.getInstance(context).getWorkInfoByIdFlow(id).first { it == null || it.state.isFinished }
            }
            refreshing = false
        }
    }

    /**
     * Marks what is shown read at once, every feed's or the picked one's, and says how many, with
     * Undo, which marks those same items unread again.
     */
    fun markShownRead() {
        val ids = if (pick != null) listOf(pick) else on.orEmpty().map { it.id }
        scope.launch {
            val marked = withContext(Dispatchers.IO) { runCatching { repo.markFeedsRead(ids) } }.getOrElse {
                snackbar.showSnackbar("Mark all read failed: ${it.message ?: it.javaClass.simpleName}")
                return@launch
            }
            snackbar.currentSnackbarData?.dismiss()
            if (marked.isEmpty()) {
                snackbar.showSnackbar("No unread items"); return@launch
            }
            val r = snackbar.showSnackbar("Marked ${marked.size} read", actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) withContext(Dispatchers.IO) { runCatching { repo.markUnread(marked) } }
        }
    }

    val allUnread = on.orEmpty().sumOf { it.unread }
    val pullState = rememberPullToRefreshState()
    CommandScreen(
        title = { Text("Feeds") },
        onBack = onClose,
        large = false,
        snackbar = snackbar,
        bottomBar = {
            FeedControls(
                feeds = on.orEmpty(),
                pick = pick,
                allUnread = allUnread,
                canRefresh = !on.isNullOrEmpty() && !refreshing,
                canMarkRead = (feed?.unread ?: allUnread) > 0,
                onPick = {
                    picked = it
                    scope.launch { listState.scrollToItem(0) }
                },
                onRefresh = { refresh() },
                onMarkAllRead = { markShownRead() },
                onSettings = onSettings,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { refresh() },
            state = pullState,
            enabled = !on.isNullOrEmpty(),
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    // The last row scrolls clear of the controls.
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("feed-items"),
            ) {
                when {
                    feeds == null -> Unit // the first read; the list appears within a frame or two
                    feeds.isNullOrEmpty() -> item(key = "no-feeds") {
                        NoFeeds("No feeds yet", "Add a feed", onSettings)
                    }

                    on.isNullOrEmpty() -> item(key = "all-off") {
                        NoFeeds("Your feeds are all turned off", "Manage feeds", onSettings)
                    }

                    items == null -> Unit
                    items.isEmpty() -> item(key = "empty") {
                        EmptyNote(
                            when {
                                feed == null -> "No items yet. Pull down to refresh."
                                feed.lastFetch == null -> "Not fetched yet. Pull down to refresh."
                                else -> "No items in this feed."
                            }
                        )
                    }

                    else -> {
                        val lead = leadOf(items)
                        val rows = if (lead == null) items else listOf(lead) + items.filter { it.id != lead.id }
                        itemsIndexed(rows, key = { _, it -> it.id }) { i, item ->
                            ItemRow(
                                item,
                                i,
                                rows.size,
                                now,
                                large = item.id == lead?.id,
                                feed = byId[item.feedId],
                                onClick = {
                                    if (openItem(context, scope, item, snackbar) && !item.read) {
                                        io("Mark read") { repo.markRead(item.id) }
                                    }
                                },
                                onToggleRead = {
                                    io("Mark read") { if (item.read) repo.markUnread(item.id) else repo.markRead(item.id) }
                                },
                            )
                        }
                        item(key = "hint") {
                            PageHint("Tap an item to open it · swipe it to mark it read or unread")
                        }
                    }
                }
            }
        }
    }
}

/** What the page says with no feed to show ([text]), and a button ([action]) to the Feeds tab. */
@Composable
private fun NoFeeds(text: String, action: String, onSettings: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyNote(text, bottom = 16.dp)
        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onSettings) { Text(action) }
    }
}

/**
 * The controls at the bottom, docked: a row of chips that scrolls sideways, All with [allUnread]
 * and each of [feeds] with its icon and name, [pick] picked; under it, Refresh, Mark all read and
 * Settings, as icons with their labels on a long-press. [CHIPS_HEIGHT] and [BUTTONS_HEIGHT] high
 * together, over the navigation bar.
 */
@Composable
private fun FeedControls(
    feeds: List<FeedInfo>,
    pick: Long?,
    allUnread: Int,
    canRefresh: Boolean,
    canMarkRead: Boolean,
    onPick: (Long?) -> Unit,
    onRefresh: () -> Unit,
    onMarkAllRead: () -> Unit,
    onSettings: () -> Unit,
) {
    val container = BottomAppBarDefaults.containerColor
    val chips = rememberLazyListState()
    // A feed picked from elsewhere (its row on the Feeds tab) has its chip brought into view.
    LaunchedEffect(pick, feeds.size) {
        val i = feeds.indexOfFirst { it.id == pick }
        if (i >= 0) chips.animateScrollToItem(i + 1)
    }
    Column {
        Surface(color = container) {
            LazyRow(
                state = chips,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CHIPS_HEIGHT)
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                    .testTag("feed-chips"),
            ) {
                item(key = "all") {
                    FilterChip(
                        selected = pick == null,
                        onClick = { onPick(null) },
                        label = { Text(if (allUnread > 0) "All · $allUnread" else "All") },
                        shapes = FilterChipDefaults.shapes(),
                        colors = FilterChipDefaults.filterChipColors(),
                    )
                }
                items(feeds, key = { it.id }) { f ->
                    FilterChip(
                        selected = pick == f.id,
                        onClick = { onPick(f.id) },
                        label = { Text(f.displayTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        shapes = FilterChipDefaults.shapes(),
                        colors = FilterChipDefaults.filterChipColors(),
                        leadingIcon = { FeedIcon(f.icon, f.displayTitle(), FilterChipDefaults.IconSize) },
                    )
                }
            }
        }
        FlexibleBottomAppBar(
            containerColor = container,
            horizontalArrangement = BottomAppBarDefaults.FlexibleFixedHorizontalArrangement,
            expandedHeight = BUTTONS_HEIGHT,
        ) {
            LabeledIconButton(R.drawable.ic_refresh, "Refresh", onClick = onRefresh, enabled = canRefresh)
            LabeledIconButton(R.drawable.ic_done_all, "Mark all read", onClick = onMarkAllRead, enabled = canMarkRead)
            LabeledIconButton(R.drawable.ic_settings, "Settings", onClick = onSettings)
        }
    }
}
