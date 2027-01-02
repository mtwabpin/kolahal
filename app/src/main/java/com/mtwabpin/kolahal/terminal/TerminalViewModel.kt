// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mtwabpin.kolahal.PlainStart
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.CommandsOff
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.commands.LogQuery
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.FontFiles
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Reserve
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StatusLine
import com.mtwabpin.kolahal.data.StatusLines
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.script.FormRequest
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.productivity.ReminderChoice
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.script.PluginTaps
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.status.DeviceStatus
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.commands.CommandProcessor
import com.mtwabpin.kolahal.terminal.commands.failedLine
import com.mtwabpin.kolahal.terminal.commands.reason
import com.mtwabpin.kolahal.timeToAct
import com.mtwabpin.kolahal.unlock.UnlockCounter
import com.mtwabpin.kolahal.web.WebHold
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * Returns the ↑ history after [fresh] lines (oldest first) were added to it:
 * - the new commands come first, newest first;
 * - each text appears once;
 * - at most [limit] entries in total;
 * - a line of a locked private space ([locked], by serial) is left out, as the log leaves it out.
 * This gives the same result as [LogRepository.commandHistory].
 */
internal fun withNewCommands(
    history: List<String>,
    fresh: List<LogEntry>,
    limit: Int = LogRepository.HISTORY_LIMIT,
    locked: Set<Long> = emptySet(),
): List<String> {
    val added = fresh.asReversed().filter { it.kind == LogKind.COMMAND && it.ctx.userSerial !in locked }.map { it.text }
    return if (added.isEmpty()) history else (added + history).distinct().take(limit)
}

@OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TerminalViewModel(app: Application) :
    AndroidViewModel(app), TerminalUi {
    private val context: Context get() = getApplication()

    /** Reload requests from all sources (log changes, paging, resume) go into one pipeline. The latest request wins. */
    private val reloadRequests = MutableStateFlow(0L)
    private fun requestReload() = reloadRequests.update { it + 1 }

    /** Home's coming and going, as the log sees it: when the page is read, and what arrived while away ([HomeSession]). */
    private val session = HomeSession(object : HomeSession.Host {
        override val newest: Long? get() = pager.newest
        override var storedSeenUpTo: Long
            get() = logs.seenUpTo
            set(value) {
                logs.seenUpTo = value
            }
        override val freshMinutes: Long get() = config[Keys.LOG_FRESH].toLong()
        override val freshOnLock: Boolean get() = config[Keys.LOG_FRESH_ON_LOCK]
        override fun dropScreen(seen: Long) {
            // The "earlier lines" row comes back with the reload, with the new count.
            if (pager.dropUpTo(seen)) _hiddenLines.value = 0
            // The list takes the change at once, with no item motion ([com.mtwabpin.kolahal.ui.home.LineMotion.seeFresh]).
            _freshScreens.update { it + 1 }
        }

        override val rowsMarks: Pair<Long, Long>? get() = pager.rowsMarks
        override fun hideScreen(seen: Long) = logs.hideScreen(seen)
        override fun maxId(): Long = logs.maxId()
        override fun requestReload() {
            this@TerminalViewModel.requestReload()
        }
    })

    /**
     * True while home is shown: from [onResume] (once a fresh screen is decided) to MainActivity's onStop.
     * The log page is read again, and a `/` search runs, only during this time ([HomeSession.reading]).
     */
    private val reading: MutableStateFlow<Boolean> get() = session.reading

    /** True when coming back after a stop. Then the single read of the page on return doesn't wait. */
    private var back: Boolean
        get() = session.back
        set(value) {
            session.back = value
        }

    /**
     * Called on MainActivity's onStart (true) and onStop (false). While stopped, the log page and a
     * `/` search aren't read, and contacts wait to reload. On return, [onResume] starts them again.
     * A clean screen that is due is applied before the window shows ([HomeSession.onStarted]).
     */
    fun onStarted(on: Boolean) {
        homeStarted = on
        // log.fresh-on-lock: the keyguard still up as home starts is an unlock under way, which a
        // broadcast may not have told yet.
        if (on && config[Keys.LOG_FRESH_ON_LOCK] && keyguardUp()) onPhoneLocked()
        // On return, [onResume] starts reading again.
        session.onStarted(on, viewModelScope)
        com.mtwabpin.kolahal.contacts.ContactsRepository.get(context).setActive(on)
    }

    /** Serials of private spaces that are locked, or that Android doesn't list. */
    private fun lockedPrivate(profiles: List<Profile>): Set<Long> = appsRepo.lockedSerials(profiles)

    private val logs = LogRepository.get(app)
    private val appsRepo = AppRepository.get(app)
    private val scripts = ScriptRepository.get(app)
    private val unlockCounter = UnlockCounter.get(app)
    private val processor = CommandProcessor(app, this)
    private val appPrefs = AppPrefs.get(app)
    private val completer = Completer(app, object : Completer.Data {
        override val history get() = this@TerminalViewModel.history
        override val scripts get() = scriptList.value
        override val commandNames get() = _commandNames.value
        override val screenScripts get() = _screenScripts.value
        override val scriptUsages get() = this@TerminalViewModel.scriptUsages
        override val scriptDescriptions get() = this@TerminalViewModel.scriptDescriptions
        override val statusNames get() = _lines.value.mapTo(HashSet()) { it.name }
        override fun isCopy(plugin: String) = scriptActions.scriptCatalog.isCopy(plugin)
        override val sharedNames
            get() = scriptActions.sharedNames()
        override val sharedShaders
            get() = scriptActions.sharedScripts.value.shaders.let { all ->
                all.map { com.mtwabpin.kolahal.script.ScriptSources.ref(all, it) }
            }
        override val scriptSources
            get() = scriptActions.scriptCatalog.added()
                .map(com.mtwabpin.kolahal.script.ScriptSources::nameOf)
                .filterNot(com.mtwabpin.kolahal.script.ScriptSources::isOwn)

        // The same lists as the widget cards and the header ([OwnData]): read again at each write.
        override val feeds get() = ownData.feed.feeds.value.orEmpty()
        override val todos get() = ownData.feed.todos.value.orEmpty()
        override val notes get() = ownData.feed.notes.value.orEmpty()
        override val reminders get() = ownData.feed.reminders.value.orEmpty()
        override val logSources get() = this@TerminalViewModel.logSources
    })

    /**
     * The scripts. Refreshed outside the main thread whenever the log changes (every script action
     * writes to the log), and after a change on the script screens. [ScriptActions] is its one writer.
     */
    val scriptList: StateFlow<List<Script>>
        field = MutableStateFlow<List<Script>>(emptyList())

    private val actionsHost = object : ScriptActions.Host {
        override fun io(block: suspend () -> Unit) = this@TerminalViewModel.io(block)
        override fun fileOp(label: String, block: suspend () -> Unit) =
            this@TerminalViewModel.fileOp(label, block)

        override fun notice(text: String, error: Boolean, undo: (() -> Unit)?) =
            this@TerminalViewModel.notice(text, error, undo)

        override fun notice(text: String, copy: String) =
            this@TerminalViewModel.notice(text, ctx = LogContext.of(LogContext.COPY to copy))

        override fun show(text: String) = this@TerminalViewModel.show(text)
        override fun emit(event: UiEvent) {
            _events.tryEmit(event)
        }

        override fun openEditor(script: Script) = this@TerminalViewModel.openEditor(script)
        override fun setCommandScripts(list: List<Script>) =
            this@TerminalViewModel.setCommandScripts(list)

        override fun runCommand(cmd: String) = this@TerminalViewModel.runCommand(cmd)
    }

    /** The actions that the script screens perform on scripts: switches, timers, keys, options, files and installs. */
    val scriptActions = ScriptActions(app, viewModelScope, scriptList, actionsHost)

    /** The actions of the Shaders screen and of Get shaders. */
    val shaderActions = ShaderActions(app, scriptActions, actionsHost)

    /** Backup files, and the folder for automatic backups. */
    val backupActions = BackupActions(app, scriptActions, actionsHost)

    private val _commandNames = MutableStateFlow<List<String>>(emptyList())

    /** Names of `@command` scripts. They are one of the inputs for suggestions. */
    val commandNames: StateFlow<List<String>> = _commandNames.asStateFlow()

    /** Usage lines of the command scripts that have a known one (see [ScriptMeta.usage]). Set together with [commandNames]. */
    @Volatile
    private var scriptUsages: Map<String, String> = emptyMap()

    /** The `@desc` of each command script that has one, for its suggestion row. Set together with [commandNames]. */
    @Volatile
    private var scriptDescriptions: Map<String, String> = emptyMap()

    /**
     * The usage lines of [scripts] with those of the [builtIn] commands. Instant launch checks a line against these on every key.
     * [gui]: as the gui style offers them, without the tty commands and the [screens] scripts ([TtyCommands]).
     */
    private class CommandUsages(val builtIn: Map<String, String>, val scripts: Map<String, String>, val screens: Set<String>) {
        val all: Map<String, String> = scripts + builtIn
        val gui: Map<String, String> = (scripts - screens) + (builtIn - TtyCommands.ONLY)
    }

    /** Set together with [commandNames], and made again when the catalog changes (a Lab feature's switch). */
    @Volatile
    private var commandUsages = CommandUsages(CommandCatalog.COMMAND_USAGES, emptyMap(), emptySet())
        get() = field.takeIf { it.builtIn === CommandCatalog.COMMAND_USAGES }
            ?: CommandUsages(CommandCatalog.COMMAND_USAGES, field.scripts, field.screens).also { field = it }

    private val _screenScripts = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The ones of [commandNames] that draw a full-screen screen (`@uses tty`, [ScriptMeta.isScreen]):
     * TTY things, which the gui style doesn't offer ([TtyCommands.offeredScripts]). Set together with [commandNames].
     */
    val screenScripts: StateFlow<Set<String>> = _screenScripts.asStateFlow()

    /**
     * [commandUsages] as the home style offers them, without the
     * built-in commands turned off (commands.off): their names are plain words.
     */
    private fun usages(): Map<String, String> {
        val tty = HomeStyles.ttyNow(config)
        val off = commandsOff(tty)
        val all = commandUsages.let { if (tty) it.all else it.gui }
        return if (off.isEmpty()) all else all - off
    }

    /** The built-in commands turned off (commands.off), as the home style ([tty]) counts them. */
    private fun commandsOff(tty: Boolean = HomeStyles.ttyNow(config)): Set<String> =
        TtyCommands.off(CommandsOff.off(config), tty)

    /** The pages `gui` offers now ([GuiScreens.offered]), by every name: a whole `gui <page>` runs without Enter ([InstantRun.wholeLine]). */
    private fun guiPages(): List<String> = GuiScreens.offered(commandsOff()).flatMap { it.names }

    /** The command scripts the home style offers ([TtyCommands.offeredScripts]): in the gui style, none that draws a screen. */
    private fun offeredScripts(): List<String> =
        TtyCommands.offeredScripts(_commandNames.value, _screenScripts.value, HomeStyles.ttyNow(config))

    /**
     * What [setCommandScripts] read last: each script's name, whether it is on, and its code.
     * Only the script list's one writer ([ScriptActions]) calls it, one call at a time.
     */
    private var commandsFrom: List<Triple<String, Boolean, String>>? = null

    /**
     * Reads the command scripts' usage and description again, only when a name, a switch or a code
     * changed: not after each run. All four fields come from [list]: they are made first, then set
     * together, and [commandsFrom] is set last, so a failed read is tried again with the next list.
     */
    private fun setCommandScripts(list: List<Script>) {
        val from = list.map { Triple(it.name, it.enabled, it.allCode) }
        if (from == commandsFrom) return
        val commands = list.filter { it.enabled }
            .mapNotNull { s -> s.parsed.takeIf { it.isCommand }?.let { s to it } }
        val usages =
            commands.mapNotNull { (s, meta) -> meta.usage(s.name)?.let { s.name to it } }.toMap()
        val descriptions =
            commands.mapNotNull { (s, meta) -> meta.description?.let { s.name to it } }.toMap()
        val screens = commands.filter { (_, meta) -> meta.isScreen }.mapTo(HashSet()) { (s, _) -> s.name }
        scriptUsages = usages
        commandUsages = CommandUsages(CommandCatalog.COMMAND_USAGES, usages, screens)
        scriptDescriptions = descriptions
        _screenScripts.value = screens
        _commandNames.value = commands.map { (s, _) -> s.name }
        commandsFrom = from
    }

    /** Goes up by one when aliases, hidden apps or labels change. */
    val appPrefsVersion: StateFlow<Int> get() = appPrefs.version

    /** Your aliases, for `gui alias`. */
    val aliasEditing = AliasEditing(app)

    /** Every stored `status(text, opts)` line, by script name. */
    private val _lines = MutableStateFlow<List<StatusLine>>(emptyList())

    /** The [LogRepository.statusVersion] the lines were read at; -1 before the first read. */
    @Volatile
    private var linesRead = -1L

    /** Held while the status lines are read ([refreshStatusLines]). */
    private val linesLock = Any()

    /** The status lines of scripts that are on, by name. Their cards on the Scripts screen show them. */
    val statuses: StateFlow<Map<String, String>> = combine(_lines, scriptList) { lines, list ->
        if (lines.isEmpty()) return@combine emptyMap()
        val on = list.filter { it.enabled }.mapTo(HashSet()) { it.name }
        lines.filter { it.name in on }.associate { it.name to it.text }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * The status lines you pinned ([ScriptAccess.HEADER]), of scripts that are on. The pinned header
     * shows them after what's playing, by name. A plain start shows none ([PlainStart]).
     */
    val pinned: StateFlow<List<StatusLine>> = combine(_lines, scriptList) { lines, list ->
        if (lines.isEmpty() || PlainStart.on) return@combine emptyList()
        // A script's permissions are read from its code, so check only scripts that have a line.
        val named = lines.mapTo(HashSet()) { it.name }
        val shown =
            list.filter { it.name in named && it.enabled && it.grants.allows(ScriptAccess.HEADER) }
                .mapTo(HashSet()) { it.name }
        lines.filter { it.name in shown }
    }
        // It reads each script's permissions from its code: off the main thread.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** False until [refreshCaches] has read the scripts for the first time. */
    private val scriptsRead = MutableStateFlow(false)

    /** Whether [scriptList] was read: an empty one before that says nothing. */
    val scriptsKnown: StateFlow<Boolean> get() = scriptsRead

    /** Only [widgetScripts] uses it. */
    private val widgetReader = WidgetScriptReader()

    /**
     * The scripts as the widget screens see them ([WidgetScript]), by name. Null until the scripts
     * are read: an empty [scriptList] alone does not say whether there are no scripts.
     * - It follows [scriptList], and is made off the main thread.
     * - It changes only with a script's title, switches, `@widget` line or `@option` lines. [scriptList]
     *   changes at every run, and this does not: a card or a picker row is not drawn again then.
     */
    val widgetScripts: StateFlow<Map<String, WidgetScript>?> = combine(
        scriptList,
        scriptsRead
    ) { list, read -> if (read) widgetReader.read(list) { ScriptRepository.get(context).notSetUp(it) } else null }
        .keptInPlainStart("Reading the plugins' widgets")
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The `@icon` of each script, by the script's name ([ScriptMeta.icon]): home's log ends a
     * script's lines with it, those already there too. It follows [scriptList], off the main thread,
     * and changes only when a script's icon or name does.
     */
    val scriptIcons: StateFlow<Map<String, String>> = scriptList
        .map { list -> list.mapNotNull { s -> ScriptMeta.parse(s.code).icon?.let { s.name to it } }.toMap() }
        .distinctUntilChanged()
        .keptInPlainStart("Reading the plugins' icons")
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * This flow, which reads plugins' code at every start. In a plain start, code it can't read is a line in the log and
     * the flow ends there, so home comes up. Otherwise home crashes, and that is reported ([PlainStart]).
     */
    private fun <T> Flow<T>.keptInPlainStart(what: String): Flow<T> =
        if (!PlainStart.on) this else catch { com.mtwabpin.kolahal.data.Quietly.report(context, what, it) }

    /**
     * Kolahal's own data for the built-in widgets: todos, notes, reminders, shortcuts, what plays
     * and the calendar ([OwnData]). It reads on IO threads, and only what a card collects.
     */
    private val ownData = OwnData(app, viewModelScope)

    /** What the cards of the widgets page read from here, and not from the database ([WidgetFeed]). */
    val widgetFeed = WidgetFeed(widgetScripts, ownData.feed)

    /** The Shortcuts widget's list, for its editor on the Widgets screen. Null until it is read. */
    val shortcuts: StateFlow<List<com.mtwabpin.kolahal.widgets.Shortcut>?> get() = ownData.feed.shortcuts

    /**
     * Stores the Shortcuts widget's list. Only the Widgets screen's editor calls this: the list
     * holds commands that a tap runs as if you had typed them, so no command and no script may
     * write it (ShortcutsWriteTest).
     */
    fun saveShortcuts(list: List<com.mtwabpin.kolahal.widgets.Shortcut>) =
        ownData.saveShortcuts(list)

    /** True when a tap on the Shortcuts card asked for the editor. The Widgets screen opens it, then calls [shortcutsEditorOpened]. */
    val shortcutsEditorAsked: StateFlow<Boolean> get() = ownData.shortcutsEditorAsked

    fun shortcutsEditorOpened() = ownData.shortcutsEditorOpened()

    private val _widgetOptionsAsked =
        MutableStateFlow<com.mtwabpin.kolahal.widgets.WidgetRef?>(null)

    /**
     * The widget whose options the Widgets screen should show: a further widget of a script that
     * the picker just placed, so you can set what differs from the script's own options. Null when
     * nothing is asked. The Widgets screen opens its settings page, then calls [widgetOptionsOpened].
     */
    val widgetOptionsAsked: StateFlow<com.mtwabpin.kolahal.widgets.WidgetRef?> =
        _widgetOptionsAsked.asStateFlow()

    /** Asks the Widgets screen to show the options of the widget [ref] ([widgetOptionsAsked]). */
    fun askWidgetOptions(ref: com.mtwabpin.kolahal.widgets.WidgetRef) {
        _widgetOptionsAsked.value = ref
    }

    fun widgetOptionsOpened() {
        _widgetOptionsAsked.value = null
    }

    /**
     * When each pinned line last ran again for its `refresh`, by script name, in [android.os.SystemClock.elapsedRealtime]
     * time ([PinnedTurns]). Only the main thread uses it.
     */
    private val pinRuns = HashMap<String, Long>()

    /**
     * Runs again the pinned lines that ask for it (`refresh`) and are due. Home calls this every second
     * while the pinned header is on screen, so they run only then. A line that is still running is left alone.
     */
    fun refreshPinned(now: Long = android.os.SystemClock.elapsedRealtime()) {
        val due = PinnedTurns.due(pinned.value, pinRuns, now)
        com.mtwabpin.kolahal.script.LineFollower.get(context).homeRuns(pinned.value.map { it.name }, due, now)
        if (due.isEmpty()) return
        due.forEach { pinRuns[it] = now }
        io {
            due.forEach { name ->
                scripts.byName(name)?.let { ScriptScheduler.refreshPinned(context, it) }
            }
        }
    }

    /** The lines the log shows, oldest first ([LogPager]). */
    val entries: StateFlow<List<LogEntry>> get() = pager.entries

    private val _filter = MutableStateFlow(logs.filter?.let(LogFilter::parse))

    /** `log only …`: the log shows only these lines until ✕, Back, `log all` or another command. */
    val filter: StateFlow<LogFilter?> = _filter.asStateFlow()

    /** How many lines [filter] lets through, shown on its bar. */
    val filterCount: StateFlow<Int> get() = pager.filterCount

    /** The sources of the log's lines, newest first. `/@` and `log only` suggest them. */
    @Volatile
    private var logSources: List<String> = emptyList()

    /** The log column's width on screen, from the last layout ([onLogWidth]). `fetch` fits its lines to this width. */
    @Volatile
    private var logWidth: Int? = null

    fun onLogWidth(px: Int) {
        if (px > 0) logWidth = px
    }

    override fun logWidthPx(): Int? = logWidth

    override fun filterLog(filter: LogFilter?) {
        if (_filter.value == filter) return
        _filter.value = filter
        // Kept until cleared, also after leaving home and after a restart.
        logs.filter = filter?.kept
        requestReload()
    }

    /** The page that is open ([Navigation]). */
    val screen: StateFlow<Screen> get() = navigation.screen

    /** How [screen] last changed: open, back, another tab or home ([Navigation.move]). */
    val screenMove: ScreenMove get() = navigation.move

    /** What the log list shows: entries (with dimming and gutter) and day separators. */
    val rows: StateFlow<List<LogRow>> get() = pager.rows
    /** False until a reload has set [rows] ([LogPager.rowsLoaded]), so an empty list then means an empty log, not "not read yet". */
    val rowsLoaded: StateFlow<Boolean> get() = pager.rowsLoaded

    val apps: StateFlow<List<AppEntry>> = appsRepo.apps
    val profiles: StateFlow<List<Profile>> = appsRepo.profiles
    val unlocksToday: StateFlow<Int> = unlockCounter.today
    val status: StateFlow<Status> = DeviceStatus.get(app).status
    val config: Config = Config.get(app)
    private val mediaRepo = com.mtwabpin.kolahal.control.MediaRepository.get(app)

    /**
     * The media session for the header. Null without notification access or without a session.
     * [com.mtwabpin.kolahal.control.NowPlaying.showInHeader] hides an idle one.
     */
    val nowPlaying: StateFlow<com.mtwabpin.kolahal.control.NowPlaying?> = mediaRepo.nowPlaying

    /** The header's now-playing line: a tap toggles play/pause, a long-press (or ⏭) skips. */
    fun mediaToggle() =
        io { mediaRepo.send(com.mtwabpin.kolahal.control.MediaRepository.Action.TOGGLE) }

    fun mediaNext() =
        io { mediaRepo.send(com.mtwabpin.kolahal.control.MediaRepository.Action.NEXT) }

    /** The line in the prompt, with its cursor ([PromptActions.input]). */
    val input: TextFieldValue get() = prompt.input

    /** What the line in the prompt would change ([LivePreview]): what Enter would run, `theme ro` as `theme rose-pine`. */
    val livePreview: LivePreview?
        get() = preview(input.text, asTyped = false)

    /** The preview of [line], or of the line Enter runs in its place ([Completer.enterLine]) unless [asTyped]. */
    private fun preview(line: String, asTyped: Boolean): LivePreview? =
        LivePreview.of(line, config, enterLine = { if (asTyped) null else completer.enterLine(it) }) {
            FontFiles.customFile(getApplication()) != null
        }

    /**
     * The preview of a line that was just entered ([PromptActions.entered]). It stays until the
     * command has run; otherwise the old look would show for a moment.
     */
    private val entered: LivePreview? get() = prompt.entered

    /**
     * The look to use now, when it differs from the settings. Only on home: other screens show
     * what is in use.
     */
    val previewed: LivePreview?
        get() = entered ?: livePreview?.takeIf { screen.value == Screen.TERMINAL }

    /**
     * Opens [script] in the script editor, a window of its own for each script, at [line] when given
     * (an error's): the window in front opens it ([UiEvent.OpenScriptEditor]). Home stays as it is.
     */
    fun openEditorAt(script: Script, line: Int?, module: String? = null) {
        _events.tryEmit(UiEvent.OpenScriptEditor(script.id, line, module))
    }

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events

    /** The locked private spaces when [history] was read: their commands are left out of it. Written by [reload]. */
    private var historyLocks: Set<Long> = emptySet()

    /** The commands for ↑, newest first ([PromptActions.history]). Written by [reload] outside the main thread. Read on the main thread. */
    private var history: List<String>
        get() = prompt.history
        set(value) {
            prompt.history = value
        }

    /**
     * Receives launcher.run(cmd) and web.open(url) from scripts that the user started (see
     * HostApi.runCommand and HostApi.webOpen). A link opens as a tapped one does ([openUrl]). Also
     * the end of a run that could open its plugin's page ([HostApi.ACTION_PAGE], [PluginPages]): the
     * page it showed, or none and what it wrote to the log, goes to the plugin pages
     * ([PluginPageRuns.ended]).
     */
    private val runCommandReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.action == HostApi.ACTION_PAGE) {
                // A page that is only pictured opens nowhere (terminal/pictures/PictureRuns).
                if (intent.getStringExtra(PluginPages.EXTRA_RUN)?.startsWith(PluginPages.FOR_PICTURES) == true) return
                val script = intent.getStringExtra(HostApi.EXTRA_SCRIPT) ?: return
                pluginPages.ended(
                    script,
                    intent.getStringExtra(HostApi.EXTRA_ARGS).orEmpty(),
                    intent.getStringExtra(HostApi.EXTRA_PAGE),
                    intent.getStringExtra(PluginPages.EXTRA_INSTANCE).orEmpty(),
                    intent.getStringArrayListExtra(PluginPages.EXTRA_SAID).orEmpty(),
                    intent.getStringExtra(PluginPages.EXTRA_RUN),
                    intent.getLongExtra(PluginPages.EXTRA_ID, -1L).takeIf { it >= 0 },
                )
                return
            }
            if (intent.action == HostApi.ACTION_OPEN_URL) {
                intent.getStringExtra(HostApi.EXTRA_URL)?.let { this@TerminalViewModel.openUrl(it) }
                return
            }
            // Checked here, where the command runs, with the aliases as they are now: a sensitive command
            // never runs from a script. (The :script process checks first, but only without aliases.)
            val command = intent.getStringExtra(HostApi.EXTRA_COMMAND) ?: return
            // In a `&&` line, the command that is sensitive is named.
            val aliases = appPrefs.aliases()
            val tty = HomeStyles.ttyNow(config)
            val refused = com.mtwabpin.kolahal.commands.Chains.split(command)
                .firstOrNull { InstantRun.isSensitive(it, aliases, tty) }
            if (refused != null) {
                io {
                    logs.add(
                        LogKind.ERROR,
                        "launcher.run refused '${
                            refused.substringBefore(' ')
                        }'\nSensitive commands must be typed"
                    )
                }
                return
            }
            runCommand(command, byScript = true)
        }
    }

    /** A script's own screen (`tty.screen`): shown over home as the other screens are. */
    private val scriptScreens = ScriptScreenRequests(app, ::showScriptScreen)

    /** Whether the keyguard is up: the phone is locked, or its unlock is still under way. */
    private fun keyguardUp(): Boolean =
        context.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true

    /**
     * The phone is locked, or was until a moment ago, for `log.fresh-on-lock` ([HomeSession.onLocked]).
     * While the keyguard hides home, home is made clean then, so the unlock shows it clean.
     */
    internal fun onPhoneLocked() {
        if (config[Keys.LOG_FRESH_ON_LOCK]) session.onLocked(viewModelScope)
    }

    /** The keyguard looked for after the screen went off ([screenReceiver]). */
    private var lockWatch: kotlinx.coroutines.Job? = null

    /**
     * Where `log.fresh-on-lock` learns of a lock as early as it can, while home is hidden:
     * - the screen going off: the power button, and a lock delay of 0, lock then, and the keyguard comes a
     *   moment after the broadcast, so it is looked for a few times over the next seconds. Each time, as
     *   home's own pause may come after the first: a lock seen before it isn't kept ([HomeSession.onPause]);
     * - the screen coming on with the keyguard up, before the unlock.
     * MainActivity's onStart looks too ([onStarted]), and an unlock of a secure phone says it was locked
     * ([UnlockCounter.unlocked]). A screen that goes off and on inside Android's lock delay shows no
     * keyguard, so it doesn't count.
     */
    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, intent: android.content.Intent) {
            lockWatch?.cancel()
            lockWatch = null
            if (!config[Keys.LOG_FRESH_ON_LOCK]) return
            if (intent.action == android.content.Intent.ACTION_SCREEN_ON) {
                if (keyguardUp()) onPhoneLocked()
            } else lockWatch = viewModelScope.launch {
                for (wait in listOf(0L, 250L, 750L, 2_000L)) {
                    kotlinx.coroutines.delay(wait.milliseconds)
                    if (keyguardUp()) onPhoneLocked()
                }
            }
        }
    }

    override fun onCleared() {
        runCatching { context.unregisterReceiver(runCommandReceiver) }
        runCatching { context.unregisterReceiver(screenReceiver) }
        scriptScreens.stop()
        // The process may live on, and home come back in it: agreeing then would run in this view model, and do nothing.
        InstallAsks.clear()
        PictureAsks.clear()
        ServiceAsks.clear()
    }

    /** Now playing, scripts' commands, and the log's reloads while home is shown. Started by the init at the end. */
    private fun startWatching() {
        mediaRepo.start()
        androidx.core.content.ContextCompat.registerReceiver(
            context, runCommandReceiver,
            android.content.IntentFilter(HostApi.ACTION_RUN_COMMAND).apply {
                addAction(HostApi.ACTION_OPEN_URL)
                addAction(HostApi.ACTION_PAGE)
            },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scriptScreens.start()
        // log.fresh-on-lock: the screen going off and coming on. They are system broadcasts, so an
        // unexported receiver gets them.
        androidx.core.content.ContextCompat.registerReceiver(
            context, screenReceiver,
            android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON).apply {
                addAction(android.content.Intent.ACTION_SCREEN_OFF)
            },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // An unlock (USER_PRESENT) says the phone was locked only if it has a secure lock: with none, Android
        // sends it at every screen on.
        viewModelScope.launch {
            unlockCounter.unlocked.collect {
                val secure = context.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true
                if (secure) onPhoneLocked()
            }
        }
        viewModelScope.launch {
            // Bursts of changes (a script logging many lines, another process) collapse into one reload.
            // Locking or unlocking the private space shows or hides its lines.
            launch {
                appsRepo.profiles.map(::lockedPrivate).distinctUntilChanged().drop(1)
                    .collect { requestReload() }
            }
            // Away from home, only the trim continues. It keeps the log at its size limit as new lines arrive.
            launch { logs.version.collect { if (!reading.value) withContext(Dispatchers.IO) { runCatching { logs.trimIfOverdue() } } } }
        }
        // Reload only while home is shown, because nobody sees the page otherwise.
        // - The first read starts here, at once: when the view model is made, home is about to be
        //   shown ([reading] starts true). So the rows can be there for the first frame.
        // - On return, it reads what arrived in the meantime at once, and only once.
        // - Bursts wait (debounce).
        // It runs off the main thread, so neither a wait nor the start of a read waits for a frame.
        // collectLatest runs one reload at a time: a newer change cancels the one under way, and the
        // next starts once it ended.
        viewModelScope.launch(Dispatchers.Default) {
            reading.flatMapLatest { on ->
                if (on) combine(
                    logs.version,
                    reloadRequests
                ) { a, b -> a to b }.withIndex() else emptyFlow()
            }
                .debounce { if (it.index == 0 && (back || !pager.rowsLoaded.value)) 0L.also { back = false } else 40L }
                .collectLatest {
                    // A failed reload keeps the previous rows instead of crashing home. It is not logged,
                    // because writing to the log would trigger the next reload.
                    try {
                        reload()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        android.util.Log.w("Kolahal", "log reload failed", e)
                        // Home was started, and has no line to show: it says why.
                        if (Quietly.isPhones(e)) pager.showInstead(unreadableLine(Reserve.isPhoneFull(context, e), System.currentTimeMillis()))
                    }
                }
        }
        // While the pages' window shows over home, the log isn't read, but its pages show the scripts: their
        // code (a save in the editor), their last run and their status lines. So those alone are read again.
        viewModelScope.launch(Dispatchers.Default) {
            combine(reading, _pagesShown) { home, pages -> pages && !home }.distinctUntilChanged()
                .flatMapLatest { on ->
                    if (on) combine(logs.version, reloadRequests) { a, b -> a to b } else emptyFlow()
                }
                .debounce(40L)
                .collectLatest {
                    // As for the reload above: a failed read keeps the list there is.
                    try {
                        refreshStatusLines(always = scriptActions.refreshScriptsIfChanged())
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        android.util.Log.w("Kolahal", "reading the plugins failed", e)
                    }
                }
        }
    }

    /** The log's page: the lines home shows, and older ones as the user scrolls back ([LogPager]). */
    private val pager = LogPager(
        logs, _filter, locks = { lockedPrivate(appsRepo.profiles.value) },
        seenUpTo = { seenUpTo }, unreadUntil = { unreadUntil }, requestReload = ::requestReload,
    )

    /** Called when the user scrolled back to the page's first lines. Older lines are read, if there are any. */
    fun loadOlder() = pager.loadOlder()

    /**
     * Brings the log up to date: its page ([LogPager.reload]), and what else follows the log
     * ([refreshCaches] before the rows show, [refreshAfterRows] after).
     *
     * Everything runs on one background thread. A trip back to the main thread between the reads
     * would wait for its current work (a frame while typing or scrolling), so new lines would show
     * later. Only this collector writes the fields it keeps. The main thread reads the page from [rows].
     */
    private suspend fun reload() = pager.reload(::refreshCaches, ::refreshAfterRows)

    /**
     * Reads what shows with the rows: the scripts (the pinned header, the widgets), their status
     * lines and the hidden count. A reload calls it once the page is read, before the page shows.
     * Each is read only when something it shows could have changed. A read that is whole only
     * because a minute passed ([LogPager.Read.timed]) reads the hidden count again, and nothing else
     * here: the status lines have a count of their own ([LogRepository.statusVersion]).
     *
     * If the reload is canceled before the page shows (a newer change came in), the next reload
     * reads the same lines again, and refreshes these for them.
     */
    private suspend fun refreshCaches(read: LogPager.Read) {
        // Read and written by the script list's one writer, only when the scripts changed since the last reload.
        val scriptsChanged = scriptActions.refreshScriptsIfChanged()
        refreshStatusLines(always = scriptsChanged || read.whole)
        scriptsRead.value = true
        if (read.whole || read.timed || read.trimmed) _hiddenLines.value = logs.hiddenCount()
    }

    /**
     * Reads the status lines when one was set or cleared, and [always]: when a script changed (deleting or
     * switching one clears its line), and when the whole log is read again. Not at each new line. The log's
     * reload and the pages' window ([startWatching]) both call it, one at a time, so the lines read last stay.
     */
    private fun refreshStatusLines(always: Boolean) {
        synchronized(linesLock) {
            val status = logs.statusVersion
            if (status != linesRead || always) {
                linesRead = status
                _lines.value = StatusLines.all(context)
                com.mtwabpin.kolahal.shader.ShaderValues.load(context)
                com.mtwabpin.kolahal.shader.ShaderStill.load(context)
                com.mtwabpin.kolahal.shader.ShaderPlay.load(context)?.let {
                    logs.add(LogKind.ERROR, "No one-off shader '$it'\n'shader' lists them", ctx = LogContext.of(LogContext.COPY to "shader"))
                }
            }
        }
    }

    /**
     * Reads what only completion and the widgets use: ↑ history, the todo and feed caches and the
     * log's sources. A reload calls it once the rows are published, so they may be one reload late.
     * A read that is whole only because a minute passed ([LogPager.Read.timed]) counts as the new
     * lines it brought: history and sources follow them, and the stores count their own writes.
     * What a screen reader says of a typed command's answer comes from the rows' lines, so it is looked for here too.
     */
    private fun refreshAfterRows(read: LogPager.Read) {
        typedAnswer.look(entries.value)
        // A typed command's own line puts it first in the history. Read the history again only when a
        // command may be gone: after a trim, or when a removed line was a command or is not on this page.
        // And when a private space was locked or unlocked: what it typed leaves the history or comes back.
        val locked = lockedPrivate(appsRepo.profiles.value)
        history = if (read.whole || read.commandGone || locked != historyLocks) logs.commandHistory(locked = locked)
        else withNewCommands(history, read.fresh, locked = locked)
        historyLocks = locked
        // A whole reload (a restored backup, a clear) may follow writes that went past the stores.
        if (read.whole) ownData.reload()
        if (read.whole || read.fresh.any { it.source != null && it.source !in logSources }) logSources =
            logs.sources()
    }

    /** Called when the user is back at the newest lines after scrolling up. The page shrinks again, so each reload stays small. */
    fun atNewest() = pager.atNewest()

    private var rowsZone = java.time.ZoneId.systemDefault()

    /**
     * The phone's time zone changed ([told]) or may have changed. The log and a search build their
     * rows again, with each line's day in the new time zone.
     */
    fun onZoneChanged(told: Boolean) {
        val now = java.time.ZoneId.systemDefault()
        if (told || now != rowsZone) logs.touch()
        rowsZone = now
    }

    private var rowsDay: java.time.LocalDate? = null

    /** A new day started (at midnight, with the log on screen). The rows are built again for their day dividers. */
    fun onDayChanged(today: java.time.LocalDate) {
        if (rowsDay != null && today != rowsDay) logs.touch()
        rowsDay = today
    }

    /** Script lines in (seenUpTo, unreadUntil] arrived while the user was away. Later ones were seen live ([HomeSession]). */
    private val seenUpTo: Long get() = session.seenUpTo
    private val unreadUntil: Long get() = session.unreadUntil

    private val _hiddenLines = MutableStateFlow(0)

    /** Lines hidden by a fresh screen. The log shows a tap-to-restore line for them. */
    val hiddenLines: StateFlow<Int> = _hiddenLines.asStateFlow()

    private val _freshScreens = MutableStateFlow(0)

    /** How many clean screens home came back to (log.fresh, log.fresh-on-lock: [HomeSession]); the log shows each at once. */
    val freshScreens: StateFlow<Int> = _freshScreens.asStateFlow()

    fun showHidden() = io { logs.unhide() }

    // ---- log search: `/words` at the prompt -------------------------------------------------

    /** What `/words` found ([LogSearcher]) for [query]. [rows] are oldest first, as in the log. With nothing typed yet, a hint shows. */
    data class LogSearch(
        val query: LogQuery,
        val rows: List<LogRow>,
        val total: Int,
        val searched: Int,
    ) {
        /** The words to find, without the `@` words that narrow the search. */
        val words: List<String> get() = query.words

        /** True when nothing is typed yet (or only `@`). Then a hint shows instead of results. */
        val isEmpty: Boolean get() = query.isEmpty

        /** True when something was asked for and no line has it. A screen reader says so as it shows. */
        val foundNothing: Boolean get() = !isEmpty && total == 0
    }

    /** The search that follows the prompt and the log. Started by the init at the end. */
    private val searcher = LogSearcher(
        viewModelScope,
        logs,
        reading,
        appsRepo.profiles.map(::lockedPrivate).distinctUntilChanged(),
        names = { searchNames(logs.sources()) },
    ) { input.text }

    /** The names an `@` word in a search can have: the log's [sources], and the plugins, some of whose lines name them only in their context. */
    private fun searchNames(sources: List<String>): Set<String> =
        (sources + scriptList.value.map { it.name }).mapTo(HashSet(), LogFilter::key)

    /** What the typed [word] of a search narrows it to, for its chips. */
    private fun searchFilter(word: String): LogFilter? {
        val zone = java.time.ZoneId.systemDefault()
        return LogQuery.filterOf(word, java.time.LocalDate.now(zone), zone) { searchNames(logSources) }
    }

    /** The chips a search shows over the prompt ([LogQuery.CHIPS]), each with whether a word of the search [text] means the same. */
    fun searchChips(text: String): List<Pair<LogQuery.Chip, Boolean>> {
        val asked = LogQuery.wordsOf(text).orEmpty().mapNotNull(::searchFilter)
        return LogQuery.CHIPS.map { it to (searchFilter("@${it.word}") in asked) }
    }

    /** A tap on a search's chip: its word joins what is typed, or leaves it. */
    fun onSearchChip(chip: LogQuery.Chip) = setText(LogQuery.toggled(input.text, chip.word, ::searchFilter))

    /** The log search while the prompt starts with `/`. Null otherwise. */
    val search: StateFlow<LogSearch?> get() = searcher.search

    private val _jumpTo = MutableStateFlow<Long?>(null)

    /** A line to scroll the log to once it is loaded (after a search result is tapped). */
    val jumpTo: StateFlow<Long?> = _jumpTo.asStateFlow()

    /** A search result was tapped. The search ends, and the log shows that line, loading older lines as far back as needed. */
    fun showInLog(entry: LogEntry) {
        setText("")
        goToLine(entry)
    }

    /** Another day for the log, picked after a tap on the line that names one. */
    val logDays = LogDays(logs, locks = { lockedPrivate(appsRepo.profiles.value) }, io = ::io, show = ::goToLine)

    /** Scrolls the log to [entry], loading older lines as far back as needed. */
    private fun goToLine(entry: LogEntry) {
        _events.tryEmit(UiEvent.HideKeyboard)
        // `log only …` could hide the line, so it ends, as it does when a command runs.
        // A starred line that a clear removed from the screen shows only among the starred lines.
        val filter =
            if (entry.starred && logs.isCleared(entry.id)) LogFilter.OfKind(LogFilter.Kind.STARRED) else _filter.value?.takeIf {
                it.matches(entry)
            }
        filterLog(filter)
        io {
            if (logs.isHidden(entry.id)) logs.unhide()
            pager.reach(entry.id)
            _jumpTo.value = entry.id
            requestReload()
            // If the line never shows up (deleted meanwhile, or past the page limit), cancel the pending jump.
            kotlinx.coroutines.delay(3_000.milliseconds)
            if (_jumpTo.value == entry.id) {
                _jumpTo.value = null
                atNewest()
            }
        }
    }

    fun jumpDone() {
        _jumpTo.value = null
    }

    fun onPause() {
        _peek.value = null
        session.onPause()
    }

    /** The exact-alarm permission at the last resume. Null before the first resume. */
    @Volatile
    private var exactAlarms: Boolean? = null

    fun onResume() {
        // Home is in front again: from Home, Recents, or a window closing over it.
        navigation.homeInFront()
        pluginWindows.homeInFront()
        if (choosingHome) {
            choosingHome = false
            io { if (SetupChecks.isDefaultLauncher(context)) navigation.backToSetup() }
        }
        // Housekeeping runs beside the command queue, not in it: an app opened right after returning
        // mustn't wait behind a trim or the scripts' schedule. Nor does the main thread wait for Android's answers.
        viewModelScope.launch(Dispatchers.IO) {
            // Allowing exact alarms (`allow alarms`) doesn't restart the app. So schedule the pending
            // reminders again, so they no longer fire late in Doze.
            val exact = com.mtwabpin.kolahal.productivity.ReminderScheduler.canBeExact(context)
            if (exact && exactAlarms == false) com.mtwabpin.kolahal.data.Quietly.run(
                context,
                "Scheduling reminders"
            ) {
                com.mtwabpin.kolahal.productivity.ReminderScheduler.rescheduleAll(context)
            }
            exactAlarms = exact
            mediaRepo.start() // picks up notification access granted while we were away
            com.mtwabpin.kolahal.data.Quietly.run(context, "Trimming the old log") {
                logs.trimIfDue(
                    config[Keys.LOG_KEEP_DAYS]
                )
            }
            // Daily times drift (late runs, a daylight-saving change), so they are set again every few hours.
            com.mtwabpin.kolahal.data.Quietly.run(
                context,
                "Scheduling plugins"
            ) { ScriptScheduler.syncAllIfDue(context) }
        }
        // A crash in the script process doesn't restart home. So its report is announced here,
        // outside the command queue, so that a command typed at once doesn't wait for it.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                com.mtwabpin.kolahal.CrashReports.announce(
                    context
                )
            }
        }
        // log.fresh: after some time away, home starts clean. Then the page is read, once.
        session.onResume(viewModelScope)
        refreshIsHome()
        unlockCounter.refresh()
        // Don't reload the app list here. It is kept, and installs, updates, removals, profiles and a
        // new language reload it when they happen ([AppRepository.start]). `restart` reads it again.
        io { tipOfTheDay() }
        // keyboard.on-home: returning from an app or the lock screen also counts as showing home.
        // The keyboard opens only for a focused window, which comes just after this ([onWindowFocused]).
        focusOnWindowFocus = true
    }

    private var focusOnWindowFocus = false

    /** When Kolahal was installed. Read once, not every time home is shown. */
    private val installedAt: Long? by lazy {
        runCatching {
            context.packageManager.getPackageInfo(
                context.packageName,
                0
            ).firstInstallTime
        }.getOrNull()
    }

    /**
     * `log.tips`: the first time home is shown each day, from one to fourteen days after install,
     * adds a line about a feature not used yet ([Tips]). Tapping it puts the example in the prompt.
     */
    private fun tipOfTheDay() {
        if (!config[Keys.LOG_TIPS]) return
        val prefs = Stores.TIPS.open(context)
        val today = java.time.LocalDate.now().toString()
        if (prefs.getString("day", null) == today) return
        val installed = installedAt ?: return
        if ((System.currentTimeMillis() - installed) / 86_400_000L !in Tips.DAYS) return
        val shown = prefs.getStringSet("shown", emptySet()).orEmpty()
        val tip =
            Tips.next(logs.commandHistory(), shown, CommandsOff.off(config))
                ?: return
        prefs.edit { putString("day", today).putStringSet("shown", shown + tip.id) }
        // The first tip says how to turn tips off.
        val off = if (shown.isEmpty()) "\n'config set log.tips off' stops the tips" else ""
        logs.add(
            LogKind.INFO,
            "Tip: ${tip.text}\nTap to try it$off",
            ctx = LogContext.of(LogContext.COMMAND to tip.example.trimEnd() + " ")
        )
    }

    /** Home's window has focus again. After [onResume], keyboard.on-home opens the keyboard on the terminal. */
    fun onWindowFocused() {
        if (!focusOnWindowFocus) return
        focusOnWindowFocus = false
        if (config[Keys.FOCUS_ON_HOME] && (logShown || !widgetsFirst()) && screen.value == Screen.TERMINAL) _events.tryEmit(
            UiEvent.FocusPrompt
        )
    }

    // ---- prompt ---------------------------------------------------------------------------

    /** What a screen reader says when a command typed at the prompt answers ([TypedAnswer]). */
    val typedAnswer = TypedAnswer()

    /** The prompt's line, history, touch keys and suggestions ([PromptActions]). */
    private val prompt = PromptActions(object : PromptActions.Host {
        override fun io(block: suspend () -> Unit) = this@TerminalViewModel.io(block)
        override fun opening(block: suspend () -> Unit) = this@TerminalViewModel.opening(block)
        override fun emit(event: UiEvent) {
            _events.tryEmit(event)
        }

        override fun instantTarget(text: String): InstantRun.Target<AppEntry>? = InstantRun.target(
            text, config[Keys.LAUNCH_INSTANT], config[Keys.LAUNCH_INSTANT_MIN],
            rankedApps = { appsRepo.searchRanked(it) }, appLabel = { it.label },
            commands = usages(), aliases = appPrefs.aliases(), scriptCommands = offeredScripts(),
            isOn = { !it.profile.quiet }, guiPages = guiPages(), tty = HomeStyles.ttyNow(config),
        )

        override fun runsOnTap(line: String) = this@TerminalViewModel.runsOnTap(line)
        override fun abbreviation(word: String) = processor.abbreviation(word)
        override fun eager(text: String) = processor.eager(text)
        override fun livePreview(line: String, asTyped: Boolean) = preview(line, asTyped)

        override fun suggestions(text: String) = this@TerminalViewModel.suggestions(text)

        // A search in the log (`/…`) never reaches Enter's run: submit keeps it in the prompt.
        override fun enterLine(text: String) = if (searchWords(text) == null) completer.enterLine(text) else null
        // Scrambled, home shows none of the user's own words, and the ghost text is an earlier line.
        override fun ghost(text: String): Ghost? =
            if (!config[Keys.PROMPT_GHOST] || searchWords(text) != null || com.mtwabpin.kolahal.data.HomeScramble.get(context).seed.value != null) null
            else completer.ghost(text, usages()) { rowsFor(text) }

        override suspend fun run(line: String) {
            processor.run(line, onLogged = typedAnswer::ran)
        }

        override suspend fun launch(app: AppEntry) {
            processor.launch(app)
        }
    })

    fun onInputChange(value: TextFieldValue) = prompt.onInputChange(value)

    /**
     * In `launch.instant all` mode, a tapped history line runs at once. It doesn't run if it is
     * sensitive, unless it is a whole line such as `torch on`.
     */
    private fun runsOnTap(line: String) = config[Keys.LAUNCH_INSTANT] == InstantRun.ALL &&
            // A trailing space marks a prefill ("apps " from help) that waits for an argument.
            !line.endsWith(' ') &&
            (InstantRun.canRun(
                line,
                usages(),
                appPrefs.aliases(),
                offeredScripts(),
                tapped = true,
                tty = HomeStyles.ttyNow(config),
            ) { name ->
                appsRepo.searchRanked(name).firstOrNull()?.second == 0
            } || InstantRun.wholeLine(line, usages(), appPrefs.aliases(), guiPages()))

    fun submit() = prompt.submit()

    /** The ghost text to show in the prompt now ([Ghost], `prompt.ghost`), or null. */
    fun ghost(): Ghost? = prompt.ghost()

    /** A swipe right on the prompt while [ghost] shows ([PromptActions.takeGhost]). */
    fun takeGhost(ghost: Ghost) = prompt.takeGhost(ghost)

    /** → at the end of the prompt's line ([PromptActions.fillGhost]). */
    fun fillGhost(): Boolean = prompt.fillGhost()

    /** Inserts [text] at the cursor (for touch keys). */
    fun insert(text: String) = prompt.insert(text)

    fun historyUp() = prompt.historyUp()

    fun historyDown() = prompt.historyDown()

    /** Backspace for the touch key bar. Deletes the selection, or the character before the cursor. */
    fun deleteBackward() = prompt.deleteBackward()

    fun onKeyBar(key: KeyBarKey) = prompt.onKeyBar(key)

    fun escape() = prompt.escape()

    /** TAB: accepts the first suggestion. */
    fun complete() = prompt.complete()

    fun onSuggestion(s: Suggestion) = prompt.onSuggestion(s)

    /** Sets a new line in the prompt. ↑ and ↓ start again from it. */
    private fun setText(text: String) = prompt.setText(text)

    /** Goes up when a list the suggestions wait for has arrived (an app's activities or shortcuts): work them out again. */
    val suggestionsLoaded: StateFlow<Int> get() = completer.loaded

    /** What [rowsFor] worked out last, and what it was made from. */
    private class Rows(val input: TextFieldValue, val from: List<Any?>, val rows: List<Suggestion>)

    private var shownRows: Rows? = null

    /**
     * The [suggestions] for [text] as the list shows them. The list and the ghost text ask for the same line in the same
     * frame, so it is worked out once; any key typed, or a list that changed, works it out again. Main thread.
     */
    fun rowsFor(text: String): List<Suggestion> {
        val now = input
        if (now.text != text) return suggestions(text)
        val from = listOf(apps.value, commandNames.value, contacts.value, appPrefsVersion.value, suggestionsLoaded.value)
        shownRows?.let { r -> if (r.input === now && r.from.indices.all { r.from[it] === from[it] || (from[it] is Int && r.from[it] == from[it]) }) return r.rows }
        return suggestions(text).also { shownRows = Rows(now, from, it) }
    }

    fun suggestions(text: String): List<Suggestion> {
        if (searchWords(text) == null) return completer.suggestions(text)
        // `/@xk`: suggest the sources to search in. `/@fr`: and the days.
        val token = text.removePrefix("/").substringAfterLast(' ')
        if (!token.startsWith("@")) return emptyList()
        val before = text.dropLast(token.length)
        val (kinds, named) = LogFilter.suggestions(token, logSources).partition { it is LogFilter.OfKind }
        val today = java.time.LocalDate.now()
        val days = LogQuery.dayWords(token).map {
            Suggestion.Completion("@$it", "$before@$it ", help = LogQuery.day(it, today)?.format(com.mtwabpin.kolahal.data.TimeFormats.dayFormat()))
        }
        return (kinds.map { Suggestion.Completion("@${it.word}", "$before@${it.word} ") } + days +
                named.map { Suggestion.Completion("@${it.word}", "$before@${it.word} ", ownFrom = 0) })
            .distinctBy { it.key }.take(13)
    }

    // ---- log line interaction -------------------------------------------------------------

    private val lineActions = LogLineActions(context, processor, object : LogLineActions.Host {
        override val entries get() = pager.entries.value
        override val scripts get() = scriptList.value
        override fun io(block: suspend () -> Unit) = this@TerminalViewModel.io(block)
        override fun opening(block: suspend () -> Unit) = this@TerminalViewModel.opening(block)
        override fun setText(text: String) = this@TerminalViewModel.setText(text)
        // Run again: the line from the log runs as it ran, not as a guess at a value ([PromptActions.submit]).
        override fun submit() = prompt.submit(asTyped = true)
        override fun emit(event: UiEvent) {
            _events.tryEmit(event)
        }

        override fun runsOnTap(line: String) = this@TerminalViewModel.runsOnTap(line)
        override fun runCommand(cmd: String) = this@TerminalViewModel.runCommand(cmd)
        override fun openEditorAt(script: Script, line: Int?) =
            this@TerminalViewModel.openEditorAt(script, line)

        override fun openModuleAt(script: Script, module: String, line: Int) =
            this@TerminalViewModel.openEditorAt(script, line, module)

        override fun startActivity(intent: Intent) = this@TerminalViewModel.startActivity(intent)
        override fun filterLog(filter: LogFilter?) = this@TerminalViewModel.filterLog(filter)
        override fun openNote(id: Long) = this@TerminalViewModel.openNote(id)

        // Not over a search's results, nor while something is typed: typing ends it.
        override val picksLines get() = input.text.isBlank()
        override fun pickLines(entry: LogEntry) = picked.start(entry)
        override fun offerUndo(text: String, undo: () -> Unit) = this@TerminalViewModel.offerUndo(text, undo)
        override fun pickTime(then: (LocalDateTime, ReminderChoice.Repeats) -> Unit) {
            _timePick.value = then
        }

        override fun makeRule(draft: RuleDraft) {
            ruleSheet.value = draft
        }
    })

    /** The lines picked to copy, star or delete together. */
    val picked: PickedLines = PickedLines(logs, object : PickedLines.Host {
        override fun io(block: suspend () -> Unit) {
            viewModelScope.launch(deleteIo) { runCatching { block() } }
        }

        override fun copy(lines: List<LogEntry>) {
            lineActions.copyLines(lines)
        }

        override fun dismiss(lines: List<LogEntry>) {
            val on = config[Keys.NOTIFS_DISMISS_ON_DELETE]
            for (line in lines) {
                val key = DismissOnDelete.keyOf(line.ctx, on) { com.mtwabpin.kolahal.notifications.NotificationActions.isEnabled(context) } ?: continue
                io { com.mtwabpin.kolahal.notifications.NotificationActions.dismissIfClearable(key) { DismissOnDelete.about(line.ts, it) } }
            }
        }

        override fun offerUndo(offer: UndoOffer) {
            viewModelScope.launch(Dispatchers.Main) { this@TerminalViewModel.offerUndo(offer) }
        }

        override fun notDeleted(lines: Int) {
            _events.tryEmit(UiEvent.NotDeleted(lines))
        }
    })

    /** Single tap: runs the most likely action for this line. */
    fun onTap(entry: LogEntry) = lineActions.onTap(entry)

    /**
     * A tap on button [index] under a script's line (`ctx.actions`). The line's own script runs
     * again with that button's arguments and `event` `{ name = "action", label }`, never any other
     * command. The line then shows the button as done, so it isn't run twice; a second tap within
     * 2 seconds does nothing either.
     * A line's button belongs to the log: its run writes there, and page.show gets false.
     */
    fun runLineAction(entry: LogEntry, index: Int) {
        val name = entry.ctx.script ?: return
        if (entry.ctx.values[LogContext.ACTION_DONE] != null) return
        val (label, args) = LogContext.actionsOf(entry.ctx).getOrNull(index) ?: return
        // A button with a form opens its sheet over the log. The script runs on Save, with the values,
        // and the line then shows the button as done, as after a tap, once a run ends without a refusal.
        val button = LogContext.buttonsOf(entry.ctx).getOrNull(index)
        val form = button?.form
        if (form != null) {
            val event = mapOf("name" to "action", "label" to label)
            openForm(FormRequest(name, args, label, form, danger = button.danger, event = event)) {
                io { logs.markDone(entry.id, index) }
            }
            return
        }
        if (!itemTaps.allow("action:${entry.id}")) return
        io {
            val script = PluginTaps.startable(scripts, logs, name) ?: return@io
            logs.markDone(entry.id, index)
            ScriptScheduler.runNow(
                context,
                script,
                args.split(Regex("\\s+")).filter { it.isNotEmpty() },
                mapOf("name" to "action", "label" to label),
            )
        }
    }

    /** Long-press: returns every action that makes sense for the saved context. Destructive ones come last. */
    fun actionsFor(entry: LogEntry): List<LogAction> = lineActions.actionsFor(entry)

    /** The actions for one app, for log lines and grid chips. */
    fun appActions(app: AppEntry): List<LogAction> = lineActions.appActions(app)

    /** Returns the apps in a grid line. */
    fun appsOf(entry: LogEntry): List<AppEntry> = lineActions.appsOf(entry)

    fun launchApp(app: AppEntry) = opening { processor.launch(app) }

    /** Keys of favorite apps. The app selector lists them first, with ★. */
    fun pinnedKeys(): Set<String> = appPrefs.pinned().toSet()

    /** One serial worker. Commands and actions run in order. Failures are logged and never crash home. */
    private val serialIo = Dispatchers.IO.limitedParallelism(1)
    private val errors = CoroutineExceptionHandler { _, e ->
        runCatching { logs.add(LogKind.ERROR, "Error: ${e.reason()}") }
    }

    @VisibleForTesting
    internal fun io(block: suspend () -> Unit) {
        viewModelScope.launch(serialIo + errors) { block() }
    }

    /**
     * Runs [block], a rule's command ([RuleRunner]), on the command queue: after what you ran before it. The job ends without
     * having run it when home's last window goes first.
     */
    internal fun forRule(block: (CommandProcessor) -> Unit): Job =
        viewModelScope.launch(serialIo + errors) { block(processor) }

    /**
     * Opening an app for a tap, a suggestion or instant launch runs here, one at a time, not on the command
     * queue: a slow command must not hold up the app. An app that a typed line opens stays in the queue, in
     * the line's order.
     */
    private val openIo = Dispatchers.IO.limitedParallelism(1)

    private fun opening(block: suspend () -> Unit) {
        viewModelScope.launch(openIo + errors) { block() }
    }

    private val _undo = MutableStateFlow<UndoOffer?>(null)

    /** A line that a swipe just deleted, or a screen just cleared. The terminal offers Undo for a few seconds. */
    val undo: StateFlow<UndoOffer?> = _undo.asStateFlow()
    private var undoJob: kotlinx.coroutines.Job? = null

    /**
     * Deletes and restores run here, not on the command queue. A slow command must not leave the
     * swiped line's gap on screen.
     */
    private val deleteIo = Dispatchers.IO.limitedParallelism(1)

    /** Main thread only. */
    private fun offerUndo(offer: UndoOffer) {
        _undo.value?.expire?.invoke()
        _undo.value = offer
        undoJob?.cancel()
        undoJob = viewModelScope.launch {
            kotlinx.coroutines.delay(timeToAct(context, 8_000))
            _undo.value = null
            offer.expire()
        }
    }

    fun undo() {
        val offer = _undo.value ?: return
        _undo.value = null
        undoJob?.cancel()
        offer.undo()
    }

    /**
     * A swipe on a log line that does [does] (`log.swipe-left`, `log.swipe-right`: [LineSwipes]), and a screen
     * reader's action of the same name. Nothing when it does nothing on the line ([swipeDoes]).
     */
    fun swipe(entry: LogEntry, does: LineSwipe) {
        if (!swipeDoes(entry, does)) return
        when (does) {
            LineSwipe.COPY -> swipeCopy(entry)
            LineSwipe.DELETE -> swipeDelete(entry)
            LineSwipe.STAR -> io { logs.setStarred(entry.id, !entry.starred) }
            // As the menu's Fresh from here: "▴ N earlier lines" then brings the lines above back.
            LineSwipe.FRESH -> io { logs.hideAbove(entry.id) }
            // As if typed again, so whatever is in the prompt stays there.
            LineSwipe.RUN -> LineSwipe.commandOf(entry)?.let { cmd ->
                _events.tryEmit(UiEvent.ScrollToBottom)
                io { processor.run(cmd) }
            }

            LineSwipe.NONE -> Unit
        }
    }

    /**
     * Whether a swipe that does [does] does something on [entry]: run needs the line's command, and fresh a
     * line shown above it (not the first line shown, nor a search's hidden one). Main thread: it reads no database.
     */
    fun swipeDoes(entry: LogEntry, does: LineSwipe): Boolean = does.doesOn(entry) &&
            (does != LineSwipe.FRESH || pager.shownBefore(entry.id) && !logs.isHidden(entry.id) && !logs.isCleared(entry.id))

    /**
     * A swipe that deletes a log line (and TalkBack's Delete on it). A notification's line also dismisses its
     * notification, once Undo is no longer offered, if it is still the one the line is about ([DismissOnDelete]).
     * Undo is offered once the line is gone; one that can't be deleted stays, and home says so.
     */
    fun swipeDelete(entry: LogEntry) {
        viewModelScope.launch {
            val gone = withContext(deleteIo) { runCatching { logs.delete(entry.id) }.isSuccess }
            if (gone) offerUndoOf(entry) else _events.tryEmit(UiEvent.NotDeleted(1))
        }
    }

    private fun offerUndoOf(entry: LogEntry) {
        val key = DismissOnDelete.keyOf(entry.ctx, config[Keys.NOTIFS_DISMISS_ON_DELETE]) {
            com.mtwabpin.kolahal.notifications.NotificationActions.isEnabled(context)
        }
        offerUndo(DismissOnDelete.undoOffer("Deleted line", key, dismiss = { k ->
            viewModelScope.launch(deleteIo) {
                runCatching {
                    com.mtwabpin.kolahal.notifications.NotificationActions.dismissIfClearable(k) { DismissOnDelete.about(entry.ts, it) }
                }
            }
        }) {
            viewModelScope.launch(deleteIo) {
                runCatching {
                    logs.restore(
                        entry
                    )
                }
            }
        })
    }

    /** A tap on a link in a line's text (`fmt.link`). Only web links open: scripts can link to nothing else. */
    fun openUrl(url: String) {
        val web = com.mtwabpin.kolahal.script.Net.webUrl(url) ?: return
        startActivity(Intent(Intent.ACTION_VIEW, web.toUri()))
    }

    /** A swipe that copies a log line. */
    fun swipeCopy(entry: LogEntry) = lineActions.swipeCopy(entry)

    private fun startActivity(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { io { logs.add(LogKind.ERROR, "Can't open it\n${it.reason()}") } }
    }

    /**
     * Header and pinned items, profile taps and the log's line buttons that run a command or a script,
     * or log a line: each runs at most once in 2 seconds, so quick repeated taps log once.
     */
    private val itemTaps = TapGate(2_000) { android.os.SystemClock.elapsedRealtime() }

    /** Header taps and the quick actions ([HeaderActions]). */
    private val header = HeaderActions(itemTaps, object : HeaderActions.Host {
        override fun startActivity(intent: Intent) = this@TerminalViewModel.startActivity(intent)
        override fun tryStartActivity(intent: Intent): Boolean =
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        override fun openScreen(screen: Screen) = this@TerminalViewModel.openScreen(screen)
        override fun openWindow(window: GuiWindow) = this@TerminalViewModel.openWindow(window)
        override fun runCommand(cmd: String) = this@TerminalViewModel.runCommand(cmd)
        override fun runTyped(cmd: String) {
            this@TerminalViewModel.runTyped(cmd)
            askTurn { _logTurns.tryEmit(Unit) }
        }

        override fun runScriptNamed(name: String) = this@TerminalViewModel.runScriptNamed(name)
        override fun expandNotifications() {
            this@TerminalViewModel.expandNotifications()
        }

        override fun logInfo(text: String, ctx: LogContext) {
            io { logs.add(LogKind.INFO, text, ctx = ctx) }
        }

        override val status get() = this@TerminalViewModel.status.value
        override val profiles get() = this@TerminalViewModel.profiles.value
    })

    fun onHeaderTap(target: HeaderTarget) = header.onHeaderTap(target)

    /** A tap on a header module whose tap runs [command] (`header.<module>.tap`), as if typed ([HeaderActions.onCommandTap]). */
    fun onHeaderCommand(command: String) = header.onCommandTap(command)

    /** A tap on a pinned script's line: runs the script, at most once in 2 seconds ([itemTaps]). */
    fun onPinTap(name: String) = header.onPinTap(name)

    private val _logTurns = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Asks home to turn to the log page: a widget's tap whose run prints there. Home's pager collects it. */
    val logTurns: SharedFlow<Unit> = _logTurns

    private val _widgetsTurns = MutableSharedFlow<Int>(extraBufferCapacity = 1)

    /**
     * Asks home to turn to a widgets page, by its place from 1: `widget page` and its quick action
     * (page 1), `widget page 2`. Home's pager collects it.
     */
    val widgetsTurns: SharedFlow<Int> = _widgetsTurns

    /**
     * Asks home for a page turn ([emit]) on the main thread. A command asks from its own thread, and the pager
     * starts the turn on the thread the ask reaches it on: the main thread through home's own dispatcher, but the
     * asking thread where a dispatcher doesn't move it, as under a Compose test. A turn of three pages or more
     * jumps first and lays the pager out at once, which off the main thread stops Compose with
     * "performMeasureAndLayout called during measure layout".
     */
    private fun askTurn(emit: () -> Unit) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) emit()
        else viewModelScope.launch(Dispatchers.Main.immediate) { emit() }
    }

    override fun showWidgetsPage() = showWidgetsPage(1)

    override fun showWidgetsPage(page: Int) {
        _events.tryEmit(UiEvent.HideKeyboard)
        askTurn { _widgetsTurns.tryEmit(page) }
    }

    // ---- the scripting reference over home (`api`) ------------------------------------------

    private val _reference = MutableStateFlow<com.mtwabpin.kolahal.data.ScriptLang?>(null)

    /** The language of the reference open over home ([openReference]), or null. */
    val reference: StateFlow<com.mtwabpin.kolahal.data.ScriptLang?> = _reference.asStateFlow()

    override fun openReference(lang: com.mtwabpin.kolahal.data.ScriptLang) {
        _events.tryEmit(UiEvent.HideKeyboard)
        _reference.value = lang
    }

    fun closeReference() {
        _reference.value = null
    }

    /**
     * A tap on an entry of the reference over home: [text], what the editor would have inserted,
     * goes on the clipboard, the page closes, and the log says what was copied.
     */
    fun copyFromReference(text: String) {
        context.getSystemService(android.content.ClipboardManager::class.java)
            ?.setPrimaryClip(android.content.ClipData.newPlainText("Kolahal reference", text))
        _reference.value = null
        // Off the main thread: a plugin writing to the same database can hold the write up while the page closes.
        io { logs.add(LogKind.INFO, com.mtwabpin.kolahal.commands.ApiCommand.copied(text)) }
    }

    // ---- full-screen screens (top, decode, a plugin's) ----------------------------------------

    private val _ttyScreen = MutableStateFlow<String?>(null)

    /** The screen that runs over home's log page ([showTtyScreen]), or null. Home shows it. */
    val ttyScreen: StateFlow<String?> = _ttyScreen.asStateFlow()

    private val _screenSaverOn = MutableStateFlow(false)

    /** True while the screen that runs is the idle screensaver ([showScreenSaver]), not one you opened. */
    val screenSaverOn: StateFlow<Boolean> = _screenSaverOn.asStateFlow()

    /**
     * When the last touch or key reached Kolahal (uptime ms): MainActivity reports each one
     * ([onUserInput]). The screensaver waits for `screen.saver-after` minutes from here.
     */
    @Volatile
    var lastInputAt: Long = android.os.SystemClock.uptimeMillis()
        private set

    /** A touch or a key reached Kolahal's window. */
    fun onUserInput() {
        lastInputAt = android.os.SystemClock.uptimeMillis()
        dropScreenSaver()
        _screenSaverTried.value = false
    }

    private val _screenSaverTried = MutableStateFlow(false)

    /**
     * True from when a plugin is run as the screensaver ([showScreenSaver]) until the next touch or key, or until its screen
     * closes by itself. A plugin that fails, or opens no screen, isn't run again before that.
     */
    val screenSaverTried: StateFlow<Boolean> = _screenSaverTried.asStateFlow()

    /** A run of a plugin as the screensaver whose screen home waits for: [id] is the run's name ([ScriptScheduler.runNow]). */
    private class SaverRun(val id: String) {
        /** Its work, once queued. */
        @Volatile
        var work: java.util.UUID? = null

        /** Home no longer waits for it. */
        @Volatile
        var dropped = false
    }

    @Volatile
    private var saverRun: SaverRun? = null

    override fun showTtyScreen(name: String) {
        _events.tryEmit(UiEvent.HideKeyboard)
        askTurn { _logTurns.tryEmit(Unit) }
        _screenSaverOn.value = false
        _ttyScreen.value = name
    }

    /**
     * Home was left alone for `screen.saver-after` minutes ([ScreenSaver]): [name] runs over the
     * log page until any touch or key ([closeScreenSaver]). The keyboard goes down: it is up only
     * with keyboard.on-home, which keeps it up on an idle home.
     *
     * A plugin is run as when you type its name, but without a line in the log. Its screen comes a moment later
     * ([showScriptScreen]), unless home was touched or left meanwhile ([dropScreenSaver]).
     */
    fun showScreenSaver(name: String) {
        if (_ttyScreen.value != null) return
        if (!ScreenSaver.isPlugin(name)) return openScreenSaver(name)
        dropScreenSaver()
        val run = SaverRun(java.util.UUID.randomUUID().toString())
        saverRun = run
        _screenSaverTried.value = true
        io {
            // As it is stored now: it may have been turned off or removed since the list was read.
            val script = scripts.byName(name) ?: return@io
            if (run.dropped || ScreenSaver.problem(name, listOf(script), com.mtwabpin.kolahal.BuildConfig.VERSION_NAME) != null) return@io
            val work = ScriptScheduler.runNow(context, script, saver = run.id)
            run.work = work
            if (run.dropped) cancelRun(work)
        }
    }

    /**
     * Home no longer waits for the plugin it ran as the screensaver: it was touched, or something opened over it. The run
     * is stopped, if its screen doesn't show yet.
     */
    fun dropScreenSaver() {
        val run = saverRun ?: return
        saverRun = null
        run.dropped = true
        run.work?.let(::cancelRun)
    }

    private fun cancelRun(work: java.util.UUID) {
        androidx.work.WorkManager.getInstance(context).cancelWorkById(work)
    }

    /**
     * A plugin opened a screen of its own ([ScriptScreenRequests]): over home, as the other screens are. One that was run
     * as the screensaver ([saver]) shows only while home waits for that run. False when it doesn't show.
     */
    private fun showScriptScreen(name: String, saver: String?): Boolean {
        if (saver == null) {
            showTtyScreen(name)
            return true
        }
        if (saverRun?.id != saver) return false
        if (_ttyScreen.value != null) {
            dropScreenSaver()
            return false
        }
        saverRun = null
        openScreenSaver(name)
        return true
    }

    private fun openScreenSaver(name: String) {
        _screenSaverOn.value = true
        _ttyScreen.value = name
        _events.tryEmit(UiEvent.HideKeyboard)
    }

    /**
     * The screensaver closed: a touch, a key, Back, or home left. The touch or key does nothing
     * else: it isn't typed, and the keyboard stays down, unless keyboard.on-home is on, which
     * brings it back as it does whenever home shows. With a hardware keyboard the prompt takes
     * the focus back, as home always gives it then, so the next key types.
     *
     * It opens again after `screen.saver-after` minutes more, also when it closed by itself. Not a plugin's that ended with
     * an error: that waits for a touch first ([screenSaverTried]).
     */
    fun closeScreenSaver() {
        val name = _ttyScreen.value
        if (name == null || !_screenSaverOn.value) return
        val failed = ScriptScreenRequests.failed(name)
        _ttyScreen.value = null
        _screenSaverOn.value = false
        onUserInput()
        _screenSaverTried.value = failed
        val keyboard = context.resources.configuration.keyboard
        if (keyboard != android.content.res.Configuration.KEYBOARD_NOKEYS || config[Keys.FOCUS_ON_HOME]) {
            _events.tryEmit(UiEvent.FocusPrompt)
        }
    }

    /**
     * The screen closed. [typed] is null for a tap, Back or the program's end; for a key on a
     * keyboard, the character it typed ("" for none), which goes into the prompt, and the prompt
     * takes the focus back so typing goes on. Home pressed while one runs closes it too ([onHomePressed]).
     */
    fun closeTtyScreen(typed: String? = null) {
        if (_ttyScreen.value == null) return
        _ttyScreen.value = null
        _screenSaverOn.value = false
        if (!typed.isNullOrEmpty()) insert(typed)
        if (typed != null || config[Keys.FOCUS_ON_HOME]) _events.tryEmit(UiEvent.FocusPrompt)
    }

    /** What `top` reads each second: made once, so today's screen time is read at most once a minute. */
    private val topFacts by lazy {
        TopFacts(context, viewModelScope, { scriptList.value }, { status.value }, { unlocksToday.value })
    }

    /** The log lines the tty home shows now, for `decode`. Its log says what they are while it is on screen. */
    val shownLog = com.mtwabpin.kolahal.terminal.tty.screens.ShownLogSource()

    /** `decode` in the gui style: the effect home's log draws itself in. */
    val logDecode = com.mtwabpin.kolahal.terminal.tty.screens.LogDecode()

    /** Where `top` and `decode` read what they show ([TopFacts], [shownLog]). */
    fun ttyScreenData() = com.mtwabpin.kolahal.terminal.tty.screens.ScreenData(top = topFacts, log = shownLog)

    /**
     * Taps and refresh requests of the script widgets on the widgets page ([WidgetActions]). A tap
     * shares the 2-second gate of the header and the log's buttons ([itemTaps]). A tap inside a built-in
     * card changes Kolahal's own data ([ownData]), opens a window ([openWindow]), or runs a command as if it was typed ([runTyped]).
     */
    val widgetActions: WidgetActions =
        WidgetActions(context, itemTaps, ownData, object : WidgetActions.Host {
            override fun io(block: suspend () -> Unit) = this@TerminalViewModel.io(block)
            override fun openUrl(url: String) = this@TerminalViewModel.openUrl(url)
            override fun openScreen(screen: Screen) = this@TerminalViewModel.openScreen(screen)
            override fun openPluginPage(script: String) = this@TerminalViewModel.openPluginPage(script, "")
            override fun openWindow(window: GuiWindow) = this@TerminalViewModel.openWindow(window)
            override fun openTodo(id: Long) = this@TerminalViewModel.openTodo(id)
            override fun showLog() {
                askTurn { _logTurns.tryEmit(Unit) }
            }

            override fun runTyped(command: String) {
                this@TerminalViewModel.runTyped(command)
                showLog()
            }

            override fun openNewNote() {
                _events.tryEmit(UiEvent.OpenWindow(GuiWindow.NOTES, newNote = true))
            }

            override fun openComposer(window: GuiWindow) {
                _events.tryEmit(UiEvent.OpenWindow(window, compose = true))
            }

            override fun openReminder(id: Long) {
                _events.tryEmit(UiEvent.OpenWindow(GuiWindow.REMINDERS, reminder = id))
            }

            override fun requestCalendar() = requestCalendarPermission()
            override fun requestNotificationAccess() = askNotificationAccess()
            override fun openForm(request: FormRequest) = this@TerminalViewModel.openForm(request)
            // A plugin whose page is switched off only runs: its run writes to the log ([WidgetScript.pageOn]).
            override fun showPluginPageLoading(script: String, args: String, widget: String, run: String): Boolean {
                if (widgetScripts.value?.get(script)?.pageOn == false) return false
                pluginPages.loading(script, args, widget, run)
                return true
            }
            override fun pluginPageNotRun(script: String, why: String?, run: String) = pluginPages.cardNotRun(script, why, run)
        })

    private val forms = OpenForms()

    /**
     * The form open in [window], or null: over home, a widget's action with a form, or a log line's
     * button with one ([openForm]), over the widgets pages and the log alike; in a plugin's window, one of its page's.
     */
    fun form(window: Navigation.Window = Navigation.Window.HOME): StateFlow<FormRequest?> = forms.form(window)

    /** Opens [request]'s sheet in its window. Nothing runs until Save ([runForm]); after a run that ran, [ran] is called. */
    fun openForm(request: FormRequest, ran: (() -> Unit)? = null) = forms.open(request, ran)

    /** Closes the sheet of [window]'s form: Back, a tap above it, a Home press, or its run is over. A run that goes on isn't stopped. */
    fun closeForm(window: Navigation.Window) = forms.close(window)

    /**
     * Runs [request]'s script with the form's [values], off the main thread, and waits for its
     * answer ([FormRuns.run]). The run is the view model's, not the sheet's: a sheet closed while it
     * waits doesn't stop it. A run that goes on past the sheet's wait is waited for here until it
     * ends. Only a run that refused nothing counts as run ([FormRuns.counts]), so a log line's button
     * stays for another try. A refusal that no open sheet can show is an error line in the log
     * ([formLost]).
     */
    suspend fun runForm(request: FormRequest, values: Map<String, Any>): FormRuns.Outcome {
        val ran = forms.ran(request)
        // What a page that waits for the run knows it by.
        val pageRun = PluginPageRuns.newRun()
        // A form on a plugin's page: the page waits for its run, as for a button's.
        pluginPages.formSaved(request, pageRun)
        // A form on a card: home turns to the log, or the plugin's page opens, as for its tap without a form.
        widgetActions.formSaved(request, pageRun)
        return viewModelScope.async(Dispatchers.IO) {
            FormRuns.run(context, request, values, pageRun = pageRun).also { outcome ->
                if (outcome is FormRuns.Outcome.NotRun) pluginPages.formNotRun(request, pageRun)
                if (outcome is FormRuns.Outcome.Late) viewModelScope.launch(Dispatchers.IO) {
                    Quietly.storing(context, "Reading what a form's run answered") {
                        val end = FormRuns.finished(context, outcome.work)
                        if (FormRuns.counts(end)) ran?.invoke()
                        formLost(request, end)
                    }
                } else {
                    if (FormRuns.counts(outcome)) ran?.invoke()
                    if (!forms.shows(request)) formLost(request, outcome)
                }
            }
        }.await()
    }

    /** Logs what [request]'s run answered when its sheet is gone ([FormRuns.lost]), as the script's error line. */
    private fun formLost(request: FormRequest, outcome: FormRuns.Outcome) {
        val text = FormRuns.lost(outcome) ?: return
        Quietly.storing(context, "Logging a form's failure") {
            logs.add(LogKind.ERROR, text, request.script, LogContext.of(LogContext.SCRIPT to request.script))
        }
    }

    /**
     * Quick actions (tap `$` on the prompt, or the `quick` gesture): everything the header offers,
     * within thumb reach at the bottom of the screen.
     */
    fun openQuick() {
        _events.tryEmit(UiEvent.ShowQuick)
    }

    fun quickActions(): List<LogAction> = header.quickActions()

    /** Resuming is harmless, so it runs at once. Pausing needs a second tap, on the logged line. */
    fun onProfileTap(profile: Profile) = header.onProfileTap(profile)

    /**
     * Runs [cmd] as if typed, but without alias expansion. [byScript] is true when a script sent it;
     * then the scripts it starts can't send more commands, and a command turned off doesn't run.
     * Otherwise Kolahal sent it (a button, a header tap), so it runs even when turned off.
     */
    fun runCommand(cmd: String, byScript: Boolean = false) {
        _events.tryEmit(UiEvent.ScrollToBottom)
        io {
            if (byScript) ScriptScheduler.sentByScript {
                processor.run(
                    cmd,
                    expand = false
                )
            } else processor.run(cmd, expand = false, fromApp = true)
        }
    }

    fun saveFontSize(size: Int) {
        config.set(Keys.FONT_SIZE, size.toString())
    }

    fun runScriptNamed(name: String) {
        io {
            scripts.byName(name)?.let {
                logs.add(
                    LogKind.INFO,
                    runNowWithText(context, it),
                    ctx = LogContext.of(LogContext.SCRIPT to name)
                )
            }
        }
    }

    fun expandNotifications() = com.mtwabpin.kolahal.gesture.Gestures.expandShade(context)

    private var lockHintShown = false

    /** Runs the action configured for a gesture: lock, shade, none or a terminal command. */
    fun onGesture(key: ConfigKey.Text) {
        val g = com.mtwabpin.kolahal.gesture.Gestures
        when (val action = g.action(config[key])) {
            g.NONE -> Unit
            g.SHADE -> expandNotifications()
            g.QUICK -> _events.tryEmit(UiEvent.ShowQuick)
            // Locking needs no log line. Report only when the accessibility service is off.
            // Without the service, explain once per session, not on every accidental double-tap.
            // This is behind the build switch, so a build without the service also drops its code.
            g.LOCK -> if (!(com.mtwabpin.kolahal.BuildConfig.LOCK_SERVICE && com.mtwabpin.kolahal.gesture.LockService.lock()) && !lockHintShown) {
                lockHintShown = true
                runCommand("lock")
            }
            // Gesture actions may be aliases, so they expand like typed input.
            else -> runTyped(action)
        }
    }

    /**
     * Runs [command] as if you had typed it and pressed Enter: aliases expand, and a sensitive
     * command runs. Only for a command that you set yourself (a gesture's, a Shortcuts button's),
     * or a fixed one of Kolahal's own. Never for anything a script wrote.
     */
    private fun runTyped(command: String) {
        _events.tryEmit(UiEvent.ScrollToBottom)
        io { processor.run(command) }
    }

    // ---- GUI screens (settings, script manager) ------------------------------------------

    private val _notice = MutableStateFlow<Notice?>(null)
    private var noticeSeq = 0L

    /** A short result message shown on the GUI screens (also logged to the terminal). A plugin's window has its own ([PluginWindows.notice]). */
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    /** Shows [text] on the GUI pages, or in the plugin's window that is in front. */
    private fun show(text: String, undo: (() -> Unit)? = null) {
        val notice = Notice(text, ++noticeSeq, undo)
        when (val front = navigation.front.value) {
            is Navigation.Window.Plugin -> pluginWindows.say(front.script, notice)
            else -> _notice.value = notice
        }
    }

    /** Which page is open, and the way back from it. */
    private val navigation = Navigation(object : Navigation.Host {
        override fun clearNotice() {
            _notice.value = null
        }

        override fun clearPeek() {
            _peek.value = null
        }

        override fun refreshSetup() = this@TerminalViewModel.refreshSetup()

        override fun refreshScripts() = scriptActions.refreshScripts()

        override fun loadSharedScripts() = scriptActions.loadSharedScripts()

        override fun hasSharedSources() = scriptActions.sharedScripts.value.sources.isNotEmpty()
    })

    override fun openScreen(screen: Screen) {
        if (screen == Screen.WIDGETS && turnsToArrange()) return
        navigation.openScreen(screen)
    }

    /** Whether home's window is started (on screen), as MainActivity reports it ([onStarted]). */
    @Volatile
    private var homeStarted = false

    /** The plugins' windows, and the page each shows. */
    val pluginWindows = PluginWindows()

    /** Plugin pages ([PluginPageRuns]): each plugin's window shows its own. */
    private val pluginPages = PluginPageRuns(context, itemTaps, pluginWindows, object : PluginPageRuns.Host {
        override fun io(block: suspend () -> Unit) = this@TerminalViewModel.io(block)
        override fun onMain(block: () -> Unit) {
            viewModelScope.launch(Dispatchers.Main) { block() }
        }

        override fun later(ms: Long, block: () -> Unit) {
            viewModelScope.launch(Dispatchers.Main) {
                kotlinx.coroutines.delay(ms)
                block()
            }
        }

        override fun showWindow(script: String) {
            _events.tryEmit(UiEvent.OpenPluginPage(script))
        }

        override fun overHome(): Boolean = homeStarted && navigation.front.value == Navigation.Window.HOME

        // Until the plugins are read, a page isn't held back: the worker checked its switch when the run started.
        override fun pageOn(script: String): Boolean =
            widgetScripts.value?.let { all -> all[script]?.let { it.enabled && it.pageOn } ?: false } ?: true

        override fun openUrl(url: String) = this@TerminalViewModel.openUrl(url)
        override fun openForm(request: FormRequest) = this@TerminalViewModel.openForm(request)

        // The run already wrote the line to the log: the page only shows it.
        override fun say(script: String, text: String) = pluginWindows.say(script, Notice(text, ++noticeSeq))
        override fun webSoon() = WebHold.warm(context)
    })

    override fun openPluginPage(script: String, args: String) = pluginPages.open(script, args)

    /** The page [script]'s window shows; null while it is closed ([PluginWindows.page]). */
    fun pluginPage(script: String): MutableState<PluginPageState?> = pluginWindows.page(script)

    /** A tap on the plugin page of [state]: a button, a card, a row or a menu's entry ([PluginPageRuns.tap]). */
    fun pluginPageTap(state: PluginPageState, tap: com.mtwabpin.kolahal.widgets.WidgetTap) = pluginPages.tap(state, tap)

    /** What a web card's page asked for after a tap in it ([PluginPageRuns.webTap]). */
    fun pluginPageWebTap(state: PluginPageState, tap: com.mtwabpin.kolahal.widgets.WidgetTap) = pluginPages.webTap(state, tap)

    /** Try again on the plugin page of [state], whose run ended without a page ([PluginPageRuns.again]). */
    fun pluginPageAgain(state: PluginPageState) = pluginPages.again(state)

    /** Set up, or Try again after a setup that failed, on the plugin page of [state] ([PluginPageSetup]). */
    fun pluginPageSetUp(state: PluginPageState) = pluginPages.setUp(state)

    /** Cancel on the plugin page of [state] while the plugin is set up. */
    fun pluginPageCancelSetUp(state: PluginPageState) = pluginPages.cancelSetUp(state)

    /** Where the next data of a plugin's page is, for the bar under its title. */
    fun pluginPageComing(state: PluginPageState) = com.mtwabpin.kolahal.script.ComingData.flow(getApplication(), state.script)

    /** The bar's button on a plugin's page that says where its next data is ([com.mtwabpin.kolahal.script.ComingData]). */
    fun pluginPageNextData(state: PluginPageState) = pluginPages.nextData(state)

    /** That data is in use now ([PluginPageRuns.dataCame]). */
    fun pluginPageDataCame(state: PluginPageState) = pluginPages.dataCame(state)

    /** Back on the plugin page of [state]: true when its window is to close ([PluginPageRuns.left]). */
    fun leavePluginPage(state: PluginPageState?): Boolean = state == null || pluginPages.left(state)

    /** [script]'s window was built, with the page it [kept] when Android built it again ([PluginPageRuns.created]). */
    fun onPluginPageCreated(script: String, kept: PluginPageState?) = pluginPages.created(script, kept)

    /** [script]'s [window] started (true) or stopped. */
    fun onPluginPageStarted(script: String, window: Any, on: Boolean) {
        pluginWindows.started(script, window, on)
        if (on) pluginPages.seen(script)
        pagesShownAgain()
    }

    /** [script]'s window is in front ([Navigation.pluginInFront]). */
    fun onPluginPageInFront(script: String) = navigation.pluginInFront(script)

    /** [script]'s window that opened as number [opening] closed for good ([PluginPageRuns.closed]), with a form left open on it. */
    fun onPluginPageClosed(script: String, opening: Int) {
        if (!pluginPages.closed(script, opening)) return
        forms.close(Navigation.Window.Plugin(script))
        navigation.pluginClosed(script)
    }

    private val _arrangeTurns = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Asks home to turn to the widgets page Arrange widgets opens on, and then to open it from that page
     * ([turnsToArrange]). Home's pager collects it and opens Arrange ([openArrangeNow]).
     */
    val arrangeTurns: SharedFlow<Unit> = _arrangeTurns

    /**
     * Arrange widgets opened from the log (the `widgets` command, the Widgets quick action, a log line's
     * action): the keyboard goes down and home's pager turns to the widgets page first ([arrangeTurns]),
     * so Arrange zooms out of that page as after a long-press there. Not when it is opened that way (a
     * long-press already on the page), from another window, with the widgets pages off or nothing to
     * turn, or with Android's animations off: then it opens at once.
     */
    private fun turnsToArrange(): Boolean {
        if (navigation.front.value != Navigation.Window.HOME || navigation.homeScreen.value != Screen.TERMINAL) return false
        if (!config[Keys.WIDGETS_SHOW] || !android.animation.ValueAnimator.areAnimatorsEnabled()) return false
        if (com.mtwabpin.kolahal.widgets.WidgetHost.get(context).opensFromHome()) return false
        if (_arrangeTurns.subscriptionCount.value == 0) return false
        _events.tryEmit(UiEvent.HideKeyboard)
        askTurn { _arrangeTurns.tryEmit(Unit) }
        return true
    }

    /** Opens Arrange widgets now, with no turn of home first: home's pager, at the end of its turn ([arrangeTurns]). */
    fun openArrangeNow() = navigation.openScreen(Screen.WIDGETS)

    /** `gui notes`, `gui todo`, `gui usage`, `gui feeds`: the window in front opens it ([UiEvent.OpenWindow]). */
    override fun openWindow(window: GuiWindow) {
        _events.tryEmit(UiEvent.OpenWindow(window))
    }

    /** `gui todo <id>` and a tap on a todo's words on the Todos card: the Todo window on that todo's page. */
    override fun openTodo(id: Long) {
        _events.tryEmit(UiEvent.OpenWindow(GuiWindow.TODO, todo = id))
    }

    /**
     * A tap on the line `note <text>` printed: opens note [id] in the Notes window. A note deleted
     * since says so here instead, and no window opens.
     */
    private fun openNote(id: Long) = io {
        if (NoteStore.get(context).byId(id) == null) notice("Note not found\nIt was deleted")
        else _events.tryEmit(UiEvent.OpenWindow(GuiWindow.NOTES, note = id))
    }

    /** Switches to another tab of the same place ([Navigation.switchTab]). */
    fun switchTab(screen: Screen) = navigation.switchTab(screen)

    /** A sideways swipe on tab [from]: to the tab beside it ([Navigation.swipeTab]). */
    fun swipeTab(from: Screen, next: Boolean) = navigation.swipeTab(from, next)

    /** Back in the window in front: the page or screen it was opened from ([Navigation.closeScreen]). */
    fun closeScreen() = navigation.closeScreen()

    /** For Arrange widgets: whether its Back goes to the log, not to the page that opened it ([Navigation.closesToHome]). */
    fun closesToHome(): Boolean = navigation.closesToHome()

    /** Home's own screen: the log and its pages, or Arrange widgets ([Navigation.homeScreen]). */
    val homeScreen: StateFlow<Screen> get() = navigation.homeScreen

    /** The page the pages' window shows; null while it is closed ([Navigation.page]). */
    val page: StateFlow<Navigation.Shown?> get() = navigation.page

    /** The window in front: home's, the pages' or a plugin's ([Navigation.front]). */
    val front: StateFlow<Navigation.Window> get() = navigation.front

    /** What a window has to do now ([Navigation.windowAsk]). */
    val windowAsk: StateFlow<Navigation.WindowAsk?> get() = navigation.windowAsk

    /** Takes [ask] for the window that carries it out ([Navigation.takeWindowAsk]). */
    fun takeWindowAsk(ask: Navigation.WindowAsk): Boolean = navigation.takeWindowAsk(ask)

    /** Whether the open page is the pages' window's first: Back there closes the window ([Navigation.onFirstPage]). */
    fun onFirstPage(): Boolean = navigation.onFirstPage()

    /** The picker placed a widget: it closes, and home shows Arrange widgets ([Navigation.widgetPlaced]). */
    fun widgetPlaced() = navigation.widgetPlaced()

    /** Opens Settings on its category [id] ([Navigation.openSettingsCategory]). */
    fun openSettingsCategory(id: String) = navigation.openSettingsCategory(id)

    /** Whether Back on Settings' open category returns to the page that opened it ([Navigation.categoryClosesToPage]). */
    fun categoryClosesToPage(): Boolean = navigation.categoryClosesToPage()

    /** The pages' stack, for the window to keep ([Navigation.savedPages]). */
    fun savedPages(): ArrayList<String> = navigation.savedPages()

    /** Puts back the pages' stack in a new process ([Navigation.restorePages]). */
    fun restorePages(saved: List<String>): Boolean = navigation.restorePages(saved)

    /** True while the pages' window or a plugin's is started (on screen). */
    private val _pagesShown = MutableStateFlow(false)

    /** Whether the pages' window is started. */
    private var pagesStarted = false

    private fun pagesShownAgain() {
        _pagesShown.value = pagesStarted || pluginWindows.onScreen
    }

    /** The pages' window started (true) or stopped. */
    fun onPagesStarted(on: Boolean) {
        pagesStarted = on
        pagesShownAgain()
    }

    /** The pages' window is in front ([Navigation.pagesInFront]). */
    fun onPagesInFront() = navigation.pagesInFront()

    /**
     * The pages' window resumed. Setup and the tour check again what may have changed
     * in Android's settings meanwhile, and the home-app check runs again for About.
     */
    fun onPagesResumed() {
        choosingHome = false // Back from Android's page, whatever was chosen there.
        val open = navigation.page.value?.screen
        if (open == Screen.SETUP || open == Screen.ONBOARDING) refreshSetup()
        refreshIsHome()
    }

    /** The pages' window paused: a look at home through a page ends, as on home ([onPause]). */
    fun onPagesPaused() {
        _peek.value = null
    }

    /** The pages' window that showed stack [stack] closed for good ([Navigation.pagesClosed]). */
    fun onPagesClosed(stack: Int) = navigation.pagesClosed(stack)

    private val _setup = MutableStateFlow<List<SetupCheck>>(emptyList())
    val setupChecks: StateFlow<List<SetupCheck>> = _setup.asStateFlow()

    fun refreshSetup() = io { _setup.value = SetupChecks.run(context) }

    private val _isHome = MutableStateFlow(true)

    /** Whether Kolahal is the home app. Checked at each resume; home shows a band while it isn't and [canBeHome]. */
    val isHome: StateFlow<Boolean> = _isHome.asStateFlow()

    private val _canBeHome = MutableStateFlow(true)

    /** Whether this user can make Kolahal its home app: not in a work profile, private space or clone ([SetupChecks.canBeHome]). */
    val canBeHome: StateFlow<Boolean> = _canBeHome.asStateFlow()

    /** Checks off the main thread: it is a call to the system, on the way back to home. */
    fun refreshIsHome() = io {
        _canBeHome.value = SetupChecks.canBeHome(context)
        _isHome.value = SetupChecks.isDefaultLauncher(context)
    }

    /**
     * The tour or Setup opened Android's page to choose the home app. Android goes home once Kolahal is chosen, so the
     * page left behind comes back then, once ([Navigation.backToSetup]). Main thread.
     */
    private var choosingHome = false

    /** Opens the system page for a check. The list refreshes when the user comes back. */
    fun fixSetup(check: SetupCheck) {
        choosingHome = check.fix == "home"
        check.fix?.let { cmd -> io { processor.run(cmd, expand = false, fromApp = true) } }
    }

    private fun notice(
        text: String,
        error: Boolean = false,
        undo: (() -> Unit)? = null,
        ctx: LogContext = LogContext.EMPTY,
    ) {
        show(text, undo)
        Quietly.storing(context, "Logging a message") { logs.add(if (error) LogKind.ERROR else LogKind.INFO, text, ctx = ctx) }
    }

    /**
     * File operations run outside the serial command queue, because SAF providers can be slow
     * (e.g. cloud storage). Failures show as a notice on the GUI page, not only in the terminal log.
     */
    private fun fileOp(label: String, block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { block() }.onFailure {
                notice(failedLine(label, it), error = true)
            }
        }
    }

    override fun askSecret(script: Script, name: String) = scriptActions.askSecret(script, name)
    override fun pickPluginFolder(script: Script) = scriptActions.pickPluginFolder(script)

    override fun askBackupFolder(thenBackUp: Boolean) = backupActions.askBackupFolder(thenBackUp)

    fun setConfig(key: ConfigKey<*>, raw: String): Boolean = config.set(key, raw).also { set ->
        // Automatic backups need a folder, so ask for one.
        if (set && key == Keys.BACKUP_AUTO && raw != "off" && com.mtwabpin.kolahal.data.AutoBackup.folder(
                context
            ) == null
        ) askBackupFolder(false)
    }

    fun resetConfig(key: ConfigKey<*>) = config.reset(key)

    // ---- TerminalUi -----------------------------------------------------------------------

    private val _timePick = MutableStateFlow<((LocalDateTime, ReminderChoice.Repeats) -> Unit)?>(null)

    /** What takes the time picked for a log line's reminder, while home shows the sheet for it ([LineLater]), or null. */
    val timePick: StateFlow<((LocalDateTime, ReminderChoice.Repeats) -> Unit)?> = _timePick.asStateFlow()

    /** The sheet closed, by Done, Cancel or Back. */
    fun closeTimePick() {
        _timePick.value = null
    }

    /**
     * The rule that a log line's Next time… makes, while home shows its sheet, or null ([LineNextTime]). The sheet writes each
     * change here; MainActivity keeps it in its saved state. A Home press closes it.
     */
    val ruleSheet: MutableState<RuleDraft?> = mutableStateOf(null)

    /** The sheet's Add rule: adds [rule], with a line in the log and Undo. */
    fun addRule(rule: com.mtwabpin.kolahal.rules.Rule) = lineActions.addRule(rule)

    private val _resumeAsk = MutableStateFlow<AppEntry?>(null)

    /** The app whose paused or locked profile a tap asks to resume ([askResume]), or null. Home shows the question. */
    val resumeAsk: StateFlow<AppEntry?> = _resumeAsk.asStateFlow()

    override fun askResume(app: AppEntry) {
        _resumeAsk.value = app
    }

    /** The answer to [askResume]: Resume turns the profile on and opens the app. Cancel leaves both as they are. */
    fun answerResume(resume: Boolean) {
        val app = _resumeAsk.value ?: return
        _resumeAsk.value = null
        if (resume) opening { processor.resumeAndLaunch(app) }
    }

    override fun openEditor(script: Script) = openEditorAt(script, null)

    /** Opens shader [name] in the shader editor, a window of its own ([ShaderActions.edit]). */
    override fun openShaderEditor(name: String) = shaderActions.edit(name)

    /** Permissions and pickers: what Kolahal asks for, and what it does with the answer. */
    private val requests = RequestActions(context, object : RequestActions.Host {
        override fun io(block: suspend () -> Unit) = this@TerminalViewModel.io(block)
        override fun fileOp(label: String, block: suspend () -> Unit) =
            this@TerminalViewModel.fileOp(label, block)

        override fun notice(text: String) = this@TerminalViewModel.notice(text)
        override fun emit(event: UiEvent) {
            _events.tryEmit(event)
        }

        override fun refreshSetup() = this@TerminalViewModel.refreshSetup()
        override fun startActivity(intent: Intent) = this@TerminalViewModel.startActivity(intent)
    })

    override fun requestContactsPermission() = requests.requestContactsPermission()
    override fun pickContact(then: (com.mtwabpin.kolahal.contacts.Contact) -> Unit) =
        requests.pickContact(then)

    fun onContactPicked(uri: Uri?) = requests.onContactPicked(uri)
    fun onContactPickerMissing() = requests.onContactPickerMissing()
    fun onContactsPermission(granted: Boolean) = requests.onContactsPermission(granted)
    override fun pickScriptFolder() = requests.pickScriptFolder()
    fun onScriptFolderPicked(uri: Uri?) = requests.onScriptFolderPicked(uri)
    fun requestBackupExport() = requests.requestBackupExport()
    fun requestBackupImport() = requests.requestBackupImport()
    fun requestScriptImport() = requests.requestScriptImport()
    fun requestScriptExport(script: Script) = requests.requestScriptExport(script)
    override fun pickTextFile() = requests.pickTextFile()
    override fun newTextFile(name: String) = requests.newTextFile(name)
    override fun openTextFile(uri: String) = requests.openTextFile(uri)
    override fun requestFontImport() = requests.requestFontImport()
    fun importFont(uri: Uri?) = requests.importFont(uri)
    fun importTheme(uri: Uri?) = requests.importTheme(uri)
    fun exportTheme(name: String, uri: Uri?) = requests.exportTheme(name, uri)
    fun onFontUnavailable(font: String) = requests.onFontUnavailable(font)
    override fun requestNotificationPermission() = requests.requestNotificationPermission()
    fun onNotificationPermission(granted: Boolean) = requests.onNotificationPermission(granted)
    val notificationAccessAsk: StateFlow<Boolean> get() = requests.notificationAccessAsk
    override fun askNotificationAccess() = requests.askNotificationAccess()
    fun answerNotificationAccess(allow: Boolean) = requests.answerNotificationAccess(allow)
    val overlayAccessAsk: StateFlow<Boolean> get() = requests.overlayAccessAsk
    override fun askOverlayAccess() = requests.askOverlayAccess()
    fun answerOverlayAccess(allow: Boolean) = requests.answerOverlayAccess(allow)
    val lockAccessAsk: StateFlow<Boolean> get() = requests.lockAccessAsk
    override fun askLockAccess() = requests.askLockAccess()
    fun answerLockAccess(allow: Boolean) = requests.answerLockAccess(allow)

    /**
     * True while home has something to show that only home shows: one of its questions (the dialogs
     * above), or a script's own screen (`tty.screen`). A script run from the script editor's window can
     * ask for these while that window is in front (with `launcher.run`, or by drawing a screen), and
     * MainActivity then comes to the front, or nobody would see them. The access questions don't
     * bring home up while the pages' window or a plugin's is on screen: it shows them.
     */
    val asksForHome: kotlinx.coroutines.flow.Flow<Boolean>
        get() = combine(
            combine(notificationAccessAsk, overlayAccessAsk, lockAccessAsk) { a, b, c -> a || b || c },
            resumeAsk, ttyScreen, _pagesShown,
        ) { access, resume, tty, pages ->
            // These windows ask the access questions themselves while they are on screen (Setup, the tour).
            access && !pages || resume != null || tty?.startsWith(ScriptScreenRequests.PREFIX) == true
        }.distinctUntilChanged()
    override fun requestCalendarPermission() = requests.requestCalendarPermission()
    fun onCalendarPermission(granted: Boolean) {
        requests.onCalendarPermission(granted)
        // The Agenda card reads the calendar now. Home did not stop for the question, so the card does not ask again by itself.
        ownData.calendarAnswered()
    }

    override fun requestCallLogPermission() = requests.requestCallLogPermission()
    fun onCallLogPermission(granted: Boolean) = requests.onCallLogPermission(granted)

    override fun requestTermuxPermission() = requests.requestTermuxPermission()
    fun onTermuxPermission(granted: Boolean) = requests.onTermuxPermission(granted)

    override fun clearScreen() {
        io {
            val cleared = logs.clearScreen()
            withContext(Dispatchers.Main) {
                offerUndo(
                    UndoOffer(
                        "Screen cleared",
                        expire = {
                            viewModelScope.launch(deleteIo) {
                                runCatching {
                                    logs.purgeCleared(
                                        cleared.upTo
                                    )
                                }
                            }
                        },
                    ) { viewModelScope.launch(deleteIo) { runCatching { logs.undoClear(cleared) } } })
            }
        }
    }

    override fun offerUndo(text: String, undo: () -> Unit) {
        viewModelScope.launch(Dispatchers.Main) {
            offerUndo(UndoOffer(text) { viewModelScope.launch(deleteIo) { runCatching(undo) } })
        }
    }

    override fun freshScreen() {
        io { logs.hideScreen() }
    }

    // ---- productivity (todo, notes, reminders, agenda) --------------------------------------

    /**
     * The number of open todos, for the header's todo item. From the same list as the Todos card and
     * the suggestions ([OwnData]), read again at each write to the todos, by a command or a card.
     */
    val todoCount: StateFlow<Int> =
        ownData.feed.todos.map { list -> list.orEmpty().count { !it.done } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Contacts with numbers (empty without the permission). Suggestions are computed again when they load. */
    val contacts get() = com.mtwabpin.kolahal.contacts.ContactsRepository.get(context).contacts


    /**
     * The page home showed when it was last on screen, by its id ([com.mtwabpin.kolahal.data.HomeEntry.id]):
     * the log, a widgets page or the Assistant. Home is laid out again when a screen closes, so it
     * opens on that page: Back from Arrange widgets returns to the widgets page. A page that is gone
     * by then opens the log. Null: home's own first page. A Home press forgets it.
     */
    @Volatile
    var homePageShown: String? = null

    /**
     * How far each widgets page was scrolled, in pixels, by its location, when it was last on screen.
     * Home is laid out again when a screen closes, so a page opens scrolled where it was: after
     * Arrange widgets too. A Home press from another screen forgets it, as it forgets [homePageShown].
     */
    val widgetsScroll = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private val _homePresses = MutableStateFlow(0)

    /** Goes up by one on every Home press while already home. Then the widgets pager returns to the terminal. */
    val homePresses: StateFlow<Int> = _homePresses.asStateFlow()

    private val _sheetCloses = MutableStateFlow(0)

    /**
     * Goes up by one on every Home intent ([closeSheets]). Home's sheets close then, and a sheet that
     * is still waiting for the keyboard doesn't open.
     */
    val sheetCloses: StateFlow<Int> = _sheetCloses.asStateFlow()

    fun closeSheets() {
        _sheetCloses.value++
    }

    /** How many of home's sheets are open ([sheetShown]). */
    private val sheetsOpen = java.util.concurrent.atomic.AtomicInteger()

    /** A sheet over home opened ([open] true) or closed. */
    fun sheetShown(open: Boolean) {
        if (open) sheetsOpen.incrementAndGet() else sheetsOpen.decrementAndGet()
    }

    /**
     * Whether one of home's sheets or questions is open. Each is a window of its own that takes the
     * focus from home's window, so a Home press then can't be told by the focus alone (MainActivity).
     */
    val homeWindowOpen: Boolean
        get() = sheetsOpen.get() > 0 || notificationAccessAsk.value || overlayAccessAsk.value ||
                lockAccessAsk.value || resumeAsk.value != null || timePick.value != null || ruleSheet.value != null || scriptActions.secretPrompt.value != null

    /** Closes home's questions as their Not now or Cancel would. A Home press does it ([onHomePressed]). */
    private fun closeQuestions() {
        if (notificationAccessAsk.value) answerNotificationAccess(false)
        if (overlayAccessAsk.value) answerOverlayAccess(false)
        if (lockAccessAsk.value) answerLockAccess(false)
        answerResume(false)
        closeTimePick()
        ruleSheet.value = null
        scriptActions.closeSecretPrompt()
    }

    /**
     * Settings shows home through itself, so you can see a look setting while you change it:
     * - while a slider is dragged ([key] stays visible);
     * - while the page's eye button is held ([key] is null).
     * [typing]: show home as if typing, for the key bar, prompt and suggestions.
     * [shader]: draw home with this shader, whether or not it is the one in use (the Shaders screen).
     * [plays]: a one-off shader that plays now plays over it, as on home.
     */
    data class Peek(val key: String?, val typing: Boolean, val shader: String? = null, val plays: Boolean = false)

    private val _peek = MutableStateFlow<Peek?>(null)
    val peek: StateFlow<Peek?> = _peek.asStateFlow()

    fun peek(value: Peek?) {
        _peek.value = value
    }

    /** The open Settings category page. It is kept while a manager screen opened from it is on top. */
    val settingsCategory: MutableState<String?> get() = navigation.settingsCategory

    /** The custom theme that the theme builder edits. Null while it creates a new one. */
    val themeBuilderName: MutableState<String?> get() = navigation.themeBuilderName

    /** What the theme builder has not saved ([Navigation.unsavedThemes]). */
    val unsavedThemes get() = navigation.unsavedThemes

    fun openThemeBuilder(name: String?) = navigation.openThemeBuilder(name)

    /** The placed widget, by its key, whose settings page is open. */
    val widgetSettingsKey: MutableState<String?> get() = navigation.widgetSettingsKey

    /** Opens the settings page of the placed widget [key] ([Screen.WIDGET_SETTINGS]). */
    fun openWidgetSettings(key: String) = navigation.openWidgetSettings(key)

    /** The header module (`memory`, …) whose page is open ([Screen.HEADER_MODULE]). */
    val headerModule: MutableState<String?> get() = navigation.headerModule

    /** Opens the page of header module [module] ([Screen.HEADER_MODULE]). */
    fun openHeaderModule(module: String) = navigation.openHeaderModule(module)

    /** The id of the plugin whose stored data is open ([Screen.PLUGIN_DATA]). */
    val pluginData: MutableState<Long?> get() = navigation.pluginData

    /** Opens the Stored data page of the plugin [id] ([Screen.PLUGIN_DATA]), from its sheet. */
    fun openPluginData(id: Long) = navigation.openPluginData(id)

    /**
     * The position of the log's app selector in the window: the log's area between the header and
     * the prompt. The widgets page puts its selector's strip in the same place, so selector.position
     * and selector.height put it under the same thumb on both pages. Its list uses the whole page.
     * Only the vertical position and the height are used. The horizontal position changes on every
     * frame of a swipe between the pages, and the widgets page would be built again each time.
     */
    var selectorArea by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)

    /**
     * How far the log is faded out while the app selector is open: 0 shown, 1 gone. The selector sets
     * it; the log reads it in the draw phase. So the wallpaper or the theme's background shows behind
     * the list, not the log.
     */
    val selectorFade = androidx.compose.runtime.mutableFloatStateOf(0f)

    /** The same for the widgets page: its widgets fade out while its app selector is open. */
    val widgetsSelectorFade = androidx.compose.runtime.mutableFloatStateOf(0f)

    /** widgets.start: home opens on a widgets page, and Home and Back return to it. */
    private fun widgetsFirst() = Keys.widgetsFirst(config)

    /** True when home shows the log page. (The widgets page can be first, see [widgetsFirst].) */
    @Volatile
    private var logShown = !widgetsFirst()

    /**
     * Home's pager settled on a page. With the widgets page first, keyboard.on-home opens the
     * keyboard on reaching the log (where the prompt is), and the widgets page hides it.
     * [opened] is true when the user turned to the page, not when the same page is only reported again.
     */
    fun onHomePageShown(log: Boolean, opened: Boolean = true) {
        logShown = log
        if (!opened || screen.value != Screen.TERMINAL) return
        if (!log) _events.tryEmit(UiEvent.HideKeyboard)
        else if (config[Keys.FOCUS_ON_HOME]) _events.tryEmit(UiEvent.FocusPrompt)
    }

    /**
     * Pressing Home while already home closes home's questions and the reference (`api`), and resets the
     * prompt. The pages' window keeps its pages: its card in Recents returns to them.
     */
    fun onHomePressed() {
        closeQuestions()
        closeReference()
        homePageShown = null
        // Home is laid out again only when it comes from another screen; then its widgets page starts at the top.
        if (homeScreen.value != Screen.TERMINAL) widgetsScroll.clear()
        _ttyScreen.value = null
        _screenSaverOn.value = false
        _homePresses.value++
        val fromOtherScreen = homeScreen.value != Screen.TERMINAL
        _peek.value = null
        navigation.homeToLog() // Home always lands on the terminal
        escape()
        // With the widgets page first, Home goes there. It has no prompt, so don't open the keyboard.
        val focus = config[Keys.FOCUS_ON_HOME] && !widgetsFirst()
        if (fromOtherScreen) {
            // The terminal isn't composed yet, so an event now would have no collector. The terminal
            // picks these up when it appears (consumeArrival).
            arrival = Arrival(focus = focus)
        } else {
            _events.tryEmit(UiEvent.ScrollToBottom)
            if (focus) _events.tryEmit(UiEvent.FocusPrompt)
        }
    }

    /** What the terminal should do when it is on screen again after Home was pressed on another page. */
    data class Arrival(val focus: Boolean)

    @Volatile
    private var arrival: Arrival? = null

    fun consumeArrival(): Arrival? = arrival.also { arrival = null }

    /**
     * The view model's one init, last in the class. Everything it starts runs at once: viewModelScope
     * runs a launch up to its first suspension right here, and the work on other threads doesn't wait.
     * So every field must be set by then. With inits spread through the class, one that started work
     * early could find fields further down still unset (a first-run crash once came from that).
     * Keep it last, and start new work from here.
     */
    init {
        startWatching()
        searcher.start()
        // Lines hidden by a clear are deleted once their Undo is gone. When the launcher closed, its Undo went too.
        viewModelScope.launch(deleteIo) { runCatching { logs.purgeCleared() } }
        // Saves in the script and shader editors, which are windows of their own: the scripts are read
        // again (at once while home or the pages' window shows, otherwise when one comes back), and a shader's old problem goes.
        viewModelScope.launch {
            EditorSaves.saves.collect {
                when (it) {
                    is EditorSaves.Saved.Script -> requestReload()
                    is EditorSaves.Saved.Shader -> shaderActions.forget(it.name)
                }
            }
        }
        checkFirstRun()
    }

    /**
     * On the first start: a welcome, and the tour, which sets up the first few things. There are no plugins
     * yet. A phone restored from a backup has the flag and its log, so it is not a first start.
     * When the log can't be read (a full phone), that isn't known, and a later start looks again.
     */
    private fun checkFirstRun() {
        viewModelScope.launch(Dispatchers.IO) {
            // Use a persistent flag, so `clear all` doesn't look like a first run.
            val prefs = Stores.LAUNCHER.open(context)
            if (prefs.getBoolean(Stores.INTRO_SHOWN, false)) return@launch
            var firstRun: Boolean? = null
            Quietly.storing(context, "Reading the log") { firstRun = logs.recent(1).isEmpty() }
            if (firstRun == null) return@launch
            // Before it counts as an installation there was already: that one gets the shaders of 1.15.
            if (firstRun == true) {
                var kept = false
                Quietly.run(context, "Setting up shaders") {
                    Shaders.startWithNone(context)
                    kept = true
                }
                if (!kept) return@launch
            }
            prefs.edit { putBoolean(Stores.INTRO_SHOWN, true) }
            if (firstRun == true) {
                // The clock starts as the phone's. The tour's Clock row shows it, and changes it.
                if (config.isDefault(Keys.CLOCK_24H) && android.text.format.DateFormat.is24HourFormat(context)) {
                    config.set(Keys.CLOCK_24H, "on")
                }
                Quietly.storing(context, "Writing the welcome") {
                    logs.add(
                        LogKind.INFO,
                        "Kolahal, a touch optimized terminal style launcher\nType 'help' or start typing an app name",
                        ctx = LogContext.of(LogContext.COPY to "help"),
                    )
                    logs.add(
                        LogKind.INFO,
                        "↑/↓ recall commands\nTap a line to reuse or open it\nLong-press a line for actions"
                    )
                }
                openScreen(Screen.ONBOARDING) // first run: the tour, which sets up the first few things
            } else {
                // A log without the flag: the shaders that came with Kolahal then are there too ([com.mtwabpin.kolahal.shader.ShaderBox]).
                Shaders.load(context)
            }
        }
    }
}
