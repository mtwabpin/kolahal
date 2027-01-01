// REVIEWED: no
package com.mtwabpin.kolahal.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.RunData
import com.mtwabpin.kolahal.script.RunDb
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * `kolahal.query` of one page, in the `:web` process: SQLite can't be stopped within one call of a function, which can take
 * hours or all memory there is. Home may end this process for it ([WebHold.watch]), and not itself.
 * - Home says when a query may run, and on the database of which plugin ([id]): it has looked then whether the plugin is
 *   there and on ([WebData]). It lets one run at a time.
 * - The connection is the page's own and can only read ([RunDb]). In WAL mode a reader and a run that writes don't wait for
 *   each other. The database of a plugin with data files or a setup isn't in that mode: there, a run's commit waits for a
 *   query to end, and a query for a commit. What keeps the file from a backup meanwhile holds between processes, and goes with this one.
 *
 * [done] gets the answer to a query, and [ended] hears that nothing of it goes on any more. That can be later: a statement
 * that doesn't stop goes on after its answer. Both come on the main thread, also after [close].
 */
internal class WebQueries(private val context: Context, private val id: Long, private val done: (Int, WebAnswer) -> Unit, private val ended: (Int) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { work -> Thread(work, "web-query").apply { isDaemon = true } }

    /** When the query at hand has to be over, on the clock of [SystemClock.uptimeMillis]. */
    @Volatile
    private var until = 0L

    /** What the plugin's setup makes, if it has one: `data` is there before its page is. */
    private val made = PluginDataFiles.database(context, id)
    private var opened: RunDb? = null
    private var withData = false
    private var closed = false

    /** The connection. It is made anew once there is `data`: an update can bring a plugin its first setup while its page shows. */
    @Synchronized
    private fun db(): RunDb {
        check(!closed) { "The page is gone" }
        val data = made.exists()
        opened?.let { if (withData || !data) return it else it.close() }
        withData = data
        return RunDb(context, id, exists = { true }, remaining = ::remaining, data = if (data) RunData(made, writes = false) else null, readOnly = true)
            .also { opened = it }
    }

    private fun remaining(): Long =
        (until - SystemClock.uptimeMillis()).takeIf { it > 0 } ?: throw IllegalStateException("The statement took too long")

    /** Runs [query], which home knows by [number], [until] that time at the latest. */
    fun run(number: Int, query: WebAsk.Query, until: Long) = worker.execute {
        this.until = until
        var db: RunDb? = null
        val answer = try {
            db = db()
            WebAnswer.rows(db.query(query.sql, query.values, pad = false))
        } catch (e: Exception) {
            WebAnswer.refused(e.message ?: "The call failed")
        } catch (_: OutOfMemoryError) {
            WebAnswer.refused("There isn't enough memory for this call")
        }
        main.post { done(number, answer) }
        while (db?.busy == true) Thread.sleep(STEP_MS)
        main.post { ended(number) }
    }

    /** The page is gone. */
    fun close() {
        worker.shutdown()
        // It waits for a statement to stop, which the main thread mustn't.
        thread(name = "web-query-end") { synchronized(this) { opened.also { closed = true } }?.close() }
    }

    private companion object {
        const val STEP_MS = 50L
    }
}
