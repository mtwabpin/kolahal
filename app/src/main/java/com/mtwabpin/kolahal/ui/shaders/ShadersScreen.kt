// LAST_UPDATED: [2026-12-23 Wed 22:02]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.Access
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderWords
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.UsageWatch
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.terminal.PictureRequest
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.ShaderRow
import com.mtwabpin.kolahal.terminal.ShaderSheetRequest
import com.mtwabpin.kolahal.terminal.Notice
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.launchPicker
import com.mtwabpin.kolahal.ui.rememberReveal
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.AccessNeeds
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.animatedItemsIndexed
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.IconLabel
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageHint
import com.mtwabpin.kolahal.ui.PageSearch
import com.mtwabpin.kolahal.ui.home.OverlayAccessDialog
import com.mtwabpin.kolahal.ui.home.rememberScreenReader
import com.mtwabpin.kolahal.ui.noMatchText
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberMissing
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.rememberSheetCloser
import com.mtwabpin.kolahal.ui.saysSwitch
import com.mtwabpin.kolahal.ui.settings.NEEDS_ACCESS
import com.mtwabpin.kolahal.ui.settings.PEEK_FADE_MS
import com.mtwabpin.kolahal.ui.settings.groupShows
import com.mtwabpin.kolahal.ui.settings.HOLD_THE_EYE
import com.mtwabpin.kolahal.ui.settings.PeekButton
import com.mtwabpin.kolahal.ui.settings.PeekHint
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.tty.LocalShaderSources
import com.mtwabpin.kolahal.ui.tty.rememberPlayedShader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** How often the page asks the phone whether moving shaders are paused or slowed down, and which screens the live wallpaper is on. */
private const val PHONE_CHECK_MS = 5_000L

/**
 * The Shaders tab: the shader over home and the full-screen screens (`screen.shader`).
 * - The user's own, the installed ones and the one-off shaders, as groups with headings. A tap on a
 *   row opens its sheet ([ShaderSheet]), and turns nothing on: Use at the sheet's foot does, if it compiles (otherwise
 *   the one that is on stays, and the row says why), and Turn off there, on the sheet of the one in use, turns shaders
 *   off. The row of the one in use says "In use", in the accent color.
 * - Over the list, the filter chips ([ShaderPage.Filter]); the search is behind its button.
 *   Each group is in alphabetical order by title ([ShaderPage.sorted]). The chips and
 *   the search last while the page does; Show all clears both.
 * - With none installed the page says so, with a button to Get shaders.
 * - Shaders that something uses and that aren't installed are named in a row that leads to Get shaders ([ShaderActions.missing]):
 *   what uses one is drawn without it, and this is where to see why.
 * - The menu has Uninstall all, while it would do something: one question, with the number. It leaves the shaders in use, those
 *   the user edited and the user's own ([ShaderActions.uninstallable]).
 * - Under the chips, over the groups, React to touch and Battery optimization mode ([ShaderSwitch]): they are about every shader. Not
 *   while the search or a chip narrows the list, nor where no shader is drawn (Android 12 and older).
 * - A shader's sheet swipes to the others in the page's order. Its Edit opens the shader's code in the editor
 *   ([onEdit]).
 * - Add shader: Get shaders, Import a file, Read the script folder again, Start from a template
 *   ([TemplateSheet]).
 * - A one-off plays over this screen, which stays ([ShaderActions.playHere]): the Play at its row's end and the Play in
 *   its sheet do the same. It plays at once: one that was playing ends, with nothing said. One that was turned off plays
 *   from its sheet, and is on again ([ShaderPage.sheetPlays]). Where the phone keeps it from playing (battery saver and
 *   the like, [ShaderPage.noPlay]), Play says why.
 * - While moving shaders are paused (hot, battery saver and the like) or drawn less often (warm), a line at the top
 *   says so, and why ([ShaderClock.note]).
 * - Under the one-off shaders, Play over other apps ([OverAppsSwitch]), in a build that has it.
 * - On Android 12 and older the shaders are listed, but can't be used.
 * - While it is open, the values from the phone's use that any listed shader follows are worked out ([UsageWatch.list]),
 *   so its details and previews show them even when it isn't in use.
 *
 * Without the view model: it needs its [actions], the page's [notice], and the way to other screens
 * ([open]) and [onBack]. [tabs] is the navigation bar at the bottom (com.mtwabpin.kolahal.ui.FeatureTabs), and
 * [onTabSwipe] what a sideways swipe over the page does: to the tab beside it.
 */
