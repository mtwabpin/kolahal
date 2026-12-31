// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiListPage
import com.mtwabpin.kolahal.ui.GuiSheet
import com.mtwabpin.kolahal.ui.NoMatchNote
import com.mtwabpin.kolahal.ui.SearchField
import com.mtwabpin.kolahal.ui.SheetAction
import com.mtwabpin.kolahal.ui.SheetActions
import com.mtwabpin.kolahal.ui.bottomBarRoom
import com.mtwabpin.kolahal.ui.copyText
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.rowGap
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

// Settings → Lab → Tables ([com.mtwabpin.kolahal.data.Lab.Feature.TABLES]): the list of tables, and a table's own
// page. [TableReader] reads them, and what is worked out without Android is in [Tables].

/** The page id (in [com.mtwabpin.kolahal.terminal.TerminalViewModel.settingsCategory]) of the list. A table's own is [Tables.pageId]. */
internal const val TABLES_PAGE = "lab-tables"

/** Each database and its tables ([databases], null while they are read). A tap on a table opens it. */
internal fun LazyListScope.tablesPage(databases: List<DatabaseSummary>?, onOpen: (Tables.Ref) -> Unit) {
    if (databases == null) return
    if (databases.isEmpty()) item(key = "tables:none") { EmptyPage(EmptyPicture.TABLES, "No databases", null) }
    for (database in databases) {
        item(key = "h:tables:${database.id}") {
            GroupHeader(database.title, first = database === databases.first())
            if (database.plugin) Text(
                "Plugin's database",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
        }
        val problem = database.problem
        if (problem != null || database.tables.isEmpty()) item(key = "tables:${database.id}") {
            SegmentedListItem(
                shapes = segShapes(0, 1),
                colors = segColors(),
            ) {
                if (problem != null) Text("Can't be read: $problem", color = rowWords().error) else Text("No tables")
            }
        }
        database.tables.forEachIndexed { i, table ->
            val ref = Tables.Ref(database.id, table.name)
            item(key = Tables.pageId(ref)) { TableListRow(table, i, database.tables.size) { onOpen(ref) } }
        }
    }
}

@Composable
private fun TableListRow(table: TableSummary, index: Int, count: Int, onOpen: () -> Unit) {
    if (table.problem != null) SegmentedListItem(
        modifier = Modifier.rowGap(),
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = { Text("Can't be read: ${table.problem}", color = rowWords().error) },
    ) { Text(table.name, fontFamily = Term.fontFamily) }
    else SegmentedListItem(
        onClick = onOpen,
        modifier = Modifier.rowGap(),
        shapes = segShapes(index, count),
        colors = segColors(),
        supportingContent = { Text("${Tables.count(table.rows, "row")}, ${Tables.count(table.columns.toLong(), "column")}") },
        trailingContent = {
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.onFirstLine(), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
    ) { Text(table.name, fontFamily = Term.fontFamily) }
}

/** What a table's page has read. Its values change on the main thread only. */
@Stable
internal class TableView(private val reader: TableReader, private val ref: Tables.Ref) {
    /** What the page calls the database. */
    var title by mutableStateOf(ref.database.substringAfter('/'))
        private set

    /** What reads the table, with its columns. Null until it is read. */
    var sql by mutableStateOf<TableSql?>(null)
        private set
    var sort by mutableStateOf<Tables.Sort?>(null)
        private set
    var rows by mutableStateOf<List<Tables.Row>>(emptyList())
        private set

    /** Each column's width in characters, from the first rows read: a search or a sort keeps them. */
    var widths by mutableStateOf<List<Int>>(emptyList())
        private set

    /** How many rows the table has, and how many the search finds (null without one). */
    var total by mutableStateOf<Long?>(null)
        private set
    var found by mutableStateOf<Long?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set

    private var words = emptyList<String>()
    private var ids = HashSet<String>()

    /** How many rows were read, with the ones left out as they were there already. */
    private var offset = 0
    private var more = false

    /** Counts the loads, so that a page read for the one before is dropped. */
    private var turn = 0

    private class First(val title: String, val sql: TableSql, val sort: Tables.Sort, val rows: List<Tables.Row>)

    private suspend fun <T> reading(block: () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun show(block: () -> Unit) = withContext(Dispatchers.Main.immediate) { block() }

    /** Reads the first rows that [query] finds, sorted by [by] (null: as the table is), then counts them. */
    suspend fun load(query: String, by: Tables.Sort?) {
        val words = Tables.words(query)
        var mine = 0
        show { mine = ++turn }
        fun first(known: TableSql?): First {
            val sql = known ?: reader.sql(ref.table)
            val sort = by?.takeIf { it.column == null || it.column in sql.columns.indices } ?: sql.defaultSort
            return First(reader.title(), sql, sort, reader.page(sql, sort, words, 0))
        }

        val known = sql
        var read = reading { first(known) }
        // The table may have other columns by now: a plugin changed it.
        if (read.isFailure && known != null) read = reading { first(null) }
        show {
            if (mine != turn) return@show
            read.onSuccess { first ->
                title = first.title
                if (sql !== first.sql) widths = Tables.widths(first.sql.columns, first.rows)
                sql = first.sql
                sort = first.sort
                this.words = words
                ids = HashSet()
                offset = 0
                rows = emptyList()
                add(first.rows)
                problem = null
            }.onFailure {
                sql = null
                rows = emptyList()
                more = false
                total = null
                problem = Tables.problem(it)
            }
            if (words.isEmpty() || read.isFailure) found = null
            loaded = true
        }
        val sql = read.getOrNull()?.sql ?: return
        val counts = reading { reader.count(sql, emptyList()) to if (words.isEmpty()) null else reader.count(sql, words) }
        show {
            if (mine == turn) counts.onSuccess { (all, some) ->
                total = all
                found = some
            }
        }
    }

    /** Reads the rows after the last one, if there are more. */
    suspend fun next() {
        val sql = sql ?: return
        val sort = sort ?: return
        if (!more) return
        val mine = turn
        val from = offset
        val read = reading { reader.page(sql, sort, words, from) }
        show {
            if (mine != turn) return@show
            read.onSuccess { add(it) }.onFailure {
                more = false
                problem = Tables.problem(it)
            }
        }
    }

    /** Adds a page. A row written meanwhile moves the others along, so one that is there already comes again: it is left out. */
    private fun add(page: List<Tables.Row>) {
        offset += page.size
        more = page.size == Tables.PAGE
        rows = rows + page.filter { row -> row.id == null || ids.add(row.id) }
    }

    /** Every value of [row], or null when it is gone. */
    suspend fun fields(row: Tables.Row): Result<List<Tables.Field>?> {
        val sql = sql ?: return Result.success(null)
        return reading { reader.fields(sql, row) }
    }

    /** Closes the database once the read running now is done, so not on the main thread. */
    fun close() {
        thread(name = "tables-close") { reader.close() }
    }
}

/**
 * The most a table's columns take side by side, in pixels: Compose can't lay out a width of 262,143 or more. The columns
 * past it are on a row's sheet only.
 */
private const val MAX_ACROSS = 200_000

/** The columns' places, in pixels: their [widths] and where each starts. */
@Immutable
private class Grid(val widths: List<Int>) {
    val starts: List<Int> = widths.runningFold(0) { at, width -> at + width }
    val width: Int get() = starts.last()

    /** The columns between [from] and [to]. */
    fun between(from: Int, to: Int): IntRange {
        val first = widths.indices.firstOrNull { starts[it + 1] > from } ?: 0
        val last = widths.indices.lastOrNull { starts[it] < to } ?: 0
        return first..maxOf(first, last)
    }

    /** The columns in a view [room] wide that is scrolled to [x], and in half as much at each side. */
    fun near(x: Int, room: Int): IntRange = between(x - room / 2, x + room + room / 2)
}

/**
 * One table. It is a page of its own on [GuiListPage], and its rows are the page's list:
 * - The columns' names are pinned over the list. They and every row scroll sideways on one state and are as wide, so
 *   they move as one ([sideways]). Not the list as a whole: its own scroll action for a screen reader would then go
 *   sideways, not down.
 * - A row draws only the columns on the screen and half a screen at each side. The columns' widths are fixed, so
 *   nothing is measured but the rows shown.
 */
@Composable
internal fun TablePage(ref: Tables.Ref, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = remember(ref) { TableView(TableReader(context.applicationContext, ref.database), ref) }
    DisposableEffect(view) { onDispose { view.close() } }
    var query by rememberSaveable { mutableStateOf("") }
    // As on the Commands page, Back empties the search first.
    BackHandler(enabled = query.isNotEmpty()) { query = "" }
    var sort by remember(view) { mutableStateOf<Tables.Sort?>(null) }
    var opened by remember(view) { mutableStateOf<List<Tables.Field>?>(null) }
    val list = rememberLazyListState()
    val across = rememberScrollState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(view, query, sort) {
        val again = view.loaded
        if (query.isNotEmpty()) delay(SEARCH_WAIT_MS)
        view.load(query, sort)
        if (again) list.scrollToItem(0)
    }
    // The next rows are read half a page before the last one shows.
    LaunchedEffect(view, list) {
        snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to view.rows.size }
            .collect { (last, size) -> if (size > 0 && last >= size - Tables.PAGE / 2) view.next() }
    }

    val density = LocalDensity.current
    val style = Term.code.copy(color = MaterialTheme.colorScheme.onSurface)
    val measurer = rememberTextMeasurer()
    val letter = remember(style, density, measurer) {
        measurer.measure("0".repeat(20), style, softWrap = false, maxLines = 1).size.width / 20f
    }
    val widths = view.widths
    val grid = remember(widths, letter, density) {
        val sides = with(density) { (CELL_SIDE * 2).roundToPx() }
        val all = widths.map { (it * letter).toInt() + 1 + sides }
        Grid(all.take(Tables.fitting(all, MAX_ACROSS)))
    }
    // Before the first layout, a guess at the page's width.
    val guess = with(density) { 600.dp.roundToPx() }
    // Follows the scroll, and changes only when a column comes or goes: the page isn't composed again for each pixel.
    var span by remember(grid) { mutableStateOf(grid.near(Snapshot.withoutReadObservation { across.value }, guess)) }
    var room by remember { mutableIntStateOf(0) }
    LaunchedEffect(grid) {
        snapshotFlow { across.value to across.viewportSize }.collect { (x, wide) ->
            span = grid.near(x, if (wide > 0) wide else guess)
            room = wide
        }
    }
    // A table narrower than the page fills it.
    val width = with(density) { maxOf(grid.width, room).toDp() }

    // Read here, not in the list's content below, as SettingsScreen does.
    val sql = view.sql
    val rows = view.rows
    val shown = span
    val problem = view.problem
    val loaded = view.loaded
    GuiListPage(
        title = { Text(ref.table, fontFamily = Term.fontFamily) },
        subtitle = { Text(Tables.subtitle(view.title, view.total, view.found)) },
        onBack = onBack,
        snackbar = snackbar,
        bottomBar = { TableSearch(query) { query = it } },
        top = 0.dp,
        verticalArrangement = Arrangement.Top,
        state = list,
        listModifier = Modifier.testTag("table-rows"),
        wide = true,
        pinned = {
            if (sql != null) Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PAGE_SIDE)
                    .sideways(across),
            ) {
                TableHeader(sql.columns, view.sort, grid, shown, width, style) { column -> sort = view.sort?.after(column) }
            }
        },
    ) {
        if (rows.isEmpty()) {
            if (loaded) item(key = "table:none") {
                when {
                    problem != null -> EmptyNote("Can't be read: $problem")
                    query.isNotBlank() -> NoMatchNote("No row matches “${query.trim()}”")
                    else -> EmptyPage(EmptyPicture.TABLES, "No rows", "This table is empty")
                }
            }
            return@GuiListPage
        }
        val columns = sql?.columns ?: return@GuiListPage
        if (grid.widths.size < columns.size) item(key = "table:columns", contentType = "note") {
            Text(
                "The first ${grid.widths.size} of ${Tables.count(columns.size.toLong(), "column")}\nTap a row for all of them",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(CELL_SIDE),
            )
        }
        items(rows.size, key = { rows[it].id ?: it }, contentType = { "row" }) { i ->
            val row = rows[i]
            Box(Modifier.sideways(across)) {
                TableLine(row, i % 2 == 1, columns, grid, shown, width, style) {
                    scope.launch {
                        val read = view.fields(row)
                        val fields = read.getOrNull()
                        withContext(Dispatchers.Main.immediate) { opened = fields }
                        if (fields == null) snackbar.showSnackbar(
                            read.exceptionOrNull()?.let { "Can't be read: ${Tables.problem(it)}" } ?: "This row is no longer in the table"
                        )
                    }
                }
            }
        }
        if (problem != null) item(key = "table:problem", contentType = "problem") {
            Text(
                "Can't read more rows: $problem",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(CELL_SIDE),
            )
        }
    }
    opened?.let { fields -> RowSheet(ref.table, fields) { opened = null } }
}

