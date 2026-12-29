// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.compose.runtime.Immutable
import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.takeWhole
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * Lab's Tables ([com.mtwabpin.kolahal.data.Lab.Feature.TABLES]): the parts that need no Android, so that unit
 * tests reach them. The SQL is made in [TableSql], what is never read is in [TableSecrets], [TableReader] reads,
 * and [TablePage] shows.
 */
internal object Tables {
    /** How many rows are read at a time. */
    const val PAGE = 100

    /** The most characters of a value that the table reads. */
    const val CELL_MAX = 200

    /** The most characters of a value that a row's sheet reads. */
    const val VALUE_MAX = 100_000

    /** The most characters Copy puts on the clipboard: Android refuses more than about 1 MB. */
    const val COPY_MAX = 200_000

    /** A table of a database: [database] is what [TableReader] finds it by, a file's name or `plugins/12.db`. */
    data class Ref(val database: String, val table: String)

    /** A column: its [name], its declared [type], and its place in the primary key from 1, or 0. */
    @Immutable
    data class Column(val name: String, val type: String, val key: Int = 0)

    /** What a value is, as SQLite's `typeof` names it, or [HIDDEN] for one that isn't read ([TableSecrets]). */
    enum class Kind {
        NULL, INTEGER, REAL, TEXT, BLOB, HIDDEN;

        companion object {
            fun of(name: String?): Kind = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: NULL
        }
    }

    /** A value as it is shown. */
    @Immutable
    data class Cell(val kind: Kind, val text: String) {
        /** Whether [text] stands for the value and isn't the value itself: it shows in the quieter color. */
        val quiet: Boolean get() = kind == Kind.NULL || kind == Kind.BLOB || kind == Kind.HIDDEN
    }

    /** A row of the table. [id] finds it again ([TableSql.field]); null when nothing short does. */
    @Immutable
    class Row(val id: String?, val cells: List<Cell>)

    /** A value in a row's sheet, under its column's [name]. [length]: how many characters all of it has. */
    @Immutable
    class Field(val name: String, val cell: Cell, val length: Long = cell.text.length.toLong()) {
        /** Whether there is more of it than was read. */
        val cut: Boolean get() = cell.kind == Kind.TEXT && length > cell.text.codePointCount(0, cell.text.length)
    }

    /** How the rows are sorted: by a column, or with null by the row's own number or key. */
    data class Sort(val column: Int?, val descending: Boolean) {
        /** The sort after a tap on the name of the column [tapped]: by it, or the other way round when it is by it already. */
        fun after(tapped: Int): Sort = if (column == tapped) copy(descending = !descending) else Sort(tapped, false)
    }

    /** What was read of a value of [kind], as it is shown: [raw] is a blob's size, or the value as text. */
    fun cell(kind: Kind, raw: String?): Cell = Cell(
        kind,
        when (kind) {
            Kind.NULL -> "NULL"
            Kind.HIDDEN -> "Hidden"
            Kind.BLOB -> raw?.toLongOrNull()?.let { count(it, "byte") } ?: "Blob"
            else -> raw.orEmpty()
        },
    )

    /** [cell] for the table: line breaks and tabs as spaces, as a cell is one line. */
    fun oneLine(cell: Cell): Cell {
        val text = cell.text
        if (text.none { it < ' ' }) return cell
        return cell.copy(text = CharArray(text.length) { if (text[it] < ' ') ' ' else text[it] }.concatToString())
    }

    /** "1 row", "1,204 rows". */
    fun count(n: Long, noun: String): String = number(n) + " " + if (n == 1L) noun else "${noun}s"

    private fun number(n: Long) = String.format(Locale.ROOT, "%,d", n)

    /** What a table's page says under its name. [found]: how many rows a search finds, null without one. */
    fun subtitle(database: String, total: Long?, found: Long?): String = when {
        total == null -> database
        found == null -> "$database, ${count(total, "row")}"
        else -> "$database, ${number(found)} of ${count(total, "row")}"
    }

