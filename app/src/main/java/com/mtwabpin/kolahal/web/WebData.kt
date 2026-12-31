// REVIEWED: no
package com.mtwabpin.kolahal.web

import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.Handler
import android.os.Looper
import android.os.SharedMemory
import android.os.SystemClock
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.RunDb
import java.util.concurrent.Executors

/**
 * Home's answers to what the page of one web card asks of its plugin's data ([WebAsk]): the plugin's store, and its
 * database to read from.
 * - [plugin] is the card's own, from home. Nothing that the page or its process says can name another.
 * - What came is checked anew here: its shape and size ([WebSaid.read]), and how often it comes ([WebLimits]).
 * - All of it happens on one thread, in the order it was asked for, so a page reads what it saved just before.
 * - A query has a connection of its own that can only read, as a run has one of its own ([RunDb]). In WAL mode a
 *   reader and a run that writes don't wait for each other.
 * - An answer for a page that is away waits until it is [back].
 * - The page is gone ([close]): what it saved before is still saved, and nothing else is answered.
 *
 * [send] sends an answer, or returns false while the page is away. Main thread only, but for what says otherwise.
 */
internal class WebData(private val context: Context, private val plugin: String, private val send: (Int, WebAnswer) -> Boolean) {
    private val main = Handler(Looper.getMainLooper())
    private val limits = WebLimits()
    private val thread = Executors.newSingleThreadExecutor { work -> Thread(work, "web-data").apply { isDaemon = true } }

    /** How many asks have no answer yet, with those in [held]. */
    private var waiting = 0

    /** Answers for a page that is away. */
    private val held = ArrayList<Pair<Int, WebAnswer>>()

    @Volatile
    private var closed = false

    // These belong to the thread.
    private val scripts = ScriptRepository.get(context)

    /** The plugin's id when its page first asked. Once it is deleted another one may get its id, or its name ([plugin]). */
    private val id: Long? by lazy(LazyThreadSafetyMode.NONE) { scripts.idOf(plugin) }
    private var db: RunDb? = null

    /** The page asked for [said], a message of its own as it sent it, and knows it by [number]. */
    fun ask(number: Int, said: SharedMemory) {
        // The page and its process both keep to this ([WebPage], [WebCardService]).
        if (waiting >= WebLimits.MAX_WAITING) return said.close()
        waiting++
        limits.ask(SystemClock.uptimeMillis(), said.size)?.let {
            said.close()
            return answered(number, WebAnswer.refused(it))
        }
        thread.execute {
            val answer = answer(said)
            main.post { answered(number, answer) }
        }
    }

    private fun answered(number: Int, answer: WebAnswer) {
        if (closed) return
        if (send(number, answer)) {
            waiting--
            return
        }
        val fits = held.sumOf { it.second.json.length } + answer.json.length <= MAX_HELD
        held += number to if (fits) answer else WebAnswer.refused("The page was away\nAsk again")
    }

    /** The page is there again: it gets what waited. */
    fun back() {
        val all = held.toList()
        held.clear()
        for ((number, answer) in all) answered(number, answer)
    }

    fun close() {
        closed = true
        held.clear()
        thread.execute { db?.close() }
        thread.shutdown()
    }

    // ---- on the thread ---------------------------------------------------------------------

    private fun answer(said: SharedMemory): WebAnswer = try {
        when (val ask = (WebSaid.read(WebProtocol.unpack(said)) as? WebSaid.Ask)?.ask) {
            is WebAsk.Save -> {
                limits.save(SystemClock.uptimeMillis())?.let { throw IllegalStateException(it) }
                HostApi.keep(store(), ask.key, ask.value)
                WebAnswer.given(null)
            }
            is WebAsk.Get -> WebAnswer.given(store().get(ask.key))
            // Nobody waits for its rows once the page is gone.
            is WebAsk.Query -> WebAnswer.rows(if (closed) emptyList() else database().query(ask.sql, ask.values, pad = false))
            null -> WebAnswer.refused("Kolahal can't read this call")
        }
    } catch (e: SQLiteException) {
        WebAnswer.refused(PluginDb.plain(e.message, context.getDatabasePath("kolahal.db").path))
    } catch (e: Exception) {
        WebAnswer.refused(e.message ?: "The call failed")
    } catch (_: OutOfMemoryError) {
        WebAnswer.refused("There isn't enough memory for this call")
    }

    private fun store() = KvStore(context, ScriptRepository.scopeOf(plugin()))

    private fun database(): RunDb {
        val id = plugin()
        return db ?: RunDb(context, id, exists = { scripts.idOf(plugin) == id }, remaining = { QUERY_MS }, readOnly = true).also { db = it }
    }

    /** The plugin's id. Throws once it is deleted: the next plugin may get its id, and must find nothing under it. */
    private fun plugin(): Long = id?.takeIf { scripts.idOf(plugin) == it } ?: throw IllegalStateException("This plugin was deleted")

    private companion object {
        /** How long a query may take, with its wait for the database. */
        const val QUERY_MS = 5_000L

        /** How many characters of answers wait for a page that is away. */
        const val MAX_HELD = 4_000_000
    }
}
