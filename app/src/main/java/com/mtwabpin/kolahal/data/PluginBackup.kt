// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The backup for `backup.text()` ([com.mtwabpin.kolahal.script.HostApi.backupText]): the text Export everything
 * would write at this moment ([Backup.text]).
 *
 * Plugins run in the `:script` process, and a backup can't be made there:
 * - It reads the settings, aliases, apps and other preference files. A process reads each file once and then
 *   keeps its own copy, so `:script`'s copy may be hours old. Home's process makes every change, so its copy is
 *   the one Export everything writes. ([Config] and [com.mtwabpin.kolahal.apps.AppPrefs] are for the main
 *   process only, and the debug build refuses them elsewhere.)
 * - It reads what lives only in home's memory: the themes made in the theme builder, the user's own shaders and
 *   the widgets page.
 * So home makes it. `:script` asks [BackupProvider], in home's process, which makes the text and writes it to a
 * file in the app's cache, and answers with the file's name. The run reads the file and deletes it. A Binder call
 * carries about 1 MB at most, and a backup can be 64 MB ([com.mtwabpin.kolahal.script.Files.MAX_BACKUP_BYTES]).
 *
 * Code run in home's process (code typed at the prompt, a device test) makes it at once, as Export everything does.
 */
object PluginBackup {
    /** The method of [BackupProvider.call]. */
    internal const val METHOD = "backup.text"
    private const val KEY_FILE = "file"
    private const val KEY_TOO_BIG = "tooBig"
    private const val KEY_ERROR = "error"

    /** The folder in the cache where home leaves a backup for a run. Never in Android's backups. */
    private const val DIR = "plugin-backup"

    /** A file older than this, which no run took (its process died meanwhile), is deleted at the next call. */
    private const val STALE_MS = 10 * 60_000L

    /** Opened once home has read what a backup takes from its memory ([homeReady]). */
    private val ready = CountDownLatch(1)

    /** How long a call waits for a home that is starting. Reading the themes and the shaders takes much less. */
    private const val READY_MS = 10_000L

    /** Home's start calls this once the themes and the user's shaders are read: a backup made before would lack them. */
    fun homeReady() = ready.countDown()

    /** The file names home gives: a random id, so a run takes only the one it was given. */
    private val NAME = Regex("""[0-9a-f-]{36}\.json""")

    fun authority(context: Context) = "${context.packageName}.backup"

    private fun dir(context: Context) = File(context.cacheDir, DIR)

    /** The backup as Export everything would write it now. Throws [Backup.TooBig] when it is too big to import again. */
    fun text(context: Context): String =
        if (Singleton.inMainProcess) Backup(context).text() else fromHome(context)

    /**
     * Asks home's process for the backup ([BackupProvider]) and reads the file it wrote. Also from home's own
     * process, where the provider is called directly: a device test takes this way to check it.
     */
    internal fun fromHome(context: Context): String {
        val answer = context.contentResolver.call(Uri.parse("content://${authority(context)}"), METHOD, null, null)
            ?: throw IllegalStateException("Kolahal couldn't make the backup")
        answer.getString(KEY_TOO_BIG)?.let { throw Backup.TooBig(it) }
        answer.getString(KEY_ERROR)?.let { throw IllegalStateException("Kolahal couldn't make the backup\n$it") }
        val name = answer.getString(KEY_FILE)?.takeIf { NAME.matches(it) }
            ?: throw IllegalStateException("Kolahal couldn't make the backup")
        val file = File(dir(context), name)
        try {
            // Bytes first, then the text: one copy of each at a time, not a growing buffer.
            return file.readBytes().toString(Charsets.UTF_8)
        } finally {
            file.delete()
        }
    }

    /** Deletes the files no run took: their run's process died before it read them. Home calls this when it starts too. */
    internal fun sweep(context: Context) {
        val now = System.currentTimeMillis()
        dir(context).listFiles()?.filter { now - it.lastModified() > STALE_MS }?.forEach { it.delete() }
    }

    /**
     * In home's process: makes the backup and writes it to a file of its own, for one run to read ([fromHome]).
     * The answer names the file, or says why there is none. Nothing is thrown: a Binder call can't carry every error.
     */
    internal fun writeForRun(context: Context): Bundle = writeForRun(context, ready, READY_MS)

    /** [writeForRun], once [ready] is open. The call may be what starts home, and Android takes it before home's own start has run. */
    internal fun writeForRun(context: Context, ready: CountDownLatch, waitMs: Long): Bundle {
        if (!ready.await(waitMs, TimeUnit.MILLISECONDS)) return Bundle().apply { putString(KEY_ERROR, "Kolahal is still starting") }
        val folder = dir(context).apply { mkdirs() }
        sweep(context)
        val text = try {
            Backup(context).text()
        } catch (e: Backup.TooBig) {
            return Bundle().apply { putString(KEY_TOO_BIG, e.message.orEmpty()) }
        } catch (e: Exception) {
            return Bundle().apply { putString(KEY_ERROR, e.message ?: e.javaClass.simpleName) }
        } catch (_: OutOfMemoryError) {
            // Home's memory ran out making it: home goes on, and the run says so.
            return Bundle().apply { putString(KEY_ERROR, "There wasn't enough memory for a backup this big") }
        }
        val file = File(folder, "${java.util.UUID.randomUUID()}.json")
        val part = File(folder, file.name + ".part")
        return try {
            // Under another name until it is whole, so a run never reads half of it.
            part.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
            check(part.renameTo(file)) { "the backup can't be saved for the plugin" }
            Bundle().apply { putString(KEY_FILE, file.name) }
        } catch (e: Exception) {
            part.delete()
            Bundle().apply { putString(KEY_ERROR, e.message ?: e.javaClass.simpleName) }
        }
    }
}

/**
 * Home's side of [PluginBackup]: the one call `backup.text`, in home's process (no `android:process` in the manifest).
 * It isn't exported, so only Kolahal's own processes reach it, and it checks that the caller is Kolahal. It holds no
 * rows: everything but [call] refuses.
 */
class BackupProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        context?.let { runCatching { PluginBackup.sweep(it) } }
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != PluginBackup.METHOD) return null
        if (Binder.getCallingUid() != Process.myUid()) throw SecurityException("only Kolahal may ask for its backup")
        val context = context ?: return null
        return PluginBackup.writeForRun(context)
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0
}
