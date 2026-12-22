// LAST_UPDATED: [2026-12-22 Tue 23:45]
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
import com.mtwabpin.kolahal.script.RunFiles
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The backup for a plugin's `backup.text()`, `backup.zip()` and `backup.files()`: what Export everything would write
 * at this moment, as its text alone ([Backup.text]), as the zip, or as the zip's parts ([BackupZip]).
 *
 * Plugins run in the `:script` process, and a backup can't be made there:
 * - It reads the settings, aliases, apps and other preference files. A process reads each file once and then
 *   keeps its own copy, so `:script`'s copy may be hours old. Home's process makes every change, so its copy is
 *   the one Export everything writes. ([Config] and [com.mtwabpin.kolahal.apps.AppPrefs] are for the main
 *   process only, and the debug build refuses them elsewhere.)
 * - It reads what lives only in home's memory: the themes made in the theme builder, the user's own shaders and
 *   the widgets page.
 * So home makes it. `:script` asks [BackupProvider], in home's process, which writes the backup to the app's cache
 * and answers with the file's name. The run reads or moves the file, so none stays. A Binder call carries about 1 MB
 * at most, and a backup's text alone can be 64 MB ([com.mtwabpin.kolahal.script.Files.MAX_BACKUP_BYTES]).
 *
 * Code run in home's process (code typed at the prompt, a device test) makes it at once, as Export everything does.
 */
object PluginBackup {
    /** The methods of [BackupProvider.call]. */
    internal const val METHOD = "backup.text"
    internal const val METHOD_ZIP = "backup.zip"
    internal const val METHOD_FILES = "backup.files"
    private const val KEY_FILE = "file"
    private const val KEY_NAMES = "names"
    private const val KEY_LEFT_OUT = "leftOut"
    private const val KEY_TOO_BIG = "tooBig"
    private const val KEY_ERROR = "error"

    /** The folder in the cache where home leaves a backup for a run. Never in Android's backups. */
    private const val DIR = "plugin-backup"

    /** A file older than this, which no run took (its process died meanwhile), is deleted at the next call. */
    private const val STALE_MS = 10 * 60_000L

    /** The most a run may keep at once, so the most it gets of a backup. */
    private const val MAX_RUN = RunFiles.MAX_RUN

    /** Opened once home has read what a backup takes from its memory ([homeReady]). */
    private val ready = CountDownLatch(1)

    /** How long a call waits for a home that is starting. Reading the themes and the shaders takes much less. */
    private const val READY_MS = 10_000L

    /** Home's start calls this once the themes and the user's shaders are read: a backup made before would lack them. */
    fun homeReady() = ready.countDown()

    /** The file names home gives: a random id, so a run takes only the one it was given. */
    private val NAME = Regex("""[0-9a-f-]{36}\.json""")
    private val ZIP_NAME = Regex("""[0-9a-f-]{36}\.zip""")
    private val FOLDER_NAME = Regex("""[0-9a-f-]{36}""")

    fun authority(context: Context) = "${context.packageName}.backup"

    private fun dir(context: Context) = File(context.cacheDir, DIR)

    /** The backup as Export everything would write it now. Throws [Backup.TooBig] when it is too big to import again. */
    fun text(context: Context): String =
        if (Singleton.inMainProcess) Backup(context).text() else fromHome(context)

    /**
     * Writes the backup's zip, as Export everything would now, to [to], a file of the run. Returns the plugins whose
     * database couldn't be copied, by name ([BackupZip.Made.leftOut]): the zip is without them, and the run must be told.
     * Throws [Backup.TooBig] as [text] does, and also when the zip is more than a run may keep ([MAX_RUN]). A backup to a
     * file or a folder has no such limit.
     *
     * Not while the run is in a transaction of its own database: the copy waits for it, and then leaves it out.
     */
    fun zip(context: Context, to: File): List<String> =
        if (Singleton.inMainProcess) BackupZip.make(context) { file, made ->
            fits(listOf(file))
            move(file, to)
            made.leftOut
        } else zipFromHome(context, to)

