// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import androidx.core.database.sqlite.transaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptScheduler
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Lab's Safety copy ([Lab.Feature.SAFETY_COPY]): once a week, while the phone charges and is idle, a copy of kolahal.db
 * without the log, for when the database is damaged ([DamagedDb]). It needs no folder, as an automatic backup does
 * ([AutoBackup]), and has what a backup file can't: the plugins' secrets, and the ids that their own databases are found by.
 * It doesn't leave the phone, so it is no backup for a phone that is lost.
 *
 * - The copies are in noBackupFilesDir: no backup, cloud backup or transfer to another phone has them. The last two are kept.
 * - One has its name only once it was opened again and checked. Until then it is [part], and the older ones are still there.
 * - None is made while a damaged database waits for its owner: copies of the empty one would push out the good ones. Nor
 *   from a database with a damaged page.
 * - Both ways go over a connection of its own, to an empty database in memory, that attaches the two files. Never over
 *   Kolahal's: attaching ends the WAL mode of the connection it is done on. What the connection opens with isn't applied to the
 *   files it attaches, and its error handler leaves a damaged file alone, where Android's deletes the attached ones too.
 *
 * [name] and [db]: tests have a database of their own.
 */
internal class SafetyCopy(
    private val context: Context,
    private val name: String = DamagedDb.MAIN,
    private val db: KeptDb = Db.get(context),
) {
    /** A copy that was checked when it was made, [at]. */
    class Copy(val file: File, val at: LocalDateTime) {
        /** Its day, as the texts name it: "20 Dec 2026". */
        val day: String get() = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(at)
    }

    /** What a copy has. [clash]: its plugins that aren't brought back, as there is another of that name since. */
    data class Contents(val notes: Long, val todos: Long, val reminders: Long, val plugins: Long, val clash: List<String>)

    /**
     * What came of [bringBack]. [stale]: the plugins whose modules on the phone aren't those of their code in the copy. [left]: how
     * many rows the database didn't take.
     */
    class Back(val stale: List<String>, val left: Long)

    private val folder = File(context.noBackupFilesDir, if (name == DamagedDb.MAIN) FOLDER else "$FOLDER-$name")
    private val part = File(folder, "part.db")

    /** The copies, the newest first. */
    fun all(): List<Copy> = folder.listFiles().orEmpty().mapNotNull { f -> timeOf(f.name)?.let { Copy(f, it) } }.sortedByDescending { it.at }

    /** The newest copy that is sound: the phone's storage may have damaged one since. Reads it whole. */
    fun newest(): Copy? = all().firstOrNull { DamagedDb.isSound(it.file) }

    /** Deletes the copies. */
    fun clear() {
        synchronized(LOCK) { folder.deleteRecursively() }
    }

    // ---- making one ------------------------------------------------------------------------

    /**
     * Makes this week's copy. Returns null when none is due, or none may be made now. [isOn] is asked again at the end: with the
     * feature off, nothing stays. Throws when the copy can't be made; the older ones stay then.
     */
    fun make(now: LocalDateTime = LocalDateTime.now(), isOn: () -> Boolean): Copy? = synchronized(LOCK) { makeAlone(now, isOn) }

    private fun makeAlone(now: LocalDateTime, isOn: () -> Boolean): Copy? {
        if (!isOn() || !isDue(all().firstOrNull()?.at, now)) return null
        // Its size, with what is still in the file beside it. Opened before the question: that may be what finds the damage.
        val size = db.writableDatabase.run { number("PRAGMA page_count") * number("PRAGMA page_size") }
        if (DamagedDb.held(context, name)) return null
        if (context.noBackupFilesDir.usableSpace < size + ENOUGH) throw IOException(Saving.FULL)
        folder.mkdirs()
        SQLiteDatabase.deleteDatabase(part)
        // The newest stays until the new one is checked. The older one goes first when three would take too much room.
        val before = all()
        if (before.size > 1 && before.sumOf { it.file.length() } + before.first().file.length() > 2 * size) before.drop(1).forEach(::delete)
        try {
            val rows = attached(part) { it.fill() }
            compare(rows)
            if (!isOn()) return null
            val file = File(folder, nameOf(now))
            if (!part.renameTo(file)) throw IOException("the phone's storage can't be written")
            val others = all().filter { it.file != file }
            others.drop(kept(others.map { it.file.length() }, file.length(), 2 * size)).forEach(::delete)
            return Copy(file, now)
        } finally {
            // With what SQLite keeps beside it.
            SQLiteDatabase.deleteDatabase(part)
        }
    }

    private fun delete(copy: Copy) {
        SQLiteDatabase.deleteDatabase(copy.file)
    }

    /**
     * Runs [block] on a connection that has Kolahal's database attached as `live`, and [copy] as `copy`. Nobody may move a damaged
     * database between its opening and the attaching ([DamagedDb.alone]): the connection keeps the file it began with.
     */
    private fun <T> attached(copy: File, block: (SQLiteDatabase) -> T): T {
        val params = SQLiteDatabase.OpenParams.Builder().addOpenFlags(SQLiteDatabase.CREATE_IF_NECESSARY)
            .setErrorHandler(DatabaseErrorHandler { }).build()
        return SQLiteDatabase.createInMemory(params).use { own ->
            DamagedDb.alone(context, name) {
                db.writableDatabase
                own.execSQL("ATTACH DATABASE ? AS live", arrayOf<Any>(context.getDatabasePath(name).path))
                own.execSQL("ATTACH DATABASE ? AS copy", arrayOf<Any>(copy.path))
            }
            block(own)
        }
    }

    /**
     * Copies every table but [LOG] and SQLite's own, so a table added later is in it too. Only the rows: the indexes and rules
     * are the new database's. Returns how many rows each must have.
     *
     * All of it is one state of the database. A savepoint, not a transaction: Android begins those by locking every
     * attached file for writing, and a plugin that stores something meanwhile would fail.
     */
    private fun SQLiteDatabase.fill(): Map<String, Long> {
        execSQL("SAVEPOINT whole")
        val sound = try {
            rawQuery("PRAGMA live.quick_check(1)", null).use { it.moveToFirst() && it.getString(0) == "ok" }
        } catch (_: SQLiteDatabaseCorruptException) {
            false
        }
        if (!sound) throw IOException("a part of Kolahal's database is damaged, so export a backup")
        val rows = LinkedHashMap<String, Long>()
        for (table in tables("live") - LOG) {
            val from = "FROM live.\"$table\"" + if (table == KV) " WHERE $KV_ROWS" else ""
            execSQL("CREATE TABLE copy.\"$table\" AS SELECT * $from")
            rows[table] = number("SELECT COUNT(*) $from")
        }
        // Where each plugin came from is in a preference file, and may be of a newer version by the time the copy is needed.
        val catalog = ScriptCatalog(context)
        val names = texts("SELECT name FROM live.scripts")
        execSQL("CREATE TABLE copy.$ORIGINS (name TEXT, raw TEXT)")
        for (plugin in names) execSQL("INSERT INTO copy.$ORIGINS VALUES (?, ?)", arrayOf<Any?>(plugin, catalog.recorded(plugin)))
        rows[ORIGINS] = names.size.toLong()
        execSQL("RELEASE whole")
        return rows
    }

    /** Opens [part] again, and compares it with the [rows] it must have. */
    private fun compare(rows: Map<String, Long>) {
        val isWhole = DamagedDb.isSound(part) &&
                DamagedDb.reader(part).use { made -> rows.all { (table, count) -> made.number("SELECT COUNT(*) FROM \"$table\"") == count } }
        if (!isWhole) throw IOException("the copy can't be read back")
    }

    // ---- bringing it back ------------------------------------------------------------------

    /** What [copy] has, beside the database as it is now. */
    fun contents(copy: Copy): Contents = attached(copy.file) { own ->
        fun count(table: String) = own.number("SELECT COUNT(*) FROM copy.$table")
        val clash = own.texts("SELECT c.name $CLASH ORDER BY c.name")
        Contents(count("notes"), count("todos"), count("reminders"), count("scripts") - clash.size, clash)
    }

    /**
     * Puts the rows of [copy] back into the new database, all or none, and ends what the damaged one held back
     * ([DamagedDb.held]). Nothing here is replaced: ids go on above those of the damaged database ([KeptDb]), so what was added
     * since keeps its rows, and a setting or a plugin that is here again stays. A plugin of the copy with the name of one here
     * is left out with all that is its own.
     */
    fun bringBack(copy: Copy, now: Long = System.currentTimeMillis()): Back {
        // Beside the database first, and then into it, as an import.
        if (context.noBackupFilesDir.usableSpace < Backup.roomFor(copy.file.length())) throw IOException("${Saving.FULL}\nNothing on the phone changed")
        return attached(copy.file) { own ->
            val left = own.transaction(exclusive = false) { putBack(now) }
            val catalog = ScriptCatalog(context)
            for (plugin in own.texts("SELECT name FROM copy.scripts WHERE id NOT IN (SELECT id FROM main.skipped)"))
                catalog.record(plugin, own.texts("SELECT raw FROM copy.$ORIGINS WHERE name = ? AND raw IS NOT NULL", plugin).firstOrNull())
            val stale = own.texts("SELECT k FROM copy.$KV WHERE scope = '${Stores.PLUGIN_FILES}' AND k IN (SELECT name FROM copy.scripts) AND k NOT IN (SELECT name FROM main.skipped)")
                .filter { plugin ->
                    own.texts("SELECT v FROM copy.$KV WHERE scope = '${Stores.PLUGIN_FILES}' AND k = ?", plugin).firstOrNull() != PluginPack.versionHere(context, plugin)
                }
            DamagedDb.startOver(context, name)
            Back(stale, left)
        }
    }

    /** Returns how many rows the database didn't take. */
    private fun SQLiteDatabase.putBack(now: Long): Long {
        execSQL("CREATE TABLE main.skipped AS SELECT c.id AS id, c.name AS name $CLASH")
        // The todos added since come after those of the copy.
        execSQL("UPDATE live.todos SET position = position + (SELECT COALESCE(MAX(position) + 1, 0) FROM copy.todos) WHERE id NOT IN (SELECT id FROM copy.todos)")
        val rows = mapOf(
            "scripts" to " WHERE $NOT_SKIPPED",
            // Those that were due since the copy have run, or would all run now.
            PlannedRuns.TABLE to " WHERE started IS NULL AND at > $now AND script NOT IN (SELECT id FROM main.skipped)" +
                    " AND NOT EXISTS (SELECT 1 FROM live.${PlannedRuns.TABLE} l WHERE l.script = c.script AND l.id = c.id)",
            KV to " WHERE NOT EXISTS (SELECT 1 FROM main.skipped s WHERE $OF_SKIPPED)",
        )
        var left = 0L
        for (table in tables("copy").filter { it in tables("live") }) {
            // The app may be newer than the copy, or older: what both have.
            val both = columns("copy", table).filter { it in columns("live", table) }
            val names = both.joinToString { "\"$it\"" }
            execSQL("INSERT OR IGNORE INTO live.\"$table\" ($names) SELECT $names FROM copy.\"$table\" AS c${rows[table].orEmpty()}")
            // The ids of planned runs are the plugins' words, and those left out are left out on purpose.
            if ("id" in both && table != PlannedRuns.TABLE) left += number(
                "SELECT COUNT(*) FROM copy.\"$table\" WHERE id NOT IN (SELECT id FROM live.\"$table\")" + if (table == "scripts") " AND $NOT_SKIPPED" else ""
            )
        }
        return left
    }

    private fun SQLiteDatabase.tables(schema: String): List<String> =
        texts("SELECT name FROM $schema.sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%'")

    private fun SQLiteDatabase.columns(schema: String, table: String): List<String> =
        rawQuery("PRAGMA $schema.table_info(\"$table\")", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }

    /** The first column of every row that [sql] returns. */
    private fun SQLiteDatabase.texts(sql: String, vararg args: String): List<String> =
        rawQuery(sql, args).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    companion object {
        private const val FOLDER = "safety"
        private const val WORK = "safety-copy"
        private const val LOG = "logs"
        private const val KV = "kv"

        /** In a copy only: what [ScriptCatalog.recorded] had of each plugin. */
        private const val ORIGINS = "script_origins"

        /** With less free than this beside the database, no copy is made: the phone needs the space more. */
        private const val ENOUGH = 50L * 1024 * 1024

        /** A copy is due a little before the week is over: the work comes once a day, not at the same minute. */
        private val WEEK: Duration = Duration.ofHours(7 * 24 - 12)

        /** Held while the copies change. */
        private val LOCK = Any()

        private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss", Locale.US)

        /**
         * The scopes of key-value rows that a copy leaves out: those about this phone, as in a backup, and the marks of the log.
         * Not the folder each plugin has and the version of its files: the ids and the files are still this phone's.
         */
        internal val LEFT_OUT: List<String> = Stores.THIS_PHONE - setOf(Stores.PLUGIN_FOLDERS, Stores.PLUGIN_FILES) + Stores.LOG_MARKS

        /** Nor what http.cached keeps, which is only a cache. */
        private val KV_ROWS = "scope NOT IN (${LEFT_OUT.joinToString { "'$it'" }}) AND substr(k, 1, ${HostApi.HTTP_CACHE.length}) <> '${HostApi.HTTP_CACHE}'"

        /** The plugins of the copy (c) whose name another plugin has here. */
        private const val CLASH = "FROM copy.scripts c JOIN live.scripts l ON l.name = c.name AND l.id <> c.id"
        private const val NOT_SKIPPED = "id NOT IN (SELECT id FROM main.skipped)"

        /** Whether a key-value row of the copy (c) belongs to the skipped plugin (s), by its id or its name. */
        private val OF_SKIPPED = "c.scope IN ('${Stores.SCRIPT_PREFIX}' || s.id, '${Stores.OPTION_PREFIX}' || s.name, '${Stores.SECRET_PREFIX}' || s.name)" +
                " OR substr(c.scope, 1, length(s.name) + ${Stores.OPTION_PREFIX.length + 1}) = '${Stores.OPTION_PREFIX}' || s.name || '#'" +
                " OR (c.scope IN ('${Stores.STATUS}', '${Stores.STATUS_EXTRAS}', '${Stores.PLUGIN_FILES}') AND c.k = s.name)" +
                " OR (c.scope = '${Stores.PLUGIN_FOLDERS}' AND c.k = CAST(s.id AS TEXT))"

        fun isOn(context: Context): Boolean = Lab.has(Config.get(context), Lab.Feature.SAFETY_COPY)

        /**
         * Follows the switch: [on], the copies are made. Off, none is, and those there are go. Only not [atStart] while a damaged
         * database waits: the settings may have been lost with it, and then nobody turned this off.
         */
        fun follow(context: Context, on: Boolean, atStart: Boolean) {
            val work = WorkManager.getInstance(context)
            if (on) {
                // Once a day, for the days on which the phone wasn't idle on its charger, or a copy failed. [isDue] makes it a week.
                val request = PeriodicWorkRequestBuilder<SafetyCopyWorker>(1, TimeUnit.DAYS).setConstraints(
                    Constraints.Builder().setRequiresCharging(true).setRequiresDeviceIdle(true).setRequiresStorageNotLow(true).build()
                ).build()
                work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
                return
            }
            work.cancelUniqueWork(WORK)
            if (!atStart || !DamagedDb.held(context, DamagedDb.MAIN)) SafetyCopy(context).clear()
        }

        /**
         * After [bringBack] in Kolahal's own database, as after an import: reminders whose time has passed go to Past or to their
         * next time, and the plugins' timers are set. Kolahal restarts after it, as its memory has the empty database.
         */
        fun settle(context: Context) {
            Quietly.run(context, "Placing the todos") { Db.placeTodos(Db.get(context).writableDatabase) }
            Quietly.run(context, "Filing past reminders") { ReminderScheduler.passRestored(context) }
            Quietly.run(context, "Setting reminders again") { ReminderScheduler.rescheduleAll(context) }
            Quietly.run(context, "Scheduling plugins") { ScriptScheduler.syncAll(context) }
        }

        internal fun nameOf(at: LocalDateTime): String = "kolahal-${TIME.format(at)}.db"

        /** When the copy called [name] was made, or null when it is none. */
        internal fun timeOf(name: String): LocalDateTime? = try {
            if (!name.startsWith("kolahal-") || !name.endsWith(".db")) null
            else LocalDateTime.parse(name.removeSurrounding("kolahal-", ".db"), TIME)
        } catch (_: DateTimeParseException) {
            null
        }

        /** Whether a copy is due at [now], after the [last] one. Also when that is in the future: the clock was set back. */
        internal fun isDue(last: LocalDateTime?, now: LocalDateTime): Boolean =
            last == null || Duration.between(last, now).let { it.isNegative || it >= WEEK }

        /** How many of the [others], by their sizes, the newest first, stay beside the one just [written]: one, when both fit in [most]. */
        internal fun kept(others: List<Long>, written: Long, most: Long): Int =
            if (others.isNotEmpty() && others.first() + written <= most) 1 else 0

        /** What a person reads before the copy of [day] is brought back. [feedsToo]: the feeds' database is damaged as well. [assistant]: this build has it. */
        internal fun offer(day: String, has: Contents, feedsToo: Boolean, assistant: Boolean = BuildConfig.ASSISTANT): String {
            fun count(n: Long, one: String) = if (n == 0L) null else "$n $one${if (n == 1L) "" else "s"}"
            val back = listOfNotNull(count(has.notes, "note"), count(has.todos, "todo"), count(has.reminders, "reminder"), count(has.plugins, "plugin"))
            val not = listOfNotNull("the log", "feeds".takeIf { feedsToo }, "Assistant conversations".takeIf { assistant }, "what changed after that day")
            return listOfNotNull(
                "Safety copy of $day",
                "Comes back: ${back.ifEmpty { listOf("no notes, todos, reminders or plugins") }.joinToString()}",
                "Plugins come back with their options, secrets and what they stored".takeIf { has.plugins > 0 },
                "Doesn't come back: ${not.joinToString()}",
                "What you added since the damage stays",
                if (has.clash.isEmpty()) null
                else "Already here again, and not replaced: ${has.clash.joinToString()}\nTo get back the old plugin of that name with its data, delete the one here first",
            ).joinToString("\n")
        }
    }
}

/** Makes the weekly copy ([SafetyCopy.make]). A failure is a line in the log, once a day at most. */
class SafetyCopyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Quietly.run(applicationContext, "Making the safety copy") {
            SafetyCopy(applicationContext).make { SafetyCopy.isOn(applicationContext) }
        }
        return Result.success()
    }
}
