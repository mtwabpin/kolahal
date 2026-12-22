// LAST_UPDATED: [2026-12-22 Tue 23:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.DbGate
import java.io.Closeable
import java.io.File

/** A table on the list: how many rows and columns it has, or why it can't be read ([problem]). */
internal class TableSummary(val name: String, val rows: Long, val columns: Int, val problem: String? = null)

/**
 * A database on the list with its tables, or why it can't be read ([problem]).
 * - [id]: what [TableReader] finds it by. [title]: its file's name, or the name of the plugin it belongs to.
 * - [plugin]: it is a plugin's own.
 */
internal class DatabaseSummary(
    val id: String,
    val title: String,
    val plugin: Boolean,
    val tables: List<TableSummary>,
    val problem: String? = null,
)

/**
 * Reads the database [database] for Lab's Tables, in a connection of its own that can only read: it never makes or
 * upgrades one, and as they are in WAL mode a read holds up no write. It opens at the first read.
 * - A plugin's is open only while a read runs, and only as [DbGate] allows, as in the plugin's own runs: a backup, an
 *   import and Clear data wait until nobody has the file open.
 * - Every call blocks: not on the main thread. They go one after another, and [close] waits for the one running.
 * - After [close] a read throws. So does one of a table that a plugin has changed or deleted meanwhile.
 * - Android deletes a database it finds damaged, unless it is told not to: the error handler here does nothing.
 */
internal class TableReader(private val context: Context, private val database: String) : Closeable {
    private var db: SQLiteDatabase? = null
    private var closed = false

    @Synchronized
    private fun <T> read(block: (SQLiteDatabase) -> T): T {
        check(!closed) { "Closed" }
        val plugin = plugin(database) ?: return block(db ?: open().also { db = it })
        check(DbGate.enter(context, plugin, GATE_MS)) { "The database is in use\nTry again in a moment" }
        try {
            return open().use(block)
        } finally {
            DbGate.leave(plugin)
        }
    }

    private fun open(): SQLiteDatabase =
        SQLiteDatabase.openDatabase(file(context, database).path, null, SQLiteDatabase.OPEN_READONLY, DatabaseErrorHandler { })

    @Synchronized
    override fun close() {
        closed = true
        db?.close()
        db = null
    }

    /** What the pages call this database: its plugin's name, or its file's. */
    fun title(): String = plugin(database)?.let { ScriptRepository.get(context).byId(it)?.name } ?: database.substringAfter('/')

    /** Every table with its rows counted. One that can't be read says so, and the others are read. */
    fun tables(): List<TableSummary> = read { db ->
        val names = ArrayList<String>()
        val fullText = ArrayList<String>()
        db.rawQuery(TableSql.TABLES, null).use { c ->
            while (c.moveToNext()) {
                names += c.getString(0)
                if (c.getInt(1) == 1) fullText += c.getString(0)
            }
        }
        Tables.withoutShadows(names, fullText).map { name ->
            try {
                val rows = db.rawQuery("SELECT count(*) FROM ${TableSql.quoted(name)}", null).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
                TableSummary(name, rows, columns(db, name).size)
            } catch (e: Exception) {
                TableSummary(name, 0, 0, Tables.problem(e))
            }
        }
    }

    private fun columns(db: SQLiteDatabase, table: String): List<Tables.Column> =
        db.rawQuery("PRAGMA table_info(${TableSql.quoted(table)})", null).use { c ->
            val name = c.getColumnIndexOrThrow("name")
            val type = c.getColumnIndexOrThrow("type")
            val key = c.getColumnIndexOrThrow("pk")
            buildList { while (c.moveToNext()) add(Tables.Column(c.getString(name), c.getString(type).orEmpty(), c.getInt(key))) }
        }

    /** What reads [table], with its columns as they are now. */
    fun sql(table: String): TableSql = read { db ->
        val columns = columns(db, table)
        check(columns.isNotEmpty()) { "This table is no longer there" }
        // A WITHOUT ROWID table has none of these words.
        val rowid = TableSql.rowidWord(columns)?.takeIf { word ->
            try {
                db.rawQuery("SELECT $word FROM ${TableSql.quoted(table)} LIMIT 0", null).use { it.count }
                true
            } catch (_: SQLiteException) {
                false
            }
        }
        TableSql(table, columns, rowid)
    }

