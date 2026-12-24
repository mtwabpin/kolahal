// LAST_UPDATED: [2026-12-25 Fri 00:33]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.core.content.edit
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mtwabpin.kolahal.script.Files
import com.mtwabpin.kolahal.script.PluginFolders
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Automatic backups (`backup.auto`). It writes the backup's zip ([BackupZip]), `kolahal-backup-2026-10-27.zip`,
 * every day or every week to a folder you pick, and keeps the newest `backup.keep` files. A backup
 * written on the same day replaces that day's file. Kolahal 1.12 and older wrote `.json` files, which count as the
 * others do.
 *
 * It replaces only a file it wrote itself. Today's may be another phone's, or this phone's from before it was reset, and the
 * only one with all of the data: then this one gets a number, `kolahal-backup-2026-10-27-2.zip` ([nameOf]).
 */
object AutoBackup {
    private const val KEY_FOLDER = "folder"
    private const val KEY_LAST = "last"
    private const val KEY_LAST_INCOMPLETE = "last_incomplete"

    /** The name of the last backup written to the folder. Empty in a folder just picked. Missing after an update from 1.17.1 or older. */
    private const val KEY_LAST_NAME = "last_name"
    private const val WORK = "auto-backup"
    private val NAME = Regex("""^kolahal-backup-\d{4}-\d{2}-\d{2}(-\d{1,3})?(-incomplete)?\.(json|zip)$""")

    /** A backup being written. One that stays was cut off, or its folder couldn't give it its name. */
    private val UNFINISHED = Regex("""^kolahal-backup-\d{4}-\d{2}-\d{2}(-\d{1,3})?(-incomplete)?\.tmp\.(json|zip)$""")

    /** What the name of every backup starts with, its date after it. */
    private const val START = "kolahal-backup-"

    /** In the name of a backup without a database that couldn't be copied ([BackupZip.Made.leftOut]). */
    private const val INCOMPLETE = "-incomplete"

    private fun prefs(context: Context) = Stores.AUTO_BACKUP.open(context)

    fun folder(context: Context): Uri? = prefs(context).getString(KEY_FOLDER, null)?.let(Uri::parse)

    /** The folder's name, as the file picker showed it. */
    fun folderName(context: Context): String? = folder(context)?.let {
        runCatching {
            DocumentFile.fromTreeUri(
                context,
                it
            )?.name
        }.getOrNull()
    }

    fun setFolder(context: Context, tree: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(tree, flags)
        val old = folder(context)
        // Nothing in it counts as this phone's, also when it is the folder from before: Android may have brought that
        // setting to another phone, or to this one after a reset.
        prefs(context).edit {
            putString(KEY_FOLDER, tree.toString())
            putString(KEY_LAST_NAME, "")
        }
        PluginFolders.noteOwn(context)
        // Release the previous folder's grant, unless the script folder is also there.
        old?.takeIf { it != tree }
            ?.let { Files.releaseFolder(context, it) }
    }

    /**
     * Forgets the folder, and releases its grant unless something else uses it. The backups in it stay, and so does
     * `backup.auto`. Without a folder, nothing happens.
     */
    fun clearFolder(context: Context) {
        val old = folder(context) ?: return
        prefs(context).edit { remove(KEY_FOLDER) }
        Files.releaseFolder(context, old)
        PluginFolders.noteOwn(context)
    }

    /** Whether [name] is what an automatic backup is called, an older one's `.json` too. */
    internal fun isBackup(name: String): Boolean = NAME.matches(name)

    /**
     * The log line for a failed backup, and its tap action.
     * - If Kolahal can't use the folder, the tap lets you pick the folder again.
     * - If the backup is too big, the line says what to make smaller, with no tap action. Nor is there one when the phone is
     *   out of memory or storage, or a database can't be read: another folder fixes none of these.
     */
    internal fun failure(e: Throwable): Pair<String, LogContext> {
        val why = if (e is OutOfMemoryError) "there isn't enough memory on the phone" else e.message ?: e.javaClass.simpleName
        val text = "Automatic backup failed\n" + why.replaceFirstChar(Char::uppercase)
        val elsewhere = e is Backup.TooBig || e is OutOfMemoryError || e is SQLiteException || e.message == Saving.FULL
        return if (elsewhere) text to LogContext.EMPTY
        else "$text\nTap to pick the folder" to LogContext.of(LogContext.RUN to "backup dir")
    }

    /** When the last backup was written, or null. */
    fun last(context: Context): Long? = prefs(context).getLong(KEY_LAST, 0L).takeIf { it > 0 }

    /** Whether the last backup is one called incomplete ([Saved.missing]). */
    fun lastIncomplete(context: Context): Boolean = prefs(context).getBoolean(KEY_LAST_INCOMPLETE, false)

