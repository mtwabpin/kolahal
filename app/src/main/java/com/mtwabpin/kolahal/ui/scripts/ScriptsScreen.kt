// LAST_UPDATED: [2026-12-23 Wed 02:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.PlannedRun
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptLibrary
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.terminal.PluginSheetRequest
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ScriptActions
import com.mtwabpin.kolahal.terminal.ServiceAsks
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.rememberReveal
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItems
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.FeatureTabs
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.PageSearch
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.turned
import com.mtwabpin.kolahal.ui.settings.PLUGINS_CATEGORY
import com.mtwabpin.kolahal.ui.settings.applies
import com.mtwabpin.kolahal.ui.settings.categorySettings
import com.mtwabpin.kolahal.ui.settings.undoMessage
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToLong

internal val INTERVALS = listOf(
    0 to "Off",
    15 to "15 minutes",
    30 to "30 minutes",
    60 to "1 hour",
    180 to "3 hours",
    360 to "6 hours",
    720 to "12 hours",
    1440 to "1 day"
)

/**
 * A library script, and its state compared with the installed copy. [newer]: the
 * library has a newer version than the one the copy came from ([ScriptLibrary.hasNewer]).
 */
internal data class LibRow(
    val entry: ScriptLibrary.Entry,
    val state: ScriptLibrary.State,
    val newer: Boolean = false
)

/**
 * The library's scripts, each compared with [scripts]. Their files and directives come from assets
 * and are read off the main thread. The value is null until they are read, unless the last read
 * was for the same scripts ([keptLibraryRows]).
 * - They are compared again only when a script's name, language or code changed ([codesOf]), not
 *   at each run of a script.
 */
@Composable
internal fun rememberLibraryRows(
    vm: TerminalViewModel,
    scripts: List<Script>
): State<List<LibRow>?> {
    val library = vm.scriptActions.library
    return rememberRead(library to codesOf(scripts), keptLibraryRows) {
        runCatching {
            library.entries.map { e ->
                val state = library.state(e, scripts)
                LibRow(e, state, library.hasNewer(e, state))
            }
        }.getOrDefault(emptyList())
    }
}

/**
 * What a read off the main thread gave, and the key it was read for. It is kept while the page is
 * closed, so the page opens with it when the key is the same and draws its cards at once. Use it on
 * the main thread only.
 */
internal class KeptRead<K, V : Any> {
    private var key: K? = null
    private var value: V? = null

    /** The value read for [key], or null when there is none or the last read was for another key. */
    fun of(key: K): V? = value.takeIf { this.key == key }

    fun keep(key: K, value: V) {
        this.key = key
        this.value = value
    }
}

/**
 * [read] off the main thread, and again whenever [key] changes. The value is null until the first
 * read ends, unless [kept] has one for [key]. A new key keeps the old value until its own read ends.
 */
@Composable
internal fun <K, V : Any> rememberRead(key: K, kept: KeptRead<K, V>, read: () -> V): State<V?> =
    produceState(kept.of(key), key) {
        val v = withContext(Dispatchers.IO) { read() }
        kept.keep(key, v)
        value = v
    }

private val keptLibraryRows =
    KeptRead<Pair<ScriptLibrary, List<Triple<String, ScriptLang, String>>>, List<LibRow>>()

/** The copies from Get more scripts, as the Plugins tab last read them. */
private val keptShared = KeptRead<List<Triple<String, ScriptLang, String>>, Map<String, SharedCopy>>()

/**
 * The secrets the Plugins tab last read: for the store, the id, name and code of each script, and
 * [ScriptActions.secretsVersion], which counts from 0 again with each store.
 */
private val keptSecrets =
    KeptRead<Triple<SecretStore, List<Triple<Long, String, String>>, Int>, SecretsRead>()

/**
 * The secrets read for the scripts with [ids]: [names] has those of each script that declares any.
 * A card waits until its script is among [ids], so a missing key shows on its first frame.
 */
internal class SecretsRead(val ids: Set<Long>, val names: Map<Long, SecretNames>)

