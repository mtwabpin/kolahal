// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.os.Build
import com.mtwabpin.kolahal.data.DamagedDb
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.data.ScriptRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

/**
 * The data files a plugin brings (its `@data` line), and the database that its setup makes of them. They can be large, so they
 * are files and never texts in memory, as the small files of [PluginPack] are.
 *
 * Each plugin has a folder by its id, in the part of the app's storage that is in no backup: a restored plugin is set up
 * again ([PluginSetup]). In it:
 * - `state.json`: what is known of its setup ([SetupState]).
 * - `files/<sha256>`: the data files, named by what is in them, so an update's are beside those in use.
 * - `data.db`: the data database, which every run of the plugin has as `data` ([RunDb]), and only reads.
 * - `building.db`: the one a setup is making. It takes the place of `data.db` when the setup has ended well ([finish]).
 * - `running`: the setup that goes on ([begin]).
 * - `step.json`: what a setup that goes on is at ([SetupStep]).
 *
 * Both processes use it. The state is changed by one at a time ([change]). A file is only ever put in place whole, by its
 * name, and what is in one never changes, so a run that has the old database open goes on reading it.
 */
internal object PluginDataFiles {
    /** The most of one data file, and of all of a plugin's. */
    const val MAX_FILE = 64L * 1024 * 1024
    const val MAX_BYTES = 256L * 1024 * 1024
    const val MAX_FILES = 20

    /** The largest file `db.read` gives as a text. */
    const val MAX_READ = 4 * 1024 * 1024

    /** The most that the data database holds. */
    const val MAX_DB = 512L * 1024 * 1024

    /** Where they are in a plugin's folder in the shared repository, and in its zip. */
    const val DATA_FILES = "data/"

    private const val FOLDER = "plugin-data"
    private const val LOCK = "plugin-data.lock"
    private const val STATE = "state.json"
    private const val STEP = "step.json"
    private const val RUNNING = "running"
    private const val FILES = "files"
    private const val DB = "data.db"
    private const val BUILDING = "building.db"
    private const val PART = ".part"
    private const val ASIDE = ".aside-"

    /** How long what was cleared is kept for Undo, which is offered for a few seconds. */
    private const val ASIDE_MS = 10 * 60_000L

    /** What a setup was writing and hasn't touched for this long is left over: its process was killed. */
    private const val LEFT_MS = 60 * 60_000L

    /** What the phone must have left over beside a file that is downloaded. */
    private const val ROOM = 32L * 1024 * 1024
    private const val BUFFER = 64 * 1024

    private val NAME = Regex("[a-z0-9][a-z0-9-]{0,39}\\.(json|jsonl)")

    /** Whether a data file can be called [name]: as a web file, with `.json` or `.jsonl`. */
    fun isData(name: String): Boolean = NAME.matches(name)

    /** Whether a plugin can bring files of these [sizes], by name. */
    fun fits(sizes: Map<String, Long>): Boolean =
        sizes.size <= MAX_FILES && sizes.all { isData(it.key) && it.value in 1..MAX_FILE } && sizes.values.sum() <= MAX_BYTES

    private fun root(context: Context) = File(context.noBackupFilesDir, FOLDER)
    private fun folder(context: Context, id: Long) = File(root(context), id.toString())

    /** The database that runs read. It is there once a setup made one. */
    fun database(context: Context, id: Long): File = File(folder(context, id), DB)

    /** The database that a setup writes. */
    fun building(context: Context, id: Long): File = File(folder(context, id), BUILDING)

    /** Where the data file [f] is, there or not. */
    fun file(context: Context, id: Long, f: DataFile): File = File(File(folder(context, id), FILES), f.sha256)

    /** Those of [files] that aren't on the phone yet. */
    fun missing(context: Context, id: Long, files: List<DataFile>): List<DataFile> =
        files.filter { file(context, id, it).length() != it.size }.distinctBy { it.sha256 }

    /** What a plugin's data takes on the phone, in bytes: its database and its files. */
    fun bytes(context: Context, id: Long): Long = folder(context, id).let { folder ->
        (listOf(File(folder, DB)) + File(folder, FILES).listFiles().orEmpty()).sumOf { it.length() }
    }

