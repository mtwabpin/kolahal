// LAST_UPDATED: [2026-12-24 Thu 16:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkManager
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.feeds.FeedInfo
import com.mtwabpin.kolahal.feeds.FeedItem
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.feeds.FeedTags
import com.mtwabpin.kolahal.feeds.feedSearchWords
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.ListReach
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.SearchTopBar
import com.mtwabpin.kolahal.ui.inViewAtOpen
import com.mtwabpin.kolahal.ui.noMatchText
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.shrinkToFit
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A feed the Feeds window is asked to show alone. A new one each time, so asking twice picks it again. */
internal class FeedPick(val feed: Long)

/** What the feed picker has picked: one [feed], by its id, or the feeds with one [tag]; neither for every feed that is on. */
private data class Picked(val feed: Long? = null, val tag: String? = null)

/** How many items are read at a time: more as the list nears its end. */
private const val PAGE = 100

/** The rows left below the last one shown when the next [PAGE] is read. */
private const val LOAD_AHEAD = 20

/** How long the refresh indicator waits for a fetch, at most: a fetch waiting for a network waits on. */
private const val REFRESH_WAIT_MS = 30_000L

/** The height of the row at the bottom: its buttons and the room around them. */
private val BAR_HEIGHT = 56.dp

/** The room above the list's first item at rest. */
private val LIST_TOP = 8.dp

/** Which items the page shows, by the connected buttons at the bottom; [label] is a button's word. */
internal enum class Show(val label: String) { UNREAD("Unread"), ALL("All"), SAVED("Saved") }

/** What the feed picker says with no feed picked: every feed that is on. */
internal const val ALL_FEEDS = "All feeds"

/** The test tag of the row at the bottom: the feed picker and Unread, All and Saved. */
internal const val FEED_BAR_TAG = "feed-bar"

/** The test tag of Unread, All and Saved in the row at the bottom, before the choice's name (UNREAD and so on). */
internal const val FEED_SHOW_TAG = "feed-show "

/** The test tag of the feed picker, the button that opens the menu of feeds. */
internal const val FEED_PICKER_TAG = "feed-picker"

/** The test tag of each line in the feed picker's menu. */
internal const val FEED_MENU_ITEM_TAG = "feed-menu-item"

/**
 * What was read for [pick], [show] and the search's [words]: its [items], newest first, and with
 * [words], how many items match in all ([matches]), past those read.
 */
private class Loaded(val pick: Picked, val show: Show, val words: List<String>, val items: List<FeedItem>, val matches: Int?)

/** How long the search waits after a key before it searches: a word typed quickly is searched once. */
private const val SEARCH_WAIT_MS = 150L

