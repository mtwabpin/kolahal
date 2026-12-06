// LAST_UPDATED: [2026-12-05 Sat 03:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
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
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.feeds.FeedInfo
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.feeds.FeedUrl
import com.mtwabpin.kolahal.feeds.FeedWords
import com.mtwabpin.kolahal.feeds.exportOpml
import com.mtwabpin.kolahal.script.Files
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.FeatureTabs
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.IntervalSelector
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.SwitchRow
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.relative
import com.mtwabpin.kolahal.ui.settings.FEEDS_CATEGORY
import com.mtwabpin.kolahal.ui.settings.applies
import com.mtwabpin.kolahal.ui.settings.categorySettings
import com.mtwabpin.kolahal.ui.settings.undoMessage
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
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
 * The feed manager (Material 3 Expressive), the Feeds tab: subscriptions and settings. Reading is the
 * Feeds window's ([FeedReaderScreen]), which "Open feeds" opens ([openFeeds]). It shows:
 * - each subscription with its schedule and a switch that turns it on or off; a tap on one opens its
 *   settings in a bottom sheet, whose Show items opens the Feeds window on that feed;
 * - OPML import and export, and the feeds settings.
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

    BackHandler { vm.closeScreen() }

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
            onImport = { importOpml.launch(arrayOf("*/*")) },
            onExport = { exportOpml.launch("kolahal-feeds.opml") },
            onOpenFeeds = { showFeeds(null) },
            onFeed = { sheetFeedId = it.id },
            onEnabled = { f, on -> io("Update") { subscriptions.setEnabled(f.id, on); null } },
        )

        val sheetFeed = sheetFeedId?.let { id -> feeds?.firstOrNull { it.id == id } }
        if (sheetFeed != null) {
            FeedSheet(
                feed = sheetFeed,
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
) {
    // "Reset …" with Undo, after a feed setting is reset to its default.
    val undo = undoMessage(rememberCoroutineScope(), snackbar)
    GuiListPage(
        title = { Text("Feeds") },
        subtitle = null,
        onBack = onBack,
        snackbar = snackbar,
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
                DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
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
        if (feeds == null) return@GuiListPage
        when {
            feeds.isEmpty() -> {
                item(key = "empty") {
                    EmptyNote("No feeds yet. Tap “Add feed” or import an OPML file from another reader.")
                }
                item(key = "import") {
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
                itemsIndexed(feeds, key = { _, f -> f.id }) { i, f ->
                    FeedRow(
                        f,
                        i,
                        feeds.size,
                        onClick = { onFeed(f) },
                        onEnabled = { onEnabled(f, it) })
                }
                item(key = "hint") {
                    PageHint("Tap a feed for its settings. Terminal: feed add <url> · feed read · feed fetch")
                }
            }
        }
        // The feed settings are here, next to the feeds. Settings search finds them too.
        item(key = "h:settings") { GroupHeader("Settings") }
        categorySettings(vm, FEEDS_CATEGORY, configVersion, applicable, undo)
    }
}

/**
 * A subscription: its icon and name, how often it is fetched ("every 1 h · notifications on"), and
 * a switch that turns it on or off. A tap on the row opens its settings. A feed whose last fetch
 * failed says so in the error color; its sheet says why.
 */
@Composable
private fun FeedRow(f: FeedInfo, index: Int, count: Int, onClick: () -> Unit, onEnabled: (Boolean) -> Unit) {
    val failed = f.lastStatus?.startsWith("error") == true
    val schedule = buildList {
        add("every ${CommandParsing.formatInterval(f.intervalMin)}")
        if (f.notify) add("notifications on")
    }.joinToString(" · ")
    SegmentedListItem(
        onClick = onClick,
        shapes = segShapes(index, count),
        colors = segColors(),
        leadingContent = { FeedIcon(f.icon, f.displayTitle(), 32.dp, f.enabled) },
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
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onNotify: (Boolean) -> Unit,
    onEnabled: (Boolean) -> Unit,
    onInterval: (Int) -> Unit,
    onMarkAllRead: () -> Unit,
    onShowItems: () -> Unit,
    onEditAddress: () -> Unit,
    onRemove: () -> Unit,
) {
    var confirmRemove by remember(feed.id) { mutableStateOf(false) }
    GuiSheet(onDismiss) {
        Text(
            feed.displayTitle(),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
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
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onShowItems) {
                IconLabel(R.drawable.ic_rss, "Show items")
            }
        }

        Spacer(Modifier.height(8.dp))
        SwitchRow(
            "Notifications",
            "Post a notification for new items",
            feed.notify,
            onChange = onNotify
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
        ) { confirmRemove = false; onRemove() }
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
                    modifier = Modifier.fillMaxWidth(),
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