    // ---- the state -------------------------------------------------------------------------

    private var channel: FileChannel? = null

    /** Runs [block] while neither process changes a state. The lock file stays open: closing it would drop the lock of another. */
    private fun <T> locked(context: Context, block: () -> T): T = synchronized(this) {
        val open = channel ?: RandomAccessFile(File(context.noBackupFilesDir, LOCK), "rw").channel.also { channel = it }
        val lock = open.lock()
        try {
            block()
        } finally {
            lock.release()
        }
    }

    fun state(context: Context, id: Long): SetupState =
        runCatching { File(folder(context, id), STATE).readText() }.getOrNull()?.let(SetupState::decode) ?: SetupState()

    /** Changes the state of the plugin [id]. One that has no folder gets one only with [make]: a plugin may be deleted while its setup goes on. */
    private fun change(context: Context, id: Long, make: Boolean = false, to: (SetupState) -> SetupState) = locked(context) {
        if (!make && !folder(context, id).isDirectory) return@locked
        val now = state(context, id)
        val next = to(now)
        if (next != now || make) Saving.file(File(folder(context, id), STATE), next.encode())
    }

    /**
     * The plugin [id] has these data [files] from now on: it was installed, updated or imported. Nothing is downloaded here,
     * and the data in use stays until the setup has ended ([PluginSetup.due]).
     */
    fun want(context: Context, id: Long, files: List<DataFile>) {
        if (files.isEmpty() && !folder(context, id).isDirectory) return
        change(context, id, make = true) { it.copy(wanted = files) }
    }

    /**
     * A setup of the plugin [id] begins: what one before it left goes. Returns what [finish] knows it by. Its data may be
     * cleared or the plugin deleted while it goes on, and then what it did counts for nothing.
     */
    fun begin(context: Context, id: Long): String {
        dropBuilding(context, id)
        clearStep(context, id)
        val name = UUID.randomUUID().toString()
        locked(context) { File(folder(context, id).also { it.mkdirs() }, RUNNING).writeText(name) }
        return name
    }

    private fun goesOn(folder: File, setup: String) = runCatching { File(folder, RUNNING).readText() }.getOrNull() == setup

    /** The setup of [stamp] failed because of [why]. The data in use stays. */
    fun failed(context: Context, id: Long, stamp: String, why: String) {
        change(context, id) { it.copy(failed = SetupState.Failure(stamp, why, System.currentTimeMillis())) }
        dropBuilding(context, id)
    }

    /**
     * The setup [setup] ([begin]), of [stamp], ended well, and used [files]: what it built is the plugin's data from now on.
     * The files that only the version before had go.
     */
    fun finish(context: Context, id: Long, setup: String, stamp: String, files: List<DataFile>) {
        val built = building(context, id)
        val db = database(context, id)
        if (built.exists()) {
            // Its journal was in memory, so nothing of it is anywhere else. All of it is on the disk before it takes its place.
            RandomAccessFile(built, "rw").use { it.fd.sync() }
            // SQLite of Android 10 and older can't begin a transaction beside a database that it can't write to.
            if (Build.VERSION.SDK_INT >= 30) built.setReadOnly()
        }
        locked(context) {
            val folder = folder(context, id)
            if (!goesOn(folder, setup)) throw IOException("Its data was cleared meanwhile")
            if (built.exists()) {
                if (!built.renameTo(db)) throw IOException("The data can't be put in place")
            } else db.delete()
            val next = state(context, id).copy(current = files, done = stamp, failed = null)
            Saving.file(File(folder, STATE), next.encode())
            File(folder, RUNNING).delete()
            val used = (next.current + next.wanted).mapTo(HashSet()) { it.sha256 }
            File(folder, FILES).listFiles().orEmpty().filter { it.name !in used }.forEach { it.delete() }
        }
        clearStep(context, id)
    }

    /** Takes away what a setup had built so far. */
    fun dropBuilding(context: Context, id: Long) {
        folder(context, id).listFiles().orEmpty().filter { it.name.startsWith(BUILDING) }.forEach { it.delete() }
    }