/**
 * Feeds (`gui feeds`), in its window of its own ([FeedReaderActivity]): the items of every feed that
 * is on, newest first, in the rows of a feed's page ([ItemRow]), each line led by its feed's name.
 * Back closes the window ([onClose]).
 * - The newest unread item with a picture leads, as a larger card ([leadOf]), from what is shown. It
 *   stays the lead, read or not, until the pick or the filter changes or the window closes, or it
 *   leaves the list (read elsewhere, with Unread); items a fetch brings come in under it.
 * - A tap on an item opens it and marks it read. A long press previews it in a sheet ([FeedItemSheet]),
 *   with Open, Share, Mark read and Save at its foot; a swipe there shows the next item of the list or
 *   the one before, and reads more items near the list's end, as scrolling does. Closed, the sheet
 *   leaves the row of the item it showed last on the screen. A swipe to the right on a row marks it
 *   read or unread, one to the left saves it for later or no longer.
 * - A drag down at the top of the list brings the list down until its first item is at the middle,
 *   within a thumb's reach, and it stays there ([ListReach]). A drag down from there, or one that
 *   goes on past the middle, refreshes what is shown: every feed, or what is picked. Opening the
 *   page, a feed asked for and a change in the bottom row put the first item back at the top.
 * - At the bottom, within reach of a thumb, one row ([FeedBar]): the feed picker ("All feeds", or the
 *   feed picked), whose menu lists All feeds and each feed that is on with its unread count, and
 *   beside it Unread (on at each open), All and Saved as connected buttons. The two are independent:
 *   a feed and All shows that feed's read and unread items. With tags on the feeds ([FeedTags]), the
 *   menu lists them between the two, each with the unread items of its feeds: one picked, the page is
 *   of the feeds that are on and have it, in Unread, All, Saved, Search, Refresh and Mark all read
 *   alike. Saved shows the items saved for later,
 *   with All feeds also those of feeds turned off or removed ([FeedRepository.remove]). After a
 *   tap on Unread, All or Saved, the list on the page stays until the other is read, then the rows
 *   that differ fade out and in; rows that come, go or move (a fetch, a filter) do so with motion.
 * - With Unread, an item read on the page (opened, swiped, Mark all read) stays where it is until the
 *   pick or the filter changes or the window closes, so nothing moves under the thumb. The
 *   list ends with "All caught up" and how many read items it hides.
 * - In the title row, after the title: Search, Refresh, Mark all read (with Undo) and Settings
 *   ([onSettings]: the Feeds tab in home), as the Settings tabs have their actions.
 * - Search puts a field in the title row's place ([SearchTopBar]), focused, with the keyboard up;
 *   the row's actions are hidden. The list shows the items whose title or summary has every word
 *   typed, in any order, ignoring case, within what the bottom row picks, which still works. It
 *   searches as the typing pauses ([SEARCH_WAIT_MS]). A line over the results says how many items
 *   match and where ([matchCount]: "3 items match in BBC News, All"); the words are marked in the
 *   titles. Back, the bar's or the phone's, closes the search and empties it before it closes the
 *   window. The query isn't kept from one open to the next.
 * - [asked]: a feed to show alone, picked in the feed picker (a feed's row on the Feeds tab); Unread,
 *   All or Saved stays as it is. A feed turned off or removed since isn't shown: All feeds is. So it
 *   is for a tag no feed that is on has any more.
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
    // The list comes down at its top for one hand. Kept while the window lives, not when Android
    // makes the window again: then the list comes back up.
    val density = LocalDensity.current
    val reach = remember(listState, density) { ListReach(listState, density, LIST_TOP) }

    // With the feeds removed while they had saved items: they name those items under Saved.
    val listed by produceIo<List<FeedInfo>?>(null, version, what = "Reading the feeds") { repo.all(withRemoved = true) }
    val feeds = listed?.filter { !it.removed }
    val on = feeds?.filter { it.enabled }
    val byId = remember(listed) { listed.orEmpty().associateBy { it.id } }
    // The picked feed's id, or the picked tag; neither: All feeds.
    var pickedFeed by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickedTag by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(asked) {
        if (asked != null) {
            pickedFeed = asked.feed
            pickedTag = null
            reach.reset()
            listState.scrollToItem(0)
        }
    }
    val feed = pickedFeed?.let { id -> on?.firstOrNull { it.id == id } }
    // Until the feeds are read, what is picked is taken as it is.
    val tag = if (on == null) pickedTag else FeedTags.shown(on, pickedTag)
    val pick = Picked(if (on == null) pickedFeed else feed?.id, tag)
    // The feeds the page is of, unless one is picked: those with the tag, or every one that is on.
    val within = FeedTags.filter(on.orEmpty(), tag)

    // Unread, All or Saved. Kept while the window is open, as the picked feed is; Unread at each open.
    var show by rememberSaveable { mutableStateOf(Show.UNREAD) }
    // Items read (with Unread) or no longer saved (with Saved) on the page: they stay in the list
    // until the pick or the filter changes.
    var kept by remember(show, pick) { mutableStateOf(emptySet<Long>()) }
    // The id of the item leading as the larger card ([leadOf]). Held as long as [kept] is, and while
    // the item is in the list, so reading it on the page, or a fetch, doesn't put another in its place.
    var heldLead by remember(show, pick) { mutableStateOf<Long?>(null) }

    /** Keeps [ids] in the list though they may no longer match the filter. */
    fun keep(ids: Collection<Long>) {
        if (show != Show.ALL) kept = kept + ids
    }

    // The search, in the top bar's place while it is open. Kept as the window is made again (turned),
    // not from one open of the window to the next.
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // What the list is searched for: the query's words, once the typing pauses. Emptied at once.
    var words by remember { mutableStateOf(feedSearchWords(query)) }
    LaunchedEffect(query) {
        val typed = feedSearchWords(query)
        if (typed != words) {
            if (typed.isNotEmpty()) delay(SEARCH_WAIT_MS)
            words = typed
        }
    }
    // Other words put the first result at the top; not when the window is made again.
    val searchedFor = remember { arrayOf(words) }
    LaunchedEffect(words) {
        if (words != searchedFor[0]) {
            searchedFor[0] = words
            reach.reset()
            listState.scrollToItem(0)
        }
    }

    /** Closes the search and empties it: the list shows everything again. */
    fun closeSearch() {
        searching = false
        query = ""
        words = emptyList()
    }

    var limit by rememberSaveable(pick, show, words) { mutableIntStateOf(PAGE) }
    val loaded by produceIo<Loaded?>(null, pick, show, words, limit, kept, version, what = "Reading the feeds' items") {
        // Saved, with All feeds, lists every saved item: also those of a feed that is off or removed.
        val enabledOnly = pick.feed == null && (show != Show.SAVED || pick.tag != null)
        Loaded(
            pick,
            show,
            words,
            repo.items(
                feedId = pick.feed,
                unreadOnly = show == Show.UNREAD,
                limit = limit,
                enabledOnly = enabledOnly,
                keep = kept,
                savedOnly = show == Show.SAVED,
                words = words,
                tag = pick.tag,
            ),
            if (words.isEmpty()) null else repo.countItems(
                feedId = pick.feed,
                unreadOnly = show == Show.UNREAD,
                enabledOnly = enabledOnly,
                keep = kept,
                savedOnly = show == Show.SAVED,
                words = words,
                tag = pick.tag,
            ),
        )
    }
    // While another pick is read, a feed's own items, or a tag's, are already in what every feed's read. While
    // other words are searched for, the last results stay until the new ones are read. While another
    // of Unread, All and Saved is read, the list before it stays too, so the list never goes blank:
    // the rows the two share stay, and the others fade out as the new ones fade in.
    val current = loaded
    val switching = current != null && current.show != show
    // Unread, All or Saved, as the list on the page is.
    val listShow = current?.show ?: show
    val items = current?.let { l ->
        when {
            l.pick == pick -> l.items
            pick.feed != null -> l.items.filter { it.feedId == pick.feed }
            pick.tag != null && l.pick == Picked() -> l.items.filter { i -> within.any { it.id == i.feedId } }
            else -> null
        }
    }
    val fresh = current?.words == words && !switching
    // The lead last drawn: it keeps its larger card while the list it leads stays for a switch.
    val drawnLead = remember { arrayOf<Long?>(null) }
    // Search results have no larger card; the lead held comes back as the search closes.
    val lead = when {
        items == null || words.isNotEmpty() -> null
        switching -> items.firstOrNull { it.id == drawnLead[0] }
        fresh -> leadOf(items, heldLead)
        else -> items.firstOrNull { it.id == heldLead }
    }
    SideEffect { drawnLead[0] = lead?.id }
    if (fresh && words.isEmpty() && items != null && lead?.id != heldLead) heldLead = lead?.id
    // How many items the search finds, in what the bottom row picks: on a line over the results,
    // which names the feed and the filter the count is of.
    val matches = current?.matches?.takeIf { words.isNotEmpty() && !items.isNullOrEmpty() }
    val matchedIn = current?.let { l ->
        (l.pick.feed?.let { byId[it]?.displayTitle() } ?: l.pick.tag?.let { "#$it" } ?: ALL_FEEDS) + ", " + l.show.label
    }.orEmpty()
    // The list's rows start after that line.
    val firstRow = if (matches != null) 1 else 0
    // The list comes down only over items: a note (no feeds, all off, nothing unread or saved) stays
    // where it is, and items that come after one start at the top.
    val showsItems = feeds != null && (listShow == Show.SAVED || !on.isNullOrEmpty()) && !items.isNullOrEmpty()
    SideEffect { reach.enabled = showsItems }
    // The list's rows, in its order: the lead first.
    val listRows = items?.let { all -> if (lead == null) all else listOf(lead) + all.filter { it.id != lead.id } }

    // The item previewed in the sheet, by its id: the sheet shows it as the list has it now.
    var preview by rememberSaveable { mutableStateOf<Long?>(null) }
    // As last seen, and its row's place then, for while the list is read again or if it leaves the list.
    var previewed by remember { mutableStateOf<FeedItem?>(null) }
    var previewAt by remember { mutableIntStateOf(0) }
    val previewRow = listRows?.indexOfFirst { it.id == preview } ?: -1
    if (listRows != null && previewRow >= 0) {
        previewed = listRows[previewRow]
        previewAt = previewRow
    }
    // Swiping through the previews near the list's end reads more, as scrolling there does.
    val previewNearEnd = preview != null && listRows != null && previewAt >= listRows.size - LOAD_AHEAD
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && last >= info.totalItemsCount - LOAD_AHEAD
        }
    }
    val more = loaded?.let { it.pick == pick && it.show == show && it.items.size >= limit } == true
    val wantsMore = nearEnd || previewNearEnd
    LaunchedEffect(wantsMore, more) { if (wantsMore && more) limit += PAGE }

    // The items' ages ("12 min") move on while the page is open.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }

    /**
     * Writes [block] off the main thread, at once, on the repository's own scope ([FeedRepository.later]):
     * it is made also when the window is stopped or closed before it is done. Its failure shows in
     * a snackbar while the page is open.
     */
    fun io(label: String, block: () -> Unit) {
        val write = repo.later(block)
        scope.launch {
            runCatching { write.await() }.onFailure {
                if (it !is CancellationException) {
                    snackbar.showSnackbar("$label failed: ${it.message ?: it.javaClass.simpleName}")
                }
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
            val id = withContext(Dispatchers.IO) { runCatching { FeedScheduler.fetchNow(context, what.feed, what.tag) } }
                .onFailure { snackbar.showSnackbar("Refresh failed: ${it.message ?: it.javaClass.simpleName}") }
                .getOrNull()
            if (id != null) withTimeoutOrNull(REFRESH_WAIT_MS) {
                WorkManager.getInstance(context).getWorkInfoByIdFlow(id).first { it == null || it.state.isFinished }
            }
            refreshing = false
        }
    }

    /**
     * Marks what is shown read at once, every feed's, the picked one's or those of the picked tag's
     * feeds, and says how many, with Undo, which marks those same items unread again.
     */
    fun markShownRead() {
        val ids = when {
            pick.feed != null -> listOf(pick.feed)
            // What Saved shows with All feeds: the saved items of every feed, on, off or removed.
            show == Show.SAVED && pick.tag == null -> listed.orEmpty().map { it.id }
            else -> within.map { it.id }
        }
        // What the list shows stays in it, read now.
        keep(items.orEmpty().map { it.id })
        scope.launch {
            val marked = withContext(Dispatchers.IO) { runCatching { repo.markFeedsRead(ids, savedOnly = show == Show.SAVED) } }.getOrElse {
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

    /**
     * Closes the preview. The row of the item it showed last comes on the screen: the list scrolls to
     * it when it isn't whole there, and stays as it is when it is.
     */
    fun closePreview() {
        val id = preview
        preview = null
        previewed = null
        val at = listRows?.indexOfFirst { it.id == id } ?: -1
        if (id != null && at >= 0 && !listState.showsWhole(id)) scope.launch { listState.animateScrollToItem(at + firstRow) }
    }

    /** Opens [item] in the browser and marks it read, as a tap on its row does. */
    fun open(item: FeedItem) {
        if (openItem(context, scope, item, snackbar) && !item.read) {
            keep(listOf(item.id))
            io("Mark read") { repo.markRead(item.id) }
        }
    }

    /**
     * Marks [item] read or unread ([read]). A row's swipe asks as the finger lifts, with what it
     * decided then, so a change in the meantime (a tap that opened it) doesn't turn it round. The item
     * is kept in the list at once, so under Unread a row marked read stays while it moves back.
     */
    fun setRead(item: FeedItem, read: Boolean) {
        keep(listOf(item.id))
        io("Mark read") { if (read) repo.markRead(item.id) else repo.markUnread(item.id) }
    }

    /** Saves [item] for later, or no longer ([saved]). */
    fun setSaved(item: FeedItem, saved: Boolean) {
        keep(listOf(item.id))
        io("Save") { repo.setSaved(item.id, saved) }
    }

    fun toggleRead(item: FeedItem) = setRead(item, !item.read)

    fun toggleSaved(item: FeedItem) = setSaved(item, !item.saved)

    // Every item of what is shown, read or not: the picked feed's, the tag's feeds', or every feed's that is on.
    val total = feed?.total ?: within.sumOf { it.total }
    val pullState = rememberPullToRefreshState()
    val searchBar: @Composable () -> Unit = {
        SearchTopBar(query, { query = it }, "Search feeds", onClose = { closeSearch() }, tag = SEARCH_FIELD_TAG)
    }
    CommandScreen(
        title = { Text("Feeds") },
        // Back closes the search first, then the window.
        onBack = { if (searching) closeSearch() else onClose() },
        large = false,
        snackbar = snackbar,
        // While searching, the field takes the title row: its other actions are hidden, Mark all
        // read too, so it can't mark a whole feed read from a list of results.
        searchBar = searchBar.takeIf { searching },
        titleActions = {
            LabeledIconButton(R.drawable.ic_search, "Search", onClick = { searching = true })
            LabeledIconButton(R.drawable.ic_refresh, "Refresh", onClick = { refresh() }, enabled = !on.isNullOrEmpty() && !refreshing)
            LabeledIconButton(
                R.drawable.ic_done_all,
                "Mark all read",
                onClick = { markShownRead() },
                enabled = if (show == Show.SAVED) items.orEmpty().any { !it.read } else (feed?.unread ?: within.sumOf { it.unread }) > 0,
            )
            LabeledIconButton(R.drawable.ic_settings, "Settings", onClick = onSettings)
        },
        bottomBar = {
            FeedBar(
                feeds = on.orEmpty(),
                feed = feed,
                tag = tag,
                show = show,
                onShow = {
                    show = it
                    reach.reset()
                    scope.launch { listState.scrollToItem(0) }
                },
                onPick = {
                    pickedFeed = it.feed
                    pickedTag = it.tag
                    reach.reset()
                    scope.launch { listState.scrollToItem(0) }
                },
            )
        },
    ) { padding ->
        previewed?.takeIf { preview != null }?.let { item ->
            FeedItemSheet(
                previewItems(listRows.orEmpty(), item, previewAt),
                item.id,
                byId,
                now,
                // The list goes on past what was read: the sheet doesn't count it as the whole.
                more = more,
                onShow = {
                    preview = it.id
                    previewed = it
                },
                onDismiss = { closePreview() },
                onOpen = {
                    closePreview()
                    open(it)
                },
                onToggleRead = { toggleRead(it) },
                onToggleSaved = {
                    toggleSaved(it)
                    // Unsaved, an item of a removed feed is deleted: nothing is left to preview.
                    if (it.saved && byId[it.feedId]?.removed == true) closePreview()
                },
            )
        }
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
            // The last row scrolls clear of the bottom row.
            val bottom = padding.calculateBottomPadding() + 16.dp
            val sides = pageSides()
            LazyColumn(
                state = listState,
                // LIST_TOP at the top, and the room the list is brought down by.
                contentPadding = remember(reach, bottom, sides) { reach.padding(sides.start, sides.end, bottom = bottom) },
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier
                    .fillMaxSize()
                    // Brought down, the list follows its height: turned to landscape it comes up to
                    // the new middle rather than stay below the screen.
                    .onSizeChanged { reach.fit() }
                    // Before the list's own scrolling: it gets what the list leaves of a drag, and
                    // pull to refresh, around it, what it leaves in turn.
                    .nestedScroll(reach)
                    .testTag("feed-items"),
            ) {
                when {
                    feeds == null -> Unit // the first read; the list appears within a frame or two
                    // Saved still lists what was saved from feeds since turned off or removed.
                    listShow != Show.SAVED && feeds.isEmpty() -> animatedItem(key = "no-feeds") {
                        NoFeeds("No feeds yet", "Add a feed", onSettings, Modifier.fillParentMaxHeight())
                    }

                    listShow != Show.SAVED && on.isNullOrEmpty() -> animatedItem(key = "all-off") {
                        NoFeeds("Your feeds are all turned off", "Manage feeds", onSettings, Modifier.fillParentMaxHeight())
                    }

                    items == null -> Unit
                    items.isEmpty() && words.isNotEmpty() -> animatedItem(key = "none") { NoMatchNote(noMatchText("item", query)) }
                    items.isEmpty() -> animatedItem(key = "empty") {
                        when {
                            listShow == Show.SAVED -> EmptyPage(EmptyPicture.FEEDS, "Nothing saved", "Swipe an item to the left to save it")
                            listShow == Show.UNREAD && total > 0 -> EmptyPage(EmptyPicture.CALM, CAUGHT_UP, readHidden(total))
                            feed == null -> EmptyPage(EmptyPicture.FEEDS, "No items yet", PULL_TO_REFRESH)
                            feed.lastFetch == null -> EmptyPage(EmptyPicture.FEEDS, "Not fetched yet", PULL_TO_REFRESH)
                            else -> EmptyPage(EmptyPicture.FEEDS, "No items in this feed", null)
                        }
                    }

                    else -> {
                        // Over the results: how many the search finds in all, also those not read yet.
                        if (matches != null) animatedItem(key = "matches") {
                            PageHint(matchCount(matches, matchedIn), Modifier.padding(bottom = 8.dp).testTag(MATCH_COUNT_TAG), top = 0.dp)
                        }
                        val rows = listRows.orEmpty()
                        animatedItemsIndexed(rows, key = { _, it -> it.id }) { i, item ->
                            ItemRow(
                                item,
                                i,
                                rows.size,
                                now,
                                large = item.id == lead?.id,
                                feed = byId[item.feedId],
                                marks = words,
                                onClick = { open(item) },
                                onSetRead = { setRead(item, it) },
                                onSetSaved = { setSaved(item, it) },
                                onLongClick = {
                                    preview = item.id
                                    previewed = item
                                },
                            )
                        }
                        // At the end of the unread items: how many read ones the filter hides. Not under
                        // search results: the count is of every item.
                        if (show == Show.UNREAD && !switching && !more && words.isEmpty()) animatedItem(key = "caught-up") {
                            PageHint(caughtUp(total - items.size), Modifier.testTag("feed-caught-up"))
                        }
                        animatedItem(key = "hint") {
                            PageHint(HINT)
                        }
                    }
                }
            }
        }
    }
}

/** What the page says with no feed to show ([text]), and at its bottom, in reach of the thumb, a button ([action]) to the Feeds tab. */
@Composable
private fun NoFeeds(text: String, action: String, onSettings: () -> Unit, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        EmptyPage(EmptyPicture.FEEDS, text, null, bottom = 16.dp)
        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onSettings) { Text(action) }
    }
}

