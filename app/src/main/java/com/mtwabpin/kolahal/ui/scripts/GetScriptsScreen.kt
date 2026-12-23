// LAST_UPDATED: [2026-12-23 Wed 21:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ServiceAsks
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.OnSettled
import com.mtwabpin.kolahal.ui.SheetPager
import com.mtwabpin.kolahal.ui.SheetPlace
import com.mtwabpin.kolahal.ui.placeOf
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A shared script's or shader's key in the list: the same name can be in two sources. */
internal val ScriptSources.Listed.key get() = "$source/$name"

/** Where a shared script or shader stands, and the other source its name was installed from, if that is why it is taken. */
internal data class SharedState(val state: ScriptCatalog.State, val takenBy: String? = null)

/**
 * Plugins → Get plugins: the plugins shared in kolahal-scripts and in the sources you added. It is the one place Kolahal
 * gets plugins from; none come with it. Its templates are under New plugin instead ([ScriptCatalog.Listing.offered]).
 * - The list is searchable. A script from a source you added says which one. At the end of a row is its
 *   button, Install or Update, which does it at one tap; one that needs your word asks once, on one sheet
 *   ([InstallSheet]). Where there is nothing to tap it says so: Installed, Edited and so on ([RowButton]).
 * - Chips under the search show all scripts, those installed, with an update or not installed, each with
 *   how many the search finds ([SharedFilter]). A swipe on the sheet goes through the list they keep.
 * - A tap on the row opens the script's sheet, which shows what it does, what it uses and its code, and where
 *   you choose what it may use as you install it.
 *   A swipe sideways on it shows the next script of the list or the one before.
 * - The lists are read only when this screen opens (each kept for an hour) or on refresh. A source
 *   that can't be read says why, and the others still show. Offline, the lists read before show ([SharedFailures]).
 * - Sources, in the bar at the bottom beside Refresh, adds and removes sources.
 */
