// LAST_UPDATED: [2026-12-26 Sat 11:20]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.pictures

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.WorkManager
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.shownText
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PluginPages
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.widgets.PluginPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs the plugin [name] for its pictures, and hears what its runs show: they are in the `:script` process, as any run of it.
 * A page it opens goes to no window ([PluginPages.FOR_PICTURES]). [close] it after use.
 */
internal class PictureRuns(private val context: Context, private val name: String) : Closeable {
    /** What a run that could open a page showed: the [page], or what the run wrote to the log ([said]). */
    class Shown(val page: PluginPage?, val said: List<String>)

    private val logs = LogRepository.get(context)
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Shown>>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val run = waiting.remove(intent.getStringExtra(PluginPages.EXTRA_RUN) ?: return) ?: return
            val json = intent.getStringExtra(HostApi.EXTRA_PAGE)
            run.complete(Shown(PageJson.decode(json), intent.getStringArrayListExtra(PluginPages.EXTRA_SAID).orEmpty()))
        }
    }

    init {
        ContextCompat.registerReceiver(context, receiver, IntentFilter(HostApi.ACTION_PAGE), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** Runs [script] with the words [args] so that it may open its page, and returns what it showed. */
    suspend fun page(script: Script, args: String, event: Map<String, Any?>?): Shown {
        val id = PluginPages.FOR_PICTURES + UUID.randomUUID()
        val shown = CompletableDeferred<Shown>().also { waiting[id] = it }
        ends(ScriptScheduler.runForPictures(context, script, FormRuns.words(args), event, pageRun = id))
        // Its message comes a moment after the run's end. A run whose process died sends none.
        return withTimeoutOrNull(MESSAGE_MS) { shown.await() } ?: Shown(null, emptyList()).also { waiting.remove(id) }
    }

    /** Runs [script] as typed with the words [args]. Returns the lines it wrote. */
    suspend fun typed(script: Script, args: String): List<LogEntry> = lines { ends(ScriptScheduler.runForPictures(context, script, FormRuns.words(args))) }

    /** Runs [script] as a saved form of its starts it. Returns why it refused the values, or null. */
    suspend fun form(script: Script, args: String, event: Map<String, Any?>): String? {
        val id = PluginPages.FOR_PICTURES + UUID.randomUUID()
        val answer = ends(ScriptScheduler.runForPictures(context, script, FormRuns.words(args), event, form = true, pageRun = id))
        val refused = answer.getString(FormRuns.OUT_REFUSED) ?: return null
        return refused + answer.getString(FormRuns.OUT_FIELD)?.let { " (field $it)" }.orEmpty()
    }

    /** Runs [script] so that it fills its widget. */
    suspend fun widget(script: Script) {
        ends(ScriptScheduler.fillForPictures(context, script))
    }

    /** The lines that the plugin writes while [block] runs, oldest first. */
    private suspend fun lines(block: suspend () -> Unit): List<LogEntry> {
        val from = withContext(Dispatchers.IO) { logs.maxId() }
        block()
        return withContext(Dispatchers.IO) { since(from) }
    }

    /** The plugin's own lines after the line [id], oldest first. */
    fun since(id: Long): List<LogEntry> =
        logs.recent(MOST_LINES, afterId = id).filter { it.kind != LogKind.COMMAND && (it.source == name || it.ctx.values[LogContext.SCRIPT] == name) }

    /** A part of the pictures took longer than [LIMIT_MS]. The message says which. */
    class TooLong(message: String) : Exception(message)

    /**
     * Waits for the end of the run [id]. Its answer: empty for any but a form's. One that takes too long is stopped, and throws
     * [TooLong]: the next would only take as long. One whose wait is cancelled is stopped as well.
     */
    private suspend fun ends(id: UUID): Data {
        val work = WorkManager.getInstance(context)
        var ended = false
        try {
            ScriptScheduler.waitForEnd(context, id, LIMIT_MS)
            val info = withContext(Dispatchers.IO) { work.getWorkInfoById(id).get() }
            ended = info == null || info.state.isFinished
            if (!ended) throw TooLong("A run of $name took longer than ${LIMIT_MS / 1000} seconds and was stopped.")
            return info?.outputData ?: Data.EMPTY
        } finally {
            if (!ended) {
                work.cancelWorkById(id)
                // It is in another process, and may still write until it hears of it. What it wrote is taken away after this.
                withContext(NonCancellable) { delay(STOP_MS) }
            }
        }
    }

    override fun close() {
        runCatching { context.unregisterReceiver(receiver) }
    }

    companion object {
        /** The longest a run may take, with the wait for its process: one may ask for two minutes, and that is no picture's. */
        const val LIMIT_MS = 45_000L
        private const val MESSAGE_MS = 3_000L
        private const val STOP_MS = 500L
        private const val MOST_LINES = 2_000

        /** The first error among [lines], as its first line. */
        fun errorIn(lines: List<LogEntry>): String? = lines.firstOrNull { it.kind == LogKind.ERROR }?.shownText?.lineSequence()?.firstOrNull()
    }
}
