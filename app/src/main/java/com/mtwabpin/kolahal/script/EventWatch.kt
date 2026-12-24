// LAST_UPDATED: [2026-12-24 Thu 13:40]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Intent

/**
 * Listens for the events of [EventTable] while a plugin uses them, and tells of real changes only.
 * - [follow] starts and stops: with no plugin on an event, nothing of it is registered.
 * - How a thing is when it is first followed is no change. So neither is a sticky broadcast, a repeated one,
 *   or a start of the app: [happened] is called only when [Source.state] is another than before.
 *
 * One thread at a time: [post] takes each word from Android to the thread that calls [follow].
 */
internal class EventWatch(
    private val sources: Map<String, Source>,
    private val post: (() -> Unit) -> Unit,
    private val happened: (event: String, state: String?, payload: Map<String, Any?>) -> Unit,
) {
    /** [EventTable.Follow], on this phone. */
    class Source(
        val state: String?,
        val listen: (heard: (Intent?) -> Unit) -> (() -> Unit),
        val now: (heard: Intent?) -> Map<String, Any?>?,
    )

    private class Following {
        var stop: () -> Unit = {}

        /** How the thing was when it was last looked at. Null while Android hasn't said. */
        var was: Map<String, Any?>? = null
    }

    private val on = HashMap<String, Following>()

    /** The events it listens for now. Any thread may ask. */
    @Volatile
    var followed: Set<String> = emptySet()
        private set

    /** Listens for the events [wanted] that it can, and for no other. */
    fun follow(wanted: Set<String>) {
        for (event in on.keys - wanted) on.remove(event)?.let { runCatching(it.stop) }
        for ((event, source) in sources) if (event in wanted && event !in on) start(event, source)
        followed = on.keys.toSet()
    }

    private fun start(event: String, source: Source) {
        val f = Following()
        on[event] = f
        runCatching {
            // What Android says for an earlier listening, after its end, is of no use any more.
            f.stop = source.listen { word -> post { if (on[event] === f) heard(event, source, f, word) } }
            // After the listening began: a change between the two would be lost otherwise.
            f.was = source.now(null)
        }.onFailure {
            runCatching(f.stop)
            on.remove(event)
        }
    }

    private fun heard(event: String, source: Source, f: Following, word: Intent?) {
        val now = runCatching { source.now(word) }.getOrNull() ?: return
        val state = source.state ?: return happened(event, null, now)
        val was = f.was
        f.was = now
        if (was != null && was[state] != now[state]) happened(event, "${now[state]}", now)
    }
}
