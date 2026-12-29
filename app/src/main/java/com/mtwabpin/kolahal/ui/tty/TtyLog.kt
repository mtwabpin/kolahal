// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.Haptic
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.currentHaptics
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.terminal.Ink
import com.mtwabpin.kolahal.terminal.LineModel
import com.mtwabpin.kolahal.terminal.LineOptions
import com.mtwabpin.kolahal.terminal.LineSwipe
import com.mtwabpin.kolahal.terminal.LineSwipes
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.Scramble
import com.mtwabpin.kolahal.terminal.Target
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.TimeMode
import com.mtwabpin.kolahal.terminal.lineAge
import com.mtwabpin.kolahal.terminal.lineModel
import com.mtwabpin.kolahal.terminal.spoken
import com.mtwabpin.kolahal.terminal.tty.BlockCache
import com.mtwabpin.kolahal.terminal.tty.CellBlock
import com.mtwabpin.kolahal.terminal.tty.CellBuffer
import com.mtwabpin.kolahal.terminal.tty.CellRect
import com.mtwabpin.kolahal.terminal.tty.CellStyle
import com.mtwabpin.kolahal.terminal.tty.CellWidth
import com.mtwabpin.kolahal.terminal.tty.GridApp
import com.mtwabpin.kolahal.terminal.tty.LineLayout
import com.mtwabpin.kolahal.terminal.tty.LogLook
import com.mtwabpin.kolahal.terminal.tty.screens.BigClock
import com.mtwabpin.kolahal.terminal.tty.screens.ShownLogSource
import com.mtwabpin.kolahal.ui.MAX_LAYOUT_PX
import com.mtwabpin.kolahal.ui.home.DAY_TAP_LABEL
import com.mtwabpin.kolahal.ui.home.EMPTY_CLOCK_TAG
import com.mtwabpin.kolahal.ui.home.EmptyClockWords
import com.mtwabpin.kolahal.ui.home.FoldState
import com.mtwabpin.kolahal.ui.home.HomeClock
import com.mtwabpin.kolahal.ui.home.HomeCalls
import com.mtwabpin.kolahal.ui.home.HomeState
import com.mtwabpin.kolahal.ui.home.LineMotion
import com.mtwabpin.kolahal.ui.home.LocalDayTap
import com.mtwabpin.kolahal.ui.home.LocalPicked
import com.mtwabpin.kolahal.ui.home.STILL_THERE_MS
import com.mtwabpin.kolahal.ui.home.lineMotion
import com.mtwabpin.kolahal.ui.home.detectLineSwipe
import com.mtwabpin.kolahal.ui.home.foundIn
import com.mtwabpin.kolahal.ui.home.initials
import com.mtwabpin.kolahal.ui.home.rememberMinute
import com.mtwabpin.kolahal.ui.theme.Term
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sign

/** How near a target a tap must be to hit it (cells are small). `log.taller-taps` is the gui style's ([HomeStyles.GUI_ONLY]). */
private val SLOP = 24.dp

/** Lines laid out and kept: the screen's worth many times over, so a scroll back lays out nothing. */
private const val KEPT_LINES = 400

/** How long a finger rests on a line before it shows as pressed. */
private const val PRESS_SHOWS_MS = 80L

/**
 * Home's log on the character grid (`home.style tty`): the same rows, newest at the bottom, in the
 * same list state as the GUI's log, so a switch keeps where the log is scrolled. Each line is a
 * block of cells ([LineLayout]) laid out once and painted on every frame; a tap goes to what is
 * under the finger, as in the GUI: the line, a link, a button, an app, the fold.
 * - [rows]: the log's rows, newest first.
 * - [modifier]: the GUI's modifier for its log list ([com.mtwabpin.kolahal.ui.home.LogArea]).
 */
@Composable
internal fun TtyLog(
    rows: List<LogRow>,
    state: HomeState,
    calls: HomeCalls,
    config: Config,
    configVersion: Int,
    hiddenLines: Int,
    rowsLoaded: Boolean,
    timeFormat: SimpleDateFormat,
    today: LocalDate,
    swipes: LineSwipes,
    modifier: Modifier,
) {
    val folds = state.folds
    val lineCalls = remember(calls, folds) {
        TtyLineCalls(
            onTap = calls.onTap,
            onLongPress = calls.onLineLongPress,
            onOpenUrl = calls.onOpenUrl,
            onAction = calls.onAction,
            onAppTap = calls.onAppTap,
            onAppLongPress = calls.onAppLongPress,
            onToggleFold = folds::toggle,
            onSwipe = calls.onSwipe,
            swipeDoes = calls.swipeDoes,
        )
    }
    TtyList(
        rows = rows,
        list = state.scroll.list,
        search = null,
        motion = state.motion,
        folds = folds,
        shownLog = calls.shownLog,
        highlight = state.menu?.entryId to state.scroll.flash,
        calls = lineCalls,
        apps = calls.apps,
        config = config,
        configVersion = configVersion,
        hiddenLines = hiddenLines,
        rowsLoaded = rowsLoaded,
        onShowHidden = calls.onShowHidden,
        timeFormat = timeFormat,
        today = today,
        swipes = swipes,
        modifier = modifier,
    )
}

