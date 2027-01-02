// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ServiceAsks
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.DownloadBar
import com.mtwabpin.kolahal.ui.LineWithPlace
import com.mtwabpin.kolahal.ui.SearchPageBack
import com.mtwabpin.kolahal.ui.SheetTitle
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.OnSettled
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.placeOf
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberDownload
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.resultOf
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.shaders.ShaderPage
import com.mtwabpin.kolahal.ui.shaders.SharedShaderPage
import com.mtwabpin.kolahal.ui.SheetCloser
import com.mtwabpin.kolahal.ui.SheetPager
import com.mtwabpin.kolahal.ui.WrapRow
import com.mtwabpin.kolahal.ui.wordsAtStart
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes

/** Keeps the filters over a rotation, and while another page is over this one. */
private val FILTERS = listSaver<SharedFilters, String>(
    save = { listOf(it.kind?.name.orEmpty(), it.standing?.name.orEmpty()) + it.tags },
    restore = { saved ->
        SharedFilters(
            SharedKind.entries.firstOrNull { it.name == saved[0] },
            SharedFilter.entries.firstOrNull { it.name == saved[1] },
            saved.drop(2),
        )
    },
)

/**
 * Get more: the plugins and the shaders shared in Kolahal's own sources and in those you added, in one list. It is the one
 * place Kolahal gets them from; none come with it. Kolahal's templates are under New plugin instead
 * ([ScriptCatalog.Listing.offered]). Get plugins and Get shaders both open it, with the filter of their [kind] on.
 * - Chips under the search narrow the list ([GetMoreList]): Plugins or Shaders, where each stands, what they are. With none
 *   on, everything shows. When the search finds more of the other kind, a line under the rows says so and shows them.
 * - Each row has one button, Install, Update or Uninstall ([RowButton]), which acts at one tap. A plugin that needs your word
 *   asks once, on one sheet ([InstallSheet]), and one you uninstall asks first, as Delete on its own sheet does
 *   ([DeleteDialog]). The message after an uninstall offers Undo.
 * - A tap on the row opens its sheet: what it does, what a plugin uses, and its code. There you choose what a plugin may use
 *   as you install it. A swipe sideways on it shows the next one of the list or the one before.
 * - The lists are read only when this screen opens (each kept for an hour) or on refresh. A source
 *   that can't be read says why, and the others still show. Offline, the lists read before show ([SharedFailures]).
 * - Sources, in the bar at the bottom beside Refresh, adds and removes sources.
 */