/**
 * The name, language and code of each of [scripts]: what a copy is compared by. A run changes none
 * of them, so work keyed on this (keys are compared by value) is not done again after a run.
 */
@Composable
internal fun codesOf(scripts: List<Script>): List<Triple<String, ScriptLang, String>> =
    remember(scripts) { scripts.map { Triple(it.name, it.lang, it.code) } }

/**
 * A library or shared copy, compared with where it came from.
 * - [edited]: you changed its code since it was installed, so Update or Reset asks first.
 * - [lib]: the library script, for a library copy.
 * - [shared]: the shared script in the list kept from Get more scripts, for a shared copy. Null when
 *   the list isn't kept or no longer has it.
 * - [from]: the source of a shared copy ([ScriptCatalog.Copy.source]).
 */
internal data class ScriptCopy(
    val source: ScriptSource,
    val state: CopyState,
    val edited: Boolean,
    val lib: LibRow? = null,
    val shared: ScriptCatalog.Entry? = null,
    val from: String? = null,
) {
    /** The source to name on its card and sheet: one the user added. Null for kolahal-scripts, which is "shared". */
    val addedSource: String? get() = from?.takeIf { source == ScriptSource.SHARED && it != ScriptCatalog.SOURCE }

    /** Whether Update or Reset can bring the source's version: the copy differs, and the source is known. */
    val canRestore get() = state != CopyState.UP_TO_DATE && (lib != null || shared != null)

    /** What [ScriptActions.restore] needs to bring [s] to the source's version. */
    fun restore(s: Script) = ScriptActions.Restore(s, library = lib?.entry, shared = shared)

    companion object {
        /** A library copy of [lib]'s script. */
        fun of(lib: LibRow): ScriptCopy {
            val edited = lib.state == ScriptLibrary.State.MODIFIED
            return ScriptCopy(
                ScriptSource.LIBRARY,
                CopyState.of(newer = lib.newer, edited = edited),
                edited,
                lib = lib
            )
        }

        /** A copy from Get more scripts. */
        fun of(shared: SharedCopy) =
            ScriptCopy(
                ScriptSource.SHARED,
                CopyState.of(newer = shared.copy.newer, edited = shared.copy.edited),
                shared.copy.edited,
                shared = shared.entry,
                from = shared.copy.source
            )
    }
}

/** A shared copy: what is known of it, and its entry in the kept list (null if none). */
internal data class SharedCopy(val copy: ScriptCatalog.Copy, val entry: ScriptCatalog.Entry?)

/** Facts read from a script's code, for its card and the filters. They are read once per version of the code. */
internal class ScriptCode(code: String, name: String) {
    // Read once per code for every screen and check ([ScriptMeta.parse]).
    private val p = ScriptMeta.parse(code)
    val title = p.title
    val desc = p.description
    val author = p.author
    val isCommand = p.isCommand
    val isScreen = p.isScreen
    val usage = if (isCommand) p.usage(name) else null
    val events = p.events
    val uses = p.uses
    val secrets = p.secrets
    val notifies = p.postsNotifications

    /** It has a widget, or a page: its sheet has their switches ([com.mtwabpin.kolahal.script.PluginParts]). */
    val hasWidget = p.widget != null
    val hasPage = p.hasPage
    val shares = p.shares.isNotEmpty()

    /** Whether it uses the internet and a status line ([ScriptAccess.base]). */
    val base = ScriptAccess.base(code).toSet()

    /** The items its sheet and expanded card list: first its access, then its events ([ScriptAccess.switchable]). */
    val accessItems = ScriptAccess.switchable(code)

    /** `@version`. Only the script's sheet shows it, so it is read when the sheet first asks. */
    val version get() = p.version
}

/**
 * The [ScriptCode] of each script as last shown, keyed by name and code. It is kept while the page
 * is closed: the editor replaces the page, and without this cache every script would be read again
 * after a save. Use it on the main thread only.
 */
private val keptCodes = HashMap<Pair<String, String>, ScriptCode>()

