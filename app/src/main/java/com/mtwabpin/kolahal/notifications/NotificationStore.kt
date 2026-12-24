// LAST_UPDATED: [2026-12-25 Fri 01:33]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import android.app.PendingIntent
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.takeWhole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/** In-memory feed of recent notifications, newest first. It exists only in the UI process. */
object NotificationStore {
    const val CAP = 200

    /** Maximum characters of each notification's text in the copy that scripts get. */
    private const val MAX_TEXT = 2000

    private val _items = MutableStateFlow<List<Notif>>(emptyList())
    val items: StateFlow<List<Notif>> = _items.asStateFlow()

    /** contentIntents by key. They are kept outside [Notif] so that [Notif] stays a plain value. */
    private val intents = ConcurrentHashMap<String, PendingIntent>()

    /**
     * The reply box and the buttons of the notifications showing, by key ([NotifActions]). In memory only, as
     * [intents]: they are never written to disk, and scripts don't get them.
     */
    private val actions = ConcurrentHashMap<String, NotifActions>()

    /**
     * The names of the last chats that could be answered until their notification went, or showed another chat. Only
     * the names, in memory: `reply` then doesn't take the rest of such a name for words to somebody else ([ReplyTo.read]).
     */
    private val goneNames = LinkedHashSet<String>()
    private const val MAX_GONE = 50

    /** The names of the chats that could be answered a while ago, the latest last. */
    fun gone(): List<String> = synchronized(goneNames) { goneNames.toList() }

    /**
     * Sets what notification [key] offers, null for nothing, and keeps the name of the chat that this ends. One step with
     * the look at the switch: a box that comes as it is turned off is put before [dropActions], or not at all.
     */
    private fun offer(key: String, own: NotifActions?): Unit = synchronized(goneNames) {
        if (!Lab.has(Lab.Feature.REPLY)) return dropActions()
        val before = (if (own != null) actions.put(key, own) else actions.remove(key))?.reply?.name
        val now = own?.reply?.name
        if (before == now) return
        if (before != null) {
            goneNames.remove(before)
            goneNames.add(before)
            if (goneNames.size > MAX_GONE) goneNames.remove(goneNames.first())
        }
        if (now != null) goneNames.remove(now)
    }

    /** Holds the boxes and buttons in [own], by key, and lets go of the others: [replaceAll]'s, without its notifications. */
    fun offerAll(own: Map<String, NotifActions>) = (actions.keys + own.keys).forEach { offer(it, own[it]) }

    /** Drops every reply box and button, and the names of the chats that went: Lab's `reply` was turned off. */
    fun dropActions() = synchronized(goneNames) {
        actions.clear()
        goneNames.clear()
    }

    /** Lets go of every reply box and button, as access to notifications ends: none can be used, or shown to be there still. */
    fun forgetActions() = actions.keys.toList().forEach { offer(it, null) }

    /** Adds a notification, or replaces the one with the same key, and moves it to the top. */
    fun put(n: Notif, intent: PendingIntent?, own: NotifActions? = null) {
        if (intent != null) intents[n.key] = intent else intents.remove(n.key)
        offer(n.key, own)
        _items.update { list ->
            val out = ArrayList<Notif>(minOf(list.size + 1, CAP))
            out += n
            list.filterTo(out) { it.key != n.key }
            out.take(CAP).also { kept -> dropIntentsNotIn(kept) }
        }
    }

    /**
     * Replaces the whole feed when the listener connects. Entries already in memory that are no
     * longer active stay below the active ones, marked as removed.
     */
    fun replaceAll(active: List<Pair<Notif, PendingIntent?>>, own: Map<String, NotifActions> = emptyMap()) {
        intents.clear()
        offerAll(own)
        active.forEach { (n, pi) -> if (pi != null) intents[n.key] = pi }
        val keys = active.mapTo(HashSet()) { it.first.key }
        _items.update { list ->
            val fresh = active.map { it.first }.sortedByDescending { it.postTime }
            (fresh + list.filter { it.key !in keys }.map { it.copy(removed = true) }).take(CAP)
        }
    }

    fun markRemoved(key: String) {
        intents.remove(key)
        offer(key, null)
        _items.update { list -> list.map { if (it.key == key && !it.removed) it.copy(removed = true) else it } }
    }

    fun find(key: String): Notif? = _items.value.firstOrNull { it.key == key }

    internal fun intent(key: String): PendingIntent? = intents[key]

    /** The reply box and buttons of notification [key] while it is showing, or null when it has none. */
    internal fun actions(key: String): NotifActions? = actions[key]

    fun active(): List<Notif> = _items.value.filter { !it.removed }

    /** The view for scripts: simple maps, newest first. Notifications that were removed are in it too. */
    fun recent(
        limit: Int = 20,
        skipProfile: (Long) -> Boolean = { false }
    ): List<Map<String, Any?>> =
        _items.value.asSequence()
            .filter { !skipProfile(it.userSerial) }
            .take(limit.coerceIn(0, CAP))
            .map {
                mapOf(
                    "pkg" to it.pkg,
                    "app" to it.app,
                    "title" to it.title,
                    // A long conversation's full text would make the copy for scripts huge.
                    "text" to it.text?.let { t -> if (t.length > MAX_TEXT) t.takeWhole(MAX_TEXT) + "…" else t },
                    "time" to it.postTime,
                )
            }
            .toList()

    fun clear() {
        intents.clear()
        dropActions()
        _items.value = emptyList()
    }

    private fun dropIntentsNotIn(kept: List<Notif>) {
        if (intents.size <= kept.size && actions.size <= kept.size) return
        val keys = kept.mapTo(HashSet()) { it.key }
        intents.keys.retainAll(keys)
        actions.keys.retainAll(keys)
    }
}
