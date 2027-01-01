// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.database.Cursor
import android.database.CursorWindow
import android.database.sqlite.SQLiteBlobTooBigException
import android.database.sqlite.SQLiteCantOpenDatabaseException
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDatatypeMismatchException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteOutOfMemoryException
import android.database.sqlite.SQLiteProgram
import android.database.sqlite.SQLiteReadOnlyDatabaseException
import android.database.sqlite.SQLiteStatement
import android.os.CancellationSignal
import android.os.OperationCanceledException
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** A plugin's data database for one run: its [file], there or not, and whether the run is a setup, which [writes] it. */
internal class RunData(val file: File, val writes: Boolean)

/**
 * One run's use of its plugin's database ([PluginDb]): `db.query`, `db.exec`, `db.batch` and `db.transaction`.
 * - Every statement passes [SqlCheck] first, and SQLite gets what that gives back, never the plugin's own text.
 * - All of it happens on a thread of the run's own. Android ties a transaction to a thread, and the end of a run, which
 *   rolls one back, may come from any.
 * - The file is made at the first statement that writes. Until then a plugin reads an empty database in memory.
 * - The connection is closed when no call follows for a moment, and at once when home waits for the file ([DbGate]). So
 *   each run has one of its own, and a run that waits for a web site keeps nobody from a backup.
 * - A plugin with data files or a setup has a second database, attached as `data` ([RunData], [PluginDataFiles]). Android has more
 *   than one connection to a database in WAL mode, and attaches to one of them, so the plugin's own is in SQLite's older mode
 *   then: there, a commit waits for whoever reads, such as a page's query, and two never write at once. The connection of a
 *   plugin that has no database of its own yet is to an empty one in memory. So is that of a setup for each statement that
 *   only changes `data`: it holds up no other run, nor home, and none of them holds it up.
 * - A statement still going when the run's time is up is stopped, so the process needn't be killed for it.
 *
 * [id]: the plugin, or [PluginDb.PROMPT]. [exists]: whether the plugin is still there. [remaining]: the time left in the
 * run, which throws when there is none. [data]: its data database, or null for a plugin that has none.
 *
 * [readOnly]: not a run's, but for what the page of a web card asks ([com.mtwabpin.kolahal.web.WebQueries]): only [query],
 * only to read, and fewer MB of rows.
 */
