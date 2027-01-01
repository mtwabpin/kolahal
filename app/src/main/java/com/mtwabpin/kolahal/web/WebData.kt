// REVIEWED: no
package com.mtwabpin.kolahal.web

import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.Handler
import android.os.Looper
import android.os.SharedMemory
import android.os.SystemClock
import android.system.ErrnoException
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginDb
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Home's answers to what the page of one web card asks of its plugin's data ([WebAsk]): the plugin's store, and whether a
 * query may run.
 * - [plugin] is the card's own, from home. Nothing that the page or its process says can name another. [of] is the id of the
 *   plugin whose run showed the page, when that is known: one of the same name that came after it is another plugin.
 * - What came is checked anew here: its shape and size ([WebSaid.read]), and how often it comes ([WebLimits]).
 * - The store is read and written on one thread, in the order it was asked for ([order]), so a page reads what it saved just
 *   before.
 * - A query runs in the page's own process ([WebQueries]), one at a time, and answers the page there. Nothing else waits for it.
 * - An answer for a page that is away waits until it is [back], and so does a query.
 * - The page is gone ([close]): what it saved before is still saved, and nothing else is answered.
 * - Once the plugin's data was cleared or put back, a page from before is refused: it would save what it still shows.
 *   [replaced] is the count as the page was made ([PluginData.replaced]).
 *
 * [send] sends an answer, whether it is one and its JSON, or null when there was no memory for that. [query] lets a query run on
 * the database of the plugin with an id. Both return false while the page is away. Main thread only, but for what says otherwise.
 */
internal class WebData(
    context: Context,
    private val plugin: String,
    private val of: Long?,
    private val replaced: Int,
    private val send: (number: Int, ok: Boolean, json: SharedMemory?) -> Boolean,
    private val query: (number: Int, id: Long) -> Boolean,
) {
    private val limits = WebLimits()

    /** How many asks have no answer yet, with those in [held] and [queries]. */
    private var waiting = 0

    /** Answers for a page that is away. */
    private val held = ArrayList<Pair<Int, WebAnswer>>()

    /** The queries that haven't begun, and the one that goes on. */
    private val queries = ArrayDeque<Int>()
    private var running: Int? = null
    private var closed = false

    // These belong to the thread.
    private val context = context.applicationContext
    private val scripts = ScriptRepository.get(context)

    /** The plugin's id, or the one it had as its page first asked. Once it is deleted another one may get its name ([plugin]). */
    private val id: Long? by lazy(LazyThreadSafetyMode.NONE) { of ?: scripts.idOf(plugin) }

    /** An answer, and its JSON in the memory it goes in. */
    private class Packed(val answer: WebAnswer, val memory: SharedMemory?)

    /** The page asked for [said], a message of its own as it sent it, and knows it by [number]. */
    fun ask(number: Int, said: SharedMemory) {
        // The page and its process both keep to this ([WebPage], [WebCardService]).
        if (waiting >= WebLimits.MAX_WAITING) return said.close()
        waiting++
        val refused = limits.ask(SystemClock.uptimeMillis(), said.size)
        order.work(plugin, { if (refused == null) answer(said) else said.use { pack(WebAnswer.refused(refused)) } }) { answer ->
            if (answer != null) return@work answered(number, answer)
            queries += number
            next()
        }
    }

    private fun answered(number: Int, answer: Packed) {
        val sent = answer.memory.use { !closed && send(number, answer.answer.ok, it) }
        if (closed) return
        if (sent) {
            waiting--
            return
        }
        val fits = held.sumOf { it.second.json.length } + answer.answer.json.length <= MAX_HELD
        held += number to if (fits) answer.answer else WebAnswer.refused("The page was away\nAsk again")
    }

    /** Lets the next query run, if none goes on. */
    private fun next() {
        if (closed || running != null) return
        val number = queries.removeFirstOrNull() ?: return
        running = number
        var of = 0L
        // Asked for each one as it begins: it may have waited for a while.
        order.work(plugin, { answering { of = plugin(); null } }) { refused ->
            if (refused == null && (closed || query(number, of))) return@work
            running = null
            if (refused == null) return@work queries.addFirst(number)
            answered(number, refused)
            next()
        }
    }

    /** The query [number] is over. The page has its answer already. */
    fun ended(number: Int) {
        if (number != running) return
        running = null
        waiting--
        next()
    }

    /** The page is there again: it gets what waited. */
    fun back() {
        val all = held.toList()
        held.clear()
        for ((number, answer) in all) order.work(plugin, { pack(answer) }) { answered(number, it) }
        next()
    }

    fun close() {
        closed = true
        held.clear()
        queries.clear()
    }

    // ---- on the thread ---------------------------------------------------------------------

    /** The answer to [said]. Null for a query, which may run. */
    private fun answer(said: SharedMemory): Packed? = answering {
        when (val ask = (WebSaid.read(WebProtocol.unpack(said)) as? WebSaid.Ask)?.ask) {
            is WebAsk.Save -> {
                limits.save(SystemClock.uptimeMillis())?.let { throw IllegalStateException(it) }
                HostApi.keep(store(), ask.key, ask.value)
                WebAnswer.given(null)
            }
            is WebAsk.Get -> WebAnswer.given(store().get(ask.key))
            is WebAsk.Query -> null
            null -> WebAnswer.refused("Kolahal can't read this call")
        }
    }

    /** What [block] gives, or why it failed. */
    private inline fun answering(block: () -> WebAnswer?): Packed? {
        val answer = try {
            block()
        } catch (e: SQLiteException) {
            WebAnswer.refused(PluginDb.plain(e.message, context.getDatabasePath("kolahal.db").path))
        } catch (e: Exception) {
            WebAnswer.refused(e.message ?: "The call failed")
        } catch (_: OutOfMemoryError) {
            WebAnswer.refused("There isn't enough memory for this call")
        }
        return answer?.let(::pack)
    }

    private fun pack(answer: WebAnswer) = Packed(
        answer,
        try {
            WebProtocol.pack(answer.json)
        } catch (_: ErrnoException) {
            // Without it the service says that there isn't enough memory.
            null
        } catch (_: OutOfMemoryError) {
            null
        },
    )

    private fun store() = KvStore(context, ScriptRepository.scopeOf(plugin()))

    /** The plugin's id. Throws once it is deleted: the next plugin may get its id, and must find nothing under it. */
    private fun plugin(): Long {
        val id = id?.takeIf { scripts.idOf(plugin) == it } ?: throw IllegalStateException("This plugin was deleted")
        if (!scripts.isOn(id)) throw IllegalStateException("This plugin is off")
        if (PluginData.replaced(plugin) != replaced) throw IllegalStateException("What the plugin keeps was cleared or restored\nThe page loads again")
        return id
    }

    companion object {
        /** How long a query may take, with its wait for the database. */
        const val QUERY_MS = 5_000L

        /** How long after that a query has to stop, before its process is ended for it ([WebHold.watch]). */
        const val STOP_MS = 2_000L

        /** How many characters of answers wait for a page that is away. */
        private const val MAX_HELD = 4_000_000

        /** The work of all pages, on a thread that ends when none asks for anything. */
        val order: WebOrder by lazy(LazyThreadSafetyMode.NONE) {
            val main = Handler(Looper.getMainLooper())
            val thread = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue(), ThreadFactory { work -> Thread(work, "web-data").apply { isDaemon = true } })
            thread.allowCoreThreadTimeOut(true)
            WebOrder({ thread.execute(it) }, { main.post(it) }, { ms, block -> main.postDelayed(block, ms) })
        }
    }
}
