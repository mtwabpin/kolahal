// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.productivity.ReminderStore

/**
 * Which plugins' event runs led to an event, so that no plugin runs itself without end: one that finishes a todo in
 * `@on todo`, or sets Do Not Disturb in `@on do-not-disturb`.
 *
 * A run that an event started has a chain ([HostApi.eventChain]): its plugin, and those whose event runs led to that
 * event. An event that such a run causes runs no plugin of its chain. Any other plugin still gets it, with a longer
 * chain, up to [MOST], so a round of several plugins ends too. A run you start, or a timer's, has no chain: what it changes is an
 * event like any other.
 *
 * The runs are in the `:script` process and the events in the main one. A todo's chain goes with the message about it
 * ([EventReceiver]). Android doesn't say who changed Do Not Disturb, and a reminder comes due later: for these the run
 * leaves a note here, in the database, which both processes read.
 */
internal object EventCauses {
    /** How long after a run changed something Android's word of it may come. */
    const val MADE_MS = 10_000L

    /** The most plugins that may lead to one event, one after the other. */
    const val MOST = 3

    /**
     * Stands among the plugins of a chain for the rules of `when`: what a plugin does that a rule ran starts no rule, and neither
     * does a reminder that a rule set, when it is due.
     */
    const val A_RULE = -1L

    private const val PREFIX = "made:"
    private const val REMINDER = PREFIX + EventTable.REMINDER + ":"

    private fun notes(context: Context) = KvStore(context, Stores.WORKER)

    /**
     * A run with [chain] is about to set Do Not Disturb to Android's [filter]. Nothing to note without a chain. Returns what
     * it noted, for [dndNotSet].
     */
    fun settingDnd(context: Context, filter: Int, chain: Set<Long>): List<String> {
        if (chain.isEmpty()) return emptyList()
        val now = context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        return dndNotes(now, filter).onEach { note(context, it, chain) }
    }

    /**
     * What going from the filter [now] to [filter] may change: Do Not Disturb, on or off, and the ringer, which Android may
     * change with it, to a mode that isn't known here. Nothing when it stays as it is: no change would use up the notes.
     */
    internal fun dndNotes(now: Int, filter: Int): List<String> {
        if (now == filter) return emptyList()
        val on = EventTable.dndOn(filter)
        return listOfNotNull(
            "$PREFIX${EventTable.DND}:$on".takeIf { EventTable.dndOn(now) != on },
            PREFIX + EventTable.RINGER,
        )
    }

    /** The change didn't come about that [settingDnd] left the notes [noted] for. */
    fun dndNotSet(context: Context, noted: List<String>) {
        if (noted.isNotEmpty()) notes(context).setAll(noted.associateWith<String, String?> { null })
    }

    @Synchronized
    private fun note(context: Context, key: String, chain: Set<Long>) {
        val notes = notes(context)
        val now = SystemClock.elapsedRealtime()
        notes.set(key, write(now, both(read(notes.get(key), now), chain)))
    }

    /** The plugins that led to [event], now that its thing is [state]. Empty when no plugin did. */
    fun of(context: Context, event: String, state: String?): Set<Long> {
        val key = when (event) {
            EventTable.DND -> "$PREFIX$event:$state"
            EventTable.RINGER -> PREFIX + event
            else -> return emptySet()
        }
        val notes = notes(context)
        val chain = read(notes.get(key) ?: return emptySet(), SystemClock.elapsedRealtime())
        // One note is for one change. The ringer may take several steps.
        if (event == EventTable.DND) notes.set(key, null)
        return chain
    }

    /** A run with [chain] added the reminder [id]. Nothing to note without a chain. */
    fun addedReminder(context: Context, id: Long, chain: Set<Long>) {
        if (chain.isEmpty()) return
        val notes = notes(context)
        // The notes before the reminders: a run that adds one meanwhile writes its note after it, so no note of a
        // reminder that is there is taken for one that went.
        val noted = notes.all().keys.filter { it.startsWith(REMINDER) }
        val there = ReminderStore.get(context).all().mapTo(HashSet()) { "$REMINDER${it.id}" }
        val gone = noted.filter { it !in there }
        notes.setAll(gone.associateWith<String, String?> { null } + ("$REMINDER$id" to chain.joinToString(",")))
    }

    /**
     * The plugins that led to the reminder [id]. The note stays while the reminder does: it may repeat. So it is read
     * before one that is due leaves the reminders.
     */
    fun ofReminder(context: Context, id: Long): Set<Long> = ids(notes(context).get("$REMINDER$id").orEmpty())

    /** After a restore the ids are other reminders'. */
    fun forgetReminders(context: Context) {
        val notes = notes(context)
        notes.setAll(notes.all().keys.filter { it.startsWith(REMINDER) }.associateWith<String, String?> { null })
    }

    /**
     * What [HostApi.eventChain] is for a run of the plugin [id] that the event [on] started, whose own causes are [led]: they
     * and itself. None for a run you started (a sample of an event too), a timer's or a tap's. One that a rule's command
     * started has the rule alone: what it changes is an event for every plugin, but for no rule.
     */
    fun chainOf(id: Long?, on: String?, interactive: Boolean, led: Set<Long>): Set<Long> = when {
        id != null && on != null && on in ScriptMeta.EVENTS && !interactive -> led - id + id
        A_RULE in led -> setOf(A_RULE)
        else -> emptySet()
    }

    /** The plugin of [chain] whose run it was: the last. Those before it led to that run. */
    fun maker(chain: Set<Long>): Long? = chain.lastOrNull()

    /** Two runs at once: which of them it was can't be told, so it was both, and the later one's plugin is the last. */
    internal fun both(earlier: Set<Long>, later: Set<Long>): Set<Long> = earlier - later + later

    /**
     * Which of [targets] an event runs that the plugins of [chain] led to: the others, and none once [MOST] have led to it.
     * Each of them may cause an event for all the others, so without that end six plugins would make 1,956 runs of one event.
     */
    fun others(targets: List<Long>, chain: Set<Long>): List<Long> =
        if (chain.size >= MOST) emptyList() else targets.filter { it !in chain }

    // ---- a note: when it was made, on the phone's clock since it started, and the plugins' ids ------

    internal fun write(at: Long, chain: Set<Long>): String = "$at:" + chain.joinToString(",")

    /** The plugins of [note], when it was made at most [MADE_MS] before [now]. One from before a restart may seem to be ahead. */
    internal fun read(note: String?, now: Long): Set<Long> {
        val at = note?.substringBefore(':')?.toLongOrNull() ?: return emptySet()
        return if (now - at in 0..MADE_MS) ids(note.substringAfter(':', "")) else emptySet()
    }

    private fun ids(text: String): Set<Long> = text.split(',').mapNotNullTo(LinkedHashSet()) { it.toLongOrNull() }
}