@Composable
fun ShadersScreen(
    actions: ShaderActions,
    notice: StateFlow<Notice?>,
    open: (Screen) -> Unit,
    onBack: () -> Unit,
    peek: StateFlow<TerminalViewModel.Peek?> = remember { MutableStateFlow(null) },
    onPeek: (TerminalViewModel.Peek?) -> Unit = {},
    onAskNotifications: () -> Unit = {},
    onEdit: (String) -> Unit = {},
    tabs: (@Composable () -> Unit)? = null,
    onTabSwipe: ((next: Boolean) -> Unit)? = null,
) {
    val files by Shaders.version.collectAsStateWithLifecycle()
    val trips by actions.trips.collectAsStateWithLifecycle()
    val settings by actions.settings.collectAsStateWithLifecycle()
    val shared by actions.shared.collectAsStateWithLifecycle()
    val problems by actions.problems.collectAsStateWithLifecycle()
    val inUse = remember(settings, files) { actions.inUse() }
    val pictures = remember(settings) { actions.picturesOn() }
    // Their files are read off the main thread, again when one changes. Null until they are read.
    val rows by produceIo<List<ShaderRow>?>(
        null,
        files,
        trips,
        shared.sources,
        what = "Reading the shaders"
    ) { actions.rows() }
    val all = rows
    // While the screen is open, the phone's use is worked out for every shader listed, not only the one in use.
    DisposableEffect(all) {
        UsageWatch.list(all.orEmpty().filter { it.meta.params.isNotEmpty() }.associate { it.name to it.meta.params })
        onDispose { UsageWatch.list(emptyMap()) }
    }
    val chosen by WallpaperChoice.name.collectAsStateWithLifecycle()
    // Asked again while the page is in front, at once on the way back from Android's preview: a plugin or another app
    // can change the wallpaper at any time.
    val front = LocalLifecycleOwner.current.lifecycle
    val where by produceState<WallpaperChoice.Where?>(null, chosen, front) {
        front.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = actions.wallpaperWhere()
                delay(PHONE_CHECK_MS)
            }
        }
    }
    // The one the wallpaper draws: Kolahal's when the chosen one is gone, or none was chosen.
    val wallpaper = remember(where, chosen, files) {
        where?.let { screens -> WallpaperChoice.drawn(chosen)?.let { ShaderPage.Wallpaper(it, screens) } }
    }
    val missed by Shaders.missed.collectAsStateWithLifecycle()
    val missing by produceIo(emptyList<String>(), files, settings, chosen, missed, what = "Looking for shaders in use") { actions.missing() }
    // What Uninstall all takes away: again when one comes, or is in use.
    val removable by produceIo(emptyList<String>(), files, settings, chosen, where, what = "Reading the shaders in use") { actions.uninstallable() }
    var askAll by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var chips by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val filters = remember(chips) { ShaderPage.Filter.entries.filterTo(LinkedHashSet()) { it.name in chips } }
    val looking = query.isNotBlank() || filters.isNotEmpty()
    val found = remember(all, query, filters) {
        ShaderPage.sorted(all.orEmpty().filter { ShaderPage.matches(it, query.trim(), filters) })
    }
    // The one-off shaders are a group of their own: they aren't turned on, but played.
    val installed = remember(found) { found.filter { !it.yours && it.meta.once == null } }
    val mine = remember(found) { found.filter { it.yours && it.meta.once == null } }
    val once = remember(found) { found.filter { it.meta.once != null } }
    val screenReader = rememberScreenReader()
    var adding by rememberSaveable { mutableStateOf(false) }
    var templates by rememberSaveable { mutableStateOf(false) }
    // The shader whose sheet is open, by name. It survives rotation.
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    // `gui shaders <name>` opens the tab with that shader's sheet, over the whole list.
    val asked by ShaderSheetRequest.shader.collectAsStateWithLifecycle()
    LaunchedEffect(asked) {
        val name = asked ?: return@LaunchedEffect
        query = ""
        chips = emptyList()
        details = name
        ShaderSheetRequest.take()
    }
    // Many file managers don't know .agsl. So accept any file and check its name.
    val importFiles =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
            actions.importFiles(it)
        }
    // An open search takes Back first (GuiListPage).
    PageBack(onBack = onBack)
    // While home shows through (an eye is held), the page and an open sheet clear.
    val peeking by peek.collectAsStateWithLifecycle()
    val shown = animateFloatAsState(if (peeking == null) 1f else 0f, tween(PEEK_FADE_MS), label = "peek")
    val reveal = rememberReveal(all != null)
    val scope = rememberCoroutineScope()

    // A one-off that plays is drawn here, over everything on the page, as home draws one.
    val played = rememberPlayedShader()
    // The phone's state as the one-off's play reads it, so a test's own state counts here too.
    val context = LocalContext.current.applicationContext
    val sources = LocalShaderSources.current
    // Whether moving shaders are paused or slowed down now, read again while the page is in front: a phone cools down.
    val slowed by produceState<String?>(null, sources, front) {
        if (Shaders.supported) front.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = ShaderClock.note(sources.phone(context))
                delay(PHONE_CHECK_MS)
            }
        }
    }

    GuiTheme {
      Box(Modifier.fillMaxSize().then(played)) {
        val snackbar = rememberNoticeSnackbar(notice)
        val say: (String) -> Unit = { text ->
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(text)
            }
        }
        val sayHold: () -> Unit = { say(HOLD_THE_EYE) }
        // Where the phone keeps a one-off from playing (battery saver and the like), Play says why, rather than
        // playing nothing and saying nothing.
        val playOrSay: (String) -> Unit = { name ->
            val why = ShaderPage.noPlay(sources.phone(context))
            if (why != null) say(why) else actions.playHere(name)
        }

        GuiListPage(
            title = { Text("Shaders") },
            subtitle = null,
            onBack = onBack,
            snackbar = snackbar,
            actions = {
                PeekButton(
                    onHold = { holding -> onPeek(if (holding) TerminalViewModel.Peek(null, false, inUse.takeIf { it != ShaderCatalog.OFF }) else null) },
                    onTap = sayHold,
                )
                if (removable.isNotEmpty()) ShadersMenu(onUninstallAll = { askAll = true })
            },
            fade = { shown.value },
            // The rows also fade in once read, the first time the page opens.
            listModifier = Modifier.graphicsLayer { alpha = shown.value * reveal.value },
            floatingActionButton = {
                SmallExtendedFloatingActionButton(
                    modifier = Modifier.graphicsLayer { alpha = shown.value },
                    onClick = { adding = true },
                    icon = { Icon(painterResource(R.drawable.ic_add), "Add shader") },
                    text = { Text("Add shader") },
                )
            },
            search = PageSearch(query, { query = it }, "Search shaders", "shader-search"),
            tabs = tabs,
            onTabSwipe = onTabSwipe,
            top = 0.dp,
        ) {
            if (!Shaders.supported) item(key = "needs") {
                Text(
                    "${Shaders.NEEDS}. This phone has Android ${Build.VERSION.RELEASE}, so no shader is drawn.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                )
            }
            // Without it, a shader that is paused looks broken.
            slowed?.let { why ->
                item(key = "slowed") {
                    Text(
                        why,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                            .testTag("shaders-slowed")
                    )
                }
            }
            if (all == null) return@GuiListPage
            if (missing.isNotEmpty() && !looking) animatedItem(key = "missing") {
                Column(Modifier.padding(bottom = 8.dp).testTag("shaders-missing")) {
                    ActionGroup(
                        listOf(
                            Action(R.drawable.ic_download, "Shaders that aren't installed", ShaderPage.missing(missing), chevron = true) {
                                open(Screen.GET_SHADERS)
                            }
                        )
                    )
                }
            }
            if (all.isEmpty()) {
                animatedItem(key = "empty") {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        EmptyNote("No shaders installed", bottom = 16.dp)
                        Button(onClick = { open(Screen.GET_SHADERS) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag("get-shaders")) {
                            IconLabel(R.drawable.ic_download, "Get shaders")
                        }
                    }
                }
                return@GuiListPage
            }
            // The filter chips stay over the list; the search is behind its button.
            item(key = "filters") {
                Column(Modifier.padding(bottom = 8.dp)) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (f in ShaderPage.Filter.entries) FilterChip(
                            selected = f in filters,
                            onClick = { chips = if (f.name in chips) chips - f.name else chips + f.name },
                            label = { Text(f.label) },
                            shapes = FilterChipDefaults.shapes(),
                            colors = FilterChipDefaults.filterChipColors(),
                            modifier = Modifier.testTag("shader-filter ${f.name}"),
                        )
                    }
                }
            }
            // About every shader, so over all the groups, and seen at once when Settings' search opens the tab.
            if (!looking && Shaders.supported) animatedItem(key = "touch") {
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    ShaderSwitch(Keys.SHADER_TOUCH, 0, actions, "shader-touch", actions::touch, actions::setTouch)
                    ShaderSwitch(Keys.SHADER_STILL, 1, actions, "shader-still", actions::still, actions::setStill)
                }
            }
            if (looking && found.isEmpty()) animatedItem(key = "none-found") {
                NoMatchNote(noMatchText("shader", query, filters.isNotEmpty())) { query = ""; chips = emptyList() }
            }
            // The user's own come first: the installed ones may fill several screens.
            if (mine.isNotEmpty()) animatedItem(key = "mine") { GroupHeader("Your shaders") }
            animatedItemsIndexed(mine, key = { _, r -> "shader:" + r.name }) { i, r ->
                ShaderChoice(
                    r, inUse, problems[r.name], i, mine.size,
                    wallpaper = wallpaper?.of(r.name),
                    onDetails = { details = r.name },
                )
            }
            if (mine.isNotEmpty() && installed.isNotEmpty()) animatedItem(key = "installed") { GroupHeader("Installed") }
            animatedItemsIndexed(installed, key = { _, r -> "shader:" + r.name }) { i, r ->
                ShaderChoice(
                    r, inUse, problems[r.name], i, installed.size,
                    wallpaper = wallpaper?.of(r.name),
                    onDetails = { details = r.name },
                )
            }
            if (once.isNotEmpty()) animatedItem(key = "once") { GroupHeader("One-off: plays once") }
            animatedItemsIndexed(once, key = { _, r -> "shader:" + r.name }) { i, r ->
                val play = ShaderPage.play(r, problems[r.name], Shaders.supported, screenReader)
                ShaderChoice(
                    r, inUse, problems[r.name], i, once.size,
                    wallpaper = null,
                    play = play,
                    onPlay = { playOrSay(r.name) },
                    onDetails = { details = r.name },
                )
            }
            if (actions.overAppsOffered && once.isNotEmpty()) animatedItem(key = "over-apps") { OverAppsSwitch(actions, onAskNotifications) }
            animatedItem(key = "hint") {
                PageHint(
                    "If a shader makes home hard to read, hold two fingers still on it for a second. " +
                            "Terminal: shader · shader <name> · shader off",
                )
            }
        }

        // A swipe on the sheet goes to the next or the one before in the page's order.
        val order = mine + installed + once
        details?.takeIf { name -> order.any { it.name == name } }?.let { name ->
            ShaderSheet(
                order, name, inUse, wallpaper, problems, actions,
                shown = { shown.value },
                onShow = { details = it },
                onPlay = playOrSay,
                onAskNotifications = onAskNotifications,
                onPeek = { shader -> onPeek(shader?.let { TerminalViewModel.Peek(null, false, it) }) },
                onEdit = onEdit,
                onDismiss = { details = null },
                // Lab's pictures (data/Lab.kt): only while they are on.
                onPicture = if (pictures) { shader ->
                    details = null
                    PictureRequest.ask(shader)
                    open(Screen.PICTURE)
                } else null,
            )
        }

        if (adding) AddShaderSheet(
            onDismiss = { adding = false },
            onGetMore = { adding = false; open(Screen.GET_SHADERS) },
            onImport = { adding = false; launchPicker(context) { importFiles.launch(arrayOf("*/*")) } },
            onReadFolder = { adding = false; actions.readFolder() },
            onTemplate = { adding = false; templates = true },
        )
        if (askAll && removable.isNotEmpty()) {
            val (question, text) = ShaderPage.uninstallAll(removable.size, all.orEmpty().count { !it.yours } - removable.size)
            ConfirmDialog(question, text, "Uninstall", onDismiss = { askAll = false }) {
                askAll = false
                actions.uninstall(removable)
            }
        }
        if (templates) TemplateSheet(
            actions,
            onDismiss = { templates = false },
            onPick = { templates = false; actions.startFrom(it) },
        )
        PeekHint(peeking != null, Modifier.align(Alignment.TopCenter))
      }
    }
}