/** The data a script's card and sheet show, and the filters match against. */
internal class ScriptInfo(val script: Script, private val code: ScriptCode) {
    val title = code.title
    val desc = code.desc
    val author = code.author
    val version get() = code.version
    val isCommand = code.isCommand

    /** It has a screen of its own: a command, with no timer, event or widget ([ScriptMeta.isScreen]). */
    val isScreen = code.isScreen
    val usage = code.usage
    val events = code.events
    val uses = code.uses
    val timed = script.intervalMin > 0 || script.atTimes.isNotEmpty()
    val secrets = code.secrets
    val notifies = code.notifies
    val hasWidget = code.hasWidget
    val hasPage = code.hasPage

    /** It takes what you share with it (`@share`). */
    val shares = code.shares
    val grants = script.grants
    val accessItems = code.accessItems

    /** The private items it may read while it may use the internet too: its card is marked and its sheet warns ([ScriptAccess.privateWithInternet]). */
    val privateOnline = ScriptAccess.privateWithInternet(grants)
}

/** A script's `@secret` names, split into those with no value yet and those that are set. Both keep the declared order. */
internal class SecretNames(val missing: List<String>, val set: List<String>)

/**
 * The script manager in the Scripts tab (Material 3 Expressive). It shows one card per script.
 * - In the title row: Filters (a sheet of chips, with a count of those on), Sort and Show details.
 *   The search is behind its button over Add script. The chips that are on show above the cards,
 *   each with ×, and so does a sort other than Name.
 * - A note when Kolahal updated library scripts by itself, and a banner when copies differ from
 *   the library or the shared version, with Review and Update all.
 * - A compact card shows the title, how it runs and its last run on one line, and a pill for what
 *   needs doing: Update, Reset or Add key.
 * - An expanded card also shows the status line and description, a line for each problem (with
 *   its fix), and lines with an icon: when it runs, its usage and its access.
 * - Add script offers new, library, shared and imported scripts.
 * - Tapping a card opens the script's sheet, where left and right swipe to the others in the list's order.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptsScreen(vm: TerminalViewModel) {
    val scripts by vm.scriptList.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val notes by vm.scriptActions.pageNotes.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var sheetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var consentFor by remember { mutableStateOf<Script?>(null) }
    // The service lines read in About this service before the access dialog, to remember once it is answered.
    var consentSeen by remember { mutableStateOf<String?>(null) }
    // The script whose copy shows a dialog, and which one: the question before Update or Reset
    // (its edits would be lost), or Compare (next to its library version).
    var copyDialog by remember { mutableStateOf<Pair<Long, CopyDialog>?>(null) }
    var updatingAll by remember { mutableStateOf(false) }
    // The script and the secret that Add key sets.
    var addingKey by remember { mutableStateOf<Pair<Long, String>?>(null) }
    // The filter chips that are on (ScriptFilters ids), the sort and the search. They survive rotation,
    // and another page in front (the pages' window's saveable state holder), until the page leaves the stack.
    var filters by rememberSaveable { mutableStateOf(listOf<String>()) }
    var sortName by rememberSaveable { mutableStateOf(ScriptSort.NAME.name) }
    var query by rememberSaveable { mutableStateOf("") }
    var filtering by rememberSaveable { mutableStateOf(false) }
    // Details: whether all cards are open or closed, and the cards the user toggled after that.
    var expandAll by rememberSaveable { mutableStateOf(false) }
    var flipped by rememberSaveable { mutableStateOf(listOf<Long>()) }
    // `gui plugins <name>` opens the tab with that plugin's sheet, over the whole list.
    val asked by PluginSheetRequest.plugin.collectAsStateWithLifecycle()
    LaunchedEffect(asked) {
        val id = asked ?: return@LaunchedEffect
        query = ""
        filters = emptyList()
        sheetId = id
        PluginSheetRequest.take()
    }
    val sort = runCatching { ScriptSort.valueOf(sortName) }.getOrDefault(ScriptSort.NAME)
    PageBack(own = query.isNotEmpty()) {
        when {
            query.isNotEmpty() -> query = ""
            else -> vm.closeScreen()
        }
    }
    LaunchedEffect(vm) { vm.scriptActions.loadPageNotes() }
    // The plugin settings, shown under the plugins. They are read here, not inside the list's content.
    val configVersion = vm.config.version.collectAsStateWithLifecycle()
    val applicable by remember {
        derivedStateOf {
            configVersion.value; Keys.ALL.filterTo(HashSet()) { applies(it, vm.config) }
        }
    }

    // Switching a script on shows About this service first, when it is due ([ServiceAsks.before]). Then, if
    // the script declares access that nobody has allowed yet, it asks for that. All access is on in that dialog.
    // Cancel in either leaves it off.
    fun setEnabled(s: Script, on: Boolean) {
        if (!on) return vm.scriptActions.setScriptEnabled(s, false)
        ServiceAsks.before(s.name, s.code, s.serviceSeen) { seen ->
            if (s.grants.undecided.isNotEmpty()) {
                consentSeen = seen
                consentFor = s
            } else vm.scriptActions.setScriptEnabled(s, true, seen)
        }
    }

    // Update or Reset. An edited copy loses its edits, so it asks first. An unedited one has nothing to lose: Undo is enough.
    fun restore(s: Script, copy: ScriptCopy) =
        restoreCopy(vm, s, copy) { copyDialog = s.id to CopyDialog.CONFIRM }

    val library by rememberLibraryRows(vm, scripts)
    val libByName = remember(library) { library.orEmpty().associateBy { it.entry.name } }
    // Copies from Get more scripts. The newest versions come from its kept list, so nothing is downloaded here.
    val sharedRead by rememberRead(codesOf(scripts), keptShared) {
        val catalog = vm.scriptActions.scriptCatalog
        ScriptPage.sharedCopies(
            scripts,
            latest = runCatching { catalog.cached().orEmpty() }.getOrDefault(emptyList()),
            sourceOf = catalog::installedFrom,
            copyOf = catalog::copy
        )
    }
    val shared = sharedRead.orEmpty()

    // What the page works out from here on is in ScriptPage (plain functions, with JVM tests).
    // The list is rebuilt when a script runs (its last run changes) or is saved. Only code that
    // changed is read again, also after the page was closed.
    val lastInfos = remember { arrayOf(emptyList<ScriptInfo>()) }
    val infos = remember(scripts) {
        ScriptPage.infos(scripts, keptCodes, lastInfos[0]).also { lastInfos[0] = it }
    }
    // Library copies (the same name and language as a library script), then copies from Get more scripts. The rest are yours.
    // A copy that compares as before keeps its object, so its card is not drawn again.
    val lastCopies = remember { arrayOf(emptyMap<Long, ScriptCopy?>()) }
    val copies = remember(infos, libByName, shared) {
        ScriptPage.keepingEqual(ScriptPage.copies(infos, libByName, shared), lastCopies[0])
            .also { lastCopies[0] = it }
    }
    // Declared secrets with and without a value, by script id. The lists stay the same when the
    // page is rebuilt, so a card can skip recomposition when nothing of its own changed.
    // By id, not by name: a script renamed on its sheet keeps its lists until they are read again.
    // They are read again only when a script's id, name or code changed, or a secret was set.
    val secretsVersion by vm.scriptActions.secretsVersion.collectAsStateWithLifecycle()
    val secretsKey = remember(infos, secretsVersion) {
        Triple(
            vm.scriptActions.secretStore,
            infos.map { Triple(it.script.id, it.script.name, it.script.code) },
            secretsVersion
        )
    }
    val secretsRead by rememberRead(secretsKey, keptSecrets) {
        SecretsRead(
            infos.mapTo(HashSet()) { it.script.id },
            ScriptPage.secretNames(infos, isSet = vm.scriptActions::secretsSet)
        )
    }
    val secretNames = secretsRead?.names.orEmpty()
    // The next run each plugin set for itself, for the cards: one query for all of them. Read again when a
    // plugin changes or has run, and when a run is cancelled on a sheet.
    val plannedVersion by vm.scriptActions.plannedVersion.collectAsStateWithLifecycle()
    val pageContext = LocalContext.current.applicationContext
    val planned by produceIo(emptyMap<Long, PlannedRun>(), scripts, plannedVersion, what = "Reading the runs plugins set") {
        PlannedRuns.next(pageContext)
    }
    // The folder of each plugin that has files. Read again when a plugin changes or has run, and when one gets a folder.
    val folderVersion by vm.scriptActions.folderVersion.collectAsStateWithLifecycle()
    val folders by produceIo<Map<Long, PluginFolder>?>(null, scripts, folderVersion, what = "Reading the folders of plugins") {
        readFolders(pageContext, infos.filter { PluginFolders.USES in it.uses }.map { it.script.id })
    }
    // The list waits for what its cards and the notes above them show, so nothing moves once it is
    // drawn: the library, the shared copies, the notes and the secrets (a card that needs a key says
    // so). A script added later waits for its secrets in the same way.
    val loaded = library != null && sharedRead != null && notes != null && secretsRead != null
    // The library copies Kolahal updated by itself, while the note about them shows. Only those that are still here count.
    val selfUpdate = notes?.selfUpdate
    val selfUpdated = remember(selfUpdate, scripts) {
        ScriptPage.selfUpdated(
            selfUpdate?.names.orEmpty(),
            scripts
        )
    }
    val facts = remember(infos, copies, secretNames, shared, selfUpdated) {
        ScriptPage.facts(
            infos,
            copies,
            secretNames,
            shared,
            selfUpdated
        )
    }
    val infoByName = remember(infos) { infos.associateBy { it.script.name } }
    // Only chips this version has: a saved id of an older one is left out.
    val chosen = remember(filters) { ScriptFilters.known(filters) }
    val found = remember(facts, query) { facts.filter { ScriptFilters.found(it, query) } }
    // Names only: facts are compared by value, so a change they don't hold (an access switch) keeps them
    // equal. The cards must still get the scripts as they are now.
    val shownNames = remember(
        found,
        chosen,
        sort
    ) {
        ScriptFilters.sorted(found.filter { ScriptFilters.matches(it, chosen) }, sort)
            .map { it.name }
    }
    val shown = shownNames.mapNotNull { infoByName[it] }
    // Copies that differ from where they came from, for the banner. It stays closed while the user closed it for these same ones.
    val differing = remember(infos, copies) { ScriptPage.differing(infos, copies) }
    val signature = ScriptPage.bannerSignature(differing)
    val showBanner = notes != null && ScriptPage.bannerShows(signature, notes?.bannerHiddenFor)

    GuiTheme {
        val snackbar = rememberNoticeSnackbar(vm)
        val reveal = rememberReveal(loaded)
        // "Reset …" with Undo, after the plugin setting is reset to its default.
        val undo = undoMessage(rememberCoroutineScope(), snackbar)

        GuiListPage(
            title = { Text("Plugins") },
            // One line at the top, as on the other tabs: the count line over the cards says how many there are.
            subtitle = null,
            onBack = vm::closeScreen,
            snackbar = snackbar,
            actions = {
                if (scripts.isNotEmpty()) FilterAndSort(
                    chosen.size,
                    onFilters = { filtering = true },
                    sort,
                ) { sortName = it.name }
                // The arrow turns as the cards open or close, as each card's own does.
                LabeledIconButton(
                    R.drawable.ic_expand_more,
                    if (expandAll) "Hide details" else "Show details",
                    onClick = { expandAll = !expandAll; flipped = emptyList() },
                    iconModifier = Modifier.turned(expandAll),
                )
            },
            floatingActionButton = {
                SmallExtendedFloatingActionButton(
                    onClick = { adding = true },
                    icon = { Icon(painterResource(R.drawable.ic_add), "Add plugin") },
                    text = { Text("Add plugin") },
                )
            },
            search = if (scripts.isNotEmpty()) PageSearch(query, { query = it }, "Search plugins", "script-search") else null,
            tabs = { FeatureTabs(vm, Screen.SCRIPTS) },
            onTabSwipe = { next -> vm.swipeTab(Screen.SCRIPTS, next) },
            top = 0.dp,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            // The cards fade in once read, the first time the page opens.
            listModifier = Modifier.graphicsLayer { alpha = reveal.value },
        ) {
            if (!loaded) return@GuiListPage
            // The chips that are on, and the sort when it isn't Name: a list in another order says so, and × puts it back.
            if (chosen.isNotEmpty() || (scripts.isNotEmpty() && sort != ScriptSort.NAME)) {
                animatedItem(key = "chosen") {
                    ChosenFilters(
                        chosen,
                        selfUpdate?.version,
                        sort,
                        onDefaultSort = { sortName = ScriptSort.NAME.name },
                        onRemove = { id -> filters = filters - id }) { filters = emptyList() }
                }
            }
            if (selfUpdate != null && selfUpdated.isNotEmpty()) {
                animatedItem(key = "self-updated") {
                    SelfUpdateNote(
                        selfUpdate.version,
                        selfUpdated.size,
                        onShow = { filters = listOf(ScriptFilters.SELF_UPDATED) },
                        onClose = {
                            filters = filters - ScriptFilters.SELF_UPDATED
                            vm.scriptActions.dismissSelfUpdate()
                        },
                    )
                }
            }
            if (showBanner) {
                animatedItem(key = "banner") {
                    CopiesBanner(
                        newer = differing.count { it.second.state == CopyState.NEW_VERSION },
                        edited = differing.count { it.second.state == CopyState.EDITED },
                        canUpdate = differing.any { it.second.canRestore },
                        onReview = { filters = ScriptFilters.review(filters.toSet()).toList() },
                        onUpdateAll = { updatingAll = true },
                        onHide = { vm.scriptActions.hideBanner(ScriptPage.hiddenText(signature)) },
                    )
                }
            }
            if (scripts.isNotEmpty()) animatedItem(key = "count") {
                CountLine(
                    shown.size,
                    scripts.size,
                    sort.takeIf { it == ScriptSort.NAME }
                )
            }
            when {
                scripts.isEmpty() -> animatedItem(key = "empty") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        EmptyNote(
                            "No plugins yet. Write one, add one from the library, get a shared one, or import a file.",
                            top = 24.dp,
                            bottom = 0.dp
                        )
                        ActionGroup(
                            addActions(
                                vm,
                                onNew = { creating = true },
                                onImportFiles = vm::requestScriptImport
                            )
                        )
                    }
                }

                shown.isEmpty() -> animatedItem(key = "nomatch") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            "No plugin matches",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            shapes = ButtonDefaults.shapes(),
                            onClick = { filters = emptyList(); query = "" }) { Text("Show all") }
                    }
                }

                else -> animatedItems(
                    shown.filter { it.script.id in secretsRead?.ids.orEmpty() },
                    key = { it.script.id }) { info ->
                    val s = info.script
                    val copy = copies[s.id]
                    ScriptCard(
                        info,
                        line = statuses[s.name],
                        missingKeys = secretNames[s.id]?.missing.orEmpty(),
                        planned = planned[s.id]?.at,
                        folders = folders,
                        expanded = expandAll != (s.id in flipped),
                        copy = copy,
                        selfUpdatedIn = selfUpdate?.version?.takeIf { s.name in selfUpdated },
                        ttyOnly = info.isScreen && !HomeStyles.ttyNow(vm.config),
                        onExpand = {
                            flipped = if (s.id in flipped) flipped - s.id else flipped + s.id
                        },
                        onClick = { sheetId = s.id },
                        onEnabled = { setEnabled(s, it) },
                        onRun = { vm.scriptActions.runScriptNow(s) },
                        onAccess = { item, on -> vm.scriptActions.setScriptAccess(s, item, on) },
                        onNotify = { vm.scriptActions.setScriptNotify(s, it) },
                        onCompare = { copyDialog = s.id to CopyDialog.COMPARE },
                        onRestore = { copy?.let { restore(s, it) } },
                        onAddKey = { name -> addingKey = s.id to name },
                        onPickFolder = { vm.scriptActions.pickPluginFolder(s) },
                    )
                }
            }
            if (scripts.isNotEmpty()) {
                animatedItem(key = "hint") {
                    PageHint(
                        "Tap a plugin for its timers, access, code and more. The arrow shows its details here.",
                        top = 4.dp
                    )
                }
            }
            // The plugin settings are here, under the plugins, as the Feeds tab has its own. Settings search finds them too.
            categorySettings(vm, PLUGINS_CATEGORY, configVersion, applicable, undo)
        }

        // The sheet shows what the page already read: the scripts' info and which of their secrets are set.
        // Its pages are the plugins as the list shows them. The one shown stays among them, where the sort
        // puts it, when a change made on its page takes it out of the list (switched off under a chip for
        // those on): it goes once a swipe leaves it. Deleted, it closes the sheet.
        val sheetInfo = sheetId?.let { id -> infos.firstOrNull { it.script.id == id } }
        if (sheetInfo != null) {
            val sheetName = sheetInfo.script.name
            val pageNames = remember(shownNames, sheetName, facts, sort) {
                if (sheetName in shownNames) shownNames
                else {
                    val keep = shownNames.toHashSet() + sheetName
                    ScriptFilters.sorted(facts.filter { it.name in keep }, sort).map { it.name }
                }
            }
            ScriptSheet(
                vm,
                pageNames.mapNotNull { infoByName[it] },
                sheetInfo.script.id,
                secretNames,
                copies,
                folders,
                onShow = { sheetId = it.id },
                onEnabled = { s, on -> setEnabled(s, on) },
                onDismiss = { sheetId = null },
                onEdit = { s -> sheetId = null; vm.openEditor(s) },
                onExport = { vm.requestScriptExport(it) },
            )
        }

        if (filtering) {
            FilterSheet(
                groups = ScriptFilters.sheetGroups(facts, chosen),
                counts = ScriptFilters.counts(found, chosen),
                chosen = chosen,
                shown = shown.size,
                onToggle = { id -> filters = if (id in chosen) filters - id else filters + id },
                onClear = { filters = emptyList() },
                onDismiss = { filtering = false },
            )
        }

        if (adding) {
            // A choice slides the sheet down before it runs: New plugin's dialog opens after it has gone.
            val closer = rememberSheetCloser({ adding = false }, rememberModalBottomSheetState())
            ModalBottomSheet(
                onDismissRequest = closer::dismissRequest,
                sheetState = closer.state,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                dragHandle = { Box(closer.top) { BottomSheetDefaults.DragHandle() } },
            ) {
                DialogBars()
                Column(
                    Modifier
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                ) {
                    ActionGroup(
                        addActions(
                            vm,
                            onNew = { creating = true },
                            onImportFiles = { vm.requestScriptImport() },
                            close = closer::close)
                    )
                }
            }
        }

        copyDialog?.let { (id, dialog) ->
            scripts.firstOrNull { it.id == id }?.let { s ->
                CopyDialogs(
                    vm,
                    s,
                    copies[s.id],
                    dialog,
                    onShow = { copyDialog = it?.let { d -> id to d } },
                    onExport = { vm.requestScriptExport(s) })
            }
        }

        if (updatingAll) {
            UpdateAllDialog(
                differing.filter { it.second.canRestore },
                onDismiss = { updatingAll = false }) { picked ->
                updatingAll = false
                vm.scriptActions.restore(picked.map { (s, c) -> c.restore(s) })
            }
        }

        addingKey?.let { (id, name) ->
            val s = scripts.firstOrNull { it.id == id }
            val secret = s?.let { infoByName[it.name] }?.secrets?.firstOrNull { it.name == name }
            if (s != null && secret != null) {
                SecretDialog(
                    s.name,
                    secret,
                    isSet = false,
                    onDismiss = { addingKey = null }) { value ->
                    addingKey = null
                    vm.scriptActions.setSecret(s.name, secret, value)
                }
            }
        }

        consentFor?.let { s ->
            val grants = s.grants
            AccessDialog(
                "Turn on ${s.name}.${s.lang.ext}?",
                grants.undecided,
                "Turn on",
                // The internet and the private items it has on already count with the dialog's switches.
                has = (ScriptAccess.PRIVATE.keys + ScriptAccess.INTERNET).filter(grants::allows),
                takesShares = ScriptMeta.parse(s.code).shares.isNotEmpty(),
                onDismiss = { consentFor = null }) { choices ->
                consentFor = null
                vm.scriptActions.enableScript(s, choices, consentSeen)
            }
        }

        if (creating) NewScriptDialog(
            scripts.map { it.name }.toSet(),
            onDismiss = { creating = false }) { name, lang, command ->
            creating = false
            vm.scriptActions.newScript(name, lang, command)
        }
    }
}

/**
 * The ways to add a script. Used in the Add script sheet, and in the Scripts tab while it is empty.
 * [close] closes the sheet, then runs the choice it is given; without a sheet, the choice runs at once.
 */