@Composable
internal fun GetMoreScreen(vm: TerminalViewModel, kind: SharedKind) {
    val shared by vm.scriptActions.sharedScripts.collectAsStateWithLifecycle()
    val scripts by vm.scriptList.collectAsStateWithLifecycle()
    val shaderFiles by Shaders.version.collectAsStateWithLifecycle()
    val getting by vm.scriptActions.getting.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filters by rememberSaveable(stateSaver = FILTERS) { mutableStateOf(SharedFilters(kind)) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    // The plugin that Uninstall asks about, by its name.
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    SearchPageBack(query, onEmpty = { query = "" }, onBack = vm::closeScreen)

    // The state of each: installed, edited, has an update, and so on. The name checks read the app list and the
    // shaders' states read their files, so this runs off the main thread.
    val pluginStates by produceIo(emptyMap<String, SharedState>(), shared.entries, scripts, what = "Reading the shared plugins") {
        val catalog = vm.scriptActions.scriptCatalog
        shared.entries.associate { e ->
            val state = catalog.state(e, scripts)
            e.key to SharedState(state, takenBy(state, e, catalog.installedFrom(e.name)))
        }
    }
    val shaderStates by produceIo(emptyMap<String, SharedState>(), shared.shaders, shaderFiles, what = "Reading the shared shaders") {
        shared.shaders.associate { e ->
            val (state, taken) = vm.shaderActions.state(e)
            e.key to SharedState(state, takenBy(state, e, vm.shaderActions.installedFrom(e.name)), taken)
        }
    }
    val states = remember(pluginStates, shaderStates) { pluginStates + shaderStates }
    val ready = (pluginStates.isNotEmpty() || shared.entries.isEmpty()) && (shaderStates.isNotEmpty() || shared.shaders.isEmpty())
    val all = remember(shared.sources) { sharedList(shared.sources) }
    val list = remember(all, states, ready, query) { GetMoreList(all, states, ready, query) }
    // The rows of a filter that goes by where each stands, as last shown. They stay while a sheet is open, so updating one
    // under Updates doesn't take it away, and while the states are read again after a rotation, so the list keeps its place.
    var rows by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val held = !ready || open != null
    val shown = remember(list, filters, held, rows) { list.shown(filters, also = if (held) rows else emptyList()) }
    LaunchedEffect(list, filters, held) {
        if (held) return@LaunchedEffect
        filters = list.settled(filters)
        rows = if (filters.standing == null) emptyList() else list.shown(filters).map { it.key }
    }
    val chips = remember(list, filters) { list.chips(filters) }
    val elsewhere = remember(list, filters) { list.elsewhere(filters) }
    val added = shared.sources.count { !it.source.builtIn }
    val names = remember(scripts, shaderFiles) { scripts.mapTo(HashSet()) { it.name } to Shaders.names.toSet() }

    fun get(e: ScriptSources.Listed) = when (e) {
        is ScriptCatalog.Entry -> vm.scriptActions.getShared(e)
        is SharedShader -> vm.shaderActions.install(e)
        else -> Unit
    }

    // A shader goes at once, as nothing of it is lost.
    fun uninstall(e: ScriptSources.Listed) {
        if (e is SharedShader) vm.shaderActions.uninstall(listOf(e.name)) else removing = e.name
    }

    GuiTheme {
        val snackbar = rememberNoticeSnackbar(vm)
        val wordsRoom = rememberWordsRoom()

        GuiListPage(
            title = { Text("Get more") },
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
            if (all.isNotEmpty()) animatedItem(key = "chips") { SharedChips(chips) { rows = emptyList(); filters = it } }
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
                val here = e.name in (if (e is SharedShader) names.second else names.first)
                val busy = e.key in getting || state?.state == ScriptCatalog.State.NOT_INSTALLED && here
                SharedRow(
                    e, state, busy, named = filters.kind == null, wordsRoom, i, shown.size,
                    onGet = { get(e) },
                    onUninstall = { uninstall(e) },
                ) { open = e.key }
            }
            if (!shared.loading && ready && shown.isEmpty() && shared.failed.isEmpty()) {
                val narrowed = query.isNotBlank() || filters.standing != null || filters.tags.isNotEmpty()
                animatedItem(key = "none") {
                    NoMatchNote(list.nothing(filters), onShowAll = if (!narrowed) null else ({ query = ""; filters = SharedFilters(filters.kind) }))
                }
            }
            elsewhere?.let { (text, there) ->
                animatedItem(key = "elsewhere") {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { filters = there }) { Text(text) }
                }
            }
            animatedItem(key = "about") { PageHint(aboutShared(filters.kind, added)) }
        }

        // The sheet goes through the list as it shows; a swipe makes the one it rests on
        // the one open, so the sheet stays on it when the list changes.
        open?.takeIf { key -> shown.any { it.key == key } }?.let { key ->
            SharedSheet(shown, key, onShow = { open = it.key }, onDismiss = { open = null }) { e, place, rests, closer ->
                // The sheet goes first: the question, and the message with Undo, are the page's.
                val onUninstall = { closer.close { uninstall(e) } }
                when (e) {
                    is ScriptCatalog.Entry -> SharedPage(vm, e, states[e.key], place, rests, onUninstall)
                    is SharedShader -> SharedShaderPage(vm.shaderActions, e, states[e.key], place, onUninstall)
                }
            }
        }

        removing?.let { name ->
            val s = scripts.firstOrNull { it.name == name }
            if (s == null) LaunchedEffect(name) { removing = null }
            else DeleteDialog(s, installed = true, onDismiss = { removing = null }) {
                removing = null
                vm.scriptActions.deleteScript(s, said = "Uninstalled")
            }
        }
    }
}