/**
 * One shader's row: its file, its title, its description, and what it is ([ShaderPage.notes]); the one in use says so
 * in the accent color. [problem] says why it couldn't be used. [inUse] is the one set.
 * - A tap opens its sheet ([onDetails]); a screen reader says "Show details" for it. It turns nothing on, so nothing
 *   marks a row as chosen. It works on Android 12 and older too, where the sheet's Use can't be pressed.
 * - A one-off has Play at its end ([play]: null for none, else whether it can be pressed; [onPlay] plays it).
 */
@Composable
private fun ShaderChoice(
    row: ShaderRow,
    inUse: String,
    problem: String?,
    index: Int,
    count: Int,
    wallpaper: WallpaperChoice.Where?,
    onDetails: () -> Unit,
    play: Boolean? = null,
    onPlay: () -> Unit = {},
) {
    val on = row.name == inUse
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onDetails,
        shapes = segShapes(index, count),
        colors = segColors(),
        overlineContent = {
            Text(
                "${row.name}.${ShaderCatalog.EXT}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
            )
        },
        supportingContent = {
            Column {
                row.meta.description?.let { Text(it) }
                val words by ShaderWords.words.collectAsStateWithLifecycle()
                // One that follows the phone's use draws on its own values without usage access, and says that it needs it.
                val follows by ShaderParams.follows.collectAsStateWithLifecycle()
                val needs = rememberMissing(AccessNeeds.ofParams(row.meta.params, follows[row.name].orEmpty()))
                    .mapNotNull { word -> Accesses.find(word)?.let(AccessNeeds::line) }
                val notes = (ShaderPage.notes(row, inUse, words[row.name].takeIf { row.meta.once != null }, wallpaper) + needs).joinToString(" · ")
                if (notes.isNotEmpty()) Text(
                    notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        row.turnedOff -> colors.error
                        on || row.origin?.newer == true -> colors.primary
                        else -> colors.onSurfaceVariant
                    }
                )
                problem?.let { Text("Can't be used: $it", color = colors.error) }
            }
        },
        trailingContent = if (play == null) null else {
            {
                LabeledIconButton(
                    R.drawable.ic_play_fill,
                    "Play ${row.title}",
                    onClick = onPlay,
                    enabled = play,
                    tint = colors.primary.takeIf { play },
                )
            }
        },
        // What a double tap does, to a screen reader; the row keeps its own click.
        modifier = Modifier
            .testTag("shader ${row.name}")
            .semantics { onClick(label = "Show details", action = null) },
    ) { Text(row.title) }
}