private fun addActions(
    vm: TerminalViewModel,
    onNew: () -> Unit,
    onImportFiles: () -> Unit,
    close: (then: () -> Unit) -> Unit = { it() }
) = listOf(
    Action(R.drawable.ic_add, "New plugin", "Lua or JavaScript, from a template") { close(onNew) },
    Action(
        R.drawable.ic_extension,
        "From the library",
        "Ready-made plugins that come with Kolahal",
        chevron = true
    ) {
        close { vm.openScreen(Screen.SCRIPT_LIBRARY) }
    },
    Action(
        R.drawable.ic_download,
        "Get more plugins",
        "Shared by people who use Kolahal, on GitHub",
        chevron = true
    ) {
        close { vm.openScreen(Screen.GET_SCRIPTS) }
    },
    Action(
        R.drawable.ic_upload,
        "Import a file",
        ".lua or .js, or .agsl for a shader; the file name becomes its name"
    ) { close(onImportFiles) },
)

/**
 * How [s] is started, in parts for a card's lines: for example "Command", "Every 1h", "Daily 08:00",
 * "On boot". Each part starts with a capital.
 * - [isCommand]: add "Command".
 * - [events]: the events for "On …"; pass none to leave that part out.
 * - [manual]: say "Manual" when there is no other part.
 */