/**
 * Whether the row keyed [key] is whole on the list's screen: laid out, below the list's top, and
 * above its bottom padding, where the bottom row is.
 */
private fun LazyListState.showsWhole(key: Any): Boolean {
    val info = layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return false
    return row.offset >= info.viewportStartOffset && row.offset + row.size <= info.viewportEndOffset - info.afterContentPadding
}

/** What the list's last line says a tap and the swipes do. */
internal const val HINT = "Tap an item to open it, long-press to preview it · swipe it right to mark it read, left to save it"

/** The test tag of the search field in the title row. */
internal const val SEARCH_FIELD_TAG = "feed-search"

/** The test tag of the line over the search results that says how many items match. */
internal const val MATCH_COUNT_TAG = "feed-match-count"

/**
 * The line over the search results, with where the search looked, [where] (the feed and Unread, All
 * or Saved): "4 items match in BBC News, All", "1 item matches in All feeds, Unread".
 */
internal fun matchCount(n: Int, where: String) = (if (n == 1) "1 item matches" else "$n items match") + " in $where"

/** How a screen reader reads a tag's line in the feed picker's menu: "Tag tech, 19 unread". */
private fun tagWords(tag: String, unread: Int) = if (unread > 0) "Tag $tag, $unread unread" else "Tag $tag"