/** The other source that the name of [e] was installed [from], when that is why it is taken. */
private fun takenBy(state: ScriptCatalog.State, e: ScriptSources.Listed, from: String?): String? =
    from?.takeIf { state == ScriptCatalog.State.NAME_TAKEN && it != e.source }

/** The words under the list, for what the filter [kind] shows. [added]: how many sources the user added. */
private fun aboutShared(kind: SharedKind?, added: Int): String {
    val each = when (kind) {
        SharedKind.PLUGIN -> "Every plugin"
        SharedKind.SHADER -> "Every shader"
        null -> "Everything"
    }
    val several = kind?.label?.lowercase() ?: "plugins and shaders"
    return listOfNotNull(
        if (added == 0) "$each here is reviewed before it is added."
        else "$each in ${ScriptSources.OWN.joinToString(" and ") { it.name }} is reviewed before it is added. Kolahal doesn't check $several from sources you added.",
        "When you install a plugin, you allow what it asks to use; its Access switches change that later."
            .takeIf { kind != SharedKind.SHADER },
        "A shader can only change how the screen looks: it has no files and no network.".takeIf { kind != SharedKind.PLUGIN },
        "Share your own at github.com/mtwabpin/${ScriptCatalog.SOURCE}.",
    ).joinToString(" ")
}

/** A plugin's or a shader's file and what it does, in the list: `weather.lua · command · every 1h`, `rain.agsl · animated`. */
private fun sharedFile(e: ScriptSources.Listed): String = when (e) {
    is ScriptCatalog.Entry -> listOf("${e.name}.${e.lang.ext}", runs(e)).filter { it.isNotEmpty() }.joinToString(" · ")
    is SharedShader -> ShaderPage.fileLine(e)
    else -> e.name
}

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

/** The source to name for [e]: one the user added. Null for one of Kolahal's own. */
internal fun addedSource(e: ScriptSources.Listed): String? =
    e.source.takeUnless(ScriptSources::isOwn)

/** Under the title of Get more: where it all is shared, with how many sources the user [added]. */
internal fun sharedIn(added: Int): String =
    if (added == 0) "Plugins and shaders, shared on GitHub"
    else "Plugins and shaders, shared on GitHub and in ${ScriptSources.sourceCount(added)} you added"

/**
 * What Get more says when sources couldn't be read ([failed]), and Try again.
 * - GitHub can't be reached, as offline: one line. With lists read before it says so, and they show as usual.
 * - A source that gave no list: why, for each.
 */
@Composable
internal fun SharedFailures(failed: List<ScriptCatalog.Listing>, onRetry: () -> Unit) {
    val (unreached, wrong) = failed.partition { it.error == ScriptCatalog.UNREACHABLE }
    val nothing = unreached.any { it.readAt == null }
    val side = Modifier.padding(horizontal = 16.dp)
    Column(Modifier.padding(vertical = 8.dp).announced()) {
        if (unreached.isNotEmpty()) Text(
            if (nothing) UNREACHED else UNREACHED_KEPT,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = side,
        )
        wrong.forEach { l ->
            Text(
                "Can't read ${l.source.name}: ${l.error}",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = side,
            )
        }
        // The button's own padding puts its label where the lines above start.
        TextButton(shapes = ButtonDefaults.shapes(), onClick = onRetry) { Text("Try again") }
    }
}

/** Under the search when GitHub can't be reached, and no list was read before. */
internal const val UNREACHED = "Can't reach GitHub. Check your internet connection."

/** The same, over the list read before. */
internal const val UNREACHED_KEPT = "Can't reach GitHub. This is the list from before."