/** Scrolls sideways with the rest of the table ([across]). No stretch at the end: only the row under the finger would stretch. */
private fun Modifier.sideways(across: ScrollState): Modifier = horizontalScroll(across, overscrollEffect = null)

/** The search, at the bottom near the thumb, as on the Config page. */
@Composable
private fun TableSearch(query: String, onQuery: (String) -> Unit) {
    Surface(color = BottomAppBarDefaults.containerColor, modifier = Modifier.navigationBarScrim()) {
        Box(
            Modifier
                .fillMaxWidth()
                .bottomBarRoom(),
        ) {
            SearchField(
                query,
                onQuery,
                "Search rows",
                Modifier
                    .fillMaxWidth()
                    .testTag("table-search"),
                clear = "Clear search",
            )
        }
    }
}

/** The columns' names. A tap on one sorts by it, and again turns the order round. */
@Composable
private fun TableHeader(
    columns: List<Tables.Column>,
    sort: Tables.Sort?,
    grid: Grid,
    shown: IntRange,
    width: Dp,
    style: TextStyle,
    onSort: (Int) -> Unit,
) {
    val bold = remember(style) { style.copy(fontWeight = FontWeight.Bold) }
    val arrow = with(LocalDensity.current) { style.fontSize.toDp() }
    GridRow(
        grid,
        shown,
        Modifier
            .width(width)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.small),
    ) { i, place ->
        val sorted = sort?.takeIf { it.column == i }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = place
                .heightIn(min = ROW_HEIGHT)
                .clickable(onClickLabel = if (sorted == null) "Sort by this column" else "Reverse the order", role = Role.Button) { onSort(i) }
                .semantics {
                    stateDescription = when (sorted?.descending) {
                        true -> "Sorted descending"
                        false -> "Sorted ascending"
                        null -> "Not sorted"
                    }
                }
                .padding(horizontal = CELL_SIDE),
        ) {
            Text(
                columns.getOrNull(i)?.name.orEmpty(),
                style = bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (sorted != null) Icon(
                painterResource(if (sorted.descending) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up),
                null,
                Modifier.size(arrow),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** A row: one line in each column. A screen reader hears the names with the values, also of the columns off the screen. */
@Composable
private fun TableLine(
    row: Tables.Row,
    tinted: Boolean,
    columns: List<Tables.Column>,
    grid: Grid,
    shown: IntRange,
    width: Dp,
    style: TextStyle,
    onOpen: () -> Unit,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    GridRow(
        grid,
        shown,
        Modifier
            .width(width)
            .heightIn(min = ROW_HEIGHT)
            .background(if (tinted) MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent)
            .clickable(onClickLabel = "Show the whole row", role = Role.Button, onClick = onOpen)
            .clearAndSetSemantics { contentDescription = Tables.says(columns, row) },
    ) { i, place ->
        row.cells.getOrNull(i)?.let { cell ->
            Text(
                cell.text,
                style = style,
                color = if (cell.quiet) quiet else Color.Unspecified,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = place.padding(horizontal = CELL_SIDE),
            )
        }
    }
}

/** The cells of the columns [shown], at their places in the [grid]. [cell] gets the column and its width. */
@Composable
private fun GridRow(grid: Grid, shown: IntRange, modifier: Modifier, cell: @Composable (Int, Modifier) -> Unit) {
    val density = LocalDensity.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(with(density) { (grid.starts.getOrNull(shown.first) ?: 0).toDp() }))
        for (i in shown) {
            val wide = grid.widths.getOrNull(i) ?: continue
            key(i) { cell(i, Modifier.width(with(density) { wide.toDp() })) }
        }
    }
}

/** A row's every value, whole, under its column's name, and Copy. */
@Composable
private fun RowSheet(table: String, fields: List<Tables.Field>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val style = Term.code.copy(color = MaterialTheme.colorScheme.onSurface)
    val pieces = remember(fields) { fields.map { Tables.pieces(it.cell.text) } }
    GuiSheet(
        onDismiss,
        foot = { sheet ->
            SheetActions(
                listOf(
                    SheetAction("Copy", R.drawable.ic_content_copy, says = "Copy the row", filled = true) {
                        copyText(context, table, Tables.copy(fields))
                        sheet.close()
                    }
                )
            )
        },
    ) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        LazyColumn(Modifier.testTag("table-row-sheet")) {
            fields.forEachIndexed { f, field ->
                item {
                    Text(
                        field.name,
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = Term.fontFamily,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = if (f == 0) 0.dp else 16.dp),
                    )
                }
                items(pieces[f].size) { i ->
                    Text(pieces[f][i], style = style, color = if (field.cell.quiet) quiet else Color.Unspecified)
                }
                val time = Tables.time(field.name, field.cell)
                val note = when {
                    time != null -> DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(Date(time))
                    field.cut -> "The first ${Tables.count(Tables.VALUE_MAX.toLong(), "character")} of ${Tables.count(field.length, "character")}"
                    else -> null
                }
                if (note != null) item { Text(note, style = MaterialTheme.typography.bodyMedium, color = quiet) }
            }
        }
    }
}

/** The page's own side margins ([GuiListPage]), for the header over the list. */
private val PAGE_SIDE = 16.dp

/** The room at each side of a cell's text. */
private val CELL_SIDE = 8.dp

/** The least height of a row and of the header: a tap's size. */
private val ROW_HEIGHT = 48.dp

/** How long typing rests before the search reads. */
private const val SEARCH_WAIT_MS = 200L
