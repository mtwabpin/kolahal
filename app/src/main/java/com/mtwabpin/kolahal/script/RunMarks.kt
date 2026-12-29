// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.os.Process
import com.mtwabpin.kolahal.data.ScriptRepository
import java.io.File

/**
 * Which plugins run now, for when their process ends in the middle: Android was short of memory, a script engine
 * crashed, or a run had to be stopped with all others ([RunWatchdog]). Such a run records no result by itself.
 * - Each run of a plugin has an empty file in [dir] while it goes on ([during]), named after its process, the plugin's
 *   id and the time it began: `4148-12-1766600000000`. The files of a process that is gone are the runs it ended.
 * - Home reads them at a start and at each return ([com.mtwabpin.kolahal.CrashReports.announce]). A crash report names
 *   the plugins ([names]), and a plugin whose last recorded run is older says that this one was stopped ([record]).
 *
 * - A plugin that is followed may clear its line and set it again in one run, so home asks whether one goes on
 *   ([goesOn], [LineFollower]).
 *
 * That is all they do. A process that ended names no culprit, so no plugin is switched off for it.
 */
internal class RunMarks(private val dir: File, private val pid: Int, private val alive: (pid: Int) -> Boolean) {
    /** A run that went on in the process [pid] when it ended: of the plugin [id], begun [at]. */
    data class Left(val pid: Int, val id: Long, val at: Long, internal val file: File)

    /** Makes the mark of a run of the plugin [id] that begins [now], or null when it can't be: the run goes on without one. */
    fun begin(id: Long, now: Long): File? = File(dir, "$pid-$id-$now").let { file ->
        file.takeIf { runCatching { dir.mkdirs(); file.createNewFile() }.isSuccess }
    }

    /** The runs whose process is gone, the first begun first. */
    fun left(): List<Left> = dir.listFiles().orEmpty().mapNotNull { file ->
        val (pid, id, at) = NAME.matchEntire(file.name)?.destructured ?: return@mapNotNull null
        Left(pid.toInt(), id.toLong(), at.toLong(), file)
    }.filter { !alive(it.pid) }.sortedBy { it.at }

    /** Whether a run of the plugin [id] goes on now. */
    fun goesOn(id: Long): Boolean = dir.list().orEmpty().any { name ->
        val (pid, of) = NAME.matchEntire(name)?.destructured ?: return@any false
        of.toLong() == id && alive(pid.toInt())
    }

    /** Deletes those of [left] that began over [KEPT_MS] before [now]. Android may say why a process ended a moment after it did. */
    fun forget(left: List<Left>, now: Long) = left.forEach { if (now - it.at !in 0 until KEPT_MS) it.file.delete() }

    companion object {
        private const val KEPT_MS = 60 * 60_000L

        /** What a plugin's last run says when its process ended in the middle of it. */
        const val STOPPED = "stopped: the plugin process ended"

        private val NAME = Regex("""(\d{1,9})-(\d{1,18})-(\d{1,18})""")

        fun of(context: Context) = RunMarks(File(context.noBackupFilesDir, "runs"), Process.myPid(), ::isScripts)

        /** Whether [pid] is a process that runs plugins: this one, or the `:script` one. An app sees only its own processes. */
        private fun isScripts(pid: Int): Boolean = pid == Process.myPid() ||
            runCatching { File("/proc/$pid/cmdline").readText().trimEnd('\u0000').endsWith(":script") }.getOrDefault(false)

        /** Runs [run], a run of the plugin [id], with its mark. */
        suspend fun <T> during(context: Context, id: Long, run: suspend () -> T): T {
            val mark = of(context).begin(id, System.currentTimeMillis())
            try {
                return run()
            } finally {
                mark?.delete()
            }
        }

        /** The names of the plugins of [left]. One that was deleted since has none. */
        fun names(context: Context, left: List<Left>): List<String> =
            left.map { it.id }.distinct().mapNotNull { ScriptRepository.get(context).byId(it)?.name }

        /** Notes for each of [left] that its run was stopped, unless a later run of the plugin has its result already. */
        fun record(context: Context, left: List<Left>) =
            left.forEach { ScriptRepository.get(context).recordStopped(it.id, it.at, STOPPED) }
    }
}