/**
 * A log search's results on the grid, in place of the log: the matching lines, newest at the
 * bottom, each with its time, the search's words marked, and where words the line doesn't show
 * were found under it. A tap shows the line in the log; long press and swipes work as in the log.
 */
@Composable
internal fun TtySearchResults(
    search: TerminalViewModel.LogSearch,
    menuEntryId: Long?,
    calls: HomeCalls,
    config: Config,
    configVersion: Int,
    timeFormat: SimpleDateFormat,
    today: LocalDate,
    swipes: LineSwipes,
    modifier: Modifier,
) {
    val reversed = remember(search.rows) { search.rows.asReversed() }
    val list = rememberLazyListState()
    // When what is asked for changes, scroll back to the newest match, next to the prompt.
    LaunchedEffect(search.query) { list.scrollToItem(0) }
    val lineCalls = remember(calls) {
        TtyLineCalls(
            onTap = calls.onShowInLog,
            onLongPress = calls.onLineLongPress,
            onOpenUrl = calls.onOpenUrl,
            // As in the GUI's results: a line's buttons work in the log, not here.
            onAction = { _, _ -> },
            onAppTap = calls.onAppTap,
            onAppLongPress = calls.onAppLongPress,
            onToggleFold = {},
            onSwipe = calls.onSwipe,
            swipeDoes = calls.swipeDoes,
        )
    }
    TtyList(
        rows = reversed,
        list = list,
        search = search.words,
        motion = null,
        folds = null,
        shownLog = calls.shownLog,
        highlight = menuEntryId to null,
        calls = lineCalls,
        apps = calls.apps,
        config = config,
        configVersion = configVersion,
        hiddenLines = 0,
        rowsLoaded = true,
        onShowHidden = {},
        timeFormat = timeFormat,
        today = today,
        swipes = swipes,
        modifier = modifier.testTag("log-search"),
    )
}

/**
 * The list both draw: [rows] newest first, each a block of cells on one grid. [search] is a
 * search's words (then the lines show their time, never fold or dim, and say where words were
 * found), or null for the log. [highlight] is the line whose menu is open and the line a search
 * result jumped to: both get the surface color, as in the GUI. [motion] is the log's ([LineMotion]); a search's
 * results have none.
 */