internal class RunDb(
    private val context: Context,
    private val id: Long,
    private val exists: () -> Boolean,
    private val remaining: () -> Long,
    private val data: RunData? = null,
    private val readOnly: Boolean = false,
) {
    /** The most a query gives, in MB. */
    private val maxMb = if (readOnly) MAX_MB_PAGE else MAX_MB
    private val access = when {
        data == null -> SqlCheck.Data.NONE
        data.writes -> SqlCheck.Data.WRITE
        else -> SqlCheck.Data.READ
    }
    private val file: File get() = PluginDb.file(context, id)

    @Volatile
    private var closed = false

    @Volatile
    private var signal: CancellationSignal? = null
    private var thread: ScheduledExecutorService? = null

    // These belong to the thread.
    private var db: SQLiteDatabase? = null
    private var window: CursorWindow? = null
    private var idle: Future<*>? = null

    /** Whether the open connection has the database's largest size ([beginWrite]). */
    private var limited = false

    /** Whether the open connection is to the empty database in memory, with `data` beside it. It needs no place at the [DbGate]. */
    private var inMemory = false

    /** Whether the statement at hand changes `data`: a full database is that one then. */
    private var changesData = false

    /** What the plugin set with `PRAGMA foreign_keys`, for each connection of the run. */
    private var foreignKeys = false

    /**
     * How often the open connection changed the tables themselves. Android's other connections to the file, and the
     * statements it keeps, still have the columns from before: [fresh] helps within a transaction, and after it the
     * database is opened anew ([rest]).
     */
    private var changed = 0

    /** Whether a `db.transaction` is open. */
    @Volatile
    var inTransaction = false
        private set

    /** Whether a statement goes on, also one that its call doesn't wait for any more: some can't be stopped. */
    val busy: Boolean get() = signal != null

    /** Stops the statement that goes on, if there is one and SQLite can. */
    fun stop() {
        signal?.cancel()
    }

    /** Why the open transaction can't go on, once a failure in it has undone it. */
    private var undone: String? = null

    // ---- the calls -------------------------------------------------------------------------

    /**
     * `db.query`: the rows of a statement that gives some, each by column name. [params] are its values; with [pad], ones
     * missing at the end are NULL ([values]).
     */
    fun query(sql: String, params: List<Any?>, pad: Boolean): List<Map<String, Any?>> {
        val statement = SqlCheck.statement(sql, inTransaction, access)
        if (readOnly && statement.kind != SqlCheck.Kind.READ) throw IllegalArgumentException("kolahal.query only reads\nChange the database in a run, with db.exec")
        if (statement.kind != SqlCheck.Kind.READ && !statement.returning) throw IllegalArgumentException("db.query takes a statement that gives rows\nUse db.exec for this one")
        val values = values(params, statement.params, pad)
        return call {
            if (statement.kind == SqlCheck.Kind.READ) {
                val db = open(create = false)
                if (db != null) rows(db, statement, values)
                else connect(there = false).use { rows(it, statement, values) }
            } else change(statement) { rows(it, statement, values) }
        }
    }

    /** What `db.exec` did: how many rows it changed, and the rowid of the last one it added, or null. */
    class Done(val changes: Long, val id: Long?)

    /** `db.exec`: runs a statement that changes something. */
    fun exec(sql: String, params: List<Any?>, pad: Boolean): Done {
        val statement = SqlCheck.statement(sql, inTransaction, access)
        if (statement.kind == SqlCheck.Kind.READ || statement.returning) throw IllegalArgumentException("db.exec gives no rows\nUse db.query for this statement")
        val values = values(params, statement.params, pad)
        return call {
            when (statement.kind) {
                SqlCheck.Kind.FOREIGN_KEYS -> {
                    if (inTransaction) throw IllegalStateException("PRAGMA foreign_keys does nothing in a transaction\nSet it before db.transaction")
                    foreignKeys = statement.on
                    db?.setForeignKeyConstraintsEnabled(foreignKeys)
                    Done(0, null)
                }
                SqlCheck.Kind.OTHER -> change(statement) {
                    // CREATE TABLE IF NOT EXISTS, which many plugins begin with, mostly changes nothing.
                    val before = schema(it)
                    rows(it, statement, values)
                    if (schema(it) != before) changed++
                    Done(0, null)
                }
                else -> change(statement) { db ->
                    rows(db, statement, values)
                    // On the same connection and before the commit, so these are of this statement.
                    cursor(db, "SELECT changes(), last_insert_rowid()", emptyList()).use { c ->
                        c.moveToFirst()
                        val changes = c.getLong(0)
                        Done(changes, c.getLong(1).takeIf { statement.inserts && changes > 0 })
                    }
                }
            }
        }
    }

    /**
     * `db.batch`: runs one statement for each of [rows], all of them or none. Returns how many rows changed. Inside a
     * `db.transaction`, a batch that fails undoes that transaction.
     */
    fun batch(sql: String, rows: List<List<Any?>>, pad: Boolean): Long {
        val statement = SqlCheck.statement(sql, inTransaction, access)
        if (statement.kind != SqlCheck.Kind.CHANGE || statement.returning) {
            throw IllegalArgumentException("db.batch takes INSERT, REPLACE, UPDATE or DELETE\nWithout RETURNING")
        }
        // All of them before the first runs.
        val all = rows.mapIndexed { i, row ->
            try {
                values(row, statement.params, pad)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("db.batch: row ${i + 1}: ${e.message}")
            }
        }
        if (all.isEmpty()) return 0
        return call {
            change(statement, whole = true) { db ->
                db.compileStatement("SELECT changes()").use { changes ->
                    all.sumOf { row ->
                        // Android's own way to run a change can't be stopped, and one row may take forever.
                        cursor(db, statement.sql, row).use { it.count }
                        changes.simpleQueryForLong()
                    }
                }
            }
        }
    }

    /**
     * `db.load`: runs one INSERT for each item that [items] gives, with the item's values. Returns how many there were.
     * - In transactions of [LOAD_ROWS] rows, as a file may have more than one can hold in memory. So it isn't undone when it
     *   fails: a setup builds `data` anew each time, and a failed one leaves the old in place.
     * - An INSERT of plain values runs in Android's quicker way, which can't be stopped but takes no time. One that reads
     *   other rows can.
     */
    fun load(sql: String, fields: Int, items: ((List<Any?>) -> Unit) -> Long): Long {
        if (inTransaction) throw IllegalStateException("db.load can't be used inside db.transaction\nIt has transactions of its own")
        val statement = SqlCheck.statement(sql, false, access)
        if (statement.kind != SqlCheck.Kind.CHANGE || !statement.inserts || statement.returning) {
            throw IllegalArgumentException("db.load takes one INSERT or REPLACE\nWithout RETURNING")
        }
        if (statement.params != fields) throw IllegalArgumentException(
            "The SQL has ${statement.params} ${if (statement.params == 1) "?" else "? marks"}, and db.load got $fields ${if (fields == 1) "field" else "fields"}"
        )
        return call {
            var insert: SQLiteStatement? = null
            var db: SQLiteDatabase? = null
            var rows = 0
            fun end(open: SQLiteDatabase) {
                insert?.close()
                insert = null
                open.setTransactionSuccessful()
                open.endTransaction()
                db = null
                rows = 0
            }
            try {
                val count = items { item ->
                    signal?.throwIfCanceled()
                    val open = db ?: begun(statement).also { db = it }
                    val values = item.map { value(it) }
                    if (statement.selects) cursor(open, statement.sql, values).use { it.count }
                    else (insert ?: open.compileStatement(statement.sql).also { insert = it }).let {
                        it.clearBindings()
                        bind(it, values)
                        it.executeUpdateDelete()
                    }
                    if (++rows == LOAD_ROWS) end(open)
                }
                db?.let(::end)
                count
            } catch (e: Throwable) {
                runCatching { insert?.close() }
                // The rows of the last part go. Whatever state SQLite is in, the next call has a connection of its own.
                if (db != null) disconnect()
                throw e
            }
        }
    }

    /** The database for the change [statement], in a transaction of its own that has just begun. */
    private fun begun(statement: SqlCheck.Statement): SQLiteDatabase {
        changesData = statement.onlyData
        return openFor(statement).also(::beginWrite)
    }

    /**
     * The database for the change [statement]. One that only changes `data` makes no database of the plugin's own, and leaves
     * the one there is alone, unless it may read it: a transaction would hold it, and wait for it.
     */
    private fun openFor(statement: SqlCheck.Statement): SQLiteDatabase =
        open(create = !statement.onlyData, apart = statement.onlyData && !statement.selects)!!

    /** `db.transaction`: the engines run the plugin's function between these ([LuaEngine], [JsEngine]). */
    fun begin() {
        if (inTransaction) throw IllegalStateException("db.transaction can't be used inside another one")
        call {
            beginWrite(open(create = true)!!)
            changesData = false
            undone = null
            inTransaction = true
        }
    }

    fun commit() {
        if (!inTransaction) return
        call {
            inTransaction = false
            undone?.let { throw IllegalStateException(it) }
            val db = db ?: throw IllegalStateException("The transaction was undone")
            try {
                db.setTransactionSuccessful()
                db.endTransaction()
            } catch (e: RuntimeException) {
                // Android takes it for ended, SQLite may not. Closing the connection undoes it for certain.
                disconnect()
                throw e
            }
        }
    }

    /** Undoes the open transaction. Works also when the run's time is up, and never fails. */
    fun rollback() {
        if (!inTransaction) return
        runCatching { thread().submit(Runnable { undo() }).get(CLOSE_MS, TimeUnit.MILLISECONDS) }
    }

    /** `db.size()`. */
    fun size(): Long = PluginDb.bytes(context, id)

    /**
     * Before [call], which needs the whole file, or makes home need it. It would wait for this very run, so an open
     * transaction is an error, and an open connection is closed.
     */
    fun release(call: String) {
        if (inTransaction) throw IllegalStateException("$call can't be used inside db.transaction\nCall it after the transaction")
        if (thread != null) call { disconnect() }
    }

    /** The run is over: stops what is still going, undoes an open transaction and closes the connection. */
    fun close() {
        val thread = synchronized(this) {
            closed = true
            thread ?: return
        }
        signal?.cancel()
        runCatching {
            val done = thread.submit(Runnable {
                undo()
                disconnect()
            })
            thread.shutdown()
            // A statement that can't be stopped goes on for a while: the gate stays closed to others until it ends.
            done.get(CLOSE_MS, TimeUnit.MILLISECONDS)
        }
    }

    // ---- on the thread ---------------------------------------------------------------------

    private fun thread(): ScheduledExecutorService = synchronized(this) {
        if (closed) throw IllegalStateException(OVER)
        thread ?: ScheduledThreadPoolExecutor(1, ThreadFactory { work -> Thread(work, "plugin-db").apply { isDaemon = true } }).also { thread = it }
    }

    /** Runs [block] on the thread, for as long as the run has. Its errors come in words for the plugin. */
    private fun <T> call(block: () -> T): T {
        val left = remaining()
        val cancel = CancellationSignal()
        val work = thread().submit(Callable {
            idle?.cancel(false)
            signal = cancel
            try {
                block()
            } catch (e: RuntimeException) {
                throw told(e)
            } finally {
                signal = null
                rest()
            }
        })
        try {
            return work.get(left, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            cancel.cancel()
            runCatching { work.get(STOP_MS, TimeUnit.MILLISECONDS) }
            // Throws, as there is no time left.
            remaining()
            throw IllegalStateException("The statement took too long")
        } catch (e: ExecutionException) {
            // One of its own here: the first was thrown on the other thread.
            throw e.cause ?: e
        }
    }

    /** After a call: the connection goes at once when somebody waits for the file or a table changed, else when no other call follows. */
    private fun rest() {
        if (db == null || inTransaction) return
        if (changed > 0 || DbGate.wanted(context, id)) disconnect()
        else idle = runCatching { thread().schedule(Runnable { if (!inTransaction) disconnect() }, IDLE_MS, TimeUnit.MILLISECONDS) }.getOrNull()
    }

    /**
     * The database, opened if it isn't. Null when there is no file and [create] is false. [apart]: the empty one in memory, though
     * the plugin has one, for `data` alone. A transaction has one connection from its beginning to its end.
     */
    private fun open(create: Boolean, apart: Boolean = false): SQLiteDatabase? {
        if (inTransaction) {
            undone?.let { throw IllegalStateException(it) }
            db?.let { return it }
        }
        val there = !apart && (create || file.exists())
        // The open one may be the other of the two.
        if (db != null && inMemory == there) disconnect()
        db?.let { return it }
        if (there && !DbGate.enter(context, id, minOf(remaining(), ENTER_MS))) throw IllegalStateException("The database is in use\nKolahal is copying or restoring it")
        var opened: SQLiteDatabase? = null
        try {
            // The next plugin may get the id of a deleted one, so nothing is made for a plugin that is gone.
            if (id != PluginDb.PROMPT && !exists()) throw IllegalStateException("This plugin was deleted")
            if (there && PluginDb.gone(context, id)) throw IllegalStateException("The database is in use\nTry again in a moment")
            // With data beside it, the empty database in memory stays open as a file's would.
            if (!there && data == null) return null
            inMemory = !there
            opened = connect(there)
            if (foreignKeys) opened.setForeignKeyConstraintsEnabled(true)
            db = opened
            return opened
        } finally {
            if (db == null) {
                opened?.let { runCatching { it.close() } }
                inMemory = false
                if (there) DbGate.leave(id)
            }
        }
    }

    /**
     * A new connection, to an empty database in memory when the plugin has none [there]. Every one that a run or a page
     * gets is made here, with the plugin's `data` attached.
     */
    private fun connect(there: Boolean): SQLiteDatabase {
        if (!there || !readOnly) return connected(there)
        try {
            val db = connected(there = true)
            try {
                touch(db)
                return db
            } catch (e: Throwable) {
                runCatching { db.close() }
                throw e
            }
        } catch (e: SQLiteException) {
            if (e !is SQLiteReadOnlyDatabaseException && e !is SQLiteCantOpenDatabaseException || !file.exists()) throw e
        }
        recover()
        return connected(there = true)
    }

    private fun connected(there: Boolean): SQLiteDatabase {
        if (data == null) return if (there) PluginDb.open(file, readOnly = readOnly) else PluginDb.openEmpty()
        val db = if (there) PluginDb.open(file, OLD_JOURNAL, readOnly) else PluginDb.openEmpty()
        try {
            // SQLite writes nothing to a new file until something is in it. An empty file would be no database, for a backup too.
            if (there && !readOnly && file.length() == 0L) db.execSQL("PRAGMA user_version = 0")
            // A commit waits for those who read, and Android gives up a transaction whose commit fails, so it can't be tried again.
            if (there && !readOnly) db.rawQuery("PRAGMA busy_timeout = $LOCKED_MS", null).use { it.moveToFirst() }
            attach(db, data)
        } catch (e: Throwable) {
            runCatching { db.close() }
            throw e
        }
        return db
    }

    /**
     * A run whose process ended in the middle of a change leaves a journal, which the next to open the database undoes the change
     * with. A connection that only reads can't, and nothing could be read until a run comes. So it is opened once to write, in
     * the journal mode it has: a page can't tell which one the plugin's runs need.
     */
    private fun recover() = PluginDb.open(file, if (isWal(file)) "WAL" else OLD_JOURNAL).use(::touch)

    /** Reads from the file: only then does SQLite look at what is beside it. */
    private fun touch(db: SQLiteDatabase) = db.rawQuery("SELECT count(*) FROM sqlite_master", null).use { it.moveToFirst() }

    /**
     * Attaches the data database to [db], as `data`. Before the first setup there is none, and a query of one of its tables says
     * that the table isn't there. A setup's own is thrown away if it fails or the process ends, so its journal is in memory and
     * nothing waits for the disk ([PluginDataFiles.finish] does).
     */
    private fun attach(db: SQLiteDatabase, data: RunData) {
        val there = data.writes || data.file.exists()
        if (data.writes) data.file.parentFile?.mkdirs()
        db.execSQL("ATTACH DATABASE ? AS data", arrayOf(if (there) data.file.path else ":memory:"))
        if (data.writes) for (setting in listOf("journal_mode = MEMORY", "synchronous = OFF")) {
            db.rawQuery("PRAGMA data.$setting", null).use { it.moveToFirst() }
        }
    }

    /**
     * Begins a transaction that writes, on Android's one connection for that.
     * - SQLite waits a while for another run that writes, and this asks twice.
     * - The database's largest size is a setting of the connection, not of the file. In WAL mode Android has more than one,
     *   and sends a PRAGMA that writes nothing to one that only reads. Within the transaction it goes to this one.
     */
    private fun beginWrite(db: SQLiteDatabase) {
        try {
            db.beginTransactionNonExclusive()
        } catch (_: SQLiteDatabaseLockedException) {
            signal?.throwIfCanceled()
            db.beginTransactionNonExclusive()
        }
        if (limited) return
        try {
            if (!inMemory) db.setMaximumSize(PluginDb.MAX_BYTES)
            if (data?.writes == true) {
                val page = one(db, "PRAGMA data.page_size")
                one(db, "PRAGMA data.max_page_count = ${PluginDataFiles.MAX_DB / page}")
            }
            limited = true
        } finally {
            if (!limited) db.endTransaction()
        }
    }

    private fun disconnect() {
        val gated = !inMemory
        limited = false
        inMemory = false
        changed = 0
        window?.close()
        window = null
        val open = db ?: return
        db = null
        try {
            // Android closes a connection that is in a transaction only once that has ended.
            while (open.inTransaction()) if (runCatching { open.endTransaction() }.isFailure) break
            runCatching { open.close() }
        } finally {
            if (gated) DbGate.leave(id)
        }
    }

    private fun undo() {
        if (!inTransaction) return
        inTransaction = false
        undone = null
        val open = db ?: return
        if (runCatching { open.endTransaction() }.isFailure) disconnect() else rest()
    }

    /**
     * Runs [block], which changes the database: in the plugin's transaction, or in one of its own.
     * - One of its own waits for the database when it begins, and is either whole or not there.
     * - In the plugin's, SQLite undoes a statement that breaks a rule and goes on. Some failures undo everything before it
     *   too, and Android isn't told. After those ([undoes]) the transaction is over, and every call in it says so. With
     *   [whole], any failure is one: what [block] did before it can't be taken back alone.
     */
    private fun <T> change(statement: SqlCheck.Statement, whole: Boolean = false, block: (SQLiteDatabase) -> T): T {
        changesData = statement.onlyData
        val db = openFor(statement)
        if (inTransaction) return try {
            block(db)
        } catch (e: Throwable) {
            if (whole || e !is RuntimeException || undoes(e)) {
                val why = if (e is RuntimeException) told(e).message.orEmpty().substringBefore('\n') else "Out of memory"
                undone = "The transaction was undone\n$why"
                disconnect()
            }
            throw e
        }
        try {
            beginWrite(db)
            val result = try {
                block(db).also { db.setTransactionSuccessful() }
            } catch (e: Throwable) {
                // SQLite may have undone it already, as when the database is full. Then this fails, and [e] is the reason to tell.
                if (runCatching { db.endTransaction() }.isFailure) disconnect()
                throw e
            }
            db.endTransaction()
            return result
        } catch (e: RuntimeException) {
            // A commit that failed, or a rollback SQLite did by itself, leaves Android's idea of the connection wrong.
            if (undoes(e)) disconnect()
            throw e
        }
    }

    /** Whether SQLite may have ended the transaction by itself. Only a broken rule, a wrong statement and our own words are sure not to have. */
    private fun undoes(e: RuntimeException): Boolean = when (e) {
        is SQLiteFullException, is SQLiteDiskIOException, is SQLiteOutOfMemoryException, is SQLiteDatabaseCorruptException,
        is SQLiteDatabaseLockedException, is SQLiteBlobTooBigException, is OperationCanceledException -> true
        // A rule that is checked at the commit (DEFERRABLE) keeps the transaction open.
        is SQLiteConstraintException -> !inTransaction
        is SQLiteDatatypeMismatchException -> false
        is SQLiteException -> e.javaClass != SQLiteException::class.java
        // Such as TooMuch: the rows were changed, and the plugin gets an error for it.
        else -> e !is IllegalArgumentException
    }

    /** More rows, or larger ones, than a call gives. The statement itself ran. */
    private class TooMuch(message: String) : IllegalStateException(message)

    // ---- a statement -----------------------------------------------------------------------

    /**
     * Runs [statement] and reads its rows. Android's cursor runs it once, to its end, when it is asked for the count, and
     * can be stopped then ([CancellationSignal]), which its other ways to run a statement can't.
     */
    private fun rows(db: SQLiteDatabase, statement: SqlCheck.Statement, values: List<Any?>): List<Map<String, Any?>> =
        cursor(db, fresh(statement), values).use { c ->
            val count = c.count
            if (count == 0) return@use emptyList()
            if (count > MAX_ROWS) throw TooMuch("Over 10,000 rows\nAdd LIMIT to the query")
            // Rows that don't fit are left out of the window without a word.
            val fit = c.window.numRows
            if (fit == 0) throw TooMuch(row())
            if (fit < count) throw TooMuch("The rows are over $maxMb MB\nAdd LIMIT, or select fewer columns")
            val names = c.columnNames
            names.groupBy { it }.values.firstOrNull { it.size > 1 }?.let {
                throw TooMuch("Two columns are named ${it[0]}\nName one with AS")
            }
            ArrayList<Map<String, Any?>>(count).also { rows ->
                while (c.moveToNext()) {
                    val row = LinkedHashMap<String, Any?>()
                    for (i in names.indices) row[names[i]] = when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> null
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                        Cursor.FIELD_TYPE_BLOB -> throw TooMuch("${names[i]} is a blob, not text\nSelect hex(${names[i]})")
                        else -> c.getString(i)
                    }
                    rows += row
                }
            }
        }

    /** The number that SQLite counts up each time a table, an index, a view or a trigger is made, changed or dropped. */
    private fun schema(db: SQLiteDatabase): Long =
        one(db, "PRAGMA main.schema_version") + if (data?.writes == true) one(db, "PRAGMA data.schema_version") else 0

    /** The one number that [sql] gives. */
    private fun one(db: SQLiteDatabase, sql: String): Long = cursor(db, sql, emptyList()).use { c ->
        c.moveToFirst()
        c.getLong(0)
    }

    private fun cursor(db: SQLiteDatabase, sql: String, values: List<Any?>): SQLiteCursor {
        val cursor = db.rawQueryWithFactory({ _, driver, table, query ->
            bind(query, values)
            SQLiteCursor(driver, table, query)
        }, sql, emptyArray<String>(), "", signal) as SQLiteCursor
        // One window for all statements of the connection. The cursor closes it, so each gets a reference of its own.
        val shared = window ?: CursorWindow("plugin-db", maxMb * 1024L * 1024).also { window = it }
        shared.acquireReference()
        cursor.window = shared
        return cursor
    }

    /**
     * Android keeps prepared statements with their column names. After the run changed a table, `SELECT *` would come with
     * the names and the number of columns from before. A comment makes it another statement.
     * Only a statement that gives rows gets one: SQLite writes the text of an `ALTER TABLE … ADD COLUMN` into the
     * table's definition, to its very end, and a comment there would hide the rest of it.
     */
    private fun fresh(statement: SqlCheck.Statement) =
        if (changed == 0 || statement.kind != SqlCheck.Kind.READ && !statement.returning) statement.sql else "${statement.sql}\n--$changed"

    private fun bind(program: SQLiteProgram, values: List<Any?>) = values.forEachIndexed { i, value ->
        when (value) {
            null -> program.bindNull(i + 1)
            is Long -> program.bindLong(i + 1, value)
            is Double -> program.bindDouble(i + 1, value)
            else -> program.bindString(i + 1, value as String)
        }
    }

    private fun row() = "A row is over $maxMb MB\nSelect fewer columns, or a part with substr()"

    /** [e] in words for the plugin's log line. */
    private fun told(e: RuntimeException): RuntimeException = when (e) {
        is OperationCanceledException -> IllegalStateException(if (closed) OVER else "The statement took too long")
        is SQLiteBlobTooBigException -> IllegalStateException(row(), e)
        is SQLiteException -> IllegalStateException(PluginDb.words(e, file, changesData).let { if (data == null) it else it.replace(data.file.path, "the data") }, e)
        is IllegalStateException, is IllegalArgumentException -> e
        // Android's own, when it has no memory for a window.
        else -> IllegalStateException(PluginDb.plain(e.message, file.path), e)
    }

    companion object {
        /** The most rows and bytes a query gives. */
        const val MAX_ROWS = 10_000
        private const val MAX_MB = 8
        private const val MAX_MB_PAGE = 2

        /** How many rows `db.load` adds in one transaction. */
        private const val LOAD_ROWS = 5_000

        /** SQLite's older way to keep a change whole, for a database with another one attached: Android has one connection then. */
        private const val OLD_JOURNAL = "TRUNCATE"

        /** Whether the database in [file] is in WAL mode: the 19th byte of SQLite's header says so. */
        internal fun isWal(file: File): Boolean = file.inputStream().use { input ->
            val head = ByteArray(20)
            input.read(head) == head.size && head[18].toInt() == 2
        }

        /** How long SQLite waits for another connection to such a database: longer than a page's query may take. Android's own is 2.5 seconds. */
        private const val LOCKED_MS = 10_000

        /** How long the connection stays open for a next call. */
        private const val IDLE_MS = 300L

        /** How long a call waits for home. */
        private const val ENTER_MS = 15_000L

        /** How long the end of a run, and a call out of time, wait for a statement to stop. */
        private const val CLOSE_MS = 2_000L
        private const val STOP_MS = 500L

        private const val OVER = "the plugin has finished running"

        /** The largest whole number that a Double, and so JavaScript, has exactly. */
        const val MAX_WHOLE = 9_007_199_254_740_991L

        /** Whether JavaScript has the whole number [n] exactly: its numbers are doubles. */
        fun isExact(n: Long): Boolean = n in -MAX_WHOLE..MAX_WHOLE

        /** Throws for a whole number in [rows] that JavaScript would change without a word. */
        fun exact(rows: List<Map<String, Any?>>) {
            for (row in rows) for ((name, value) in row) {
                if (value is Long && !isExact(value)) throw IllegalStateException("$name has a number too large for JavaScript\nSelect CAST($name AS TEXT)")
            }
        }

        /**
         * [params] as SQLite gets them, for a statement with [wanted] `?`. With [pad], values missing at the end are NULL:
         * a Lua list ends before a nil that is its last value.
         */
        internal fun values(params: List<Any?>, wanted: Int, pad: Boolean): List<Any?> {
            if (params.size > wanted || params.size < wanted && !pad) throw IllegalArgumentException(
                "The SQL has $wanted ${if (wanted == 1) "?" else "? marks"}, and got ${params.size} ${if (params.size == 1) "value" else "values"}"
            )
            return params.map(::value) + List(wanted - params.size) { null }
        }

        /** One value: null, a Long, a Double or a String. Lua and JavaScript give a whole number as a Double at times: it is stored as whole. */
        private fun value(value: Any?): Any? = when (value) {
            null, is String, is Long -> value
            is Boolean -> if (value) 1L else 0L
            is Int -> value.toLong()
            is Number -> value.toDouble().let { d ->
                when {
                    d.isNaN() -> throw IllegalArgumentException("A value isn't a number (NaN)\nUse NULL for a missing one")
                    d == Math.rint(d) && Math.abs(d) <= MAX_WHOLE -> d.toLong()
                    else -> d
                }
            }
            else -> throw IllegalArgumentException("A list or a table can't be a value\nStore it as text, with json.encode")
        }
    }
}