/** The line at the end of the unread items: [hidden] read items aren't shown. */
private fun caughtUp(hidden: Int) = if (hidden > 0) "$CAUGHT_UP · ${readHidden(hidden)}" else CAUGHT_UP

/** What the page says when no item is unread, over [readHidden]. */
private const val CAUGHT_UP = "All caught up"

private fun readHidden(count: Int) = "$count read hidden"

/** The line of a page whose items haven't come yet. */
private const val PULL_TO_REFRESH = "Pull down to refresh"

/**
 * The one row at the bottom, docked over the navigation bar, [BAR_HEIGHT] high. Two parts fill it,
 * and pick independently of each other:
 * - The feed picker, saying [feed]'s name, [tag] as `#tech`, or "All feeds". Its menu lists All feeds,
 *   the tags the feeds have ([FeedTags.unreadCounts]) and each of [feeds], in the order given on the
 *   Feeds tab ([FeedRepository.move]), each with its unread count, the one shown marked.
 * - Unread, All and Saved as connected buttons, [show] on.
 *
 * A screen reader reads them as "Feed: BBC News" or "Tag: tech", and "Show: Unread". At a large font size, words that
 * don't fit shrink, down to their size at the usual font size ([shrinkToFit]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FeedBar(
    feeds: List<FeedInfo>,
    feed: FeedInfo?,
    tag: String?,
    show: Show,
    onShow: (Show) -> Unit,
    onPick: (Picked) -> Unit,
) {
    // With three-button navigation the page's color is behind the buttons, as under PageBar.
    Surface(color = BottomAppBarDefaults.containerColor, modifier = Modifier.navigationBarScrim()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(BottomAppBarDefaults.windowInsets)
                .height(BAR_HEIGHT)
                .padding(horizontal = 16.dp)
                .testTag(FEED_BAR_TAG),
        ) {
            FeedPicker(feeds, feed, tag, onPick, Modifier.weight(1f))
            // Unread, All and Saved: a connected group, with less room at the sides of each word so the
            // three fit beside the picker.
            ConnectedChoices(
                Show.entries.map { it.name },
                show.name,
                tagPrefix = FEED_SHOW_TAG,
                label = { Show.valueOf(it).label },
                modifier = Modifier.weight(1.5f),
                contentPadding = PaddingValues(horizontal = 4.dp),
                description = { "Show: ${Show.valueOf(it).label}" },
            ) { onShow(Show.valueOf(it)) }
        }
    }
}

/** A line of the feed picker's menu: what it picks, its [title], and the [unread] items it shows. */
private class PickerRow(val pick: Picked, val title: String, val unread: Int)