@Composable
private fun TtyList(
    rows: List<LogRow>,
    list: LazyListState,
    search: List<String>?,
    motion: LineMotion?,
    folds: FoldState?,
    shownLog: ShownLogSource?,
    highlight: Pair<Long?, Long?>,
    calls: TtyLineCalls,
    apps: (LogEntry) -> List<AppEntry>,
    config: Config,
    configVersion: Int,
    hiddenLines: Int,
    rowsLoaded: Boolean,
    onShowHidden: () -> Unit,
    timeFormat: SimpleDateFormat,
    today: LocalDate,
    swipes: LineSwipes,
    modifier: Modifier,
) {
    val grid = rememberTtyGrid()
    val m = grid.metrics
    val density = LocalDensity.current
    val context = LocalContext.current
    // An apps grid finds its apps again when apps are installed or removed, as the GUI's chips do.
    val installed by AppRepository.get(context).apps.collectAsStateWithLifecycle()
    // Lines laid out, the most recently shown kept ([KEPT_LINES]): bounded, so hours of scrolling stay
    // flat, and let go with the screen's other caches when home is away or memory is short.
    val cache = remember { TtyCaches.add(BlockCache<LineKey, TtyLine>(KEPT_LINES)) }
    val labels = remember { SwipeLabels() }
    val timeMode = remember(configVersion) { TimeMode.of(config[Keys.SHOW_TIMESTAMPS]) }
    val gutter = remember(configVersion) { config[Keys.LOG_GUTTER] }
    val clock24 = remember(configVersion) { config[Keys.CLOCK_24H] }
    val locale = LocalConfiguration.current.locales[0]
    val dim = remember(configVersion) { config[Keys.LOG_DIM] }
    val groupGap = remember(configVersion) { config[Keys.LOG_SPACING] }
    val options = remember(search, timeMode, Term.foldLines) {
        LineOptions(if (search != null) TimeMode.ALL else timeMode, Term.foldLines)
    }
    val marks = search.orEmpty()
    // In a right-to-left layout the grid turns: the gutter on the right, the time on the left.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The lines on screen, for `tty decode`.
    val report = shownLogReport(
        shownLog, list, rows, search, folds, apps, config, hiddenLines, timeFormat, today, cache,
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else m.cellW * 40
        val margin = with(density) { GRID_MARGIN.roundToPx() }
        val cols = m.cols((width - 2 * margin).coerceAtLeast(m.cellW))
        val originX = ((width - cols * m.cellW) / 2).coerceAtLeast(0)
        // log.spacing is one empty line of the grid above a command and its output, whatever its dp
        // (HomeStyles.ttyGroupGapRows), and none at 0: every line stays on the grid. A list's items have
        // no gap between them (HomeStyles.TTY_ITEM_GAP_DP), whatever log.item-spacing says. Search
        // results have no gaps.
        val groupGapPx = if (search != null) 0 else HomeStyles.ttyGroupGapRows(groupGap) * m.cellH
        val itemGapPx = if (search != null) 0 else with(density) { HomeStyles.TTY_ITEM_GAP_DP.dp.roundToPx() }
        val look = LogLook(
            cols = cols,
            gutter = gutter,
            dim = dim && search == null,
            boxedTables = Term.boxedTables,
            foldLines = if (search != null) 0 else Term.foldLines,
            itemGapRows = 0,
            rtl = rtl,
            maxRows = MAX_LAYOUT_PX / m.cellH,
        )
        // An empty log shows the time and the date, over all the rows there are.
        val empty = search == null && rows.isEmpty() && hiddenLines == 0 && rowsLoaded
        val clockRows = ((constraints.maxHeight - 2 * with(density) { LIST_PADDING.roundToPx() }) / m.cellH).coerceAtLeast(0)
        val emptyClock = remember(empty, cols, clockRows, locale) { if (empty) emptyClock(cols, clockRows, locale) else null }
        LazyColumn(
            state = list,
            reverseLayout = true,
            modifier = modifier.then(report),
            contentPadding = PaddingValues(vertical = LIST_PADDING),
        ) {
            // Not before the first read: a cold start would flash it over a log that isn't empty.
            if (emptyClock?.fits == true) item(key = EMPTY_CLOCK_KEY) {
                val now = rememberMinute()
                val words = remember(now, clock24, locale) { EmptyClockWords(now, clock24, locale) }
                val block = remember(emptyClock, now, clock24) { emptyClockBlock(emptyClock, cols, clockRows, now, clock24) }
                TtyText(block, grid, originX, Modifier
                    .testTag(EMPTY_CLOCK_TAG)
                    .semantics { contentDescription = words.spoken })
            }
            items(rows, key = { it.key }, contentType = { it.javaClass }) { row ->
                // A deleted line fades out while the rows around it close the gap, and in again on Undo; a search's
                // results don't move.
                Box(if (motion != null) lineMotion(motion) else Modifier) {
                    when (row) {
                        is LogRow.Day -> {
                            // Built on each composition, not remembered, so the dividers follow a change of language.
                            val label = dayLabel(row, today, LocalConfiguration.current.locales[0])
                            val block = remember(label, cols, rtl) { LineLayout.day(label, cols, rtl) }
                            val onTap = LocalDayTap.current.takeIf { search == null }
                            val tap = if (onTap == null) Modifier else Modifier.clickable(onClickLabel = DAY_TAP_LABEL, role = Role.Button) { onTap(row.day) }
                            TtyText(block, grid, originX, tap.semantics {
                                heading()
                                text = AnnotatedString(label)
                            })
                        }

                        is LogRow.Unread -> if (search == null) {
                            val block = remember(row.count, cols, rtl) { LineLayout.unread(row.count, cols, rtl) }
                            TtyText(block, grid, originX, Modifier.semantics {
                                text = AnnotatedString("${row.count} new since you left")
                            })
                        }

                        is LogRow.Entry -> {
                            val open = folds?.isOpen(row.entry.id) == true
                            val appsGrid = LogContext.APPS in row.entry.ctx.values
                            // A feed item's line says its age: only such a line reads the clock.
                            val now = if (LogContext.PUBLISHED in row.entry.ctx.values) HomeClock.now.time else 0L
                            val key = LineKey(row, look, options, open, marks, Same(timeFormat), if (appsGrid) Same(installed) else null, lineAge(row.entry, now))
                            val line = remember(key) {
                                cache.get(key) { layoutLine(row, options, look, open, marks, timeFormat, apps, search != null, AppRepository.get(context)::gridGone, now) }
                            }
                            val id = row.entry.id
                            val picked = LocalPicked.current.takeIf { search == null }
                            TtyLineRow(
                                line = line,
                                grid = grid,
                                originX = originX,
                                gapPx = when (line.model.gapAbove) {
                                    LineModel.Gap.GROUP -> groupGapPx
                                    LineModel.Gap.ITEM -> itemGapPx
                                    else -> 0
                                },
                                // The gutter runs through an item's gap, as the GUI's color bar does.
                                gapGutter = if (gutter && line.model.gapAbove == LineModel.Gap.ITEM) {
                                    grid.palette.text(LineLayout.gutterStyle(line.model.gutter))
                                } else 0,
                                highlighted = highlight.first == id || highlight.second == id || picked?.contains(id) == true,
                                picked = picked?.contains(id),
                                swipes = swipes,
                                calls = calls,
                                labels = labels,
                            )
                        }
                    }
                }
            }
            // log.fresh: older output is hidden, not deleted. The last item is the top of the reversed list.
            if (search == null && hiddenLines > 0) item(key = HIDDEN_LINES_KEY) {
                val text = hiddenLinesText(hiddenLines)
                val block = remember(text, cols, rtl) { hiddenLinesBlock(hiddenLines, cols, rtl) }
                TtyText(
                    block, grid, originX, Modifier
                        .clickable(onClickLabel = "show earlier output", role = Role.Button) { onShowHidden() }
                        .semantics { this.text = AnnotatedString(text) })
            }
        }
    }
}