    /** The words of a search, no more than SQLite takes. */
    fun words(query: String): List<String> = SearchWords.of(query.takeWhole(200)).take(8)

    private const val NARROWEST = 6
    private const val WIDEST = 32

    /** Room in a header for the arrow of the sort, in characters. */
    private const val ARROW = 3

    /** Each column's width in characters: its name or its longest value in [rows], between 6 and 32. */
    fun widths(columns: List<Column>, rows: List<Row>): List<Int> = columns.mapIndexed { i, column ->
        maxOf(column.name.length + ARROW, rows.maxOfOrNull { it.cells[i].text.length } ?: 0).coerceIn(NARROWEST, WIDEST)
    }

    /** How many of the columns, [widths] wide, fit beside each other in [room], from the first one on. */
    fun fitting(widths: List<Int>, room: Int): Int {
        var at = 0
        return widths.indexOfFirst { width -> at += width; at > room }.let { if (it < 0) widths.size else it }
    }

    /** A row as a screen reader reads it: its columns' names and values. */
    fun says(columns: List<Column>, row: Row): String =
        columns.zip(row.cells).joinToString(", ") { (column, cell) -> "${column.name}: ${cell.text}" }

    /** The row as Copy gives it: a `name: value` line for each column, at most about [max] characters. */
    fun copy(fields: List<Field>, max: Int = COPY_MAX): String {
        val out = StringBuilder()
        for (field in fields) {
            if (out.length > max) break
            if (out.isNotEmpty()) out.append('\n')
            out.append(field.name).append(": ").append(field.cell.text)
            if (field.cut) out.append('…')
        }
        return if (out.length <= max) out.toString() else out.substring(0, whole(out, max)) + "…"
    }

    /**
     * [text] in pieces of at most about [max] characters, split at a line's end where there is one. A sheet draws
     * only the pieces on the screen: one text of 100,000 characters is slow, and can be taller than Compose allows.
     */
    fun pieces(text: String, max: Int = 2_000): List<String> {
        if (text.length <= max) return listOf(text)
        val out = ArrayList<String>()
        var at = 0
        while (text.length - at > max) {
            val line = text.lastIndexOf('\n', at + max)
            if (line > at) {
                out += text.substring(at, line)
                at = line + 1
            } else {
                val end = whole(text, at + max)
                out += text.substring(at, end)
                at = end
            }
        }
        if (at < text.length) out += text.substring(at)
        return out
    }

    /** [end], or one less where it would split a character of two units. */
    private fun whole(text: CharSequence, end: Int): Int =
        if (end in 1 until text.length && text[end - 1].isHighSurrogate()) end - 1 else end

    private val TIME_NAMES = setOf(
        "ts", "at", "time", "date", "timestamp", "created", "updated", "modified", "changed", "started", "finished",
        "due", "published", "fetched", "expires",
    )
    private val TIME_ENDS = listOf("_at", "_ts", "_time", "_date", "_timestamp")

    /** Whether a column called [name] holds times, by its name. */
    fun namesTime(name: String): Boolean {
        val low = name.lowercase(Locale.ROOT)
        return low in TIME_NAMES || low.startsWith("last_") || TIME_ENDS.any(low::endsWith) ||
                name.endsWith("At") || name.endsWith("Time")
    }

    /** The starts of 2000 and of 2101, in seconds. */
    private const val FROM_S = 946_684_800L
    private const val TO_S = 4_133_980_800L

    /** The time that [cell] in the column [name] is, in milliseconds: a whole number of milliseconds or seconds from 2000 to 2100. */
    fun time(name: String, cell: Cell): Long? {
        if (cell.kind != Kind.INTEGER || !namesTime(name)) return null
        val n = cell.text.toLongOrNull() ?: return null
        return when (n) {
            in FROM_S until TO_S -> n * 1000
            in FROM_S * 1000 until TO_S * 1000 -> n
            else -> null
        }
    }

