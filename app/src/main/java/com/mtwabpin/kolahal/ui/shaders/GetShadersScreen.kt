// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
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
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.shader.SharedShaders
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.Notice
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.editor.Syntax
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.scripts.Fact
import com.mtwabpin.kolahal.ui.scripts.ListLoading
import com.mtwabpin.kolahal.ui.scripts.ReadOnlyCode
import com.mtwabpin.kolahal.ui.scripts.SharedButtons
import com.mtwabpin.kolahal.ui.scripts.SharedCode
import com.mtwabpin.kolahal.ui.scripts.SharedChip
import com.mtwabpin.kolahal.ui.scripts.SharedChips
import com.mtwabpin.kolahal.ui.scripts.SharedFailures
import com.mtwabpin.kolahal.ui.scripts.SharedFilter
import com.mtwabpin.kolahal.ui.scripts.SharedPageFrame
import com.mtwabpin.kolahal.ui.scripts.SharedSheet
import com.mtwabpin.kolahal.ui.scripts.SharedState
import com.mtwabpin.kolahal.ui.scripts.addedSource
import com.mtwabpin.kolahal.ui.scripts.chipLabel
import com.mtwabpin.kolahal.ui.scripts.key
import com.mtwabpin.kolahal.ui.scripts.sharedChips
import com.mtwabpin.kolahal.ui.scripts.sharedCounts
import com.mtwabpin.kolahal.ui.scripts.sharedFilter
import com.mtwabpin.kolahal.ui.scripts.sharedIn
import com.mtwabpin.kolahal.ui.scripts.sharedNoMatch
import com.mtwabpin.kolahal.ui.scripts.shortStateLabel
import com.mtwabpin.kolahal.ui.scripts.stateLabel
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.flow.StateFlow

/** Where a shared shader stands, and the sentence for why its name is taken, if it is. */
private data class ShaderState(val shared: SharedState, val taken: String?)

/**
 * Shaders → Get shaders: the shaders shared in kolahal-scripts and in the sources the
 * user added, as Get plugins does for plugins ([com.mtwabpin.kolahal.ui.scripts.GetScriptsScreen]): the same lists, the same
 * search, Refresh and Sources, and the same sheet, which a sideways
 * swipe takes to the next shader of the list or the one before. It is the one place shaders come from: none come with Kolahal.
 * - Each row has one button, Install, Update or Uninstall ([RowButton]), which acts at once with no question: nothing is lost, and
 *   a message offers Undo after Uninstall. A row where none applies says why ([shortStateLabel]).
 * - Chips under the search: All, Installed, Updates and Not installed ([SharedFilter]), then what the shaders are and their tags
 *   ([SharedShaderChips]). All of the chosen ones must match. All clears them.
 * - Each shader's sheet shows its code before Install; installing doesn't turn it on, and the sheet then offers Use.
 */