/**
 * [rows] as the log draws them on the grid, only to show: the script editor's reference has them.
 * Each is laid out as the log lays it out ([layoutLine]), in as many whole columns as fit the
 * width this has, with the log's gaps but none above the first line. No time and nothing dimmed,
 * as in the reference's GUI lines; a tall line is folded. The lines take no touch and read
 * nothing: [modifier] gives them what they read, and their background.
 */
@Composable
internal fun TtyLinesShown(
    rows: List<LogRow.Entry>,
    config: Config,
    timeFormat: SimpleDateFormat,
    modifier: Modifier = Modifier,
) {
    val grid = rememberTtyGrid()
    val m = grid.metrics
    val density = LocalDensity.current
    val gutter = remember { config[Keys.LOG_GUTTER] }
    val groupGap = remember { config[Keys.LOG_SPACING] }
    val options = LineOptions(TimeMode.OFF, Term.foldLines)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // The log's frame: whole cells inside its margin, the pixels left over on both sides.
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else m.cellW * 40
        val margin = with(density) { GRID_MARGIN.roundToPx() }
        val cols = m.cols((width - 2 * margin).coerceAtLeast(m.cellW))
        val originX = ((width - cols * m.cellW) / 2).coerceAtLeast(0)
        // The log's gaps: one row above a group unless log.spacing is 0, none between a list's items.
        val groupGapPx = HomeStyles.ttyGroupGapRows(groupGap) * m.cellH
        val itemGapPx = with(density) { HomeStyles.TTY_ITEM_GAP_DP.dp.roundToPx() }
        val look = LogLook(
            cols = cols,
            gutter = gutter,
            dim = false,
            boxedTables = Term.boxedTables,
            foldLines = Term.foldLines,
            itemGapRows = 0,
            rtl = rtl,
        )
        Column(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { i, row ->
                val line = remember(row, look, options, timeFormat) {
                    layoutLine(row, options, look, false, emptyList(), timeFormat, { emptyList() }, false)
                }
                val gapPx = if (i == 0) 0 else when (line.model.gapAbove) {
                    LineModel.Gap.GROUP -> groupGapPx
                    LineModel.Gap.ITEM -> itemGapPx
                    else -> 0
                }
                if (gapPx > 0) Spacer(Modifier.fillMaxWidth().exactHeight(gapPx))
                TtyText(line.block, grid, originX)
            }
        }
    }
}

/** Over and under the log's lines. */
private val LIST_PADDING = 6.dp

/** The empty log's clock on a grid of [cols] × [rows] ([BigClock]), without the seconds. */
internal fun emptyClock(cols: Int, rows: Int, locale: Locale) = BigClock(cols, rows, maySeconds = false, locale, TimeFormats.DAY_IN_FULL)

/** [clock] at [now], as a block of all its rows. */
internal fun emptyClockBlock(clock: BigClock, cols: Int, rows: Int, now: ZonedDateTime, clock24: Boolean): CellBlock =
    CellBlock(CellBuffer(cols, rows).also { clock.draw(it, now, clock24) }, emptyList())

private val MUTED = CellStyle.of(Ink.DIM)

private fun hiddenLinesText(n: Int) = "▴ $n earlier ${if (n == 1) "line" else "lines"} · tap to show"

/** The row for the [n] lines that log.fresh hides, under a blank one. */
internal fun hiddenLinesBlock(n: Int, cols: Int, rtl: Boolean): CellBlock =
    LineLayout.lines(cols, listOf("" to CellStyle.PLAIN, hiddenLinesText(n) to MUTED), rtl)

