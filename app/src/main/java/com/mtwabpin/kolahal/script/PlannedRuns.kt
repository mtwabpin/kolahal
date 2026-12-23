// LAST_UPDATED: [2026-12-23 Wed 22:02]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.SharedSettings
import com.mtwabpin.kolahal.data.TimeFormats
import java.time.Instant
import kotlin.math.abs

/** A run a script set for itself with schedule.at. [at] is in milliseconds. */
data class PlannedRun(val id: String, val at: Long, val args: String? = null)

/**
 * The runs scripts set for themselves with `schedule.at` (`@uses schedule`).
 * - They are rows of [TABLE]. Home's process and the `:script` process both write it, so each change
 *   is one transaction that locks the database for writing before it reads.
 * - Each script has one alarm, for its earliest waiting run ([ScriptAlarms.setPlanned]). It is set
 *   inside the same transaction: otherwise one process could set it for a run that the other has
 *   just replaced.
 * - A run that is due is marked as started before it starts ([startDue]), so a crash can't repeat
 *   it. Its row stays for [GAP_MS], as the next run must keep that distance from it.
 */
object PlannedRuns {
    /** The `@uses` item, and the `event.name` of such a run. */
    const val USES = "schedule"

    /** The id of a run set without one. */
    const val DEFAULT_ID = "run"

    /** The most waiting runs of one script. */
    const val MAX = 20

    /** The least time between two runs of one script. */
    const val GAP_MS = 5 * 60_000L

    /** How far ahead a run may be set. */
    const val AHEAD_MS = 366L * 86_400_000L

    /** The longest id, in characters. */
    const val MAX_ID = 40

    /** What a run that calls `schedule.at` with the permission off stops with. */
    internal const val OFF = "Choosing when it runs is off for this plugin"

    /** One row for each run: `script` is the script's id, `at` and `started` are in milliseconds, and `started` is null while it waits. */
    internal const val TABLE = "planned_runs"

    /** A run at most this far ahead counts as due, as an alarm may come a moment early. An earlier alarm is set again. */
    private const val EARLY_MS = 1_000L

    /** A run that started within this of its time was on time ([Row.ran]). */
    private const val ON_TIME_MS = 60_000L

    private val OPTIONS = listOf("id", "args")

    /** A run as stored. [started] is when it started, or null while it waits. */
    internal data class Row(val run: PlannedRun, val started: Long? = null) {
        /**
         * The moment the next run's distance is measured from, or null while it waits. A run on time
         * counts from the time it was set for, so `event.at + 300` is far enough. A late one counts
         * from the second it started in, as `os.time()` has it.
         */
        val ran: Long?
            get() = started?.let { if (it - run.at in 0..ON_TIME_MS) run.at else it / 1000 * 1000 }
    }

    /** The waiting runs of a script, the earliest first. */
    fun of(context: Context, scriptId: Long): List<PlannedRun> =
        rows(Db.get(context).readableDatabase, scriptId).filter { it.started == null }.map { it.run }

    /** The next waiting run of each script that has one, by the script's id. One query. */
    fun next(context: Context): Map<Long, PlannedRun> {
        val out = HashMap<Long, PlannedRun>()
        Db.get(context).readableDatabase.rawQuery(
            "SELECT script, id, at, args FROM $TABLE WHERE started IS NULL ORDER BY at, rowid",
            null
        ).use { c ->
            while (c.moveToNext()) out.getOrPut(c.getLong(0)) {
                PlannedRun(c.getString(1), c.getLong(2), c.getString(3))
            }
        }
        return out
    }