@Composable
fun GetShadersScreen(
    actions: ShaderActions,
    notice: StateFlow<Notice?>,
    open: (Screen) -> Unit,
    onBack: () -> Unit,
) {
    val shared by actions.shared.collectAsStateWithLifecycle()
    val files by Shaders.version.collectAsStateWithLifecycle()
    val settings by actions.settings.collectAsStateWithLifecycle()
    val problems by actions.problems.collectAsStateWithLifecycle()
    val entries = remember(shared) { shared.shaders }
    var query by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    // The chips chosen, and the shaders the list showed when the sheet opened: they stay in the list and on the sheet
    // while it is open, so updating one under Updates doesn't take it away.
    var chosen by rememberSaveable { mutableStateOf(SharedFilter.ALL) }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var kept by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val inUse = remember(settings, files) { actions.inUse() }
    PageBack(own = query.isNotEmpty()) { if (query.isNotEmpty()) query = "" else onBack() }

    // Where each stands: installed, edited, has an update, and so on. It reads the user's files.
    val states by produceIo(
        emptyMap<String, ShaderState>(),
        entries,
        files,
        what = "Reading the shared shaders"
    ) {
        entries.associate { e ->
            val (state, taken) = actions.state(e)
            val takenBy =
                if (state == ScriptCatalog.State.NAME_TAKEN) actions.installedFrom(e.name)
                    ?.takeIf { it != e.source } else null
            e.key to ShaderState(SharedState(state, takenBy), taken)
        }
    }
    val matched = remember(entries, query) { SharedShaders.found(entries, query) }
    val more = remember(entries, picked) { SharedShaderChips.of(entries, picked) }
    val passing = remember(matched, more, picked) { matched.filter { SharedShaderChips.keeps(it, more, picked) } }
    // The states are read off the main thread: until then no chip counts anything.
    val ready = states.isNotEmpty() || entries.isEmpty()
    val counts = remember(passing, states) { sharedCounts(passing.map { states[it.key]?.shared }) }
    val on = sharedFilter(chosen, counts, hold = !ready || query.isNotBlank() || picked.isNotEmpty() || details != null)
    // A chip that keeps nothing any more (the last update installed) gives way to All.
    LaunchedEffect(on) { if (on != chosen) chosen = on }
    val shown = remember(passing, states, on, kept) {
        passing.filter { on.keeps(states[it.key]?.shared) || it.key in kept }
    }
    val chips = remember(matched, more, picked, counts, states, on) {
        // All is on while no other chip is, and counts what the search finds.
        val all = SharedChip("all", chipLabel(SharedFilter.ALL, matched.size), on == SharedFilter.ALL && picked.isEmpty()) {
            chosen = SharedFilter.ALL
            picked = emptyList()
        }
        val standing = sharedChips(counts, on).filter { it != SharedFilter.ALL }.map { f ->
            SharedChip(f.name, chipLabel(f, counts[f] ?: 0), f == on) { chosen = if (f == on) SharedFilter.ALL else f }
        }
        val kinds = SharedShaderChips.counted(more, matched.filter { on.keeps(states[it.key]?.shared) }, picked).map { (c, count) ->
            SharedChip(c.id, "${c.label} · $count", c.id in picked) { picked = if (c.id in picked) picked - c.id else picked + c.id }
        }
        listOf(all) + standing + kinds
    }
    val added = shared.sources.count { !it.source.builtIn }

    GuiTheme {
        val snackbar = rememberNoticeSnackbar(notice)

        GuiListPage(
            title = { Text("Get shaders") },
            subtitle = { Text(sharedIn(added)) },
            onBack = onBack,
            snackbar = snackbar,
            actions = {
                LabeledIconButton(
                    R.drawable.ic_refresh,
                    "Refresh the list",
                    onClick = { actions.refreshShared() },
                    enabled = !shared.loading
                )
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { open(Screen.SCRIPT_SOURCES) }) { Text("Sources") }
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
            if (entries.isNotEmpty()) animatedItem(key = "chips") { SharedChips(chips) }
            if (shared.loading) animatedItem(key = "loading") {
                ListLoading()
            }
            if (!shared.loading && shared.failed.isNotEmpty()) {
                animatedItem(key = "error") {
                    SharedFailures(shared.failed) { actions.refreshShared() }
                }
            }
            animatedItemsIndexed(shown, key = { _, e -> e.key }) { i, e ->
                ShaderRowToGet(
                    e, states[e.key]?.shared, i, shown.size,
                    onGet = { actions.install(e) },
                    onUninstall = { actions.uninstall(listOf(e.name)) },
                ) {
                    kept = shown.map { it.key }
                    details = e.key
                }
            }
            if (!shared.loading && ready && shown.isEmpty() && shared.failed.isEmpty()) {
                animatedItem(key = "none") {
                    NoMatchNote(if (picked.isEmpty()) sharedNoMatch(query, on, "shader") else SharedShaderChips.noMatch(query))
                }
            }
            animatedItem(key = "about") {
                PageHint(
                    (if (added == 0) "Every shader here is reviewed before it is added. "
                    else "Every shader in ${ScriptCatalog.SOURCE} is reviewed before it is added. Kolahal doesn't check shaders from sources you added. ") +
                            "A shader can only change how the screen looks: it has no files and no network. " +
                            "Share your own at github.com/mtwabpin/${ScriptCatalog.SOURCE}.",
                )
            }
        }

        details?.takeIf { key -> shown.any { it.key == key } }?.let { key ->
            SharedSheet(shown, key, onShow = { details = it.key }, onDismiss = {
                details = null
                kept = emptyList()
            }) { e, place ->
                SharedShaderPage(actions, e, states[e.key], place, on = inUse == e.name, problem = problems[e.name])
            }
        }
    }
}

/**
 * One shared shader's row: its file and what it does, its title, what it is, the source it is from when the user added
 * that, and its button ([RowButton]) at the end; with large text under the words, which need the width.
 */