internal fun scheduleParts(
    s: Script,
    isCommand: Boolean,
    events: List<String>,
    manual: Boolean = true
): List<String> = buildList {
    if (isCommand) add("Command")
    if (s.intervalMin > 0) add("Every ${CommandParsing.formatInterval(s.intervalMin)}")
    if (s.atTimes.isNotEmpty()) add("Daily ${s.atTimes.joinToString(", ")}")
    if (events.isNotEmpty()) add("On ${events.joinToString(", ")}")
    if (isEmpty() && manual) add("Manual")
}

/**
 * When a switched-on script next runs by itself: its next daily time, about one interval after its
 * last run, or the next run it set for itself ([planned], in milliseconds, null for none), whichever
 * comes first. The Boolean is false for the interval, which is only about that time.
 */
internal fun nextRun(s: Script, planned: Long? = null, now: Long = System.currentTimeMillis()): Pair<Long, Boolean>? {
    if (!s.enabled) return null
    val from = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    // Round to the minute, so it shows the daily time itself and not a few seconds before it.
    val daily =
        s.atTimes.minOfOrNull { ((now + ScriptScheduler.millisUntil(it, from)) / 60_000.0).roundToLong() * 60_000 }
    val every =
        if (s.intervalMin > 0) maxOf(now, (s.lastRun ?: now) + s.intervalMin * 60_000L) else null
    // One whose time has passed is about to run.
    val timed = listOfNotNull(daily, planned?.let { maxOf(now, it) }).minOrNull()
    return when {
        timed != null && (every == null || timed <= every) -> timed to true
        every != null -> every to false
        else -> null
    }
}