/** Why the code of a shared plugin or shader isn't shown. */
internal fun downloadFailed(e: Throwable): String =
    if (ScriptCatalog.unreachable(e)) UNREACHED else "Can't download it: ${e.message}"

/** Why what a sheet installs couldn't be downloaded ([failed]), and Try again: its button to install can't be tapped without it. */
@Composable
internal fun DownloadFailed(failed: Throwable, onRetry: () -> Unit) {
    Column {
        Text(downloadFailed(failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.announced())
        TextButton(shapes = ButtonDefaults.shapes(), onClick = onRetry, modifier = Modifier.wordsAtStart()) { Text("Try again") }
    }
}

/** Whether the sheet of one that stands at [state] has a button that needs its download ([SharedButtons]). */
internal fun needsDownload(state: ScriptCatalog.State?): Boolean = when (state) {
    null, ScriptCatalog.State.NOT_INSTALLED, ScriptCatalog.State.UPDATE_AVAILABLE, ScriptCatalog.State.MODIFIED -> true
    else -> false
}

/**
 * What the sheet of a shared script or shader offers, by where it stands ([state]).
 * - [version] and [requires] are its entry's; [taken] says why its name can't be used.
 * - [ready]: its code is downloaded and matches the list. Until then nothing can be tapped.
 * - [busy]: it is being installed or updated, which takes a while for a plugin with many files. The button says so.
 * - [installed]: what one that is installed and up to date has before Uninstall.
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
    onUninstall: () -> Unit,
    busy: Boolean = false,
    installed: @Composable () -> Unit = {},
) {
    WrapRow {
        when (state) {
            ScriptCatalog.State.NOT_INSTALLED, null -> Button(
                shapes = ButtonDefaults.shapes(),
                onClick = onInstall,
                enabled = ready && !busy,
            ) {
                IconLabel(R.drawable.ic_download, if (busy) "Installing" else INSTALL)
            }

            ScriptCatalog.State.UPDATE_AVAILABLE -> Button(
                shapes = ButtonDefaults.shapes(),
                onClick = onUpdate,
                enabled = ready && !busy
            ) {
                Text(if (busy) "Updating" else "$UPDATE to $version")
            }

            ScriptCatalog.State.MODIFIED -> ErrorTextButton(
                onClick = onReplace,
                modifier = Modifier.wordsAtStart(),
                enabled = ready && !busy
            ) {
                Text("Replace your edited copy")
            }

            ScriptCatalog.State.INSTALLED -> {
                installed()
                OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = onUninstall) { Text(UNINSTALL) }
            }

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
    // Its icon lines up with the facts above it (Runs, Uses, …).
    TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = { open = !open },
        modifier = Modifier.wordsAtStart().testTag("shared-code-toggle"),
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
 * The row of a shared plugin or shader, both alike: its file and what it does, its title, what it is, the source it is from
 * when you added that, and its button ([RowButton]) at the end; with large text under the words, which need the width.
 * [named]: both kinds show, so the small line on top begins with Plugin or Shader. [wordsRoom] is [rememberWordsRoom]'s.
 */
@Composable
private fun SharedRow(
    e: ScriptSources.Listed,
    shared: SharedState?,
    busy: Boolean,
    named: Boolean,
    wordsRoom: DpSize,
    index: Int,
    count: Int,
    onGet: () -> Unit,
    onUninstall: () -> Unit,
    onClick: () -> Unit
) {
    val under = largeText()
    val button: @Composable () -> Unit = { RowButton(e, shared, busy, wordsRoom, onGet, onUninstall) }
    SegmentedListItem(
        onClick = onClick,
        shapes = segShapes(index, count),
        colors = segColors(),
        overlineContent = {
            Text(
                listOfNotNull(e.kind.one.takeIf { named }, sharedFile(e), downloadSize(e, shared)).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Column(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
                // How far it is takes the description's place, so the row stays about as tall.
                val progress = rememberDownload(e.key)
                if (progress != null) DownloadBar(progress, Modifier.padding(top = 4.dp), accent = rowWords().accent)
                else Text(
                    listOfNotNull(
                        e.desc.ifBlank { null },
                        addedSource(e)?.let { "From $it" },
                    ).joinToString(" · "),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (under) button()
            }
        },
        trailingContent = if (under) null else button,
        // A screen reader says where it stands in full: "Update to 1.3", "Installed from gsowner/gsscripts".
        modifier = stateLabel(shared, e.version, e.requires)?.let { full ->
            Modifier.semantics { stateDescription = full }
        } ?: Modifier,
    ) { Text(e.title) }
}

private const val INSTALL = "Install"
private const val UPDATE = "Update"
private const val UNINSTALL = "Uninstall"

/** The words of a row's button. All rows' buttons are as wide as the longest of them. */
private val ROW_WORDS = listOf(INSTALL, UPDATE, UNINSTALL)

/** The room that any of [ROW_WORDS] fits in, measured once for the whole list: a row then lays out its own word alone. */
@Composable
private fun rememberWordsRoom(): DpSize {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelLarge
    return remember(measurer, density, style) {
        val sizes = ROW_WORDS.map { measurer.measure(it, style, maxLines = 1, softWrap = false).size }
        with(density) { DpSize(sizes.maxOf { it.width }.toDp(), sizes.maxOf { it.height }.toDp()) }
    }
}

/**
 * The button of a row: Install or Update ([onGet]), or Uninstall for one that is installed and up to date. While it is [busy]
 * it shows that it is working and is off. One whose data still comes can be uninstalled. Where there is nothing to do, why, in the same place ([shortStateLabel]).
 * A screen reader hears the title with the word. Until its state is read, only its room is there ([wordsRoom]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowButton(
    e: ScriptSources.Listed, shared: SharedState?, busy: Boolean, wordsRoom: DpSize, onGet: () -> Unit, onUninstall: () -> Unit,
) {
    val padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    val label: @Composable (String) -> Unit = { word ->
        Box(Modifier.sizeIn(minWidth = wordsRoom.width, minHeight = wordsRoom.height), contentAlignment = Alignment.Center) {
            if (busy && shared?.state != ScriptCatalog.State.INSTALLED) LoadingIndicator(Modifier.size(24.dp), color = LocalContentColor.current)
            else Text(word, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
    }
    val word = when (shared?.state) {
        ScriptCatalog.State.NOT_INSTALLED -> INSTALL
        ScriptCatalog.State.UPDATE_AVAILABLE -> UPDATE
        ScriptCatalog.State.INSTALLED -> UNINSTALL
        else -> return Box(Modifier.padding(padding)) {
            CompositionLocalProvider(LocalContentColor provides rowWords().grey) {
                label(shortStateLabel(shared, e.requires).orEmpty())
            }
        }
    }
    val says = when {
        !busy || word == UNINSTALL -> word
        word == INSTALL -> "Installing"
        else -> "Updating"
    }
    val modifier = Modifier
        .testTag(rowButtonTag(e.key))
        .semantics { contentDescription = "$says ${e.title}" }
    if (word == UNINSTALL) OutlinedButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onUninstall,
        contentPadding = padding,
        modifier = modifier,
    ) { label(word) }
    else FilledTonalButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onGet,
        enabled = !busy,
        contentPadding = padding,
        modifier = modifier,
    ) { label(word) }
}

/**
 * How much installing [e] downloads, with the data that its setup needs, on its row: "28 MB". Null below [SAYS_SIZE_FROM], for one that is
 * installed, and for a shader, which is small.
 */
private fun downloadSize(e: ScriptSources.Listed, shared: SharedState?): String? {
    if (e !is ScriptCatalog.Entry || shared?.state != ScriptCatalog.State.NOT_INSTALLED) return null
    return (e.files + e.data).distinctBy { it.sha256 }.sumOf { it.size }.takeIf { it >= SAYS_SIZE_FROM }?.let(PluginData::bytes)
}

private const val SAYS_SIZE_FROM = 1_000_000L

/** The button on the row of the one with [key] ([ScriptSources.Listed.key]). */
internal fun rowButtonTag(key: String) = "get-$key"

/** The row of [chips] under the search, which scrolls sideways where they don't fit. A tap on one gives the filters it leaves. */
@Composable
private fun SharedChips(chips: List<SharedChip>, onFilters: (SharedFilters) -> Unit) {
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
                onClick = { onFilters(c.tap) },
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

/** The page of the sheet of the one with [key] ([ScriptSources.Listed.key]). The pager keeps the pages beside the one shown, so tests look inside one. */
internal fun sharedPageTag(key: String) = "shared-page-$key"

/**
 * The sheet of the shared plugins and shaders [entries] (the list as it shows them, after the search and
 * the chips), open on the one keyed [shown].
 * - A swipe left shows the next one, a swipe right the one before, also in a right-to-left
 *   layout, as on a shader's sheet ([SheetPager]). [onShow] gets the one each swipe comes to
 *   rest on. The one shown stays by its key when [entries] change.
 * - Each [page] is the whole sheet of one, with its own download, buttons and dialogs: installing on
 *   one page leaves the others as they were. It gets where it is in the list ("3 of 40"), whether the sheet has come to
 *   rest on it, and what closes the sheet.
 * - The sheet is always as tall as it can be, so its height doesn't change under the finger.
 */
@Composable
private fun SharedSheet(
    entries: List<ScriptSources.Listed>,
    shown: String,
    onShow: (ScriptSources.Listed) -> Unit,
    onDismiss: () -> Unit,
    page: @Composable (ScriptSources.Listed, place: String?, rests: Boolean, closer: SheetCloser) -> Unit,
) {
    // The pager's count, its keys and its pages all read this one state, so they never disagree
    // for a frame while the list changes.
    val current by rememberUpdatedState(entries)
    // Not saved: [shown] (kept by the screen by key) says where to open.
    val pager = remember { PagerState(currentPage = entries.indexOfFirst { it.key == shown }.coerceAtLeast(0)) { current.size } }
    GuiSheet(onDismiss, sides = 0.dp) { closer ->
        OnSettled(pager) { page -> current.getOrNull(page)?.let(onShow) }
        SheetPager(
            pager,
            key = { current[it].key },
            modifier = Modifier
                .fillMaxHeight()
                .testTag(SHARED_PAGER_TAG),
        ) { index ->
            val rests by remember(index) { derivedStateOf { pager.settledPage == index } }
            current.getOrNull(index)?.let { e -> page(e, placeOf(index, current.size), rests, closer) }
        }
    }
}

/**
 * What a page of the sheet has for a script and for a shader alike: the [title], the [file] line with the [place] in the
 * list at its end, what it is ([about]), its [pictures], which go to the sheet's edges, then [facts], the code and whatever
 * else, which scroll. [actions], Install or Update, stay at its foot, in thumb reach.
 */
@Composable
internal fun SharedPageFrame(
    e: ScriptSources.Listed,
    title: String,
    file: String,
    about: String,
    place: String?,
    actions: @Composable () -> Unit,
    pictures: @Composable () -> Unit = {},
    facts: @Composable ColumnScope.() -> Unit,
) {
    val sides = Modifier.padding(horizontal = 24.dp)
    Column(
        Modifier
            .testTag(sharedPageTag(e.key))
            .fillMaxHeight()
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Column(sides) {
                SheetTitle(title)
                LineWithPlace(place, MaterialTheme.typography.bodyMedium) { modifier ->
                    Text(
                        file,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = modifier,
                    )
                }
                if (about.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(about, style = MaterialTheme.typography.bodyLarge)
                }
                Spacer(Modifier.height(12.dp))
            }
            pictures()
            Column(sides) { facts() }
            Spacer(Modifier.height(16.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 12.dp)
                .testTag("shared-actions"),
        ) { actions() }
    }
}

/** What a plugin's sheets say of the files it brings ([names]), after "Brings". Null for none. */
internal fun bringsWords(names: Collection<String>): String? {
    val web = names.count(PluginPack::isWeb)
    val modules = names.count(PluginPack::isModule)
    val shaders = names.size - web - modules
    return listOfNotNull(
        if (shaders > 0) "${ScriptSources.shaderCount(shaders)}, for its own page and pictures" else null,
        if (web > 0) "$web web ${if (web == 1) "file" else "files"}, for its own page" else null,
        if (modules > 0) "$modules more code ${if (modules == 1) "file" else "files"}" else null,
    ).takeIf { it.isNotEmpty() }?.joinToString("; ")
}

/**
 * One shared script's page of the sheet: what it is, its pictures, how it runs, what it uses, its code, and
 * Install, Update or Uninstall ([onUninstall]). [place] is where it is in the list ("3 of 40"). It scrolls on its own.
 * Its pictures load once the sheet [rests] on it.
 */
@Composable
private fun SharedPage(
    vm: TerminalViewModel,
    e: ScriptCatalog.Entry,
    shared: SharedState?,
    place: String?,
    rests: Boolean,
    onUninstall: () -> Unit,
) {
    val state = shared?.state
    var asking by remember(e.key) { mutableStateOf(false) }
    var confirmReplace by remember(e.key) { mutableStateOf(false) }
    // The service lines read in About this service before the access dialog, to remember with the install.
    var installSeen by remember(e.key) { mutableStateOf<String?>(null) }
    // Download the file and check it against the list, so the user can read it before installing.
    // The files it brings may be hundreds. They are downloaded as they are looked at, and all of them by the install.
    var tries by remember(e.key) { mutableIntStateOf(0) }
    val code by produceState<Result<String>?>(null, e.stamp, tries) {
        value = null
        value = resultOf { vm.scriptActions.sharedScriptCode(e) }
    }
    val getting by vm.scriptActions.getting.collectAsStateWithLifecycle()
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
            rememberDownload(e.key)?.let { DownloadBar(it, Modifier.padding(bottom = 12.dp)) }
            SharedButtons(
                state,
                e.version,
                e.requires,
                taken = shared?.takenBy?.let { "You installed ${e.name} from $it." }
                    ?: "One of your plugins, a command or an app already has the name ${e.name}.",
                ready = code?.isSuccess == true,
                busy = e.key in getting,
                onInstall = {
                    afterNotice { seen ->
                        installSeen = seen
                        if (ScriptAccess.asksAfterNotice(uses, seen)) asking = true
                        else vm.scriptActions.installSharedScript(e, uses.associateWith { true }, serviceSeen = seen)
                    }
                },
                onUpdate = { afterNotice { seen -> vm.scriptActions.installSharedScript(e, serviceSeen = seen) } },
                onReplace = { confirmReplace = true },
                onUninstall = onUninstall,
            )
        },
        pictures = { SharedPictures(vm.scriptActions.scriptCatalog, e, enabled = rests, tries) },
    ) {
        if (needsDownload(state)) code?.exceptionOrNull()?.let { failed -> DownloadFailed(failed) { tries++ } }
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
        downloadSize(e, shared)?.let { Fact("Downloads", it) }
        if (e.tags.isNotEmpty()) Fact("Tags", e.tags.joinToString(", "))
        addedSource(e)?.let { Fact("From", "$it, a source you added") }
        // Installed, it gets what you allow of its @uses items.
        if (text != null) PrivateOnlineWarning(ScriptAccess.privateWithInternet(uses), Modifier.padding(top = 8.dp))

        Spacer(Modifier.height(16.dp))
        SharedCode(code) {
            ReadOnlyCode(it, e.lang)
            PluginFilesCode(e.files.map { f -> f.name }, version = e.stamp) { name -> vm.scriptActions.sharedScriptFile(e, e.files.first { f -> f.name == name }) }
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
 * screen reader hears that something is in progress. Get more, Sources and Usage use it.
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