@Composable
private fun ShaderRowToGet(
    e: SharedShader,
    shared: SharedState?,
    index: Int,
    count: Int,
    onGet: () -> Unit,
    onUninstall: () -> Unit,
    onClick: () -> Unit,
) {
    val under = LocalDensity.current.fontScale > BESIDE_UP_TO
    val button: @Composable () -> Unit = { RowButton(e, shared, onGet, onUninstall) }
    SegmentedListItem(
        onClick = onClick,
        shapes = segShapes(index, count),
        colors = segColors(),
        overlineContent = {
            Text(
                ShaderPage.fileLine(e),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Column {
                Text(
                    listOfNotNull(e.desc.ifBlank { null }, addedSource(e)?.let { "From $it" }).joinToString(" · "),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (under) button()
            }
        },
        trailingContent = if (under) null else button,
        // A screen reader says where it stands in full: "Update to 1.3", "Installed from gsowner/gsscripts".
        modifier = stateLabel(shared, e.version, e.requires)?.let { full -> Modifier.semantics { stateDescription = full } } ?: Modifier,
    ) { Text(e.title) }
}

/** The largest text with which a row's button is beside the words. */
private const val BESIDE_UP_TO = 1.3f

/**
 * A row's one button: Install, Update, or Uninstall for one that is installed and up to date. All are as wide as the longest of the
 * words, so the buttons of the rows line up, and one stays in place as it changes. A screen reader hears the shader's
 * title with the word. Where none applies, why: it was edited, its name is taken, it needs a newer Kolahal. Nothing until its files are read.
 */
@Composable
private fun RowButton(e: SharedShader, shared: SharedState?, onGet: () -> Unit, onUninstall: () -> Unit) {
    val word = when (shared?.state) {
        null -> return
        ScriptCatalog.State.NOT_INSTALLED -> INSTALL
        ScriptCatalog.State.UPDATE_AVAILABLE -> UPDATE
        ScriptCatalog.State.INSTALLED -> UNINSTALL
        else -> return Text(
            shortStateLabel(shared, e.requires).orEmpty(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val modifier = Modifier
        .testTag("get ${e.name}")
        .semantics { contentDescription = "$word ${e.title}" }
    val label: @Composable () -> Unit = {
        Box(contentAlignment = Alignment.Center) {
            for (each in listOf(INSTALL, UPDATE, UNINSTALL)) if (each != word) Text(
                each,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .alpha(0f)
                    .clearAndSetSemantics {},
            )
            Text(word, maxLines = 1, softWrap = false)
        }
    }
    if (word == UNINSTALL) OutlinedButton(onClick = onUninstall, shapes = ButtonDefaults.shapes(), modifier = modifier) { label() }
    else FilledTonalButton(onClick = onGet, shapes = ButtonDefaults.shapes(), modifier = modifier) { label() }
}

private const val INSTALL = "Install"
private const val UPDATE = "Update"
private const val UNINSTALL = "Uninstall"

/**
 * One shared shader's page of the sheet: what it is, its code, and Install or Update. Once it is installed, it
 * offers Use, or Turn off while it is [on]. [problem] says why it couldn't be used. [place] is where it is in the
 * list ("3 of 40").
 */
@Composable
private fun SharedShaderPage(
    actions: ShaderActions,
    e: SharedShader,
    state: ShaderState?,
    place: String,
    on: Boolean,
    problem: String?,
) {
    var confirmReplace by remember(e.key) { mutableStateOf(false) }
    // Download the file and check it against the list, so the user can read it before installing.
    val code by produceState<Result<String>?>(null, e.sha256) {
        value = runCatching { actions.sharedCode(e) }
    }
    // The file says more than an older list does.
    val meta = remember(code) { code?.getOrNull()?.let(ShaderMeta::parse) }
    val once = e.once || meta?.once != null
    val suits = meta?.suits ?: e.suits

    SharedPageFrame(
        e, e.title,
        file = listOfNotNull(
            "${e.name}.${ShaderCatalog.EXT}",
            e.version.ifBlank { null }?.let { "v$it" },
            e.author.ifBlank { null }?.let { "by $it" }).joinToString(" · "),
        about = e.desc,
        place = place,
        actions = {
            SharedButtons(
                state?.shared?.state,
                e.version,
                e.requires,
                taken = "${state?.taken ?: "The name ${e.name} is taken"}.",
                ready = code?.isSuccess == true,
                onInstall = { actions.install(e) },
                onUpdate = { actions.install(e) },
                onReplace = { confirmReplace = true },
                installed = {
                    if (on) OutlinedButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { actions.off() }) { Text("Turn off") }
                    else if (once) Text("A one-off: 'shader play ${e.name}' plays it", style = MaterialTheme.typography.bodyMedium)
                    else Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { actions.use(e.name) },
                        enabled = Shaders.supported
                    ) { Text("Use") }
                },
            )
        },
    ) {
        val error = problem?.let { "Can't be used: $it" } ?: Shaders.NEEDS.takeIf { !Shaders.supported }
        error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Fact("Moves", if (e.animated) "yes" else "no")
        if (ShaderPage.usesTilt(e, code?.getOrNull())) Fact(ShaderPage.USES_TILT, "yes")
        SharedShaderChips.worksWellOver(suits)?.let { Fact("Works well over", it) }
        meta?.params?.takeIf { it.isNotEmpty() }?.let { params -> Fact("Adjustable", params.joinToString(", ") { it.title }) }
        if (e.license.isNotBlank()) Fact("License", e.license)
        if (e.tags.isNotEmpty()) Fact("Tags", e.tags.joinToString(", "))
        addedSource(e)?.let { Fact("From", "$it, a source you added") }

        Spacer(Modifier.height(16.dp))
        SharedCode(code) { ReadOnlyCode(it, Syntax.AGSL) }
    }

    if (confirmReplace) {
        ConfirmDialog(
            "Replace ${e.name}.${ShaderCatalog.EXT}?",
            "Your copy differs from the shared one. Its code is replaced and your changes are lost.",
            "Replace",
            onDismiss = { confirmReplace = false },
        ) { confirmReplace = false; actions.install(e, replace = true) }
    }
}