    /**
     * Sets [run] for [script], in place of a waiting one with the same id. A run that can't be set is
     * an error that says why ([refusal]). The script is read again: its switch may have gone off
     * since the caller read it.
     */
    fun set(context: Context, script: Script, run: PlannedRun) {
        val now = TimeFormats.Now.system(SharedSettings.get(context, Keys.CLOCK_24H))
        Db.get(context).writableDatabase.transaction(exclusive = false) {
            val current = ScriptRepository.get(context).byId(script.id)
                ?: throw IllegalStateException("schedule.at: this plugin was deleted")
            check(!ScriptMeta.isScreen(current.code)) { "schedule.at: this plugin ${ScriptMeta.SCREEN_ONLY}" }
            check(current.enabled) { "schedule.at: this plugin is off\nTurn it on, then it can set runs" }
            check(may(current)) { OFF }
            refusal(run, rows(this, script.id), now)?.let { throw IllegalArgumentException(it) }
            delete(TABLE, "script = ? AND id = ? AND started IS NULL", arrayOf(script.id.toString(), run.id))
            forgetStarted(this, script.id, now.ms)
            insertOrThrow(TABLE, null, ContentValues().apply {
                put("script", script.id)
                put("id", run.id)
                put("at", run.at)
                put("args", run.args)
            })
            arm(context, this, script.id)
        }
    }

    /** Cancels the waiting run [id] of a script, or all of them without one. Returns how many there were. */
    fun cancel(context: Context, scriptId: Long, id: String? = null): Int =
        Db.get(context).writableDatabase.transaction(exclusive = false) {
            val which = "script = ? AND started IS NULL" + if (id == null) "" else " AND id = ?"
            val gone = delete(TABLE, which, listOfNotNull(scriptId.toString(), id).toTypedArray())
            if (gone > 0) arm(context, this, scriptId)
            gone
        }

    /**
     * Makes the runs of [script] follow its switches: it keeps them, with the alarm set again, while it
     * [may] have them, and loses them otherwise. A script without any costs one small query.
     */
    fun sync(context: Context, script: Script) {
        if (rows(Db.get(context).readableDatabase, script.id).isNotEmpty()) follow(context, script.id)
    }

    /**
     * [sync] for every script. The table is read once, and only the scripts in it are looked at. The
     * runs of a script that no longer exists go too.
     */
    internal fun syncAll(context: Context) = scriptsIn(context).forEach { id ->
        Quietly.run(context, "Setting the runs a plugin chose") { follow(context, id) }
    }

    /** Whether [script] may set runs, and have them: it is on, declares `@uses schedule`, is allowed it, and has no screen of its own. */
    fun may(script: Script): Boolean =
        script.enabled && script.grants.allows(USES) && !ScriptMeta.isScreen(script.code)

    /** Puts back the waiting [runs] of a deleted script, for Undo ([ScriptRepository.undelete]). [sync] then sets its alarm. */
    internal fun putBack(context: Context, scriptId: Long, runs: List<PlannedRun>) =
        Db.get(context).writableDatabase.transaction(exclusive = false) {
            for (run in runs) insertOrThrow(TABLE, null, ContentValues().apply {
                put("script", scriptId)
                put("id", run.id)
                put("at", run.at)
                put("args", run.args)
            })
        }

    /** Forgets everything kept for a script, and its alarm: the script is deleted. */
    internal fun forget(context: Context, scriptId: Long) =
        Db.get(context).writableDatabase.transaction(exclusive = false) { drop(context, this, scriptId) }

    /** Forgets every script's runs. A restored backup replaces what the plugins had stored when they set them. */
    internal fun forgetAll(context: Context) = scriptsIn(context).forEach { forget(context, it) }

    /**
     * The alarm of a script went off: starts its runs that are due, the oldest first, and sets the
     * alarm for the next. Runs missed while the phone was off are all due, and each runs once.
     * - A single one runs in the foreground when Android allows it ([ScriptRunService]).
     * - Several go in one queue, one after another: together they would outlast the few minutes that
     *   Android gives such a service.
     */
    internal fun startDue(context: Context, scriptId: Long) {
        val (script, due) = Db.get(context).writableDatabase.transaction(exclusive = false) {
            val script = ScriptRepository.get(context).byId(scriptId)
            if (script == null || !may(script)) {
                drop(context, this, scriptId)
                return@transaction null
            }
            val now = System.currentTimeMillis()
            val due = due(rows(this, scriptId), now)
            forgetStarted(this, scriptId, now)
            // Marked before they start: a run that brings the process down is not started again.
            if (due.isNotEmpty()) update(
                TABLE,
                ContentValues().apply { put("started", now) },
                "script = ? AND started IS NULL AND at <= ?",
                arrayOf(scriptId.toString(), (now + EARLY_MS).toString())
            )
            arm(context, this, scriptId)
            script to due
        } ?: return
        for (run in due) {
            val args = run.args?.let(CommandParsing::tokenize).orEmpty()
            if (due.size > 1 || !ScriptRunService.start(context, script, event(run), args)) {
                ScriptScheduler.runScheduled(context, script, event(run), args, queue = queue(scriptId))
            }
        }
    }