    fun step(context: Context, id: Long): SetupStep? =
        runCatching { File(folder(context, id), STEP).readText() }.getOrNull()?.let(SetupStep::decode)

    /** Says what the setup of [id] is at. A step that can't be written is only not seen. */
    fun setStep(context: Context, id: Long, step: SetupStep) {
        runCatching { File(folder(context, id), STEP).takeIf { it.parentFile?.isDirectory == true }?.writeText(step.encode()) }
    }

    fun clearStep(context: Context, id: Long) {
        File(folder(context, id), STEP).delete()
    }

    // ---- the files -------------------------------------------------------------------------

    /** Opens an address in place of the network, for tests. Null: the network. */
    @androidx.annotation.VisibleForTesting
    @Volatile
    internal var reader: ((String) -> InputStream)? = null

    /** A data file may take as long as the setup has: only a connection that stands still ends it. */
    private val client by lazy { Net.client.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).build() }

    /**
     * Downloads the data file [f] of the plugin [id], part by part to the disk. [going] is told how many bytes came each
     * time, and throws to stop it. A file that isn't the one the plugin list names is refused, and nothing of it stays.
     */
    fun download(context: Context, id: Long, f: DataFile, going: (Int) -> Unit) {
        val url = f.url ?: throw IOException("${f.name} isn't on this phone")
        if (context.noBackupFilesDir.usableSpace < f.size + ROOM) throw IOException(Saving.FULL)
        fun keep(input: InputStream) {
            val got = take(context, id, f.name, input, going)
            if (got.sha256 != f.sha256) {
                file(context, id, got).delete()
                throw IOException("${f.name} doesn't match the plugin list")
            }
        }
        reader?.let { return it(url).use(::keep) }
        client.newCall(ScriptCatalog.request(url)).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("${f.name} can't be downloaded\nHTTP ${resp.code} from ${resp.request.url.host}")
            resp.body.byteStream().use(::keep)
        }
    }

    /** Writes what [input] gives to the plugin [id]'s data files, as the file [name]. Returns what it is. */
    fun take(context: Context, id: Long, name: String, input: InputStream, going: (Int) -> Unit = {}): DataFile {
        val files = File(folder(context, id), FILES)
        files.mkdirs()
        val part = File(files, "${parts.incrementAndGet()}-${android.os.Process.myPid()}$PART")
        try {
            val sha = MessageDigest.getInstance("SHA-256")
            var size = 0L
            FileOutputStream(part).use { out ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    going(n)
                    size += n
                    if (size > MAX_FILE) throw IOException("$name is over ${MAX_FILE / (1024 * 1024)} MB")
                    sha.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
                out.fd.sync()
            }
            if (size == 0L) throw IOException("$name is empty")
            val got = DataFile(name, size, sha.digest().joinToString("") { "%02x".format(it) })
            if (!part.renameTo(file(context, id, got))) throw IOException("$name can't be saved")
            return got
        } catch (e: IOException) {
            throw RunFiles.plain(e)
        } finally {
            part.delete()
        }
    }

    private val parts = AtomicInteger()

    /** The text of the data file [name] of the plugin [id], for `db.read`. [setup]: in a setup, which has the files of the version installed. */
    fun read(context: Context, id: Long, name: String, setup: Boolean): String {
        // The setup of an update takes the old file away in between: then the new one is there.
        repeat(2) {
            val f = find(context, id, name, setup) ?: throw IllegalStateException("$name isn't on this phone yet")
            require(f.size <= MAX_READ) { "db.read: $name is over ${MAX_READ / (1024 * 1024)} MB\nLoad it into a table in the setup, with db.load" }
            val text = runCatching { file(context, id, f).readText() }.getOrNull()
            if (text != null) return text.removePrefix("\uFEFF")
        }
        throw IllegalStateException("$name can't be read")
    }

    /** The data file [name] of the plugin [id], or null when it isn't here. */
    fun find(context: Context, id: Long, name: String, setup: Boolean): DataFile? =
        state(context, id).let { if (setup) it.wanted else it.current }.firstOrNull { it.name == name && file(context, id, it).exists() }

    // ---- with the plugin -------------------------------------------------------------------

    /** The data of a plugin that [clear] moved aside, for [restore]. */
    class Aside internal constructor(internal val folder: File, val bytes: Long)

    private val asides = AtomicInteger()

    /**
     * Takes all data of the plugin [id] away: it has to be set up again. [keepWanted]: which files its version has stays
     * known, as after Clear data. Returns what puts it back, or null when it had none. A setup that goes on has lost its
     * folder then, and ends without a result.
     */
    fun clear(context: Context, id: Long, keepWanted: Boolean): Aside? = locked(context) {
        val folder = folder(context, id)
        if (!folder.isDirectory) return@locked null
        val state = state(context, id)
        val bytes = bytes(context, id)
        // One that was never set up and has no files has nothing to clear.
        if (keepWanted && state.done == null && bytes == 0L) return@locked null
        val aside = File(root(context), "$id$ASIDE${System.currentTimeMillis()}-${asides.incrementAndGet()}")
        if (!folder.renameTo(aside)) throw IOException("The data can't be cleared")
        if (keepWanted) {
            // A file that no address is known of comes back only with another import, so it stays.
            val own = state.wanted.filter { it.url == null }
            for (f in own) File(File(aside, FILES), f.sha256).takeIf { it.exists() }?.let { from ->
                val to = file(context, id, f).also { it.parentFile?.mkdirs() }
                if (!from.renameTo(to)) from.copyTo(to, overwrite = true)
            }
            Saving.file(File(folder, STATE), SetupState(wanted = state.wanted).encode())
        }
        later.launch {
            delay(ASIDE_MS.milliseconds)
            locked(context) { aside.deleteRecursively() }
        }
        Aside(aside, bytes)
    }

    private val later = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Puts back what [clear] took, in place of what is there now. False when it is no longer kept. */
    fun restore(context: Context, id: Long, aside: Aside): Boolean = locked(context) {
        if (!aside.folder.isDirectory) return@locked false
        val folder = folder(context, id)
        // The files that stayed behind belong to it.
        File(folder, FILES).listFiles().orEmpty().forEach { f ->
            val to = File(File(aside.folder, FILES), f.name)
            if (!to.exists()) {
                to.parentFile?.mkdirs()
                f.renameTo(to)
            }
        }
        folder.deleteRecursively()
        aside.folder.renameTo(folder)
    }

    /** Deletes all there is of the plugin [id], but for [except]. A run that has the database open reads it to its end. */
    fun delete(context: Context, id: Long, except: Aside? = null) = locked(context) {
        root(context).listFiles().orEmpty()
            .filter { idOf(it) == id && it != except?.folder }
            .forEach { it.deleteRecursively() }
    }

    private fun idOf(folder: File): Long? = folder.name.substringBefore(ASIDE).toLongOrNull()

    /** The highest id that has a folder here, of a deleted plugin too, or 0: the next plugin must not get it. */
    fun highestId(context: Context): Long = root(context).listFiles().orEmpty().mapNotNull(::idOf).maxOrNull() ?: 0L

    /**
     * Deletes what nobody uses any more: the data of plugins that are gone or have no data any more, and what an earlier process
     * kept for an Undo. Home calls this when it starts. As in [PluginDb.sweep], nothing goes while kolahal.db is set aside.
     */
    fun sweep(context: Context) {
        val scripts = ScriptRepository.get(context)
        for (folder in root(context).listFiles().orEmpty()) {
            val id = idOf(folder) ?: continue
            val plugin = scripts.byId(id)
            if (DamagedDb.held(context, DamagedDb.MAIN)) return
            if (plugin == null || !PluginSetup.needed(plugin.parsed)) delete(context, id)
            else if (ASIDE in folder.name) locked(context) { folder.deleteRecursively() }
            else (File(folder, FILES).listFiles().orEmpty().filter { it.name.endsWith(PART) } + folder.listFiles().orEmpty().filter { it.name.startsWith(BUILDING) })
                .filter { it.lastModified() < System.currentTimeMillis() - LEFT_MS }.forEach { it.delete() }
        }
    }
}