    /** What an error says on a row or a page: its first line, without the SQL. */
    fun problem(e: Throwable): String =
        e.message?.substringBefore(", while compiling")?.lineSequence()?.firstOrNull()?.trim()?.takeWhole(200)?.ifEmpty { null }
            ?: e.javaClass.simpleName

    /** What the full-text tables of SQLite (fts3 to fts5) add to their name for the tables they keep their index in. */
    private val SHADOWS = listOf("_content", "_segments", "_segdir", "_docsize", "_stat", "_data", "_idx", "_config")

    /** The [names] without the tables that a full-text table (one of [fullText]) keeps its index in. */
    fun withoutShadows(names: List<String>, fullText: List<String>): List<String> {
        val shadows = fullText.flatMapTo(HashSet()) { name -> SHADOWS.map { name + it } }
        return names.filter { it !in shadows }
    }

    /** The folder with the plugins' own databases, in the databases folder. */
    const val PLUGINS = "plugins"
    private val PLUGIN_FILE = Regex("(\\d{1,18})\\.db")

    /** The id of the plugin whose database the file [name] is, or null for another file (`12.db-wal`). */
    fun pluginOf(name: String): Long? = PLUGIN_FILE.matchEntire(name)?.groupValues?.get(1)?.toLongOrNull()

    /** The start of a table's page id, before its database and its table ([pageId]). */
    private const val TABLE_PAGE = "lab-table:"

    /**
     * The page id of [ref]'s page (in [com.mtwabpin.kolahal.terminal.TerminalViewModel.settingsCategory]). Both
     * names are encoded, so a path and any character in a table's name come back as they were ([ref]).
     */
    fun pageId(ref: Ref): String = TABLE_PAGE + URLEncoder.encode(ref.database, "UTF-8") + ":" + URLEncoder.encode(ref.table, "UTF-8")

    /** The table whose page [id] is, or null for another page. */
    fun ref(id: String?): Ref? {
        val parts = id?.takeIf { it.startsWith(TABLE_PAGE) }?.removePrefix(TABLE_PAGE)?.split(':') ?: return null
        if (parts.size != 2) return null
        return runCatching { Ref(URLDecoder.decode(parts[0], "UTF-8"), URLDecoder.decode(parts[1], "UTF-8")) }.getOrNull()
    }
}

/**
 * The one rule for what Lab's Tables never reads: keys, tokens and passwords. It is SQL, and [TableSql] puts it
 * around every use of a column, so that such a value never leaves the database: not for the table, a row's sheet,
 * Copy, the search or the sort. It shows as "Hidden".
 * - Any table, a plugin's too: a column named as a secret (`password`, `token`, …).
 * - `kv`: every value in the secrets of a plugin or the Assistant ([Stores.SECRET_PREFIX]), and in any scope the
 *   value of a key named as a secret, as a plugin may keep a token in its store or an option.
 * - An address (a feed's, an item's link, a `kv` key or value) with a password or a key in it:
 *   `https://me:secret@example.com/feed`, `https://example.com/feed?token=…`.
 */
internal object TableSecrets {
    private val NAMES = listOf(
        "password", "passwd", "passphrase", "secret", "token", "api_key", "apikey", "private_key", "cookie", "credential", "authorization",
    )

    /** What comes before a key in an address. */
    private val IN_ADDRESS = listOf("token=", "secret=", "password=", "api_key=", "apikey=", "auth=", "?key=", "&key=")
    private val ADDRESSES = setOf("url", "uri", "link", "href", "address", "image", "icon")