/** [row]'s line, laid out: its model, its time as shown, an apps grid's apps, and its cells. */
internal fun layoutLine(
    row: LogRow.Entry,
    options: LineOptions,
    look: LogLook,
    open: Boolean,
    marks: List<String>,
    format: SimpleDateFormat,
    apps: (LogEntry) -> List<AppEntry>,
    found: Boolean,
    /** What an apps grid says when none of its apps are found, from its chips' profiles ([AppRepository.gridGone]). */
    gone: (List<Long?>) -> String = { com.mtwabpin.kolahal.apps.PrivateSpace.GRID_GONE },
    /** The time a feed item's line tells its age from ([lineAge]). */
    now: Long = System.currentTimeMillis(),
): TtyLine {
    // No icons on the grid: a notification's line ends with its app's name, a feed's line has its site as text.
    val model = lineModel(row, options, now)
    // A scrambled line (`scramble`): its time and its apps' names are scrambled with it.
    val scramble = Scramble.of(row.entry)
    val id = row.entry.id
    val time = model.time?.let { format.format(Date(it)) }?.let { t -> scramble?.line(t, id, Scramble.TIME) ?: t }
    val grid = model.body as? LineModel.Body.AppGrid
    val shown = if (grid != null) apps(model.entry) else emptyList()
    val block = LineLayout.layout(
        model = model,
        look = look,
        time = time,
        foldOpen = open,
        marks = marks,
        gone = if (grid != null && shown.isEmpty()) gone(grid.apps.map { it.user }) else com.mtwabpin.kolahal.apps.PrivateSpace.GRID_GONE,
        apps = shown.mapIndexed { i, app ->
            val kind = app.profile.kind
            GridApp(
                label = appLabel(app, scramble, id, i),
                tag = if (kind == ProfileKind.PERSONAL) null else (scramble?.line(kind.tag, id, Scramble.APP) ?: kind.tag) + if (app.profile.quiet) "⏸" else "",
                tagInk = Ink.of(kind),
                quiet = app.profile.quiet,
                shownFolded = grid?.showsFolded(LineModel.AppRef(app.pkg, app.component.className, app.profile.serial)) != false,
            )
        },
        initials = model.person?.let { initials(it.name) },
        footer = if (found) foundIn(model.entry, marks) else null,
    )
    return TtyLine(model, block, time, shown)
}

/** App [i] of line [id]'s grid by its name, scrambled with the line when it is ([scramble]). */
private fun appLabel(app: AppEntry, scramble: Scramble?, id: Long, i: Int): String =
    scramble?.line(app.label, id, Scramble.APP * 100 + i) ?: app.label

/** One log line as the TTY log shows it: its model, its cells, its time as shown, and an apps grid's apps. */
@Immutable
internal class TtyLine(val model: LineModel, val block: CellBlock, val time: String?, val apps: List<AppEntry>)

/** What a line's cells depend on: the row, the settings, the grid's width, whether it is open, a search's words. */
internal data class LineKey(
    val row: LogRow.Entry,
    val look: LogLook,
    val options: LineOptions,
    val foldOpen: Boolean,
    val marks: List<String>,
    val format: Same<SimpleDateFormat>,
    /** The installed apps, for an apps grid; null for other lines. */
    val installed: Same<List<AppEntry>>?,
    /** A feed item's age as its line shows it ([lineAge]); null for other lines. */
    val age: String? = null,
)

/**
 * [value] compared by identity. A time format compares its whole calendar to be equal, and a list
 * of apps hashes every app; both are made again when they change, so the same object is enough.
 */
internal class Same<T : Any>(val value: T) {
    override fun equals(other: Any?) = other is Same<*> && other.value === value
    override fun hashCode() = System.identityHashCode(value)
}

/**
 * The logs' caches of laid-out lines, let go with the screen's other caches
 * ([com.mtwabpin.kolahal.LauncherApp.keepsInMemory]): when home is away a while, or memory is short.
 * Held weakly, so a log that is gone takes its cache with it. Main thread only, as the trim is.
 */
internal object TtyCaches {
    private val live = java.util.WeakHashMap<BlockCache<*, *>, Unit>()

    init {
        com.mtwabpin.kolahal.LauncherApp.keepsInMemory { live.keys.toList().forEach { it.clear() } }
    }

    fun <C : BlockCache<*, *>> add(cache: C): C = cache.also { live[it] = Unit }
}

/**
 * What a tap, a long press or a swipe on a line does, by target: the same calls the GUI makes.
 * - The line: its tap; a long press opens its menu.
 * - A link opens; a button runs its action; the fold opens or folds the line.
 * - An app launches; a long press opens its menu.
 * A long press on anything but an app opens the line's menu.
 */
