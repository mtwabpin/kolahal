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
 * - `files/<sha256>`: the data files, named by what is in them, so an update's are beside those in use. `<sha256>.part` is one
 *   whose download was cut short: the next goes on from there.
 * - `data.db`: the data database, which every run of the plugin has as `data` ([RunDb]), and only reads.
 * - `building.db`: the one a setup is making. It takes the place of `data.db` when the setup has ended well ([finish]).
 * - `running`: the setup that goes on ([begin]).
 * - `step.json`: what a setup that goes on is at ([SetupStep]).
 *
 * Beside it, `<id>.aside-…` has what Undo puts back: what was cleared ([clear]), or what an update replaced ([keepOld]).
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

    /** After [ASIDE], what an update by hand replaces ([keepOld]). */
    private const val OLD = "old-"

    /** How long what was cleared or replaced is kept for Undo, which is offered for a few seconds. */
    private const val ASIDE_MS = 10 * 60_000L

    /** What a setup was writing and hasn't touched for this long is left over: its process was killed. */
    private const val LEFT_MS = 60 * 60_000L

    /** How long a download that was cut short waits for the next one. */
    private const val PART_MS = 7 * 24 * 60 * 60_000L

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

    /** Those of [files] that aren't on the phone yet, or that you asked for anew ([SetupState.again]). */
    fun missing(context: Context, id: Long, files: List<DataFile>): List<DataFile> {
        val since = state(context, id).again
        return files.filter { f -> file(context, id, f).let { it.length() != f.size || since != null && it.lastModified() < since } }.distinctBy { it.sha256 }
    }

    /** What a plugin's data takes on the phone, in bytes: its files, and the database that its setup made of them. */
    data class Bytes(val files: Long, val made: Long) {
        val all: Long get() = files + made
    }

    fun bytes(context: Context, id: Long): Bytes = folder(context, id).let { folder ->
        Bytes(File(folder, FILES).listFiles().orEmpty().sumOf { it.length() }, File(folder, DB).length())
    }

    /**
     * Download again on the Stored data page of the plugin [id]: its setup is due, and downloads every file anew. The data in use
     * stays until that has ended, and so does what the plugin saved itself. With [on] false, that isn't wanted any more.
     */
    fun again(context: Context, id: Long, on: Boolean) = change(context, id) { it.copy(again = if (on) System.currentTimeMillis() else null) }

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

    fun state(context: Context, id: Long): SetupState {
        val state = runCatching { File(folder(context, id), STATE).readText() }.getOrNull()?.let(SetupState::decode) ?: SetupState()
        return if (state.current.all { file(context, id, it).exists() }) state else state.copy(lost = true)
    }

    /** Changes the state of the plugin [id]. One that has no folder gets one only with [make]: a plugin may be deleted while its setup goes on. */
    private fun change(context: Context, id: Long, make: Boolean = false, to: (SetupState) -> SetupState) = locked(context) {
        if (!make && !folder(context, id).isDirectory) return@locked
        val now = state(context, id)
        val next = to(now)
        if (next != now || make) Saving.file(File(folder(context, id), STATE), next.encode())
    }

    /**
     * The plugin [id] has these data [files] from now on: it was installed, updated or imported. Nothing is downloaded here,
     * and the data in use stays until the setup has ended ([PluginSetup.due]). [of]: the version in the plugin list they are from.
     * [auto]: the version before ran, so the setup starts by itself, also when it is the first ([SetupState.auto]).
     */
    fun want(context: Context, id: Long, files: List<DataFile>, of: String? = null, auto: Boolean = false) {
        if (files.isEmpty() && !auto && !folder(context, id).isDirectory) return
        change(context, id, make = true) { it.copy(wanted = files, of = of, auto = auto || it.auto) }
    }

    /**
     * Before an update that brings the first setup of the plugin [id], which ran so far: that the setup starts by itself is on
     * the storage before the new code is. [of]: the version installed now. If Kolahal ends before [want], the list is asked for
     * the files, as those known are of another version ([PluginSetup.stale]).
     */
    fun expect(context: Context, id: Long, of: String) = change(context, id, make = true) { it.copy(of = it.of ?: of, auto = true) }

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

    /**
     * The setup of [stamp] that just began ([begin]) counts as failed until its end is known: if its process ends in the middle,
     * nobody else could say so. Returns what there was, for [stopped]. Only for the plugin's code: a download whose process ends
     * goes on where it was, and it wasn't the plugin that ended it.
     */
    fun began(context: Context, id: Long, stamp: String): SetupState.Failure? {
        var before: SetupState.Failure? = null
        change(context, id) {
            before = it.failed
            val same = it.failed?.takeIf { f -> f.stamp == stamp }
            it.copy(failed = SetupState.Failure(stamp, PluginSetup.DIED, System.currentTimeMillis(), (same?.deaths ?: 0) + 1, same?.said == true))
        }
        return before
    }

    /** You start the setup of the plugin [id]: those before it that ended with their process don't count any more. */
    fun anew(context: Context, id: Long) = change(context, id) { it.copy(failed = it.failed?.copy(deaths = 0, said = false)) }

    /** The log is about to say that the setup of [stamp] keeps ending with its process. Whether it hasn't yet. */
    fun say(context: Context, id: Long, stamp: String): Boolean {
        var first = false
        change(context, id) {
            val failed = it.failed?.takeIf { f -> f.stamp == stamp && !f.said } ?: return@change it
            first = true
            it.copy(failed = failed.copy(said = true))
        }
        return first
    }

    /** Whatever the last setup failed of is still so: the next try by itself waits as long as after another failure. */
    fun stillFailed(context: Context, id: Long) = change(context, id) { it.copy(failed = it.failed?.copy(at = System.currentTimeMillis())) }

    /** The setup [setup] was stopped: that is no failure, so [before] counts again. */
    fun stopped(context: Context, id: Long, setup: String, before: SetupState.Failure?) {
        runCatching { change(context, id) { if (goesOn(folder(context, id), setup)) it.copy(failed = before) else it } }
    }

    /**
     * The setup [setup] ([begin], null before that) of [stamp] failed because of [why]. The data in use stays. This may be for
     * want of room, so what was built goes first, and a state that can't be written is no other failure. Returns false, and
     * changes nothing, when the setup counts for nothing any more.
     */
    fun failed(context: Context, id: Long, setup: String?, stamp: String, why: String, deaths: Int = 0): Boolean {
        fun over() = setup != null && !goesOn(folder(context, id), setup)
        if (over()) return false
        dropBuilding(context, id)
        runCatching {
            change(context, id) { if (over()) it else it.copy(failed = SetupState.Failure(stamp, why, System.currentTimeMillis(), deaths, deaths > 0 && it.failed?.said == true)) }
        }
        return true
    }

    /**
     * The setup [setup] ([begin]), of [stamp], ended well, and used [files]: what it built is the plugin's data from now on.
     * The database before it and the files that only the version before had go, or to where Undo finds them ([keepOld]).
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
            val now = state(context, id)
            // A phone that is almost full keeps nothing: Undo sets the plugin up again then, if the list still has its files.
            val old = old(context, id)?.takeIf { it.state.done == now.done && !it.db.exists() && folder.usableSpace >= ROOM }
            val kept = old != null && db.exists() && db.renameTo(old.db)
            if (built.exists()) {
                if (!built.renameTo(db)) {
                    if (kept) old?.db?.renameTo(db)
                    throw IOException("The data can't be put in place")
                }
            } else db.delete()
            val next = now.copy(current = files, done = stamp, failed = null, auto = false, again = null)
            Saving.file(File(folder, STATE), next.encode())
            File(folder, RUNNING).delete()
            val used = names(next)
            val oldFiles = old?.let { names(it.state) }.orEmpty()
            for (f in File(folder, FILES).listFiles().orEmpty()) {
                if (f.name.removeSuffix(PART) in used) continue
                if (old == null || f.name !in oldFiles || !f.renameTo(old.file(f.name))) f.delete()
            }
        }
        clearStep(context, id)
    }

    private fun names(state: SetupState) = (state.current + state.wanted).mapTo(HashSet()) { it.sha256 }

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

    /** What a server gives of a file: [input], which begins at the byte [from] of it. -1 when it can't go on where it was asked to. */
    internal class Reply(val input: InputStream, val from: Long)

    /** Opens an address at a byte in place of the network, for tests. Null: the network. */
    @androidx.annotation.VisibleForTesting
    @Volatile
    internal var reader: ((String, Long) -> Reply)? = null

    /** A data file may take as long as the setup has: only a connection that stands still ends it. */
    private val client by lazy { Net.client.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).build() }

    /**
     * Downloads the data file [f] of the plugin [id] to the disk. One that was cut short goes on where it was, if the server can.
     * [going] is told how many bytes there are more each time, and throws to stop it. A file that isn't the one the plugin list
     * names never takes its place, and nothing of it stays.
     */
    fun download(context: Context, id: Long, f: DataFile, going: (Int) -> Unit) {
        val to = file(context, id, f).also { it.parentFile?.mkdirs() }
        if (context.noBackupFilesDir.usableSpace < f.size - part(to).length() + ROOM) throw IOException(Saving.FULL)
        try {
            download(to, f, going)
        } catch (e: IOException) {
            throw RunFiles.plain(e)
        }
    }

    private fun part(to: File) = File(to.path + PART)

    /** [download] to the file [to]. */
    internal fun download(to: File, f: DataFile, going: (Int) -> Unit = {}) {
        val url = f.url ?: throw IOException("${f.name} isn't on this phone")
        val part = part(to)
        // What was there before may be of another file: then once more, from its beginning.
        val had = part.exists()
        if (!fetch(url, f, part, going) && !(had && fetch(url, f, part, going))) throw IOException("${f.name} ${PluginSetup.MISMATCH}\n${PluginSetup.MISMATCH_HINT}")
        if (!part.renameTo(to)) throw IOException("${f.name} can't be saved")
        // It is of now, whenever its first part came ([again]).
        to.setLastModified(System.currentTimeMillis())
    }

    /** Fills [part] up to the whole file [f] from [url]. Returns whether it is that file; if it isn't, [part] is gone. */
    private fun fetch(url: String, f: DataFile, part: File, going: (Int) -> Unit): Boolean {
        val sha = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER)
        var size = 0L
        fun copy(input: InputStream, out: FileOutputStream?) {
            while (size <= f.size) {
                val n = input.read(buffer)
                if (n < 0) break
                size += n
                sha.update(buffer, 0, n)
                out?.write(buffer, 0, n)
                going(n)
            }
        }
        if (part.length() in 1..f.size) part.inputStream().use { copy(it, null) }
        if (size < f.size) open(url, size, f.name) { reply ->
            if (reply.from == 0L && size > 0) {
                sha.reset()
                size = 0
            }
            if (reply.from == size) FileOutputStream(part, size > 0).use { out ->
                copy(reply.input, out)
                out.fd.sync()
            }
        }
        val right = size == f.size && hex(sha.digest()) == f.sha256
        if (!right) part.delete()
        return right
    }

    /** Asks for [url] from the byte [from] on, and gives [take] what comes. */
    private fun open(url: String, from: Long, name: String, take: (Reply) -> Unit) {
        reader?.let { read -> return read(url, from).let { reply -> reply.input.use { take(reply) } } }
        val request = ScriptCatalog.request(url).let { if (from == 0L) it else it.newBuilder().header("Range", "bytes=$from-").build() }
        client.newCall(request).execute().use { resp ->
            // 416: what is here is longer than what the server has.
            if (!resp.isSuccessful && resp.code != 416) throw IOException("$name can't be downloaded\nHTTP ${resp.code} from ${resp.request.url.host}")
            take(Reply(resp.body.byteStream(), startOf(resp.code, resp.header("Content-Range"))))
        }
    }

    /** Where in the file an answer with [code] and [range] (`bytes 100-199/200`) begins, or -1 when that is no use. */
    internal fun startOf(code: Int, range: String?): Long = when (code) {
        206 -> range?.let { RANGE.find(it) }?.groupValues?.get(1)?.toLongOrNull() ?: -1
        416 -> -1
        else -> 0
    }

    private val RANGE = Regex("^bytes (\\d{1,18})-", RegexOption.IGNORE_CASE)

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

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
            val got = DataFile(name, size, hex(sha.digest()))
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

    private fun aside(context: Context, id: Long, kind: String = "") = File(root(context), "$id$ASIDE$kind${System.currentTimeMillis()}-${asides.incrementAndGet()}")

    /** Deletes [aside] once Undo isn't offered any more. */
    private fun dropLater(context: Context, aside: File) {
        later.launch {
            delay(ASIDE_MS.milliseconds)
            locked(context) { aside.deleteRecursively() }
        }
    }

    /**
     * What a plugin's data was before an update by hand, in [folder], for Undo: its [state], and once the setup of the newer
     * version has ended ([finish]), the database and the files that only the older one used. [hadDb]: whether there was one.
     */
    class Old internal constructor(internal val folder: File, internal val state: SetupState, internal val hadDb: Boolean) {
        internal val db get() = File(folder, DB)
        internal fun file(name: String) = File(File(folder, FILES).also { it.mkdirs() }, name)
    }

    private fun olds(context: Context, id: Long) = root(context).listFiles().orEmpty().filter { it.name.startsWith("$id$ASIDE$OLD") }

    /** What [keepOld] keeps of the plugin [id] now, as either process finds it. */
    private fun old(context: Context, id: Long): Old? = olds(context, id).firstOrNull()?.let { folder ->
        runCatching { File(folder, STATE).readText() }.getOrNull()?.let { Old(folder, SetupState.decode(it), hadDb = false) }
    }

    /**
     * Before an update by hand of the plugin [id]: its data stays for [putOld], also when the setup of the newer version makes
     * other data. Nothing is copied, so it takes room only from then on. One at a time: Undo is of the last update. Null when the
     * plugin was never set up.
     */
    fun keepOld(context: Context, id: Long): Old? = locked(context) {
        olds(context, id).forEach { it.deleteRecursively() }
        val folder = folder(context, id)
        val state = state(context, id)
        if (state.done == null) return@locked null
        val aside = aside(context, id, OLD)
        // A setup that goes on now is stopped by the time this comes back.
        val was = if (File(folder, RUNNING).exists() && state.failed?.text == PluginSetup.DIED) state.copy(failed = null) else state
        aside.mkdirs()
        Saving.file(File(aside, STATE), was.encode())
        dropLater(context, aside)
        Old(aside, was, hadDb = File(folder, DB).exists())
    }

    /** The update wasn't installed: nothing will ask for [old]. */
    fun dropOld(context: Context, old: Old) = locked(context) { old.folder.deleteRecursively() }

    /**
     * Undo of an update: the plugin [id] has the data [old] again, and the setup that it was made with counts as done. A setup of
     * the newer version that goes on ends without a result. False, with nothing changed, when it is no longer kept.
     */
    fun putOld(context: Context, id: Long, old: Old): Boolean = locked(context) {
        val folder = folder(context, id)
        if (!old.folder.isDirectory || !folder.isDirectory) return@locked false
        val db = database(context, id)
        val same = state(context, id).done == old.state.done
        when {
            old.db.exists() -> if (!old.db.renameTo(db)) return@locked false
            // The newer version made no data so far. If the data is gone all the same, it was cleared.
            old.hadDb -> if (!same || !db.exists()) return@locked false
            !same -> db.delete()
        }
        File(folder, RUNNING).delete()
        dropBuilding(context, id)
        clearStep(context, id)
        val files = File(folder, FILES).also { it.mkdirs() }
        File(old.folder, FILES).listFiles().orEmpty().forEach { it.renameTo(File(files, it.name)) }
        Saving.file(File(folder, STATE), old.state.encode())
        val used = names(old.state)
        files.listFiles().orEmpty().filter { it.name.removeSuffix(PART) !in used }.forEach { it.delete() }
        old.folder.deleteRecursively()
        true
    }

    /**
     * Takes all data of the plugin [id] away: it has to be set up again. [keepWanted]: which files its version has stays
     * known, as after Clear data. Returns what puts it back, or null when it had none. A setup that goes on has lost its
     * folder then, and ends without a result.
     */
    fun clear(context: Context, id: Long, keepWanted: Boolean): Aside? = locked(context) {
        val folder = folder(context, id)
        if (!folder.isDirectory) return@locked null
        val state = state(context, id)
        val bytes = bytes(context, id).all
        // One that was never set up and has no files has nothing to clear.
        if (keepWanted && state.done == null && bytes == 0L) return@locked null
        val aside = aside(context, id)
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
        dropLater(context, aside)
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
        if (!aside.folder.renameTo(folder)) return@locked false
        // A setup that went on then was stopped, which is no failure.
        val state = state(context, id)
        if (File(folder, RUNNING).delete() && state.failed?.text == PluginSetup.DIED) Saving.file(File(folder, STATE), state.copy(failed = null).encode())
        true
    }

    /** Deletes all there is of the plugin [id], but for [except]. A run that has the database open reads it to its end. */
    fun delete(context: Context, id: Long, except: Aside? = null) = locked(context) {
        root(context).listFiles().orEmpty()
            .filter { idOf(it) == id && it != except?.folder }
            .forEach { it.deleteRecursively() }
    }

    private fun idOf(folder: File): Long? = folder.name.substringBefore(ASIDE).toLongOrNull()

    private val SHA_PART = Regex("[0-9a-f]{64}\\.part")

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
            else {
                val now = System.currentTimeMillis()
                // Those of [take] have another name than a file's hash, and nothing goes on with them.
                File(folder, FILES).listFiles().orEmpty().filter { it.name.endsWith(PART) }
                    .filter { it.lastModified() < now - if (SHA_PART.matches(it.name)) PART_MS else LEFT_MS }.forEach { it.delete() }
                folder.listFiles().orEmpty().filter { it.name.startsWith(BUILDING) && it.lastModified() < now - LEFT_MS }.forEach { it.delete() }
            }
        }
    }
}