    /**
     * When a value of [column] in [table], which has the columns [all], is hidden: a condition in SQL, "1" for
     * always, or null for never.
     */
    fun hides(table: String, column: String, all: List<String>): String? {
        val low = column.lowercase(Locale.ROOT)
        val plain = low.replace("_", "").replace("-", "").replace(" ", "")
        if (NAMES.any { it.replace("_", "") in plain }) return "1"
        val c = TableSql.quoted(table, column)
        if (!table.equals("kv", ignoreCase = true)) return if (low in ADDRESSES) address(c) else null
        val scope = all.firstOrNull { it.equals("scope", ignoreCase = true) }
        val key = all.firstOrNull { it.equals("k", ignoreCase = true) }
        if (column == scope) return null
        if (column == key) return address(c)
        // `v`, and any column that kv gets later.
        return listOfNotNull(
            scope?.let {
                val prefix = Stores.SECRET_PREFIX
                "substr(CAST(${TableSql.quoted(table, it)} AS TEXT), 1, ${prefix.length}) = ${TableSql.literal(prefix)}"
            },
            key?.let { k -> NAMES.joinToString(" OR ") { "${TableSql.quoted(table, k)} LIKE ${TableSql.literal("%$it%")}" } },
            "$c LIKE 'http%' AND (${address(c)})",
        ).joinToString(" OR ") { "($it)" }
    }

    /** Whether the address in [c] has a name or a password before its site, or a key after it. */
    private fun address(c: String): String {
        val rest = "substr($c, instr($c, '://') + 3)"
        val login = "instr($c, '://') > 0 AND instr($rest, '@') > 0 AND (instr($rest, '/') = 0 OR instr($rest, '@') < instr($rest, '/'))"
        return "($login) OR " + IN_ADDRESS.joinToString(" OR ") { "$c LIKE ${TableSql.literal("%$it%")}" }
    }
}

/**
 * The SQL that Lab's Tables runs on one [table]: only SELECT. Names are quoted, the words of a search are bound
 * (`?1`, …), and every use of a column goes through [TableSecrets].
 * - A column is always written with its table: SQLite reads a quoted name alone as a text when there is no such
 *   column (a plugin has just dropped it), and gives an error for one with its table.
 * - [rowid]: the word for the row's own number, or null for a WITHOUT ROWID table.
 */
@Immutable
internal class TableSql(val table: String, val columns: List<Tables.Column>, private val rowid: String?) {
    private val names: List<String> = columns.map { quoted(table, it.name) }
    private val hidden: List<String?> = columns.map { c -> TableSecrets.hides(table, c.name, columns.map { it.name }) }

    /** `WHEN … THEN NULL` for a hidden value, the first branch of each CASE. */
    private val hides: List<String> = hidden.map { h -> if (h == null) "" else "WHEN $h THEN NULL " }

    /** The columns of the primary key, in its order. */
    private val keys = columns.indices.filter { columns[it].key > 0 }.sortedBy { columns[it].key }

    /** The newest rows first, or a WITHOUT ROWID table by its key. An `INTEGER PRIMARY KEY` is the row's number, so its name has the arrow. */
    val defaultSort: Tables.Sort = Tables.Sort(
        keys.singleOrNull()?.takeIf { rowid == null || columns[it].type.equals("INTEGER", ignoreCase = true) },
        descending = rowid != null,
    )

    /** [Tables.PAGE] rows after the first [offset]: the row's id, then each column's kind and its value. */
    fun page(sort: Tables.Sort, words: Int, offset: Int): String =
        "SELECT ${id()}, " + columns.indices.joinToString(", ") { "${kind(it)}, ${value(it, Tables.CELL_MAX)}" } +
                " FROM ${quoted(table)}${where(words)}${order(sort)} LIMIT ${Tables.PAGE} OFFSET $offset"

    /** How many rows there are, or how many a search for that many [words] finds. */
    fun count(words: Int): String = "SELECT count(*) FROM ${quoted(table)}${where(words)}"

    /**
     * One value of the row [id]: its kind, as much of it as a sheet shows, and a text's length. One at a time, as
     * a row of long ones is too big for Android's cursor.
     */
    fun field(column: Int, id: String): String {
        val c = names[column]
        return "SELECT ${kind(column)}, ${value(column, Tables.VALUE_MAX)}, " +
                "CASE ${hides[column]}WHEN typeof($c) = 'text' THEN length($c) END FROM ${quoted(table)} WHERE $id LIMIT 1"
    }