@Immutable
internal class TtyLineCalls(
    private val onTap: (LogEntry) -> Unit,
    private val onLongPress: (LogEntry) -> Unit,
    private val onOpenUrl: (String) -> Unit,
    private val onAction: (LogEntry, Int) -> Unit,
    private val onAppTap: (AppEntry) -> Unit,
    private val onAppLongPress: (AppEntry) -> Unit,
    private val onToggleFold: (Long) -> Unit,
    /** A swipe (or a screen reader's action of its name) that does what `log.swipe-left` or `log.swipe-right` sets. */
    val onSwipe: (LogEntry, LineSwipe) -> Unit,
    /** Whether that swipe does something on the line. */
    val swipeDoes: (LogEntry, LineSwipe) -> Boolean,
) {
    fun tap(line: TtyLine, target: Target) {
        val entry = line.model.entry
        when (target) {
            Target.Line -> onTap(entry)
            is Target.Link -> onOpenUrl(target.url)
            is Target.Button -> onAction(entry, target.index)
            is Target.App -> line.apps.getOrNull(target.index)?.let(onAppTap) ?: onTap(entry)
            Target.Fold -> onToggleFold(entry.id)
        }
    }

    fun longPress(line: TtyLine, target: Target) {
        val app = (target as? Target.App)?.let { line.apps.getOrNull(it.index) }
        if (app != null) onAppLongPress(app) else onLongPress(line.model.entry)
    }
}

/**
 * One log line on the grid: its block of cells, [gapPx] below the line above it (a group's or an
 * item's gap, in dp as `log.spacing` and `log.item-spacing` say). [gapGutter], when not 0, is the
 * color of the gutter, drawn down through an item's gap where the `│` cells would be.
 * - A tap goes to the target under the finger, or the nearest one within reach, else the line.
 *   While pressed, the target (or the whole line) is on the surface color.
 * - A swipe slides it by whole cells and uncovers what it does ("⧉ Copy", "✕ Delete", [LineSwipe.label]);
 *   far enough for what it does ([LineSwipe.limit]) it does it, as in the GUI ([swipes]: a side that is none, or does nothing on the line, takes no drag).
 * - TalkBack reads it as one row (what [LineModel.spoken] says), with its links, buttons, fold,
 *   and what its swipes do (Copy, Delete) as actions. Buttons, apps and the fold are also nodes of their own, where
 *   they show, so switch access reaches them.
 */
