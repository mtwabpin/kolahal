// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.CrashReports
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.Access
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.CustomThemes
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.Action
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.lastShown
import com.mtwabpin.kolahal.ui.launchPicker
import com.mtwabpin.kolahal.ui.assistant.assistantSettings
import com.mtwabpin.kolahal.ui.ActionGroup
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.FEATURE_TABS
import com.mtwabpin.kolahal.ui.FeatureTabs
import com.mtwabpin.kolahal.ui.GROUP_GAP
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.LocalTabPages
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.PageSearch
import com.mtwabpin.kolahal.ui.PageStack
import com.mtwabpin.kolahal.ui.PagesActivity
import com.mtwabpin.kolahal.ui.StayAtTop
import com.mtwabpin.kolahal.ui.home.TerminalScreen
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberMissing
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.shaders.ShadersNeedAndroid
import com.mtwabpin.kolahal.ui.shaders.ShadersScreen
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.widgets.WidgetPanel
import com.mtwabpin.kolahal.widgets.WidgetHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings, with home drawn underneath while the user changes a look setting (drags a slider or
 * holds the eye button). Settings fades out around the control, and home shows how it will look.
 * Home here is only for viewing: it takes no touches.
 */
@Composable
fun SettingsOverHome(vm: TerminalViewModel) {
    Box(Modifier.fillMaxSize()) {
        HomeUnder(vm)
        SettingsScreen(vm)
    }
}

/** The Shaders tab, with home drawn underneath while its eye button is held, and as the picture of a shader's sheet ([HomePicture]). */
@Composable
fun ShadersOverHome(vm: TerminalViewModel) {
    Box(Modifier.fillMaxSize()) {
        HomeUnder(vm)
        ShadersScreen(
            vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen, vm.peek, vm::peek, vm::askNotificationAccess, vm::openShaderEditor,
            onSettings = { vm.openSettingsCategory(SHADERS_CATEGORY) },
            tabs = { FeatureTabs(vm, Screen.SHADERS) },
            home = { shader ->
                val version by vm.config.version.collectAsStateWithLifecycle()
                HomePicture(vm, shader?.name, shows = WallpaperChoice.homeShare(remember(version) { vm.config[Keys.LOG_WALLPAPER] }, shader?.meta))
            },
        )
    }
}

/**
 * Home as the picture of a page, for as long as the page has it: home's own log page in its own style, with the lines that are
 * on it now, and with [shader] over it, whichever one is turned on (null: none). A one-off that plays, plays over it.
 * [shows]: how much of the phone's wallpaper shows behind the log there, in percent.
 * - It is the one drawn: home's window is stopped behind this one.
 * - It is only looked at: it takes no touch, no key and no focus, and a screen reader gets nothing of it.
 */