    /**
     * Writes the backup's parts, each to a file that [create] makes for the run. Their names are those in the zip:
     * `kolahal.json` first, then `databases/weight.db` and so on, the same from one backup to the next. The databases left
     * out are in [BackupZip.Made.leftOut]. As [zip] otherwise: the limit is for all the parts together.
     */
    fun files(context: Context, create: () -> File): BackupZip.Made =
        if (Singleton.inMainProcess) BackupZip.work(context) { folder -> handOver(BackupZip.parts(context, folder), create) }
        else filesFromHome(context, create)

    /**
     * Asks home's process for the backup's text ([BackupProvider]) and reads the file it wrote. Also from home's own
     * process, where the provider is called directly: a device test takes this way to check it.
     */
    internal fun fromHome(context: Context): String {
        val file = File(dir(context), ask(context, METHOD, NAME).getString(KEY_FILE)!!)
        try {
            // Bytes first, then the text: one copy of each at a time, not a growing buffer.
            return file.readBytes().toString(Charsets.UTF_8)
        } finally {
            file.delete()
        }
    }

    /** [zip] by way of home's process, as [fromHome]. */
    internal fun zipFromHome(context: Context, to: File): List<String> {
        val answer = ask(context, METHOD_ZIP, ZIP_NAME)
        val file = File(dir(context), answer.getString(KEY_FILE)!!)
        try {
            fits(listOf(file))
            move(file, to)
        } finally {
            file.delete()
        }
        return leftOut(answer)
    }