@Composable
private fun TtyLineRow(
    line: TtyLine,
    grid: TtyGrid,
    originX: Int,
    gapPx: Int,
    gapGutter: Int,
    highlighted: Boolean,
    /** Whether it is among the lines picked together; null while none are being picked. */
    picked: Boolean?,
    swipes: LineSwipes,
    calls: TtyLineCalls,
    labels: SwipeLabels,
) {
    val m = grid.metrics
    val block = line.block
    val entry = line.model.entry
    val density = LocalDensity.current
    val haptics = currentHaptics()
    val swipe = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf<Target?>(null) }
    val slop = with(density) { SLOP.toPx() }
    val current by rememberUpdatedState(line)
    val currentCalls by rememberUpdatedState(calls)
    // What the swipe this way does, when it does something on this line: nothing is drawn otherwise. It
    // changes only when the direction does, not on every frame the line moves.
    val swiped by remember { derivedStateOf { sign(swipe.value) } }
    val swipeShows = swipes.toward(swiped).takeIf { swiped != 0f && calls.swipeDoes(entry, it) }
        ?.let { labels.of(it, entry, right = swiped > 0) }
    val clip = remember { android.graphics.Rect() }
    val surface = Color(grid.palette.color(Ink.SURFACE))

    // The line slides by whole cells.
    fun shift(): Int = (swipe.value / m.cellW).toInt() * m.cellW
    fun targetAt(o: Offset): Target = current.block.hit(o.x - originX - shift(), o.y, m.cellW, m.cellH, slop)

    Box(
        Modifier
            .drawBehind {
                // Before the padding, so it reaches into the gap: the same line BoxGlyphs draws for │.
                if (gapGutter != 0 && gapPx > 0) {
                    // The gutter's column: the first, or the last in a right-to-left layout.
                    val col = if (layoutDirection == LayoutDirection.Rtl) block.cols - 1 else 0
                    val left = originX + shift() + col * m.cellW + m.cellW / 2 - m.line / 2
                    drawRect(Color(gapGutter), Offset(left.toFloat(), 0f), Size(m.line.toFloat(), gapPx.toFloat()))
                }
            }
            .padding(top = with(density) { gapPx.toDp() })
            .fillMaxWidth()
            .exactHeight(block.rows * m.cellH)
            .then(if (!swipes.any) Modifier else Modifier.pointerInput(entry.id, swipes) {
                // Only a side that does something on this line takes the drag; any other goes to the pager.
                fun does(act: LineSwipe) = currentCalls.swipeDoes(current.model.entry, act)
                // Whether letting go now acts: a threshold as the line passes that point, and back under it.
                var armed = false
                detectLineSwipe(
                    takes = { dx -> swipes.takes(dx, ::does) },
                    onDragEnd = {
                        val width = size.width
                        scope.launch {
                            armed = false
                            val s = swipe.value
                            val e = current.model.entry
                            val does = swipes.toward(s)
                            val limit = does.limit(width.toFloat(), 1.dp.toPx())
                            when {
                                abs(s) <= limit || !currentCalls.swipeDoes(e, does) -> swipe.animateTo(0f)
                                does == LineSwipe.DELETE -> {
                                    haptics.play(Haptic.DONE)
                                    // The line slides out of sight the way it was swiped.
                                    swipe.animateTo(sign(s) * width)
                                    currentCalls.onSwipe(e, does)
                                    delay(STILL_THERE_MS)
                                    swipe.animateTo(0f)
                                }

                                else -> {
                                    haptics.play(Haptic.DONE)
                                    currentCalls.onSwipe(e, does)
                                    swipe.animateTo(0f)
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            armed = false
                            swipe.animateTo(0f)
                        }
                    },
                ) { dx ->
                    // A side that does nothing on the line keeps it from moving that way.
                    scope.launch {
                        swipe.snapTo(swipes.reach(swipe.value + dx, ::does))
                        armed = haptics.cross(armed, swipes.acts(swipe.value, size.width.toFloat(), 1.dp.toPx(), ::does))
                    }
                }
            })
            .pointerInput(entry.id, m, originX, slop) {
                detectTapGestures(
                    onPress = { o ->
                        // Shown after a moment, so a finger that starts a scroll doesn't flash the lines it touches.
                        val show = scope.launch {
                            delay(PRESS_SHOWS_MS)
                            pressed = targetAt(o)
                        }
                        tryAwaitRelease()
                        show.cancel()
                        pressed = null
                    },
                    onLongPress = { o ->
                        haptics.play(Haptic.PRESS)
                        currentCalls.longPress(current, targetAt(o))
                    },
                    onTap = { o -> currentCalls.tap(current, targetAt(o)) },
                )
            }
            .testTag("line-${entry.id}")
            .semantics {
                text = AnnotatedString(line.model.spoken(line.time))
                if (picked != null) selected = picked
                onClick { calls.tap(line, Target.Line); true }
                onLongClick(label = "actions") { calls.longPress(line, Target.Line); true }
                customActions = accessibilityActions(line, calls, swipes)
            }
            .drawBehind {
                val shift = shift()
                val s = swipe.value
                if (s != 0f && swipeShows != null) swipeLabel(grid, swipeShows, s, shift, block, originX)
                val x = (originX + shift).toFloat()
                val p = pressed
                if (highlighted || p == Target.Line) {
                    drawRect(surface, Offset(shift.toFloat(), 0f), size)
                } else if (p != null) {
                    // By index: drawing allocates nothing, not even an iterator.
                    val targets = block.targets
                    var rects: List<CellRect>? = null
                    for (t in 0 until targets.size) if (targets[t].target == p) {
                        rects = targets[t].rects
                        break
                    }
                    if (rects != null) for (i in 0 until rects.size) {
                        val r = rects[i]
                        drawRect(
                            surface,
                            Offset(x + r.col * m.cellW, (r.row * m.cellH).toFloat()),
                            Size((r.cols * m.cellW).toFloat(), (r.rows * m.cellH).toFloat()),
                        )
                    }
                }
                paint(grid, block.grid, x, clip)
            },
    ) {
        // Buttons, apps and the fold as nodes of their own, where they show, for switch access and
        // tests. They take no touches: the line's own handling hits the same targets.
        for (t in block.targets) {
            val target = t.target
            if (target is Target.Link || target == Target.Line) continue
            val r = t.rects.first()
            val label = when (target) {
                is Target.Button -> target.label
                is Target.App -> line.apps.getOrNull(target.index)
                    ?.let { appLabel(it, Scramble.of(entry), entry.id, target.index) }.orEmpty()
                else -> foldLabel(block)
            }
            Spacer(
                Modifier
                    // Absolute: the cells are already where a right-to-left layout has them.
                    .absoluteOffset { IntOffset(originX + shift() + r.col * m.cellW, r.row * m.cellH) }
                    .exactSize(r.cols * m.cellW, r.rows * m.cellH)
                    .testTag(
                        when (target) {
                            is Target.Button -> "line-action-${target.index}"
                            is Target.App -> "line-app-${target.index}"
                            else -> "fold-link"
                        }
                    )
                    .semantics {
                        role = Role.Button
                        text = AnnotatedString(label)
                        // What TalkBack says it does, as the GUI's pill, chip and fold link say it.
                        onClick(label = nodeClickLabel(target, block)) { calls.tap(line, target); true }
                        // An app's chip has its menu, as in the GUI.
                        if (target is Target.App) onLongClick(label = "actions") { calls.longPress(line, target); true }
                    },
            )
        }
    }
}

/**
 * What a tap on a line's button, app or fold does, in TalkBack's words: the GUI's click labels (a
 * button's label, the fold link's "show the whole line" or "fold the line"), so both read alike.
 */
internal fun nodeClickLabel(target: Target, block: CellBlock): String? = when (target) {
    is Target.Button -> target.label
    Target.Fold -> when {
        block.foldedApps > 0 -> "show all apps"
        block.foldedRows > 0 -> "show the whole line"
        else -> "fold the line"
    }
    else -> null
}

/** What the fold's row says: how many rows (or a capped grid's apps) are hidden, or that the line folds again. */
private fun foldLabel(block: CellBlock): String {
    if (block.foldedApps > 0) return "+${block.foldedApps} more"
    val n = block.foldedRows
    return if (n > 0) "▾ $n more ${if (n == 1) "line" else "lines"}" else "▴ Show less"
}

/**
 * TalkBack's actions on a line ([LineLayout.actions]): open each link, each button, open or fold
 * it, then what its two swipes do (Copy, Delete), by name. A side that is none, or does nothing on
 * this line, offers nothing.
 */
private fun accessibilityActions(line: TtyLine, calls: TtyLineCalls, swipes: LineSwipes): List<CustomAccessibilityAction> {
    val entry = line.model.entry
    val offered = swipes.both.filter { calls.swipeDoes(entry, it) }
    val actions = LineLayout.actions(line.block, offered.map { it.spoken(entry) })
    // The swipes come last, in the order offered.
    val first = actions.size - offered.size
    return actions.mapIndexed { i, (target, label) ->
        CustomAccessibilityAction(label) {
            if (target != null) calls.tap(line, target) else calls.onSwipe(entry, offered[i - first])
            true
        }
    }
}

/** The [label] a swiped line uncovers, in the cells it left: the sign on the outer edge, where the line moved from. */
private fun DrawScope.swipeLabel(grid: TtyGrid, label: CellBuffer, s: Float, shift: Int, block: CellBlock, originX: Int) {
    val m = grid.metrics
    val canvas = drawContext.canvas.nativeCanvas
    val y = ((block.rows - 1) / 2 * m.cellH).toFloat()
    canvas.save()
    if (s > 0) {
        canvas.clipRect(0f, 0f, shift.toFloat(), size.height)
        grid.painter.draw(canvas, label, originX.toFloat(), y)
    } else {
        canvas.clipRect(size.width + shift, 0f, size.width, size.height)
        grid.painter.draw(canvas, label, size.width - originX - label.cols * m.cellW, y)
    }
    canvas.restore()
}

/** "⧉ Copy", "✕ Delete" and the others as cells, with the sign on either side: what a swiped line uncovers. Each made once. */
private class SwipeLabels {
    private val made = HashMap<String, CellBuffer>()

    /** The label for a swipe that does [does] on [entry], to the [right] (or left). A delete is in the error color. */
    fun of(does: LineSwipe, entry: LogEntry, right: Boolean): CellBuffer {
        val text = does.label(entry, right)
        return made.getOrPut(text) {
            CellBuffer(CellWidth.total(text), 1).apply {
                put(0, 0, text, CellStyle.of(if (does.destructive) Ink.ERROR else Ink.PROMPT))
            }
        }
    }
}

/** A block that only shows: a day, the unread divider, the empty log's clock. */
@Composable
private fun TtyText(block: CellBlock, grid: TtyGrid, originX: Int, modifier: Modifier = Modifier) {
    val clip = remember { android.graphics.Rect() }
    Spacer(
        Modifier
            .fillMaxWidth()
            .exactHeight(block.rows * grid.metrics.cellH)
            .then(modifier)
            .drawBehind { paint(grid, block.grid, originX.toFloat(), clip) },
    )
}

/** Paints the rows of [cells] that are inside the canvas's clip, from [x]. [clip] is reused, so nothing is allocated. */
private fun DrawScope.paint(grid: TtyGrid, cells: CellBuffer, x: Float, clip: android.graphics.Rect) {
    val canvas = drawContext.canvas.nativeCanvas
    if (!canvas.getClipBounds(clip)) return
    val h = grid.metrics.cellH
    grid.painter.draw(canvas, cells, x, 0f, clip.top / h, (clip.bottom + h - 1) / h)
}