    /** The queue of a script's own runs that can't start in the foreground (WorkManager's unique work). */
    internal fun queue(scriptId: Long) = "script-$scriptId-planned"

    /** The waiting runs of [rows] that are due at [now], the oldest first. */
    internal fun due(rows: List<Row>, now: Long): List<PlannedRun> =
        rows.filter { it.started == null && it.run.at <= now + EARLY_MS }.map { it.run }.sortedBy { it.at }

    /**
     * The `event` of [run]: `{ name = "schedule", id = "match", at = 1790000000 }`. `at` is the time it
     * was set for, in seconds, also when it runs late.
     */
    internal fun event(run: PlannedRun): String =
        Json.stringify(mapOf("name" to USES, "id" to run.id, "at" to run.at / 1000))

    /**
     * What `schedule.at(time, opts)` was called with, as a run. [time] is in seconds, and is kept to the
     * second. A value that can't be used is an error that says what to pass. [redact] masks secrets,
     * as the plugin's sheet shows the id and the args.
     */
    internal fun read(time: Any?, opts: Any?, redact: (String) -> String = { it }): PlannedRun {
        val seconds = (time as? Number)?.toDouble()
            ?: throw IllegalArgumentException("schedule.at: the time must be a number\nIt is in seconds, as every time in the API")
        val at = Math.floorDiv(Fmt.millis("schedule.at", seconds, "the time"), 1000L) * 1000
        // An empty Lua table may arrive as a list.
        val map: Map<*, *> = when {
            opts == null || (opts is List<*> && opts.isEmpty()) -> emptyMap<Any?, Any?>()
            opts is Map<*, *> -> opts
            else -> throw IllegalArgumentException("schedule.at: its options must be a table/object\nOptions: ${OPTIONS.joinToString()}")
        }
        val unknown = map.keys.map { it.toString() }.filter { it !in OPTIONS }
        require(unknown.isEmpty()) { "schedule.at: no option ${unknown.joinToString()}\nOptions: ${OPTIONS.joinToString()}" }
        val id = map["id"]?.let { redact(readId("schedule.at", it)).take(MAX_ID) } ?: DEFAULT_ID
        val args = map["args"]?.let {
            it as? String ?: throw IllegalArgumentException("schedule.at: args must be text\nThe words the run starts with, such as \"remind 10\"")
        }
        if (args != null && args.length > HostApi.MAX_ACTION_ARGS) throw IllegalArgumentException(
            "schedule.at: args is over ${HostApi.MAX_ACTION_ARGS} characters\nKeep the long part in store and pass its key"
        )
        return PlannedRun(id, at, args?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() }?.let(redact))
    }

    /** [value] as the id of a run, for [call]. */
    internal fun readId(call: String, value: Any?): String =
        (value as? String)?.takeIf { it.isNotBlank() && it.length <= MAX_ID && '\n' !in it && '\r' !in it }
            ?: throw IllegalArgumentException("$call: id must be text of 1 to $MAX_ID characters, on one line")

    /**
     * Why [run] can't be set at [now] beside the script's [rows], or null when it can.
     * - A waiting run with its id counts for nothing, as [run] takes its place.
     * - One that started counts whatever its id: otherwise a run that sets itself again could repeat
     *   without a pause.
     */
    internal fun refusal(run: PlannedRun, rows: List<Row>, now: TimeFormats.Now): String? {
        val others = rows.filter { it.started != null || it.run.id != run.id }
        // A run is kept to the second, so this second is still to come.
        if (run.at + 1000 <= now.ms) return "schedule.at: ${words(run.at, now)} has passed\nThe time is a moment, such as now plus 600 seconds"
        if (run.at - now.ms > AHEAD_MS) return "schedule.at: ${words(run.at, now)} is more than 366 days ahead"
        if (others.count { it.started == null } >= MAX) return "schedule.at: $MAX runs are waiting already\nschedule.cancel(id) cancels one"
        val near = others.filter { abs((it.ran ?: it.run.at) - run.at) < GAP_MS }
            .minByOrNull { abs((it.ran ?: it.run.at) - run.at) } ?: return null
        val said = near.ran?.let { "'${near.run.id}' ran at ${words(it, now)}" }
            ?: "'${near.run.id}' is set for ${words(near.run.at, now)}"
        return "schedule.at: ${words(run.at, now)} is less than 5 minutes from another run\n$said"
    }

    /** [at] inside a sentence, seen from [now]: `18:20 today`, `09:00 tomorrow`, `08:00 on Tue 20 Oct`. */
    private fun words(at: Long, now: TimeFormats.Now): String {
        val t = Instant.ofEpochMilli(at).atZone(now.zone)
        val day = t.toLocalDate()
        val clock = TimeFormats.clockFormat(now.clock24, now.locale).format(t)
        val name = TimeFormats.dayName(day, now.today, now.locale)
        return if (abs(day.toEpochDay() - now.today.toEpochDay()) <= 1) "$clock ${name.lowercase()}" else "$clock on $name"
    }

    // ---- inside a transaction ------------------------------------------------------------

    private fun rows(db: SQLiteDatabase, scriptId: Long): List<Row> = db.rawQuery(
        "SELECT id, at, args, started FROM $TABLE WHERE script = ? ORDER BY at, rowid",
        arrayOf(scriptId.toString())
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(
                Row(
                    PlannedRun(c.getString(0), c.getLong(1), c.getString(2)),
                    if (c.isNull(3)) null else c.getLong(3)
                )
            )
        }
    }

    /** The ids of the scripts with rows, in one query. */
    private fun scriptsIn(context: Context): List<Long> =
        Db.get(context).readableDatabase.rawQuery("SELECT DISTINCT script FROM $TABLE", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }

    /** [sync], from the script as stored now: the caller's copy may be older than a switch or a run set meanwhile. */
    private fun follow(context: Context, scriptId: Long) =
        Db.get(context).writableDatabase.transaction(exclusive = false) {
            val script = ScriptRepository.get(context).byId(scriptId)
            if (script == null || !may(script)) drop(context, this, scriptId)
            else {
                forgetStarted(this, scriptId, System.currentTimeMillis())
                arm(context, this, scriptId)
            }
        }

    /** Sets the script's alarm for its earliest waiting run, or cancels it when none waits. For a time that has passed, Android sends it at once. */
    private fun arm(context: Context, db: SQLiteDatabase, scriptId: Long) {
        val next = rows(db, scriptId).firstOrNull { it.started == null }
        if (next == null) ScriptAlarms.cancelPlanned(context, scriptId)
        else ScriptAlarms.setPlanned(context, scriptId, next.run.at)
    }

    private fun drop(context: Context, db: SQLiteDatabase, scriptId: Long) {
        db.delete(TABLE, "script = ?", arrayOf(scriptId.toString()))
        ScriptAlarms.cancelPlanned(context, scriptId)
    }

    /** Forgets the runs that started too long ago to matter for [GAP_MS]. One far ahead of [now] started before the clock was set back. */
    private fun forgetStarted(db: SQLiteDatabase, scriptId: Long, now: Long) {
        db.delete(
            TABLE,
            "script = ? AND started IS NOT NULL AND (started < ? OR started > ?)",
            arrayOf(scriptId.toString(), (now - GAP_MS).toString(), (now + GAP_MS).toString())
        )
    }
}