@Composable
fun GetScriptsScreen(vm: TerminalViewModel) {
    val shared by vm.scriptActions.sharedScripts.collectAsStateWithLifecycle()
    val scripts by vm.scriptList.collectAsStateWithLifecycle()
    val getting by vm.scriptActions.getting.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    PageBack(own = query.isNotEmpty()) { if (query.isNotEmpty()) query = "" else vm.closeScreen() }

    // The state of each script: installed, edited, has an update, and so on. The name checks read
    // the app list, so this runs off the main thread.
    val states by produceState(emptyMap<String, SharedState>(), shared.entries, scripts) {
        value = withContext(Dispatchers.IO) {
            val catalog = vm.scriptActions.scriptCatalog
            shared.entries.associate { e ->
                val state = catalog.state(e, scripts)
                e.key to SharedState(
                    state,
                    if (state == ScriptCatalog.State.NAME_TAKEN) catalog.installedFrom(e.name)
                        ?.takeIf { it != e.source } else null)
            }
        }
    }
    val matched = remember(shared.entries, query) { ScriptCatalog.found(shared.entries, query) }
    // The chip chosen, and the scripts the list showed when the sheet opened: they stay in the list
    // and on the sheet while it is open, so updating one under Updates doesn't take it away.
    var chosen by rememberSaveable { mutableStateOf(SharedFilter.ALL) }
    var kept by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // The states are read off the main thread: until then no chip counts anything.
    val ready = states.isNotEmpty() || shared.entries.isEmpty()
    val counts = remember(matched, states) { sharedCounts(matched.map { states[it.key] }) }
    val on = sharedFilter(chosen, counts, hold = !ready || query.isNotBlank() || open != null)
    // A chip that keeps nothing any more (the last update installed) gives way to All.
    LaunchedEffect(on) { if (on != chosen) chosen = on }
    val shown = remember(matched, states, on, kept) {
        matched.filter { on.keeps(states[it.key]) || it.key in kept }
    }
    val added = shared.sources.count { !it.source.builtIn }
    val names = remember(scripts) { scripts.mapTo(HashSet()) { it.name } }

    GuiTheme {
        val snackbar = rememberNoticeSnackbar(vm)

        GuiListPage(
            title = { Text("Get plugins") },
            subtitle = { Text(sharedIn(added)) },
            onBack = vm::closeScreen,
            snackbar = snackbar,
            actions = {
                LabeledIconButton(
                    R.drawable.ic_refresh,
                    "Refresh the list",
                    onClick = { vm.scriptActions.loadSharedScripts(refresh = true) },
                    enabled = !shared.loading
                )
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { vm.openScreen(Screen.SCRIPT_SOURCES) }) { Text("Sources") }
            },
        ) {
            item(key = "search") {
                SearchField(
                    query,
                    { query = it },
                    "Search by name, author or tag",
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    clear = "Clear the search"
                )
            }
            if (shared.entries.isNotEmpty()) animatedItem(key = "chips") {
                SharedChips(sharedChips(counts, on).map { f -> SharedChip(f.name, chipLabel(f, counts[f] ?: 0), f == on) { chosen = f } })
            }
            if (shared.loading) animatedItem(key = "loading") {
                ListLoading()
            }
            if (!shared.loading && shared.failed.isNotEmpty()) {
                animatedItem(key = "error") {
                    SharedFailures(shared.failed) {
                        vm.scriptActions.loadSharedScripts(refresh = true)
                    }
                }
            }
            animatedItemsIndexed(shown, key = { _, e -> e.key }) { i, e ->
                val state = states[e.key]
                // Just installed, its state is read a moment later: until then the row still shows it working.
                val busy = e.key in getting || state?.state == ScriptCatalog.State.NOT_INSTALLED && e.name in names
                SharedRow(
                    e, sharedFile(e), e.title, e.desc, state, e.version, e.requires, i, shown.size,
                    button = { RowButton(e, state, busy) { vm.scriptActions.getShared(e) } },
                ) {
                    kept = shown.map { it.key }
                    open = e.key
                }
            }
            if (!shared.loading && ready && shown.isEmpty() && shared.failed.isEmpty()) {
                animatedItem(key = "none") {
                    NoMatchNote(sharedNoMatch(query, on))
                }
            }
            animatedItem(key = "about") {
                PageHint(
                    (if (added == 0) "Every plugin here is reviewed before it is added. "
                    else "Every plugin in ${ScriptCatalog.SOURCE} is reviewed before it is added. Kolahal doesn't check plugins from sources you added. ") +
                            "When you install one, you allow what it asks to " +
                            "use; its Access switches change that later. Share your own at github.com/mtwabpin/${ScriptCatalog.SOURCE}.",
                )
            }
        }

        // The sheet goes through the scripts as the list shows them; a swipe makes the one it rests on
        // the one open, so the sheet stays on it when the list changes.
        open?.takeIf { key -> shown.any { it.key == key } }?.let { key ->
            SharedSheet(shown, key, onShow = { open = it.key }, onDismiss = {
                open = null
                kept = emptyList()
            }) { e, place -> SharedPage(vm, e, states[e.key], place) }
        }
    }
}

/** A shared script's file and how it runs, in the list: `weather.lua · command · every 1h`. */
private fun sharedFile(e: ScriptCatalog.Entry): String =
    listOf("${e.name}.${e.lang.ext}", runs(e)).filter { it.isNotEmpty() }.joinToString(" · ")

/** A shared script's file, version and author, on its sheets: `weather.lua · v1.13 · by Kolahal`. */
internal fun sharedFacts(e: ScriptCatalog.Entry): String =
    listOfNotNull("${e.name}.${e.lang.ext}", e.version.ifBlank { null }?.let { "v$it" }, e.author.ifBlank { null }?.let { "by $it" })
        .joinToString(" · ")