/**
 * The button that says what the page shows, [feed]'s name, [tag] or All feeds, and opens the menu to
 * pick another ([onPick]): All feeds, then each of [feeds]. With tags on them, those come between, and
 * the three are groups of their own. Colored as the unpicked buttons beside it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FeedPicker(feeds: List<FeedInfo>, feed: FeedInfo?, tag: String?, onPick: (Picked) -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val name = feed?.displayTitle() ?: tag?.let { "#$it" } ?: ALL_FEEDS
    Box(modifier) {
        val toggle = ToggleButtonDefaults.colors()
        Button(
            onClick = { open = true },
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.buttonColors(containerColor = toggle.containerColor, contentColor = toggle.contentColor),
            contentPadding = PaddingValues(start = 16.dp, end = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(FEED_PICKER_TAG)
                .semantics { contentDescription = if (feed == null && tag != null) "Tag: $tag" else "Feed: $name" },
        ) {
            // A long name shrinks at a large font size, then ends in "…": the arrow stays at the end.
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = shrinkToFit(), modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_expand_more), null, Modifier.size(ButtonDefaults.IconSize))
        }
        MenuPopup(expanded = open, onDismissRequest = { open = false }) {
            // The theme's accent, as in the shader editor's Follow menu.
            val colors = MenuDefaults.selectableItemColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.onPrimary,
            )
            val shown = Picked(feed?.id, tag)
            val every = listOf(PickerRow(Picked(), ALL_FEEDS, feeds.sumOf { it.unread }))
            val tags = FeedTags.unreadCounts(feeds).map { (t, unread) -> PickerRow(Picked(tag = t), "#$t", unread) }
            val each = feeds.map { PickerRow(Picked(feed = it.id), it.displayTitle(), it.unread) }
            val groups = if (tags.isEmpty()) listOf(every + each) else listOf(every, tags, each)
            groups.forEachIndexed { g, rows ->
                if (g > 0) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(g, groups.size)) {
                    rows.forEachIndexed { i, row ->
                        SelectableDropdownMenuItem(
                            selected = row.pick == shown,
                            onClick = {
                                open = false
                                onPick(row.pick)
                            },
                            text = { Text(row.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingContent = if (row.unread > 0) {
                                { Text("${row.unread}") }
                            } else null,
                            shapes = MenuDefaults.itemShape(i, rows.size),
                            colors = colors,
                            modifier = Modifier
                                .inViewAtOpen(row.pick == shown)
                                .testTag(FEED_MENU_ITEM_TAG)
                                // A tag is read as one, not as "number tech".
                                .then(row.pick.tag?.let { t -> Modifier.semantics { contentDescription = tagWords(t, row.unread) } } ?: Modifier),
                        )
                    }
                }
            }
        }
    }
}