@Composable
internal fun HomePicture(vm: TerminalViewModel, shader: String?, shows: Int) {
    val window = LocalActivity.current as? PagesActivity
    DisposableEffect(window, shows > 0) {
        window?.homePicture(wallpaper = shows > 0)
        onDispose { window?.homePicture(wallpaper = false) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .focusProperties { onEnter = { cancelFocusChange() } }
            .focusGroup()
            .clearAndSetSemantics { testTag = "home-picture" },
    ) {
        // In home's own theme, not the page's.
        KolahalTheme { TerminalScreen(vm, preview = TerminalViewModel.Peek(null, typing = false, shader, plays = true)) }
    }
}

/** Home, while a page over it shows it through itself ([TerminalViewModel.Peek]). It takes no touches. */
@Composable
internal fun HomeUnder(vm: TerminalViewModel) {
    Box(Modifier.fillMaxSize()) {
        val peek by vm.peek.collectAsStateWithLifecycle()
        // Keep the last peek after it ends, so home fades out instead of disappearing at once.
        val lastPeek = lastShown(peek)
        AnimatedVisibility(
            visible = peek != null,
            enter = fadeIn(tween(PEEK_FADE_MS)),
            exit = fadeOut(tween(PEEK_FADE_MS)),
        ) {
            lastPeek?.let { p ->
                Box(Modifier.fillMaxSize().testTag("home-under")) {
                    // widgets.wallpaper affects the widgets page, so show that page instead of the terminal.
                    if (p.key == Keys.WIDGETS_WALLPAPER.key) {
                        WidgetPanel(vm)
                        // Other apps' widgets send their updates to the views made last: these, in this
                        // window. Once they go, home makes its own again ([WidgetHost.redraw]).
                        val context = LocalContext.current
                        DisposableEffect(Unit) { onDispose { WidgetHost.get(context).redraw() } }
                    } else TerminalScreen(vm, preview = p)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                            },
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive settings.
 * - The main page has links to the setting categories, Setup, Backup and About, the navigation bar
 *   at the bottom, and a search button over it. The results fill the list from the top.
 * - Each category opens its own page with grouped rows.
 * - Each row observes only its own value, so a change redraws only that row.
 */
@Composable
fun SettingsScreen(vm: TerminalViewModel) {
    val config = vm.config
    val version = vm.config.version.collectAsStateWithLifecycle()
    // The view model holds the open page, so returning from a manager screen (Feeds, Widgets) reopens it.
    val category = vm.settingsCategory
    // Beside another tab, under a finger that swipes to it, Settings is its main page, whatever was open before.
    val tabPages = LocalTabPages.current
    val drawnId = remember { arrayOf(category.value.takeIf { tabPages == null || tabPages.screen == Screen.SETTINGS }) }
    val asked = category.value
    // Once another page has taken Settings' place, this one moves out as it was: Back to the tab that opened a
    // category puts the category before back. (No page at all: Settings drawn on its own, or its window closing.)
    val shownPage = vm.page.value?.screen
    if (shownPage == null || shownPage == Screen.SETTINGS) drawnId[0] = asked
    val openId = drawnId[0]
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // The page open now. Each page drawn works out its own from its id (PageStack).
    val now = SettingsPage(openId)
    // The Commands page's search. It is empty again each time that page opens.
    val commandsNow = now.open?.id == COMMANDS_CATEGORY
    var commandQuery by androidx.compose.runtime.saveable.rememberSaveable(commandsNow) {
        mutableStateOf(
            ""
        )
    }
    // Crash reports open from About, so Back returns to About; a page of Lab's returns to Lab,
    // and a table to the list of tables. A category opened from a tab's gear returns to the tab.
    // It asks which page is open when it runs: a second Back can come before this is composed again.
    val closePage = {
        val at = SettingsPage(category.value)
        if (at.open != null && vm.categoryClosesToPage()) vm.closeScreen()
        else {
            category.value = if (at.crash) ABOUT_PAGE else if (at.table != null) TABLES_PAGE else if (at.inLab) LAB_CATEGORY else null
        }
    }
    // For Look & feel → Your themes.
    val customThemes by CustomThemes.themes.collectAsStateWithLifecycle()
    val ownThemes = remember(customThemes) { customThemes.keys.sorted() }
    val themeInUse by remember { derivedStateOf { version.value; config[Keys.THEME] } }
    val inUse = themeInUse
    // Some settings only apply when another setting is on (for example, the key bar's rows need the
    // key bar). They show only once that setting is on.
    // Not every build, Android and phone can play a shader over other apps: one that can't has no setting for it.
    val overApps = remember { vm.shaderActions.overAppsOffered }
    val applicable by remember {
        derivedStateOf {
            version.value
            Keys.ALL.filterTo(HashSet()) { applies(it, config) && (it != Keys.SHADER_OVER_APPS || overApps) }
        }
    }
    // Read it here, not in the list's content below. Reading a derived value while the list measures
    // can deadlock with a snapshot applied from another thread (Compose tests do that).
    val applicableKeys = applicable
    // Lab's page is there only while Lab is on. Turned off on that page, the page closes.
    val labOn = remember(version.value) { Lab.on(config) }
    // Settings that need an access Android hasn't given have a line and a button in their place ([NEEDS_ACCESS]).
    val missing = rememberMissing(remember { NEEDS_ACCESS.values.flatten().toSet() })
    val ask = { access: Access -> vm.runCommand(Accesses.command(access)) }
    val context = LocalContext.current
    val widgetPages by remember { WidgetHost.get(context) }.pages.collectAsStateWithLifecycle()
    // Lab's countdown on About (aboutItems): a toast, which takes no touches, so each tap lands on the Version row
    // even where a message covers it. The one before is taken away, so they don't wait in line.
    val toasts = remember { arrayOfNulls<android.widget.Toast>(1) }
    val labToast: (String) -> Unit = { text ->
        toasts[0]?.cancel()
        toasts[0] = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).also { it.show() }
    }
    // Lab's haptics test: its taps and marks are kept while Settings is open, and the phone is asked once a visit.
    val haptics = remember { HapticsTestState() }
    // For Lab → Folder access: read again after one is removed, which asks first.
    var grantReads by remember { mutableIntStateOf(0) }
    var removing by remember { mutableStateOf<FolderAccess.Grant?>(null) }
    // For Lab → Tables: read each time the list opens from Lab, and kept while a table opened from it is in front.
    var databases by remember { mutableStateOf<List<DatabaseSummary>?>(null) }
    val inTables = now.tables || now.table != null
    LaunchedEffect(inTables) {
        if (!inTables) return@LaunchedEffect
        val read = withContext(Dispatchers.IO) { TableReader.databases(context.applicationContext) }
        withContext(Dispatchers.Main.immediate) { databases = read }
    }
    // Read here, not in the list's content below, as [applicableKeys] is.
    val databaseList = databases
    // For About → Crash reports. They are read off the main thread, and read again after a delete.
    var crashReads by remember { mutableIntStateOf(0) }
    var openCrash by remember { mutableStateOf<CrashRow?>(null) }
    // "Delete all" asks first.
    var askingDeleteAll by remember { mutableStateOf(false) }
    val crashes by produceIo(
        null,
        crashReads,
        what = "Reading the crash reports"
    ) { crashRows(context) }
    val crashList = crashes
    // While home shows through Settings (slider dragged or eye held), everything except that slider fades out.
    val peek by vm.peek.collectAsStateWithLifecycle()
    val isHome by vm.isHome.collectAsStateWithLifecycle()
    val canBeHome by vm.canBeHome.collectAsStateWithLifecycle()
    // Read only at draw time, so each fade frame only redraws and does not recompose Settings.
    val shown = androidx.compose.animation.core.animateFloatAsState(
        if (peek == null) 1f else 0f, tween(PEEK_FADE_MS), label = "peek",
    )
    val tapScope = rememberCoroutineScope()
    // The main page's scroll place, where Back finds it. Each other page keeps its own (below).
    val mainListState = rememberLazyListState()
    val importTheme =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), vm::importTheme)
    // Back closes, in order: the Commands page's search, an open category page, then Settings. An open
    // search on the main page takes Back first (GuiListPage).
    val inner = commandsNow && commandQuery.isNotEmpty() || !now.main
    PageBack(own = inner) {
        when {
            commandsNow && commandQuery.isNotEmpty() -> commandQuery = ""
            // As closePage does, it asks which page is open now: Back can come before a category just opened is composed.
            !SettingsPage(category.value).main -> closePage()
            else -> vm.closeScreen()
        }
    }

    GuiTheme {
        Box(Modifier.fillMaxSize()) {
            val snackbar = rememberNoticeSnackbar(vm)
            // A message from the About and crash pages (ui/About.kt): for example, no app can open a link.
            val say: (String) -> Unit = { text -> tapScope.launch { snackbar.showSnackbar(text) } }
            // "Reset …" with Undo, after a setting is reset to its default.
            val undo = undoMessage(tapScope, snackbar)
            // A tap on a number setting's title or value says to hold it to type the number.
            val hint: (String) -> Unit = { text ->
                tapScope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(text)
                }
            }
            val labPage = now.open?.id == LAB_CATEGORY
            LaunchedEffect(labOn, labPage, now.inLab) {
                if ((labPage || now.inLab) && !labOn) {
                    category.value = null
                    hint("Lab is off")
                }
            }

            // Opening a page moves the whole page in, bars and all, and Back moves it out (PageStack).
            // Under the two pages while they move, the page's background, faded with it.
            val surface = MaterialTheme.colorScheme.surface
            PageStack(
                key = openId ?: MAIN_PAGE,
                depth = now.depth,
                under = { drawRect(surface, alpha = shown.value) },
            ) { drawn ->
                val page = SettingsPage(drawn.takeIf { it != MAIN_PAGE })
                // A table has a page of its own: its rows are a grid, with a search and a sheet.
                val table = page.table
                if (table != null) {
                    if (labOn) TablePage(table, onBack = closePage)
                    return@PageStack
                }
                val open = page.open
                val crashPage = page.crash
                val aboutPage = page.about
                val hapticsPage = page.haptics
                val mainPage = page.main
                val commandsOpen = open?.id == COMMANDS_CATEGORY
                val pageSubtitle = page.subtitle
                // Search results fill the list from the top, the best first.
                val searching = mainPage && query.isNotBlank()
                // On a page with the eye (PEEK_PAGES), whether it shows home as if typing.
                val peekTyping = PEEK_PAGES[open?.id]
                // A page other than the main one opens at its top. Its place is kept through a rotation,
                // and while a page opened from it is in front (About under Crash reports).
                val listState = if (mainPage) mainListState else androidx.compose.runtime.saveable.rememberSaveable(saver = LazyListState.Saver) {
                    LazyListState()
                }
                LaunchedEffect(searching, query) { if (searching) listState.scrollToItem(0) }
                val foldersPage = page.folders
                val grants by produceIo<List<FolderAccess.Grant>?>(null, foldersPage, grantReads, what = "Reading the folders Kolahal can open") {
                    if (foldersPage) FolderAccess.read(context) else null
                }
                // Read here, not in the list's content below, as [applicableKeys] is.
                val grantList = grants
                val manage = remember(version.value, widgetPages, open) { open?.manage.orEmpty().filter { it.shows(config, widgetPages) } }
                // A list at its top stays there when these rows come in above the others, so they are in view.
                StayAtTop(listState, manage.size)
                val hapticSupport = remember { if (hapticsPage) readHapticSupport(context) else emptyList() }
                GuiListPage(
                    title = { Text(page.title) },
                    subtitle = if (pageSubtitle != null) {
                        { Text(pageSubtitle) }
                    } else null,
                    onBack = { if (!mainPage) closePage() else vm.closeScreen() },
                    snackbar = snackbar,
                    // The eye is the page's one action: it floats at the bottom end, held there, rather than
                    // taking a bar of its own. It fades with the page, as the top bar does.
                    floatingActionButton = if (peekTyping != null) {
                        {
                            val typing: Boolean = peekTyping
                            PeekButton(
                                onHold = { holding ->
                                    vm.peek(
                                        if (holding) TerminalViewModel.Peek(
                                            null,
                                            typing
                                        ) else null
                                    )
                                },
                                onTap = {
                                    tapScope.launch {
                                        snackbar.currentSnackbarData?.dismiss()
                                        snackbar.showSnackbar(HOLD_THE_EYE)
                                    }
                                },
                                modifier = Modifier.graphicsLayer { alpha = shown.value },
                                floating = true,
                            )
                        }
                    } else null,
                    // The haptics test's Copy report, at the foot.
                    bottomBar = if (hapticsPage && labOn) {
                        { HapticsCopyBar({ haptics.report(hapticSupport) }) }
                    } else null,
                    search = if (mainPage) PageSearch(
                        query,
                        { query = it },
                        "Search settings",
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    ) else null,
                    tabs = if (mainPage) {
                        { FeatureTabs(vm, Screen.SETTINGS) }
                    } else null,
                    fade = { shown.value },
                    // The page leaves room for the eye itself (GuiListPage measures it).
                    bottom = if (searching) 8.dp else 32.dp,
                    verticalArrangement = Arrangement.Top,
                    state = listState,
                    // A drag down at the top brings the list down to the middle, for one hand. Not on the
                    // crash reports page while it has none: it is only a note then.
                    reach = !(crashPage && crashList.isNullOrEmpty()),
                    // The Header page pins a preview of the top of home, so the user sees each change.
                    // Only when the header is on: when it is off, there is no header to show.
                    pinned = if (remember(version.value) { config[Keys.HEADER_SHOW] } && open?.id == HEADER_CATEGORY) {
                        { PeekFade(peek) { HeaderPreview(vm) } }
                    } else null,
                ) {
                    if (com.mtwabpin.kolahal.BuildConfig.ASSISTANT && open?.id == ASSISTANT_CATEGORY) {
                        assistantSettings(vm, version, undo, say)
                        return@GuiListPage
                    }
                    if (open != null) {
                        if (open.id == LAB_CATEGORY) labIntro()
                        // In place of the settings, which nothing would follow.
                        val needs = open.id == SHADERS_CATEGORY && !Shaders.supported
                        if (needs) item(key = "needs") { ShadersNeedAndroid() }
                        if (manage.isNotEmpty()) {
                            item(key = "manage:${open.id}") {
                                PeekFade(peek, Modifier.animateItem()) {
                                    ActionGroup(
                                        manage.map { m ->
                                            Action(
                                                m.icon ?: open.icon,
                                                m.title,
                                                m.subtitle,
                                                chevron = true
                                            ) { vm.openScreen(m.screen) }
                                        }
                                    )
                                }
                            }
                        }
                        // What is over the next group: rows, only words, or nothing yet.
                        var rowsOver = manage.isNotEmpty()
                        var first = !rowsOver && !needs && open.id != LAB_CATEGORY
                        for ((title, all) in open.groups) {
                            val shows = groupShows(all.filter { it in applicableKeys }, missing)
                            val keys = shows.keys
                            if (shows.isEmpty) continue
                            val gap = if (rowsOver) GROUP_GAP else 0.dp
                            val top = first
                            rowsOver = true
                            first = false
                            item(key = "h:${open.id}:$title") {
                                PeekFade(
                                    peek,
                                    modifier = Modifier.animateItem()
                                ) { if (title != null) GroupHeader(title, top) else Spacer(Modifier.height(gap)) }
                            }
                            keys.forEachIndexed { index, key ->
                                item(key = key.key) {
                                    PeekFade(
                                        peek,
                                        keep = peek?.key == key.key,
                                        modifier = Modifier.animateItem()
                                    ) {
                                        SettingItem(vm, key, version, index, keys.size, undo, hint)
                                    }
                                }
                            }
                            accessItems(shows, "${open.id}:$title", { peek }, ask)
                        }
                        if (open.id == BACKUP_CATEGORY) {
                            item(key = "h:backup-files") { Spacer(Modifier.height(GROUP_GAP)) }
                            item(key = "backup") {
                                val backupVersion by vm.backupActions.backupVersion.collectAsStateWithLifecycle()
                                val folder by produceState<String?>(null, backupVersion) {
                                    value =
                                        withContext(Dispatchers.IO) { vm.backupActions.backupFolderLine() }
                                }
                                ActionGroup(
                                    listOf(
                                        Action(
                                            R.drawable.ic_folder,
                                            "Backup folder",
                                            folder
                                                ?: "Not chosen yet: automatic backups and Back up now write there"
                                        ) { vm.askBackupFolder(false) },
                                        Action(
                                            R.drawable.ic_download,
                                            "Back up now",
                                            "Today's backup file, in the backup folder",
                                            onClick = { vm.backupActions.backUpNow() }),
                                        Action(
                                            R.drawable.ic_download,
                                            "Export everything",
                                            "Settings, apps, plugins with their databases, todos, notes, reminders, feeds and the log in one zip file (notification and call lines stay on the phone)",
                                            onClick = vm::requestBackupExport
                                        ),
                                        Action(
                                            R.drawable.ic_upload,
                                            "Import a backup",
                                            "Restores everything from a zip or an older JSON file (replaces todos, notes, feeds, the log and plugin databases)",
                                            onClick = vm::requestBackupImport
                                        ),
                                    )
                                )
                            }
                        }
                        if (commandsOpen) commandsPage(vm, version, commandQuery) { commandQuery = it }
                        if (open.id == LAB_CATEGORY) labFeatures(labOn) { feature ->
                            when (feature) {
                                // Make a picture is in a scene's details, on the Shaders tab.
                                Lab.Feature.PICTURE -> vm.switchTab(Screen.SHADERS)
                                Lab.Feature.HAPTICS -> { category.value = HAPTICS_PAGE }
                                Lab.Feature.FOLDERS -> { category.value = FOLDERS_PAGE }
                                Lab.Feature.TABLES -> { category.value = TABLES_PAGE }
                                // The others have a switch and no row.
                                else -> Unit
                            }
                        }
                        if (open.id == "look") {
                            // What the wallpaper can become, as `wallpaper` lists it: the theme's color, a shader, Android's list.
                            item(key = "h:wallpaper") { PeekFade(peek) { GroupHeader("Wallpaper") } }
                            item(key = "wallpaper") {
                                PeekFade(peek) {
                                    WallpaperGroup(
                                        inUse.takeIf(com.mtwabpin.kolahal.data.MaterialYou::isOne) ?: com.mtwabpin.kolahal.data.MaterialYou.NAME,
                                        say,
                                        onShaders = { vm.openScreen(Screen.SHADERS) },
                                        onGet = { vm.openScreen(Screen.GET_SHADERS) },
                                    )
                                }
                            }
                            item(key = "h:own-themes") { PeekFade(peek) { GroupHeader("Your themes") } }
                            item(key = "own-themes") {
                                PeekFade(peek) {
                                    ActionGroup(
                                        ownThemes.map { name ->
                                            Action(
                                                R.drawable.ic_palette,
                                                name,
                                                if (name == inUse) "In use · tap to change it" else "Tap to change it",
                                                chevron = true
                                            ) {
                                                vm.openThemeBuilder(name)
                                            }
                                        } + Action(
                                            R.drawable.ic_add,
                                            "Create a theme",
                                            "Start from the theme in use and pick any color",
                                            chevron = true
                                        ) {
                                            vm.openThemeBuilder(null)
                                        } + Action(
                                            R.drawable.ic_upload,
                                            "Import a theme",
                                            "A theme file someone shared, or one you exported"
                                        ) {
                                            val types = arrayOf("application/json", "text/*", "application/octet-stream")
                                            launchPicker(context) { importTheme.launch(types) }
                                        },
                                    )
                                }
                            }
                        }
                        return@GuiListPage
                    }

                    if (aboutPage) {
                        aboutItems(
                            crashList?.size,
                            isHome = isHome,
                            canBeHome = canBeHome,
                            onRefreshIsHome = { vm.refreshIsHome() },
                            onTour = { vm.openScreen(Screen.ONBOARDING) },
                            onCrashReports = { category.value = CRASHES_PAGE },
                            say = say,
                            labOn = { Lab.on(config) },
                            onLabOn = { config.set(Keys.LAB_ON, "on") },
                            sayNow = labToast,
                        )
                        return@GuiListPage
                    }

                    if (hapticsPage) {
                        if (labOn) hapticsPage(haptics, hapticSupport)
                        return@GuiListPage
                    }

                    if (foldersPage) {
                        if (labOn) folderAccessPage(grantList) { removing = it }
                        return@GuiListPage
                    }

                    if (page.tables) {
                        if (labOn) tablesPage(databaseList) { category.value = Tables.pageId(it) }
                        return@GuiListPage
                    }

                    if (crashPage) {
                        crashReportsPage(
                            crashList,
                            onOpen = { openCrash = it },
                            onDeleteAll = { askingDeleteAll = true },
                        )
                        return@GuiListPage
                    }

                    if (searching) {
                        // From the top, in reading order: the screens, then each category's settings under its title.
                        val hits = allCategories().flatMap { c ->
                            c.keys.filter {
                                it in applicableKeys && matches(
                                    it,
                                    query.trim()
                                )
                            }.map { c to it }
                        }
                        val screens = SCREEN_ROWS.filter { it.matches(query.trim()) }
                        if (hits.isEmpty() && screens.isEmpty()) animatedItem(key = "nohits") { NoMatchNote("No setting matches “${query.trim()}”") }
                        if (screens.isNotEmpty()) item(key = "hit:screens") {
                            PeekFade(peek, Modifier.animateItem()) {
                                // A tab (Shaders) is switched to, as its tab does; another screen opens over Settings.
                                ActionGroup(screens.map { row ->
                                    row.action { s ->
                                        when {
                                            row.module != null -> vm.openHeaderModule(row.module)
                                            s in FEATURE_TABS -> vm.switchTab(s)
                                            else -> vm.openScreen(s)
                                        }
                                    }
                                })
                            }
                        }
                        hits.groupBy({ it.first }, { it.second }).entries.forEachIndexed { h, (c, found) ->
                            val shows = groupShows(found, missing)
                            val keys = shows.keys
                            item(key = "h:hit:${c.id}") { PeekFade(peek, Modifier.animateItem()) { GroupHeader(c.title, first = h == 0 && screens.isEmpty()) } }
                            keys.forEachIndexed { index, key ->
                                item(key = "hit:" + key.key) {
                                    PeekFade(
                                        peek,
                                        keep = peek?.key == key.key,
                                        modifier = Modifier.animateItem()
                                    ) { SettingItem(vm, key, version, index, keys.size, undo, hint) }
                                }
                            }
                            accessItems(shows, "hit:${c.id}", { peek }, ask)
                        }
                        return@GuiListPage
                    }

                    item(key = "categories") {
                        ActionGroup(shownCategories(labOn)
                            .flatMap { c ->
                                listOf(Action(c.icon, c.title, c.subtitle, chevron = true) {
                                    category.value = c.id
                                }) + SCREEN_ROWS.filter { it.after == c.id }
                                    .map { it.action(vm::openScreen) }
                            })
                    }
                    item(key = "h:more") { Spacer(Modifier.height(GROUP_GAP)) }
                    item(key = "more") {
                        val backup = allCategories().first { it.id == BACKUP_CATEGORY }
                        ActionGroup(
                            listOf(
                                Action(
                                    R.drawable.ic_check,
                                    "Setup checklist",
                                    "Default launcher, permissions, battery",
                                    chevron = true
                                ) { vm.openScreen(Screen.SETUP) },
                                Action(
                                    backup.icon,
                                    backup.title,
                                    backup.subtitle,
                                    chevron = true
                                ) { category.value = BACKUP_CATEGORY },
                                Action(
                                    R.drawable.ic_info,
                                    "About",
                                    "Guide, tour, crash reports, version",
                                    chevron = true
                                ) { category.value = ABOUT_PAGE },
                            )
                        )
                    }
                }
            }
            PeekHint(peek != null, Modifier.align(Alignment.TopCenter))
            // The tapped crash report. After a delete, the list is read again.
            openCrash?.let { c ->
                CrashSheet(
                    c,
                    onDismiss = { openCrash = null },
                    onDeleted = { crashReads++ },
                    say = say
                )
            }
            removing?.let { grant ->
                RemoveAccessDialog(grant, onDismiss = { removing = null }) {
                    removing = null
                    tapScope.launch {
                        var why: String? = null
                        withContext(Dispatchers.IO) {
                            Saving.orSay("Couldn't remove access to ${grant.name}", { why = it }) { FolderAccess.remove(context, grant.uri) }
                        }
                        grantReads++
                        snackbar.showSnackbar(why ?: "Removed access to ${grant.name}")
                    }
                }
            }
            val backup by vm.backupActions.picked.collectAsStateWithLifecycle()
            backup?.let { picked ->
                ConfirmDialog(
                    title = "Restore this backup?",
                    text = picked.text,
                    confirm = "Restore",
                    onDismiss = { vm.backupActions.answer(false) },
                ) { vm.backupActions.answer(true) }
            }
            if (askingDeleteAll) {
                val count = crashList?.size ?: 0
                ConfirmDialog(
                    title = "Delete all crash reports?",
                    text = (if (count == 1) "The crash report kept on this phone is deleted."
                    else "The $count crash reports kept on this phone are deleted.") + " This can't be undone.",
                    confirm = "Delete",
                    icon = R.drawable.ic_delete,
                    onDismiss = { askingDeleteAll = false },
                ) {
                    askingDeleteAll = false
                    val n = CrashReports.clear(context)
                    crashReads++
                    say(if (n == 1) "Deleted 1 crash report" else "Deleted $n crash reports")
                }
            }
        }
    }
}

/** The key of Settings' main page in [PageStack]. */
private const val MAIN_PAGE = ""

/** One of Settings' pages, by its id ([TerminalViewModel.settingsCategory]): null for the main page. */
private class SettingsPage(id: String?) {
    val open = allCategories().firstOrNull { it.id == id }
    val crash = id == CRASHES_PAGE
    val about = id == ABOUT_PAGE

    // Lab's haptics test opens from Lab's page.
    val haptics = id == HAPTICS_PAGE

    // So does Folder access.
    val folders = id == FOLDERS_PAGE

    // And Tables, the list. Each table opens from it.
    val tables = id == TABLES_PAGE
    val table = Tables.ref(id)

    /** A page that opens from Lab's, or from one of those. */
    val inLab = haptics || folders || tables || table != null

    /** The main page: the navigation bar at the bottom, and the search behind its button. */
    val main = open == null && !about && !crash && !inLab

    /** The main page 0, a page opened from it 1, and Crash reports (from About) and Lab's pages 2, a table 3. */
    val depth = if (main) 0 else if (table != null) 3 else if (crash || inLab) 2 else 1
    val title = open?.title ?: if (crash) "Crash reports" else if (haptics) "Haptics test" else if (folders) "Folder access" else if (tables) "Tables" else if (about) "About" else "Settings"
    val subtitle = open?.subtitle ?: when {
        crash -> "Kept on this phone"
        inLab -> "Lab"
        about -> "Kolahal"
        else -> null
    }
}

/** The row that opens this screen. */
private fun ScreenRow.action(open: (Screen) -> Unit) =
    Action(icon, title, subtitle, chevron = true) { open(screen) }

/**
 * Under a group's settings, the line and the button for each access that [shows] asks for ([groupShows]).
 * [group] keeps their keys apart from another group's.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.accessItems(
    shows: GroupShows,
    group: String,
    peek: () -> TerminalViewModel.Peek?,
    ask: (Access) -> Unit,
) {
    for (word in shows.asks) item(key = "access:$group:$word") {
        PeekFade(peek(), modifier = Modifier.animateItem()) {
            AccessNeeded(
                word,
                ask,
                Modifier.padding(start = 16.dp, end = 16.dp, top = if (shows.keys.isEmpty()) 0.dp else 8.dp),
            )
        }
    }
}

/**
 * Adds a settings category's grouped rows to a list in another screen. For example, the Feeds tab
 * shows the feeds category. The caller must read [applicable] outside the list's content (see [SettingsScreen]).
 * [undo] shows "Reset …" with Undo in the page's snackbar after a reset.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.categorySettings(
    vm: TerminalViewModel,
    id: String,
    version: State<Int>,
    applicable: Set<ConfigKey<*>>,
    undo: UndoMessage? = null,
) {
    val category = allCategories().firstOrNull { it.id == id } ?: return
    // The first group stands under the other screen's own title for these.
    var rowsOver = false
    for ((title, all) in category.groups) {
        val keys = all.filter { it in applicable }
        if (keys.isEmpty()) continue
        val gap = if (rowsOver) GROUP_GAP else 0.dp
        rowsOver = true
        animatedItem(key = "h:$id:$title") {
            if (title != null) GroupHeader(title) else Spacer(Modifier.height(gap))
        }
        keys.forEachIndexed { index, key ->
            animatedItem(key = key.key) { SettingItem(vm, key, version, index, keys.size, undo) }
        }
    }
}