/** How a shared script runs: `command · every 1h · daily 06:00 · on unlock`. */
private fun runs(e: ScriptCatalog.Entry): String = runsLine(e.command, e.every, e.at, e.on)

/** What a shared script's or shader's row says of where it stands. [version] and [requires] are its entry's. */
internal fun stateLabel(state: SharedState?, version: String, requires: String?): String? =
    when (state?.state) {
        ScriptCatalog.State.INSTALLED -> "Installed"
        ScriptCatalog.State.UPDATE_AVAILABLE -> "Update to $version"
        ScriptCatalog.State.MODIFIED -> "Installed, edited"
        ScriptCatalog.State.NAME_TAKEN -> state.takenBy?.let { "Installed from $it" }
            ?: "Name taken"

        ScriptCatalog.State.NEEDS_NEWER -> "Needs Kolahal $requires"
        else -> null
    }

/** The source to name for [e]: one the user added. Null for kolahal-scripts. */
internal fun addedSource(e: ScriptSources.Listed): String? =
    e.source.takeIf { it != ScriptCatalog.SOURCE }

/** Under the title of a page of shared things: where they are shared, with how many sources the user [added]. */
internal fun sharedIn(added: Int): String =
    if (added == 0) "Shared in ${ScriptCatalog.SOURCE} on GitHub"
    else "Shared in ${ScriptCatalog.SOURCE} and ${ScriptSources.sourceCount(added)} you added"

/**
 * What a page of shared things says when sources couldn't be read ([failed]).
 * - GitHub can't be reached, as offline: one line. With lists read before it says so, and they show as usual. The bar has Refresh.
 *   Without one there is nothing to show, so it has Try again.
 * - A source that gave no list: why, for each, and Try again.
 */