    private fun kind(i: Int): String {
        val type = "typeof(${names[i]})"
        return hidden[i]?.let { "CASE WHEN $it THEN 'hidden' ELSE $type END" } ?: type
    }

    /** At most [max] characters of a text, the size of a blob, a number as text. */
    private fun value(i: Int, max: Int): String {
        val c = names[i]
        return "CASE ${hides[i]}WHEN typeof($c) = 'blob' THEN length($c) " +
                "WHEN typeof($c) = 'text' THEN substr($c, 1, $max) ELSE CAST($c AS TEXT) END"
    }

    /** A condition that finds the row again, made by SQLite itself: `rowid = 12`, or the key's columns with their values. */
    private fun id(): String {
        if (rowid != null) return "'$rowid = ' || $rowid"
        if (keys.isEmpty()) return "NULL"
        val made = keys.joinToString(" || ' AND ' || ") { "${literal(names[it] + " = ")} || quote(${names[it]})" }
        return "CASE ${keys.joinToString("") { hides[it] }}WHEN length($made) > $ID_MAX THEN NULL ELSE $made END"
    }

    /** Every word is in some column. A blob isn't searched: its bytes aren't shown. */
    private fun where(words: Int): String = if (words == 0) "" else " WHERE " + (1..words).joinToString(" AND ") { n ->
        columns.indices.joinToString(" OR ", "(", ")") { i ->
            val c = names[i]
            "CASE ${hides[i]}WHEN typeof($c) = 'blob' THEN NULL ELSE $c END LIKE ?$n ESCAPE '\\'"
        }
    }

    /** By the column, then by the row's number or key, so that the pages of equal values don't mix. */
    private fun order(sort: Tables.Sort): String {
        val terms = ArrayList<String>()
        sort.column?.let { terms += shown(it) + way(sort.descending) }
        val then = if (sort.column == null) sort.descending else defaultSort.descending
        if (rowid != null) terms += rowid + way(then)
        else keys.filter { it != sort.column }.forEach { terms += shown(it) + way(then) }
        return if (terms.isEmpty()) "" else " ORDER BY " + terms.joinToString(", ")
    }

    private fun shown(i: Int): String = if (hidden[i] == null) names[i] else "CASE ${hides[i]}ELSE ${names[i]} END"

    private fun way(descending: Boolean) = if (descending) " DESC" else " ASC"

    companion object {
        /** The longest [id]. The sheet of a row with a longer key shows what the table read of it. */
        private const val ID_MAX = 2_000

        /** Every table but SQLite's and Android's own, and whether it is a full-text one. Views are no tables. */
        const val TABLES = "SELECT name, sql LIKE 'CREATE VIRTUAL TABLE%USING%fts%' FROM sqlite_master WHERE type = 'table' " +
                "AND name NOT LIKE 'sqlite\\_%' ESCAPE '\\' AND name NOT IN ('android_metadata', 'room_master_table') " +
                "ORDER BY name COLLATE NOCASE"

        /** [name] as SQL has a table's or a column's name: `a"b` is `"a""b"`. */
        fun quoted(name: String): String = "\"" + name.replace("\"", "\"\"") + "\""

        /** [column] with its [table]. */
        fun quoted(table: String, column: String): String = quoted(table) + "." + quoted(column)

        /** [text] as SQL has a text. */
        fun literal(text: String): String = "'" + text.replace("'", "''") + "'"

        /** What LIKE gets for a [word] of a search: found anywhere in a value, its own `%` and `_` as they are. */
        fun pattern(word: String): String =
            "%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

        /** A word that stands for a row's own number, as no column of [columns] has that name. */
        fun rowidWord(columns: List<Tables.Column>): String? =
            listOf("rowid", "_rowid_", "oid").firstOrNull { word -> columns.none { it.name.equals(word, ignoreCase = true) } }
    }
}