/** Uninstall all, behind More options, at the end of the page's bar. There only while it would do something. */
@Composable
private fun ShadersMenu(onUninstallAll: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        LabeledIconButton(R.drawable.ic_more_vert, "More options", onClick = { open = true })
        MenuPopup(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                DropdownMenuItem(
                    text = { Text("Uninstall all") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) },
                    shape = MenuDefaults.itemShape(0, 1).shape,
                    onClick = {
                        open = false
                        onUninstallAll()
                    },
                )
            }
        }
    }
}

/**
 * A setting about every shader, over the list: React to touch (`screen.shader-touch`) and Battery optimization
 * mode (`screen.shader-still`), the row [index] of the two. A switch, as a setting's row in Settings, built as
 * [OverAppsSwitch]'s. One tap changes it, and home and the live wallpaper follow at once. It needs no access.
 */
@Composable
private fun ShaderSwitch(
    key: ConfigKey.Bool, index: Int, actions: ShaderActions, tag: String, read: () -> Boolean, set: (Boolean) -> Unit,
) {
    val title = SettingTitles[key.key] ?: key.key
    val settings by actions.settings.collectAsStateWithLifecycle()
    val on = remember(settings) { read() }
    SegmentedListItem(
        checked = on,
        onCheckedChange = set,
        shapes = segShapes(index, 2),
        colors = segColors(),
        supportingContent = {
            Column {
                Text(key.help.replaceFirstChar { it.uppercase() })
                Text(
                    key.key,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        },
        trailingContent = { Switch(checked = on, onCheckedChange = null) },
        modifier = Modifier.saysSwitch().testTag(tag),
    ) { Text(title) }
}

/**
 * Play over other apps (`screen.shader-over-apps`), under the one-off shaders: a switch, as a setting's row in
 * Settings. Only a build and an Android that can do it show it ([ShaderActions.overAppsOffered]).
 * - It needs notification access, as no word plays a shader without it, and Android's Display over other apps
 *   access ([NEEDS_ACCESS]). While one is missing, its name stands over a line and a button for each missing
 *   access in the switch's place ([AccessNeeded]), as in Settings. What is stored stays, and nothing plays over apps.
 * - The button for Display over other apps first says what the access is for and asks ([OverlayAccessDialog]),
 *   as `allow overlay` does. Only Allow opens Android's page; Not now leaves everything as it was.
 */
@Composable
private fun OverAppsSwitch(actions: ShaderActions, onAskNotifications: () -> Unit) {
    val key = Keys.SHADER_OVER_APPS
    val title = SettingTitles[key.key] ?: key.key
    val shows = groupShows(listOf(key), rememberMissing(remember { NEEDS_ACCESS[key].orEmpty().toSet() }))
    if (key !in shows.keys) {
        var asking by remember { mutableStateOf(false) }
        val ask = { access: Access ->
            if (access.word == Accesses.OVERLAY) asking = true else onAskNotifications()
        }
        Column(Modifier.testTag("shader-over-apps")) {
            GroupHeader(title)
            shows.asks.forEachIndexed { i, word ->
                AccessNeeded(word, ask, Modifier.padding(start = 16.dp, end = 16.dp, top = if (i == 0) 0.dp else 8.dp))
            }
        }
        if (asking) OverlayAccessDialog(
            onAllow = {
                asking = false
                actions.askOverApps()
            },
            onDismiss = { asking = false },
        )
        return
    }
    val settings by actions.settings.collectAsStateWithLifecycle()
    val on = remember(settings) { actions.overApps() }
    SegmentedListItem(
        checked = on,
        onCheckedChange = { actions.setOverApps(it) },
        shapes = segShapes(0, 1),
        colors = segColors(),
        supportingContent = {
            Column {
                Text(key.help.replaceFirstChar { it.uppercase() })
                Text(
                    key.key,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        },
        trailingContent = { Switch(checked = on, onCheckedChange = null) },
        modifier = Modifier
            .padding(top = 8.dp)
            .saysSwitch()
            .testTag("shader-over-apps"),
    ) { Text(title) }
}

/** The ways to add a shader. A choice slides the sheet down, then runs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddShaderSheet(
    onDismiss: () -> Unit,
    onGetMore: () -> Unit,
    onImport: () -> Unit,
    onReadFolder: () -> Unit,
    onTemplate: () -> Unit,
) {
    val closer = rememberSheetCloser(onDismiss, rememberModalBottomSheetState())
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
                listOf(
                    Action(
                        R.drawable.ic_download,
                        "Get shaders",
                        "Shared by people who use Kolahal, on GitHub",
                        chevron = true,
                        onClick = { closer.close(onGetMore) }
                    ),
                    Action(
                        R.drawable.ic_upload,
                        "Import a file",
                        ".agsl; the file name becomes its name",
                        onClick = { closer.close(onImport) }
                    ),
                    Action(
                        R.drawable.ic_folder,
                        "Read the plugin folder again",
                        "The .agsl files in it, and in its ${Shaders.DIR} folder",
                        onClick = { closer.close(onReadFolder) }
                    ),
                    Action(
                        R.drawable.ic_edit,
                        "Start from a template",
                        "A short shader of your own to edit, with comments",
                        chevron = true,
                        onClick = { closer.close(onTemplate) }
                    ),
                )
            )
        }
    }
}

/**
 * Add shader → Start from a template: the templates ([ShaderCatalog.TEMPLATES]), each with its name and
 * description. A tap slides the sheet down, then makes a shader of the user's from one ([ShaderActions.startFrom]).
 *
 * Each row starts with a picture of its template over a whole screen, small ([SmallShaderPreview]): each is
 * drawn once, and stands still (one that moves doesn't, a one-off shows itself part way, one that follows
 * touches has none). Nothing is drawn once the sheet closes. Without shaders (Android 12 and older), or with a
 * screen reader on, where none is drawn, the rows have their icon instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSheet(
    actions: ShaderActions,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    val context = LocalContext.current.applicationContext
    // Their files are read off the main thread: what each header says, and its code for the picture.
    val templates by produceIo<List<Triple<String, ShaderMeta, String>>?>(null, what = "Reading the templates") {
        actions.templates().map { (name, meta) -> Triple(name, meta, Shaders.template(context, name)) }
    }
    val pictures = Shaders.supported && !rememberScreenReader()
    val closer = rememberSheetCloser(onDismiss)
    ModalBottomSheet(
        onDismissRequest = closer::dismissRequest,
        sheetState = closer.state,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { Box(closer.top) { BottomSheetDefaults.DragHandle() } },
    ) {
        DialogBars()
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
        ) {
            Text(
                "Start from a template",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 8.dp)
            )
            Text(
                "It becomes one of your shaders, as a file in the plugin folder. Edit in its details opens it; for a file you changed elsewhere, 'shader reload' reads it again.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 12.dp),
            )
            templates?.let { all ->
                ActionGroup(
                    all.map { (name, meta, _) ->
                        Action(
                            R.drawable.ic_code,
                            meta.title ?: name,
                            meta.description.orEmpty(),
                            onClick = { closer.close { onPick(name) } }
                        )
                    },
                    leading = if (pictures) {
                        { i -> SmallShaderPreview(all[i].first, all[i].third, Modifier.testTag("template-preview ${all[i].first}")) }
                    } else null,
                )
            }
        }
    }
}