    /** Schedules the backups that `backup.auto` asks for, or cancels them. */
    fun sync(context: Context) {
        val wm = WorkManager.getInstance(context)
        val days = when (Config.get(context)[Keys.BACKUP_AUTO]) {
            "daily" -> 1L
            "weekly" -> 7L
            else -> return wm.cancelUniqueWork(WORK).let { }
        }
        wm.enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<AutoBackupWorker>(days, TimeUnit.DAYS).build(),
        )
    }

    /**
     * A backup in the folder: its file's name, and the plugins whose database couldn't be copied into it. [held]: a damaged
     * database of Kolahal's is set aside ([DamagedDb.held]), so what was in it isn't in this backup.
     */
    class Saved(val name: String, val leftOut: List<String>, val held: Boolean) {
        /** Why the file is called incomplete, for the log, or null when it is complete. */
        val missing: String?
            get() = listOfNotNull(BackupZip.without(leftOut), DAMAGED.takeIf { held }).joinToString("\n").ifEmpty { null }
    }

    private const val DAMAGED =
        "${DamagedDb.WITHOUT}\nOlder backups are kept until you import one, or run '${DamagedDb.START_OVER}'"

    /**
     * Writes today's backup to the folder and deletes the oldest ones past `backup.keep`. One at a time: a second one
     * (`backup` typed while the automatic one is written) would take the first one's unfinished file away.
     *
     * A backup without some database has a name of its own, so it takes the place of no complete one: that may be the last
     * with the database in it. So does one made while a damaged database is set aside, and it deletes no older one.
     */
    @Synchronized
    fun backUp(context: Context): Saved {
        val tree =
            folder(context) ?: throw IllegalStateException("no backup folder: run 'backup dir'")
        val dir = DocumentFile.fromTreeUri(context, tree)
        if (dir == null || !dir.canWrite()) throw IllegalStateException("the backup folder can't be written: run 'backup dir'")
        // The zip is made whole before any file exists, so a backup too big to save leaves nothing behind.
        return BackupZip.make(context) { file, made ->
            // Asked once the backup is made: whatever it read from an empty database, this knows.
            val held = DamagedDb.held(context)
            val today = LocalDate.now()
            val saved = saveTo(
                dir,
                nameOf(today, incomplete = made.leftOut.isNotEmpty() || held, mine = mine(context, today)) { dir.listFiles().mapNotNull { it.name } },
                Config.get(context)[Keys.BACKUP_KEEP],
                deletesOld = !held,
                whole = { uri -> Files.sizeOf(context, uri).let { it == null || it == file.length() } },
            ) { uri -> Files.writeFile(context, uri, file) }
            prefs(context).edit {
                putLong(KEY_LAST, System.currentTimeMillis())
                putBoolean(KEY_LAST_INCOMPLETE, made.leftOut.isNotEmpty() || held)
                putString(KEY_LAST_NAME, saved)
            }
            Saved(saved, made.leftOut, held)
        }
    }

    /** The name of the backup of [today] that Kolahal here wrote to the folder it has now, or null when it wrote none. */
    private fun mine(context: Context, today: LocalDate): String? {
        val name = prefs(context).getString(KEY_LAST_NAME, null)
        // 1.17.1 and older kept only the time. What they wrote had no number.
            ?: last(context)?.let { "$START${Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()}.zip" }
        return name?.takeIf { dateOf(it) == "$START$today" }
    }

    /**
     * What a backup of the day [date] is called. [mine] is the name of the one that Kolahal here wrote that day: this takes its
     * place, with the same number. Without one, the plain name, or the next number when [there], the names in the folder,
     * has a backup of that day. That one isn't from here, so it stays.
     */
    internal fun nameOf(date: LocalDate, incomplete: Boolean, mine: String?, there: () -> List<String>): String {
        val day = "$START$date"
        val number = if (mine != null) numberOf(mine)
        else there().filter { NAME.matches(it) && dateOf(it) == day }.maxOfOrNull(::numberOf)?.plus(1) ?: 1
        return day + (if (number > 1) "-$number" else "") + (if (incomplete) INCOMPLETE else "") + ".zip"
    }

    /**
     * Writes [name], a zip, in [dir] with [write], then deletes the oldest backups past [keep] and an older version's
     * `.json` of the same day. It writes to a separate file first, so a failure leaves nothing new and loses nothing.
     * Writing directly over the day's earlier backup would empty it before the first byte. [whole] says whether a file
     * just written holds all of it, as far as its provider tells. With [deletesOld] false, no backup of an earlier day goes.
     */
    internal fun saveTo(
        dir: DocumentFile,
        name: String,
        keep: Int,
        deletesOld: Boolean = true,
        whole: (Uri) -> Boolean = { true },
        write: (Uri) -> Unit
    ): String {
        fun writeWhole(uri: Uri) {
            write(uri)
            if (!whole(uri)) throw IllegalStateException("$name wasn't saved whole")
        }

        val tempName = name.removeSuffix(".zip") + ".tmp.zip"
        dir.findFile(tempName)?.delete()
        val temp = dir.createFile(BackupZip.MIME, tempName)
            ?: throw IllegalStateException("can't create $name")
        try {
            writeWhole(temp.uri)
        } catch (e: Exception) {
            runCatching { temp.delete() }
            throw e
        }
        val earlier = dir.findFile(name)
        if ((earlier != null && !earlier.delete()) || !temp.renameTo(name)) {
            // The provider can't delete or rename, so write the file again under its name. Keep the copy until that is done.
            val file = dir.findFile(name) ?: dir.createFile(BackupZip.MIME, name)
            ?: throw IllegalStateException("can't create $name")
            try {
                writeWhole(file.uri)
            } catch (e: Exception) {
                // Part of a backup must not pass for one. The copy beside it is whole, and stays.
                runCatching { file.delete() }
                throw e
            }
            temp.delete()
        }
        // The new backup is in place: only now may another go.
        val files = dir.listFiles()
        val backups = files.filter { NAME.matches(it.name.orEmpty()) }.associateBy { it.name.orEmpty() }
        if (deletesOld) expired(
            backups.mapValues { it.value.length() },
            name,
            keep
        ).forEach { old -> runCatching { backups[old]?.delete() } }
        // What a backup of an earlier day left when Kolahal was stopped while it wrote.
        files.filter { f -> f.name.orEmpty().let { UNFINISHED.matches(it) && dateOf(it) < dateOf(name) } }
            .forEach { runCatching { it.delete() } }
        return name
    }

    /** The name of a backup or an unfinished one, up to its day: `kolahal-backup-2026-10-27`. */
    private fun dateOf(name: String): String = name.take(START.length + "2026-10-27".length)

    /** As [dateOf], with the number it has when the folder had another's of that day: `kolahal-backup-2026-10-27-2`. */
    private fun placeOf(name: String): String = name.substringBefore('.').removeSuffix(INCOMPLETE)

    /** That number, 1 without one. */
    private fun numberOf(name: String): Int = placeOf(name).removePrefix(dateOf(name)).removePrefix("-").toIntOrNull() ?: 1

    private fun isIncomplete(name: String): Boolean = name.substringBefore('.').endsWith(INCOMPLETE)

    /**
     * Returns the automatic backups to delete: those past the newest [keep].
     * - [sizes] maps each backup's name to the size it reads as. The names sort by date, whether `.json` or `.zip`.
     * - [written] counts as one of the backups kept. A `.json` with its day and number is replaced by it. One of its day with
     *   another number isn't from here ([nameOf]): it counts, and stays.
     * - A file that reads as empty doesn't count toward [keep]. An earlier failure could have left
     *   it, and it would push a real backup out.
     * - An empty file is not deleted just for being empty: a provider that reports no size makes
     *   every file read as empty.
     * - An incomplete backup counts only among the incomplete ones, and sends no complete one away. A complete one does
     *   away with every incomplete one of an earlier day, and with its own.
     */
    internal fun expired(sizes: Map<String, Long>, written: String, keep: Int): List<String> {
        var counted = 0
        return buildList {
            for (name in sizes.keys.filter(NAME::matches).sortedDescending()) {
                if (isIncomplete(name) != isIncomplete(written)) {
                    if (isIncomplete(name) && (dateOf(name) < dateOf(written) || placeOf(name) == placeOf(written))) add(name)
                    continue
                }
                when {
                    name == written -> counted++
                    placeOf(name) == placeOf(written) -> add(name)
                    counted >= keep && dateOf(name) != dateOf(written) -> add(name)
                    sizes.getValue(name) > 0 -> counted++
                }
            }
        }
    }
}

/** Writes an automatic backup. A failure becomes a line in the log that says how to fix it, and so does what a backup is without. */
class AutoBackupWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { AutoBackup.backUp(applicationContext) }.onSuccess { saved ->
            saved.missing?.let {
                LogRepository.get(applicationContext).add(LogKind.ERROR, "Automatic backup is incomplete\n$it")
            }
        }.onFailure {
            val (text, ctx) = AutoBackup.failure(it)
            LogRepository.get(applicationContext).add(LogKind.ERROR, text, ctx = ctx)
        }
        return Result.success()
    }
}
