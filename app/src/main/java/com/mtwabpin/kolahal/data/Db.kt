// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import com.mtwabpin.kolahal.data.Db.Companion.VERSION
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDb

/**
 * A single SQLite database shared by the UI process and the `:script` process.
 * WAL mode and SQLite's file locking make concurrent access from both processes safe. A damaged one is kept ([KeptDb]).
 */
class Db internal constructor(context: Context, name: String) : KeptDb(context, name, VERSION) {

    /** The app's database. Tests open one of their own by name. */
    private constructor(context: Context) : this(context, DamagedDb.MAIN)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                kind TEXT NOT NULL,
                source TEXT,
                text TEXT NOT NULL,
                ctx TEXT,
                starred INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS logs_kind_ts ON logs(kind, ts)")
        db.execSQL(STARRED_INDEX)
        db.execSQL(TIME_INDEX)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS scripts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE,
                lang TEXT NOT NULL,
                code TEXT NOT NULL,
                interval_min INTEGER NOT NULL DEFAULT 0,
                enabled INTEGER NOT NULL DEFAULT 1,
                notify INTEGER NOT NULL DEFAULT 0,
                last_run INTEGER,
                last_status TEXT,
                at_times TEXT,
                access TEXT,
                changed_at INTEGER,
                service_seen TEXT,
                keeps_internet INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS kv (
                scope TEXT NOT NULL,
                k TEXT NOT NULL,
                v TEXT,
                PRIMARY KEY (scope, k)
            )
            """.trimIndent()
        )
        createProductivityTables(db)
        createPlannedRuns(db)
        startIdsAboveDamaged(
            db,
            fast = "logs",
            slow = listOf("scripts", "todos", "notes", "reminders", com.mtwabpin.kolahal.productivity.ReminderStore.PAST),
            above = mapOf("scripts" to maxOf(PluginDb.highestId(app), PluginDataFiles.highestId(app))),
        )
    }

    /** The runs scripts set for themselves (version 16, [com.mtwabpin.kolahal.script.PlannedRuns]). In no backup. */
    private fun createPlannedRuns(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ${com.mtwabpin.kolahal.script.PlannedRuns.TABLE} (
                script INTEGER NOT NULL,
                id TEXT NOT NULL,
                at INTEGER NOT NULL,
                args TEXT,
                started INTEGER
            )
            """.trimIndent()
        )
    }

    /**
     * `todo`, `note` and `remind` (schema version 3), with a note's time of its last edit (version 10) and its
     * pin (version 12), a todo's due day, reminder, description, pin and place (version 13, [TODO_COLUMNS]),
     * its tags (version 14, [TODO_TAGS]), the reminders that went off (version 15, [createReminderHistory]), and what
     * a reminder opens (version 19, [addReminderOpens]).
     */
    private fun createProductivityTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS todos (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                done INTEGER NOT NULL DEFAULT 0,
                created INTEGER NOT NULL,
                done_at INTEGER,
                ${TODO_COLUMNS.joinToString(",\n                ") { (name, type) -> "$name $type" }},
                ${TODO_TAGS.first} ${TODO_TAGS.second}
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS notes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                created INTEGER NOT NULL,
                updated INTEGER,
                pinned INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS reminders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                at INTEGER NOT NULL,
                text TEXT NOT NULL,
                created INTEGER NOT NULL,
                repeat_rule TEXT,
                repeat_time TEXT,
                opens TEXT
            )
            """.trimIndent()
        )
        createReminderHistory(db)
    }

    /**
     * The reminders that went off (version 15, [com.mtwabpin.kolahal.productivity.ReminderStore.past]):
     * - `reminder`: the id the reminder had, which its notification's buttons carry;
     * - `text`: its words; `at`: when it went off, in milliseconds;
     * - `handled`: 1 once Done or Snooze on its notification, or a new reminder set from it, was used;
     * - `opens`: what a tap on it opens (version 19, [addReminderOpens]).
     * A database from before has none: its reminders that went off were deleted.
     */
    private fun createReminderHistory(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ${com.mtwabpin.kolahal.productivity.ReminderStore.PAST} (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                reminder INTEGER NOT NULL,
                text TEXT NOT NULL,
                at INTEGER NOT NULL,
                handled INTEGER NOT NULL DEFAULT 0,
                opens TEXT
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        upgrade(db, oldVersion)

    /**
     * A database from a newer Kolahal (Android's transfer from a phone with a newer version, or a
     * downgrade) is kept as it is. Android's default throws instead, at every open, so home would
     * crash at every start. Newer versions only add tables, columns and indexes, which an older
     * one doesn't read. Its version number goes down to this one's, so the next update runs the
     * steps above it again: each step in [upgrade] must be safe to run twice, and may only add. A
     * test runs them on the databases of released versions (ReleasedDbUpgradeTest).
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Brings a database from [oldVersion] to [VERSION]. Tests run it on a database of their own. */
    internal fun upgrade(db: SQLiteDatabase, oldVersion: Int) {
        // Both processes may open the database right after an update, and a database kept through a
        // downgrade ([onDowngrade]) runs the steps again later. So each step must be safe to run twice.
        if (oldVersion < 2 && !hasColumn(
                db,
                "scripts",
                "at_times"
            )
        ) db.execSQL("ALTER TABLE scripts ADD COLUMN at_times TEXT")
        if (oldVersion < 3) createProductivityTables(db)
        if (oldVersion < 4) addScriptAccess(db)
        if (oldVersion < 5) dropRunHeaders(db)
        // Repeating reminders (version 6): how a reminder repeats, or null for once.
        if (oldVersion < 6 && !hasColumn(
                db,
                "reminders",
                "repeat_rule"
            )
        ) db.execSQL("ALTER TABLE reminders ADD COLUMN repeat_rule TEXT")
        // The time a repeating reminder was set for (version 7), so a daylight-saving gap or a trip doesn't move it for good.
        if (oldVersion < 7 && !hasColumn(
                db,
                "reminders",
                "repeat_time"
            )
        ) db.execSQL("ALTER TABLE reminders ADD COLUMN repeat_time TEXT")
        // Starred log lines (version 8), kept beyond the log's limits.
        if (oldVersion < 8) {
            if (!hasColumn(
                    db,
                    "logs",
                    "starred"
                )
            ) db.execSQL("ALTER TABLE logs ADD COLUMN starred INTEGER NOT NULL DEFAULT 0")
            db.execSQL(STARRED_INDEX)
        }
        // When a script's code or name last changed (version 9), for "Recently changed" in the Scripts tab. Older rows have none.
        if (oldVersion < 9 && !hasColumn(
                db,
                "scripts",
                "changed_at"
            )
        ) db.execSQL("ALTER TABLE scripts ADD COLUMN changed_at INTEGER")
        // When a note was last edited (version 10), for the Notes screen's order. Older notes were never edited: their time is when they were made.
        if (oldVersion < 10) addNoteUpdated(db)
        // The service lines of a script that you read About this service for (version 11). Older rows have none: it shows when they are next turned on.
        // A database without scripts (a test's) has nothing to change.
        if (oldVersion < 11 && hasTable(db, "scripts") && !hasColumn(
                db,
                "scripts",
                "service_seen"
            )
        ) db.execSQL("ALTER TABLE scripts ADD COLUMN service_seen TEXT")
        // Pinned notes (version 12), on top of the Notes screen. Older notes aren't pinned.
        if (oldVersion < 12) addNotePinned(db)
        // A todo's due day and time, its reminder, description, pin and place in the list (version 13).
        // Older todos take their places in the order they were made. A database without todos (a test's) has nothing to change.
        if (oldVersion < 13 && hasTable(db, "todos")) addTodoFields(db)
        // A todo's tags (version 14). Older todos have none. A database without todos (a test's) has nothing to change.
        if (oldVersion < 14 && hasTable(db, "todos") && !hasColumn(db, "todos", TODO_TAGS.first)) {
            db.execSQL("ALTER TABLE todos ADD COLUMN ${TODO_TAGS.first} ${TODO_TAGS.second}")
        }
        // The reminders that went off (version 15), kept under Past until they are deleted. There are none before.
        if (oldVersion < 15) createReminderHistory(db)
        // The runs scripts set for themselves (version 16). There are none before.
        if (oldVersion < 16) createPlannedRuns(db)
        // Which scripts keep the internet without a `@uses internet` line (version 17): those that had it before the line was needed.
        if (oldVersion < 17) com.mtwabpin.kolahal.script.KeptInternet.carryOver(db)
        // The log by time (version 18), for a search of one day. A database without a log (a test's) has nothing to change.
        if (oldVersion < 18 && hasTable(db, "logs")) db.execSQL(TIME_INDEX)
        // What a tap on a reminder opens (version 19). Older reminders open nothing.
        if (oldVersion < 19) addReminderOpens(db)
    }

    /**
     * The `opens` column of the reminders and their history (version 19): the link or the app of the log line a
     * reminder was made from ([com.mtwabpin.kolahal.productivity.ReminderTarget]), or null.
     * A database without reminders (a test's) has nothing to change.
     */
    private fun addReminderOpens(db: SQLiteDatabase) {
        for (table in listOf("reminders", com.mtwabpin.kolahal.productivity.ReminderStore.PAST)) {
            if (hasTable(db, table) && !hasColumn(db, table, "opens")) db.execSQL("ALTER TABLE $table ADD COLUMN opens TEXT")
        }
    }

    /** The `pinned` column of `notes` (version 12), 0 for every note. A database without notes (a test's) has nothing to change. */
    private fun addNotePinned(db: SQLiteDatabase) {
        if (!hasTable(db, "notes")) return
        if (!hasColumn(db, "notes", "pinned")) db.execSQL("ALTER TABLE notes ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
    }

    /** The todo columns of version 13 ([TODO_COLUMNS]), and a place for each todo ([placeTodos]). */
    private fun addTodoFields(db: SQLiteDatabase) {
        for ((name, type) in TODO_COLUMNS) {
            if (!hasColumn(db, "todos", name)) db.execSQL("ALTER TABLE todos ADD COLUMN $name $type")
        }
        placeTodos(db)
    }

    /** The `updated` column of `notes` (version 10), set to `created` where it is empty. A database without notes (a test's) has nothing to change. */
    private fun addNoteUpdated(db: SQLiteDatabase) {
        if (!hasTable(db, "notes")) return
        if (!hasColumn(db, "notes", "updated")) db.execSQL("ALTER TABLE notes ADD COLUMN updated INTEGER")
        db.execSQL("UPDATE notes SET updated = created WHERE updated IS NULL")
    }

    /**
     * Per-script access switches (schema version 4, [com.mtwabpin.kolahal.script.ScriptAccess]).
     * Before this, switching a script on allowed everything it declared with `@uses`. Scripts that
     * are switched on keep that. Scripts that are switched off ask when they are switched on.
     */
    private fun addScriptAccess(db: SQLiteDatabase) {
        if (!hasColumn(
                db,
                "scripts",
                "access"
            )
        ) db.execSQL("ALTER TABLE scripts ADD COLUMN access TEXT")
        db.query("scripts", arrayOf("id", "code"), "enabled = 1", null, null, null, null).use { c ->
            while (c.moveToNext()) {
                val uses = com.mtwabpin.kolahal.script.ScriptMeta.uses(c.getString(1))
                if (uses.isEmpty()) continue
                val access =
                    com.mtwabpin.kolahal.script.ScriptAccess.encode(uses.associateWith { true })
                db.update(
                    "scripts",
                    android.content.ContentValues().apply { put("access", access) },
                    "id = ?",
                    arrayOf(c.getLong(0).toString())
                )
            }
        }
    }

    companion object : Singleton<Db>(::Db) {
        private const val VERSION = 19

        /**
         * A todo's columns since version 13:
         * - `due_day`: the day it is due, as text (`2026-12-19`), or null. A day is no moment: as
         *   text it stays the same day in any time zone, sorts in order, and reads as it is in a backup.
         * - `due_time`: the time of day it is due, in minutes from midnight, or null for the day alone.
         * - `remind`: 1 to be reminded at the due time; `reminder`: the id of the reminder made for
         *   it ([com.mtwabpin.kolahal.productivity.ReminderStore]), while there is one.
         * - `description`: more text, under the todo's own; null for none.
         * - `pinned`: 1 for a todo pinned to the top of the list.
         * - `position`: its place in your order. Null only for a todo an older Kolahal added, until
         *   [placeTodos] gives it one.
         */
        internal val TODO_COLUMNS = listOf(
            "due_day" to "TEXT",
            "due_time" to "INTEGER",
            "remind" to "INTEGER NOT NULL DEFAULT 0",
            "reminder" to "INTEGER",
            "description" to "TEXT",
            "pinned" to "INTEGER NOT NULL DEFAULT 0",
            "position" to "INTEGER",
        )

        /**
         * A todo's tags since version 14 ([com.mtwabpin.kolahal.productivity.TodoTags]): its tags as one
         * text, with a space between (`errands work`), or null for none. A column, not a table of their
         * own: a todo has a few short tags, the lists are read whole and filtered in memory, and a column
         * goes with the row everywhere the row goes: Undo of a delete, a backup and its restore. A backup
         * made before 1.3 has none, and restores its todos without tags.
         */
        internal val TODO_TAGS = "tags" to "TEXT"

        /**
         * Gives each todo without a place (`position`) one after the last, in the order they were
         * made: every todo at the update to version 13, one that an older Kolahal added after a
         * downgrade, and those of a backup made before 1.2. The others keep theirs. Safe to run twice.
         */
        internal fun placeTodos(db: SQLiteDatabase) {
            val unplaced = db.rawQuery("SELECT id FROM todos WHERE position IS NULL ORDER BY created, id", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getLong(0)) }
            }
            if (unplaced.isEmpty()) return
            var next = db.number("SELECT COALESCE(MAX(position) + 1, 0) FROM todos")
            val place = db.compileStatement("UPDATE todos SET position = ? WHERE id = ?")
            for (id in unplaced) {
                place.bindLong(1, next++)
                place.bindLong(2, id)
                place.executeUpdateDelete()
            }
        }

        /** An index of only the starred lines, by kind. A trim counts them with it instead of reading every line. */
        private const val STARRED_INDEX =
            "CREATE INDEX IF NOT EXISTS logs_starred ON logs(kind) WHERE starred = 1"

        /** The log by time. A search of one day (`/@yesterday`) reads that day's lines with it, not the whole log. */
        private const val TIME_INDEX = "CREATE INDEX IF NOT EXISTS logs_ts ON logs(ts)"

        /** Run headers (`── hn · 22:40 ──`) were removed in version 5. Every line shows its time and its script. */
        internal fun dropRunHeaders(db: SQLiteDatabase): Int =
            db.delete(
                "logs",
                "kind = ? AND ctx LIKE ?",
                arrayOf(LogKind.INFO.key, "%\"${LogContext.RUN_HEADER}\"%")
            )
    }
}

/** The number that [sql] returns (a count, the largest id): its first row's first column, or 0 if there is no row. */
fun SQLiteDatabase.number(sql: String, vararg args: String): Long =
    rawQuery(sql, args).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

/** The rows of [table] that [where] picks, every column as it is stored: what Undo of a delete inserts again. */
internal fun SQLiteDatabase.rows(table: String, where: String, vararg args: String): List<ContentValues> =
    query(table, null, where, args, null, null, null).use { c ->
        buildList { while (c.moveToNext()) add(ContentValues().also { DatabaseUtils.cursorRowToContentValues(c, it) }) }
    }

/** Whether the database has the table [name]. */
internal fun hasTable(db: SQLiteDatabase, name: String): Boolean =
    db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name)).use { it.moveToFirst() }

/** Whether [table] has a column named [column]. The upgrade steps check it, so each is safe to run twice. */
internal fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean =
    db.rawQuery("PRAGMA table_info($table)", null).use { c ->
        generateSequence { if (c.moveToNext()) c.getString(c.getColumnIndexOrThrow("name")) else null }.any { it == column }
    }
