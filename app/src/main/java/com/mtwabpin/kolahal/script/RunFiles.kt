// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.system.ErrnoException
import android.system.OsConstants
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * The files of one run, in the app's cache: what `http.request` saved with `save = true`, and a file on its way to
 * or from the plugin's folder.
 * - They are in a folder of the run's own ([dir]), which goes when the run ends, however it ends ([close]).
 * - What a killed process left goes at the next start of a run or of the app ([clean]).
 * - A script holds a name that this made up ([keep]), never a path. The name works only in the run that saved the
 *   file, and has a `/`, which no file in a plugin's folder can have ([PluginFiles.nameProblem]).
 */
internal class RunFiles(private val root: File, private val name: String, private val limits: Limits = Limits()) {
    /** The most bytes of one file, and of all the files one run keeps here. */
    class Limits(val file: Long = MAX_FILE, val run: Long = MAX_RUN)

    /** A file the run saved, with the type its site gave it. */
    class Saved(val file: File, val type: String?)

    private val dir = File(root, name)
    private val saved = ConcurrentHashMap<String, Saved>()
    private val count = AtomicInteger()

    /** The bytes of the files the script keeps ([receive]), those still arriving included. JavaScript can save several at once. */
    private val kept = AtomicLong()

    @Volatile
    private var closed = false

    /** A new empty file for this run. Throws once the run is over, so nothing is written after [close]. */
    fun create(): File = synchronized(this) {
        if (closed) throw IOException(OVER)
        // Known as a living run's before it is there, so [clean] never takes it.
        live += dir.path
        dir.mkdirs()
        File(dir, count.incrementAndGet().toString()).also { it.createNewFile() }
    }

    /**
     * Writes what [input] gives to a new file, checking the limits as it arrives. [length] is what the sender says
     * it will be, or -1. [keep]: the script keeps the file for the run, so it counts toward the run's limit.
     * [going] is asked before each part, and throws when the run is over or out of time. Whatever fails, the part
     * that arrived is deleted.
     */
    fun receive(input: InputStream, length: Long = -1, keep: Boolean = false, going: () -> Unit = {}): File {
        if (length > limits.file) throw tooLarge()
        val file = create()
        var size = 0L
        var counted = 0L
        var done = false
        try {
            file.outputStream().use { out ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    going()
                    val n = input.read(buffer)
                    if (n < 0) break
                    size += n
                    if (size > limits.file) throw tooLarge()
                    if (keep) {
                        counted += n
                        if (kept.addAndGet(n.toLong()) > limits.run) throw IOException(
                            "This run's saved files are over ${megabytes(limits.run)}\nGive save a name to keep a file in the plugin's folder"
                        )
                    }
                    if (closed) throw IOException(OVER)
                    out.write(buffer, 0, n)
                }
            }
            if (closed) throw IOException(OVER)
            done = true
            return file
        } catch (e: IOException) {
            throw plain(e)
        } finally {
            if (!done) {
                file.delete()
                kept.addAndGet(-counted)
            }
        }
    }

    /** Remembers [file] as one the script saved. Returns the name the script gets for it. */
    fun keep(file: File, type: String?): String = "$KEPT${file.name}".also { saved[it] = Saved(file, type) }

    /** The file the script knows as [name], when this run saved it. */
    fun saved(name: String): Saved? = saved[name]

    /** Deletes the run's files. Later calls of [create] and [receive] throw. More than one call is fine. */
    fun close() = synchronized(this) {
        closed = true
        saved.clear()
        if (live.contains(dir.path)) {
            dir.deleteRecursively()
            live -= dir.path
        }
    }

    private fun tooLarge() = IOException("The file is over ${megabytes(limits.file)}\nThat is the most a plugin can save or send at once")

    companion object {
        const val MAX_FILE = 64L * 1024 * 1024
        const val MAX_RUN = 256L * 1024 * 1024

        private const val DIR = "plugin-files"
        private const val KEPT = "saved/"
        private const val OVER = "the plugin has finished running"
        private const val BUFFER = 64 * 1024

        private val runs = AtomicInteger()

        /** The folders of this process's runs that haven't ended. */
        private val live: MutableSet<String> = ConcurrentHashMap.newKeySet()

        private fun place(context: Context) = File(context.cacheDir, DIR)

        /** The files of a run that starts now. Nothing is made before the first file. */
        fun of(context: Context): RunFiles = RunFiles(place(context), "${Process.myPid()}-${runs.incrementAndGet()}")

        /** Whether [name] looks like what [keep] gives, rather than a file in the plugin's folder. */
        fun isKept(name: String): Boolean = name.startsWith(KEPT)

        /**
         * Deletes what earlier runs left: those of a process that was killed, as each run deletes its own. Called at
         * the start of a run and of the app. A run of the other process that goes on keeps its files.
         */
        fun clean(context: Context) {
            val root = place(context)
            if (!root.exists()) return
            val others = context.getSystemService(ActivityManager::class.java)?.runningAppProcesses?.mapTo(HashSet()) { it.pid }
            clean(root, Process.myPid(), others)
        }

        /** [clean] in [root] for the process [me], where [running] are the app's processes, or null when Android doesn't say. */
        internal fun clean(root: File, me: Int, running: Set<Int>?) {
            root.listFiles().orEmpty().forEach { dir ->
                val pid = dir.name.substringBefore('-').toIntOrNull()
                val left = when (pid) {
                    null -> true
                    me -> dir.path !in live
                    else -> running != null && pid !in running
                }
                if (left) dir.deleteRecursively()
            }
        }

        private fun megabytes(bytes: Long) = "${bytes / (1024 * 1024)} MB"

        /** [e] in plain words when the phone has no room left, else [e] itself. */
        fun plain(e: IOException): IOException {
            val full = generateSequence<Throwable>(e) { it.cause }.take(5).filterIsInstance<ErrnoException>()
                .any { it.errno == OsConstants.ENOSPC }
            return if (full) IOException("The phone's storage is full", e) else e
        }
    }
}