@Composable
internal fun SharedFailures(failed: List<ScriptCatalog.Listing>, onRetry: () -> Unit) {
    val (unreached, wrong) = failed.partition { it.error == ScriptCatalog.UNREACHABLE }
    val nothing = unreached.any { it.readAt == null }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (unreached.isNotEmpty()) Text(
            if (nothing) UNREACHED else UNREACHED_KEPT,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        wrong.forEach { l ->
            Text(
                "Can't read ${l.source.name}: ${l.error}",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (nothing || wrong.isNotEmpty()) TextButton(shapes = ButtonDefaults.shapes(), onClick = onRetry) { Text("Try again") }
    }
}

/** Under the search when GitHub can't be reached, and no list was read before. */
internal const val UNREACHED = "Can't reach GitHub. Check your internet connection."

/** The same, over the list read before. */
internal const val UNREACHED_KEPT = "Can't reach GitHub. This is the list from before."

/** Why the code of a shared plugin or shader isn't shown. */
internal fun downloadFailed(e: Throwable): String =
    if (ScriptCatalog.unreachable(e)) UNREACHED else "Can't download it: ${e.message}"

/**
 * What the sheet of a shared script or shader offers, by where it stands ([state]).
 * - [version] and [requires] are its entry's; [taken] says why its name can't be used.
 * - [ready]: its code is downloaded and matches the list. Until then nothing can be tapped.
 * - [installed]: what to show of one that is installed and up to date.
 */
@Composable
internal fun SharedButtons(
    state: ScriptCatalog.State?,
    version: String,
    requires: String?,
    taken: String,
    ready: Boolean,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    onReplace: () -> Unit,
    installed: @Composable () -> Unit = {
        FilledTonalButton(
            shapes = ButtonDefaults.shapes(),
            onClick = {},
            enabled = false
        ) { Text("Installed") }
    },
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (state) {
            ScriptCatalog.State.NOT_INSTALLED, null -> Button(
                shapes = ButtonDefaults.shapes(),
                onClick = onInstall,
                enabled = ready,
            ) {
                IconLabel(R.drawable.ic_download, "Install")
            }

            ScriptCatalog.State.UPDATE_AVAILABLE -> Button(
                shapes = ButtonDefaults.shapes(),
                onClick = onUpdate,
                enabled = ready
            ) {
                Text("Update to $version")
            }

            ScriptCatalog.State.MODIFIED -> ErrorTextButton(
                onClick = onReplace,
                enabled = ready
            ) {
                Text("Replace your edited copy")
            }

            ScriptCatalog.State.INSTALLED -> installed()

            ScriptCatalog.State.NAME_TAKEN -> Text(
                taken,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )

            ScriptCatalog.State.NEEDS_NEWER -> Text(
                "Needs Kolahal $requires or newer.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/**
 * The code on the sheet of a shared script or shader, behind Show code: downloading, why it can't be downloaded, or the
 * code itself ([show]). [what] is the button's word for it.
 */
@Composable
internal fun <T> SharedCode(result: Result<T>?, what: String = "code", show: @Composable (T) -> Unit) {
    // Folded at first: few read it, and its long lines, which scroll sideways, would take the swipe to the next page.
    var open by remember { mutableStateOf(false) }
    // The button's own padding before its icon hangs out past the page's edge, so the icon lines up with the
    // facts above it (Runs, Uses, …) and its press still has its full shape.
    val padding = ButtonDefaults.TextButtonWithIconContentPadding
    val start = padding.calculateStartPadding(LocalLayoutDirection.current)
    TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = { open = !open },
        contentPadding = padding,
        modifier = Modifier.offset(x = -start).testTag("shared-code-toggle"),
    ) { IconLabel(R.drawable.ic_code, if (open) "Hide $what" else "Show $what") }
    if (!open) return
    Spacer(Modifier.height(8.dp))
    when {
        result == null -> Text(
            "Downloading…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        result.isSuccess -> show(result.getOrThrow())
        else -> Text(
            downloadFailed(result.exceptionOrNull()!!),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error
        )
    }
}

/**
 * A shared script's or shader's row: its [file] and what it does, its [title], what it is ([about]), the source it is
 * from when you added that, and where it stands at the end ([shortStateLabel]). [version] and [requires] are [e]'s.
 * With a [button], that is at the end in its place; with large text it is under the words, which need the width.
 */
@Composable
internal fun SharedRow(
    e: ScriptSources.Listed,
    file: String,
    title: String,
    about: String,
    shared: SharedState?,
    version: String,
    requires: String?,
    index: Int,
    count: Int,
    button: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val state = shared?.state
    val mark = shortStateLabel(shared, requires)
    val under = button != null && LocalDensity.current.fontScale > BUTTON_BESIDE_UP_TO
    SegmentedListItem(
        onClick = onClick,
        shapes = segShapes(index, count),
        colors = segColors(),
        overlineContent = {
            Text(
                file,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Column {
                Text(
                    listOfNotNull(
                        about.ifBlank { null },
                        addedSource(e)?.let { "From $it" },
                    ).joinToString(" · "),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (under) button?.invoke()
            }
        },
        trailingContent = when {
            under -> null
            button != null -> button
            mark == null -> null
            else -> ({ StateMark(mark, update = state == ScriptCatalog.State.UPDATE_AVAILABLE) })
        },
        // A screen reader says where it stands in full: "Update to 1.3", "Installed from gsowner/gsscripts".
        modifier = stateLabel(shared, version, requires)?.let { full ->
            Modifier.semantics { stateDescription = full }
        } ?: Modifier,
    ) { Text(title) }
}

/** The largest text with which a row's button is beside the words. */
private const val BUTTON_BESIDE_UP_TO = 1.3f

/** The words of a row's button. All rows' buttons are as wide as the longest of them. */
private val ROW_WORDS = listOf("Install", "Update", "Installed")

/**
 * The button of a shared plugin's row: Install or Update ([onGet]). While it is [busy] it shows that it is working, and a tap does
 * nothing. Where there is nothing to do, the word alone, in the same place: Installed, or why it can't be got ([shortStateLabel]).
 * A screen reader hears the plugin's title with the word. Until its state is read, only its room is there.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowButton(e: ScriptCatalog.Entry, shared: SharedState?, busy: Boolean, onGet: () -> Unit) {
    val state = shared?.state
    val padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    val label: @Composable (String) -> Unit = { word ->
        Box(contentAlignment = Alignment.Center) {
            for (each in ROW_WORDS) Text(
                each,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .alpha(0f)
                    .clearAndSetSemantics {},
            )
            if (busy) LoadingIndicator(Modifier.size(24.dp), color = LocalContentColor.current)
            else Text(word, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
    }
    val get = state == ScriptCatalog.State.NOT_INSTALLED || state == ScriptCatalog.State.UPDATE_AVAILABLE
    if (!get) return Box(Modifier.padding(padding)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            label(shortStateLabel(shared, e.requires).orEmpty())
        }
    }
    val update = state == ScriptCatalog.State.UPDATE_AVAILABLE
    val says = when {
        busy -> if (update) "Updating ${e.title}" else "Installing ${e.title}"
        else -> if (update) "Update ${e.title}" else "Install ${e.title}"
    }
    FilledTonalButton(
        shapes = ButtonDefaults.shapes(),
        onClick = { if (!busy) onGet() },
        contentPadding = padding,
        modifier = Modifier
            .testTag(rowButtonTag(e.source, e.name))
            .semantics { contentDescription = says },
    ) { label(if (update) "Update" else "Install") }
}

/** The Install or Update button on the row of [name] from [source]. */
internal fun rowButtonTag(source: String, name: String) = "get-$source/$name"

/**
 * Where a shared script stands, at the end of its row: a small tonal pill in the accent for an
 * update ([update]), quiet text for the rest. Only a label: a tap on the row opens the sheet.
 */
@Composable
private fun StateMark(label: String, update: Boolean) {
    val colors = MaterialTheme.colorScheme
    if (update) Surface(
        shape = CircleShape,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    } else Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = colors.onSurfaceVariant,
        maxLines = 1,
    )
}

/** One chip under the search: its words, whether it is [on], and what a tap does. [id] tells it from the others while they come and go. */
internal class SharedChip(val id: String, val label: String, val on: Boolean, val onTap: () -> Unit)

/** The row of [chips] under the search, which scrolls sideways where they don't fit. */
@Composable
internal fun SharedChips(chips: List<SharedChip>) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag(SHARED_CHIPS_TAG),
    ) {
        for (c in chips) key(c.id) {
            FilterChip(
                selected = c.on,
                onClick = c.onTap,
                label = { Text(c.label) },
                shapes = FilterChipDefaults.shapes(),
                colors = FilterChipDefaults.filterChipColors(),
            )
        }
    }
}

/** The row of chips under the search. */
internal const val SHARED_CHIPS_TAG = "shared-script-chips"

/** The sheet's pager: a swipe on it shows the next script of the list or the one before. */
internal const val SHARED_PAGER_TAG = "shared-script-pager"

/** One page of the sheet: [name] from [source]. The pager keeps the pages beside the one shown, so tests look inside one. */
internal fun sharedPageTag(source: String, name: String) = "shared-page-$source/$name"

/**
 * The sheet of the shared scripts or shaders [entries] (the list as it shows them, after the search and
 * the chips), open on the one keyed [shown].
 * - A swipe left shows the next one, a swipe right the one before, also in a right-to-left
 *   layout, as on a shader's sheet ([SheetPager]). [onShow] gets the one each swipe comes to
 *   rest on. The one shown stays by its key when [entries] change.
 * - Each [page] is the whole sheet of one, with its own download, buttons and dialogs: installing on
 *   one page leaves the others as they were. It gets where it is in the list ("3 of 40").
 * - The sheet is always as tall as it can be, so its height doesn't change under the finger.
 */
@Composable
internal fun <T : ScriptSources.Listed> SharedSheet(
    entries: List<T>,
    shown: String,
    onShow: (T) -> Unit,
    onDismiss: () -> Unit,
    page: @Composable (T, place: String) -> Unit,
) {
    // The pager's count, its keys and its pages all read this one state, so they never disagree
    // for a frame while the list changes.
    val current by rememberUpdatedState(entries)
    // Not saved: [shown] (kept by the screen by key) says where to open.
    val pager = remember { PagerState(currentPage = entries.indexOfFirst { it.key == shown }.coerceAtLeast(0)) { current.size } }
    GuiSheet(onDismiss, sides = 0.dp) {
        OnSettled(pager) { page -> current.getOrNull(page)?.let(onShow) }
        SheetPager(
            pager,
            key = { current[it].key },
            modifier = Modifier
                .fillMaxHeight()
                .testTag(SHARED_PAGER_TAG),
        ) { index ->
            current.getOrNull(index)?.let { e -> page(e, placeOf(index, current.size)) }
        }
    }
}

/**
 * What a page of the sheet has for a script and for a shader alike: the [title], the [file] line with the [place] in the
 * list at its end, what it is ([about]), then [facts], the code and whatever else, which scroll. [actions], Install or
 * Update, stay at its foot, in thumb reach.
 */
@Composable
internal fun SharedPageFrame(
    e: ScriptSources.Listed,
    title: String,
    file: String,
    about: String,
    place: String,
    actions: @Composable () -> Unit,
    facts: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .testTag(sharedPageTag(e.source, e.name))
            .fillMaxHeight()
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    file,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                // At the end of the grey line, as on a feed item's preview.
                SheetPlace(
                    place,
                    Modifier.padding(start = 12.dp),
                    style = MaterialTheme.typography.labelLarge.copy(lineHeight = MaterialTheme.typography.bodyMedium.lineHeight),
                )
            }
            if (about.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(about, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(12.dp))
            facts()
            Spacer(Modifier.height(16.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 12.dp)
                .testTag("shared-actions"),
        ) { actions() }
    }
}

/** What Get plugins downloads of one plugin: its code, and the text of each file it brings, by name. */
private class SharedFiles(val code: String, val brings: Map<String, String>)

/** What a plugin's sheets say of the files it brings ([names]), after "Brings". Null for none. */
internal fun bringsWords(names: Collection<String>): String? {
    val web = names.count(PluginPack::isWeb)
    val shaders = names.size - web
    return listOfNotNull(
        if (shaders > 0) "${ScriptSources.shaderCount(shaders)}, for its own page and pictures" else null,
        if (web > 0) "$web web ${if (web == 1) "file" else "files"}, for its own page" else null,
    ).takeIf { it.isNotEmpty() }?.joinToString("; ")
}

/**
 * One shared script's page of the sheet: what it is, how it runs, what it uses, its code, and
 * Install or Update. [place] is where it is in the list ("3 of 40"). It scrolls on its own.
 */
@Composable
private fun SharedPage(
    vm: TerminalViewModel,
    e: ScriptCatalog.Entry,
    shared: SharedState?,
    place: String,
) {
    val state = shared?.state
    var asking by remember(e.key) { mutableStateOf(false) }
    var confirmReplace by remember(e.key) { mutableStateOf(false) }
    // The service lines read in About this service before the access dialog, to remember with the install.
    var installSeen by remember(e.key) { mutableStateOf<String?>(null) }
    // Download the file and check it against the list, so the user can read it before installing.
    // So are the files it brings: it is ready to install when it has them all.
    val files by produceState<Result<SharedFiles>?>(null, e.stamp) {
        value = runCatching { SharedFiles(vm.scriptActions.sharedScriptCode(e), vm.scriptActions.sharedScriptFiles(e)) }
    }
    val code = files?.map { it.code }
    // About this service comes first, when it is due: before a new install, and before an update or a
    // replace that changes the service lines ([ServiceAsks.before]). Cancel installs nothing.
    fun afterNotice(then: (String?) -> Unit) {
        val downloaded = code?.getOrNull() ?: return
        val installed = vm.scriptList.value.firstOrNull { it.name == e.name }
        ServiceAsks.before(e.name, downloaded, installed?.serviceSeen, then = then)
    }

    // Once the file is downloaded (and checked against the list), use it, because the file
    // is what installing grants. Until then, use the list's values.
    val text = code?.getOrNull()
    val uses = remember(text) { text?.let { ScriptMeta.uses(it).toList() } ?: e.uses }
    SharedPageFrame(
        e, e.title,
        file = sharedFacts(e),
        about = e.desc,
        place = place,
        actions = {
            SharedButtons(
                state,
                e.version,
                e.requires,
                taken = shared?.takenBy?.let { "You installed ${e.name} from $it." }
                    ?: "One of your plugins, a command or an app already has the name ${e.name}.",
                ready = code?.isSuccess == true,
                onInstall = {
                    afterNotice { seen ->
                        installSeen = seen
                        if (ScriptAccess.asksAfterNotice(uses, seen)) asking = true
                        else vm.scriptActions.installSharedScript(e, uses.associateWith { true }, serviceSeen = seen)
                    }
                },
                onUpdate = { afterNotice { seen -> vm.scriptActions.installSharedScript(e, serviceSeen = seen) } },
                onReplace = { confirmReplace = true },
            )
        },
    ) {
        Fact(
            "Runs",
            remember(text) { text?.let { scriptRuns(it) } ?: runs(e) }.ifEmpty { "manually" })
        Fact(
            "Uses",
            if (uses.isEmpty()) "nothing private" else uses.joinToString(", ") {
                ScriptAccess.label(it).lowercase()
            })
        code?.getOrNull()?.let(::keysWords)?.let { Fact("Keys", it) }
        bringsWords(e.files.map { it.name })?.let { Fact("Brings", it) }
        if (e.tags.isNotEmpty()) Fact("Tags", e.tags.joinToString(", "))
        addedSource(e)?.let { Fact("From", "$it, a source you added") }
        // Installed, it gets what you allow of its @uses items.
        if (text != null) PrivateOnlineWarning(ScriptAccess.privateWithInternet(uses), Modifier.padding(top = 8.dp))

        Spacer(Modifier.height(16.dp))
        SharedCode(code) {
            ReadOnlyCode(it, e.lang)
            files?.getOrNull()?.let { PluginFilesCode(it.brings) }
        }
    }

    if (asking) {
        val uses = code?.getOrNull()?.let { ScriptMeta.uses(it).toList() } ?: e.uses
        AccessDialog(
            "Install ${e.name}.${e.lang.ext}?",
            uses,
            "Install",
            hosts = code?.getOrNull()?.let(ScriptAccess::internetHelp),
            takesShares = code?.getOrNull()?.let(ScriptMeta::shares).orEmpty().isNotEmpty(),
            onDismiss = { asking = false }) { choices ->
            asking = false
            vm.scriptActions.installSharedScript(e, choices, serviceSeen = installSeen)
        }
    }
    if (confirmReplace) {
        ConfirmDialog(
            "Replace ${e.name}.${e.lang.ext}?",
            "Your copy differs from the shared one. Its code is replaced and your changes are lost. Export it first to keep a copy.",
            "Replace",
            onDismiss = { confirmReplace = false },
        ) {
            confirmReplace = false
            afterNotice { seen -> vm.scriptActions.installSharedScript(e, replace = true, serviceSeen = seen) }
        }
    }
}

/**
 * The sign that a list is being read, over its rows: Material's loading shape, in the middle. A
 * screen reader hears that something is in progress. Get plugins, Get shaders, Sources
 * and Usage use it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ListLoading() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { LoadingIndicator() }
}