    /** [files] by way of home's process, as [fromHome]. */
    internal fun filesFromHome(context: Context, create: () -> File): BackupZip.Made {
        val answer = ask(context, METHOD_FILES, FOLDER_NAME)
        val folder = File(dir(context), answer.getString(KEY_FILE)!!)
        try {
            val parts = answer.getStringArray(KEY_NAMES).orEmpty().map { BackupZip.Part(it, File(folder, it.substringAfterLast('/'))) }
            return handOver(BackupZip.Made(parts, leftOut(answer)), create)
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun leftOut(answer: Bundle): List<String> = answer.getStringArray(KEY_LEFT_OUT).orEmpty().toList()

    /** Home's answer to [method], which names a file or a folder of the form [name]. Throws what kept home from it. */
    private fun ask(context: Context, method: String, name: Regex): Bundle {
        val answer = context.contentResolver.call(Uri.parse("content://${authority(context)}"), method, null, null)
            ?: throw IllegalStateException("Kolahal couldn't make the backup")
        answer.getString(KEY_TOO_BIG)?.let { throw Backup.TooBig(it) }
        answer.getString(KEY_ERROR)?.let { throw IllegalStateException("Kolahal couldn't make the backup\n$it") }
        if (answer.getString(KEY_FILE)?.let(name::matches) != true) throw IllegalStateException("Kolahal couldn't make the backup")
        return answer
    }

    /** [made] with each part moved to a file of the run. */
    private fun handOver(made: BackupZip.Made, create: () -> File): BackupZip.Made {
        fits(made.parts.map { it.file })
        return BackupZip.Made(made.parts.map { part -> BackupZip.Part(part.name, create().also { move(part.file, it) }) }, made.leftOut)
    }

    /** Throws when [files] are more than a run may keep. */
    private fun fits(files: List<File>) {
        val mb = files.sumOf { it.length() } / (1024 * 1024)
        val most = MAX_RUN / (1024 * 1024)
        if (mb >= most) throw Backup.TooBig("the backup is $mb MB, more than the $most MB a plugin can take\nA backup to a folder has no such limit")
    }

    /** Moves [from] to [to], in place of what is there. */
    private fun move(from: File, to: File) {
        if (from.renameTo(to)) return
        from.copyTo(to, overwrite = true)
        from.delete()
    }

    /** Deletes the files no run took: their run's process died before it read them. Home calls this when it starts too. */
    internal fun sweep(context: Context) {
        val now = System.currentTimeMillis()
        dir(context).listFiles()?.filter { now - it.lastModified() > STALE_MS }?.forEach { it.deleteRecursively() }
    }

    /** In home's process: does what [method] asks, for one run. Null for a method there isn't. */
    internal fun answer(context: Context, method: String): Bundle? = when (method) {
        METHOD -> writeForRun(context)
        METHOD_ZIP -> zipForRun(context)
        METHOD_FILES -> filesForRun(context)
        else -> null
    }

    /**
     * Makes the backup's text and writes it to a file of its own, for one run to read ([fromHome]). The answer names
     * the file, or says why there is none. Nothing is thrown: a Binder call can't carry every error.
     */
    internal fun writeForRun(context: Context): Bundle = writeForRun(context, ready, READY_MS)

    /** [writeForRun], once [ready] is open. The call may be what starts home, and Android takes it before home's own start has run. */
    internal fun writeForRun(context: Context, ready: CountDownLatch, waitMs: Long): Bundle = forRun(context, ready, waitMs) { folder ->
        val text = Backup(context).text()
        val file = File(folder, "${UUID.randomUUID()}.json")
        try {
            file.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        Bundle().apply { putString(KEY_FILE, file.name) }
    }

    /** As [writeForRun], the zip, for [zipFromHome]. */
    private fun zipForRun(context: Context): Bundle = forRun(context, ready, READY_MS) { folder ->
        val file = File(folder, "${UUID.randomUUID()}.zip")
        val without = BackupZip.make(context) { zip, made ->
            move(zip, file)
            made.leftOut
        }
        Bundle().apply {
            putString(KEY_FILE, file.name)
            putStringArray(KEY_LEFT_OUT, without.toTypedArray())
        }
    }

    /** As [writeForRun], the parts in a folder of their own, for [filesFromHome]. */
    private fun filesForRun(context: Context): Bundle = forRun(context, ready, READY_MS) { folder ->
        val own = File(folder, UUID.randomUUID().toString())
        val made = try {
            BackupZip.parts(context, own)
        } catch (e: Throwable) {
            own.deleteRecursively()
            throw e
        }
        Bundle().apply {
            putString(KEY_FILE, own.name)
            putStringArray(KEY_NAMES, made.parts.map { it.name }.toTypedArray())
            putStringArray(KEY_LEFT_OUT, made.leftOut.toTypedArray())
        }
    }

    /** Runs [write] with the folder a run finds it in. Whatever keeps it from a backup becomes the answer. */
    private fun forRun(context: Context, ready: CountDownLatch, waitMs: Long, write: (File) -> Bundle): Bundle {
        if (!ready.await(waitMs, TimeUnit.MILLISECONDS)) return Bundle().apply { putString(KEY_ERROR, "Kolahal is still starting") }
        val folder = dir(context).apply { mkdirs() }
        sweep(context)
        return try {
            write(folder)
        } catch (e: Backup.TooBig) {
            Bundle().apply { putString(KEY_TOO_BIG, e.message.orEmpty()) }
        } catch (e: Exception) {
            Bundle().apply { putString(KEY_ERROR, e.message ?: e.javaClass.simpleName) }
        } catch (_: OutOfMemoryError) {
            // Home's memory ran out making it: home goes on, and the run says so.
            Bundle().apply { putString(KEY_ERROR, "There wasn't enough memory for a backup this big") }
        }
    }
}

/**
 * Home's side of [PluginBackup]: its three calls (`backup.text`, `.zip` and `.files`), in home's process (no `android:process` in the manifest).
 * It isn't exported, so only Kolahal's own processes reach it, and it checks that the caller is Kolahal. It holds no
 * rows: everything but [call] refuses.
 */
class BackupProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        context?.let {
            runCatching { PluginBackup.sweep(it) }
            // What a backup or an import left when home was stopped in the middle of it.
            runCatching { BackupZip.sweep(it) }
        }
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (Binder.getCallingUid() != Process.myUid()) throw SecurityException("only Kolahal may ask for its backup")
        val context = context ?: return null
        return PluginBackup.answer(context, method)
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0
}