    /** The rows after the first [offset], at most [Tables.PAGE]. */
    fun page(sql: TableSql, sort: Tables.Sort, words: List<String>, offset: Int): List<Tables.Row> = read { db ->
        db.rawQuery(sql.page(sort, words.size, offset), bound(words)).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val cells = List(sql.columns.size) { i ->
                        Tables.oneLine(Tables.cell(Tables.Kind.of(c.getString(1 + i * 2)), c.getString(2 + i * 2)))
                    }
                    add(Tables.Row(c.getString(0), cells))
                }
            }
        }
    }

    /** How many rows [words] find, or with none how many there are. */
    fun count(sql: TableSql, words: List<String>): Long = read { db ->
        db.rawQuery(sql.count(words.size), bound(words)).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
    }

    /** Every value of [row], each up to [Tables.VALUE_MAX] characters, or null when the row is gone. */
    fun fields(sql: TableSql, row: Tables.Row): List<Tables.Field>? {
        val id = row.id ?: return sql.columns.mapIndexed { i, column -> Tables.Field(column.name, row.cells[i]) }
        return read { db ->
            val out = ArrayList<Tables.Field>()
            for ((i, column) in sql.columns.withIndex()) {
                val field = db.rawQuery(sql.field(i, id), null).use { c ->
                    if (!c.moveToFirst()) null else {
                        val cell = Tables.cell(Tables.Kind.of(c.getString(0)), c.getString(1))
                        if (c.isNull(2)) Tables.Field(column.name, cell) else Tables.Field(column.name, cell, c.getLong(2))
                    }
                }
                if (field == null) break
                out += field
            }
            out.takeIf { it.size == sql.columns.size }
        }
    }

    private fun bound(words: List<String>): Array<String> = Array(words.size) { TableSql.pattern(words[it]) }

    companion object {
        /** How long a read waits for a backup or an import that has a plugin's database. */
        private const val GATE_MS = 5_000L

        /** Kolahal's own database with almost everything in it. */
        private const val MAIN = "kolahal.db"

        /** WorkManager's database, which it keeps in the no-backup folder. */
        private const val WORK = "androidx.work.workdb"

        /** What SQLite and Android keep beside a database. */
        private val BESIDE = listOf("-journal", "-wal", "-shm", "-wipecheck", ".lck")

        /** The folder of the plugins' own databases: `<script id>.db` for each plugin that has one. It may not be there. */
        internal fun pluginsFolder(context: Context): File = File(context.getDatabasePath(MAIN).parentFile, Tables.PLUGINS)

        /** The id of the plugin that the database [id] belongs to, or null for one of Kolahal's own. */
        private fun plugin(id: String): Long? =
            if (id.startsWith("${Tables.PLUGINS}/")) Tables.pluginOf(id.substringAfter('/')) else null

        private fun file(context: Context, id: String): File = when {
            plugin(id) != null -> File(pluginsFolder(context), id.substringAfter('/'))
            id == WORK -> File(context.noBackupFilesDir, WORK)
            else -> context.getDatabasePath(id)
        }

        /** Every database: Kolahal's main one, its others by name, the plugins' by the plugin's name, and WorkManager's. Not on the main thread. */
        fun databases(context: Context): List<DatabaseSummary> {
            // The list has everything in the folder, the plugins' folder too.
            val own = context.databaseList().filter { name -> BESIDE.none(name::endsWith) && context.getDatabasePath(name).isFile && name != WORK }
            val work = listOf(WORK).filter { File(context.noBackupFilesDir, it).isFile }
            val plugins = pluginsFolder(context).list().orEmpty().filter { Tables.pluginOf(it) != null }.map { "${Tables.PLUGINS}/$it" }
            return own.sortedWith(compareBy({ it != MAIN }, { it })).map { summary(context, it, plugin = false) } +
                    plugins.map { summary(context, it, plugin = true) }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }) +
                    work.map { summary(context, it, plugin = false) }
        }

        private fun summary(context: Context, id: String, plugin: Boolean): DatabaseSummary = TableReader(context, id).use { reader ->
            val title = runCatching { reader.title() }.getOrDefault(id.substringAfter('/'))
            try {
                DatabaseSummary(id, title, plugin, reader.tables())
            } catch (e: Exception) {
                DatabaseSummary(id, title, plugin, emptyList(), Tables.problem(e))
            }
        }
    }
}
