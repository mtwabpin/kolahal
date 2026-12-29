// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * How often an event runs a plugin: the same event at most once in [gapMs], so that a loose cable or a
 * chatty app can't start a storm of runs.
 *
 * Some events are the two sides of one thing ([SIDES]): the charger is in or out, the network is Wi-Fi
 * or gone. A plugin that listens to both sides believes what the last one it got says. So there an event
 * that comes too soon isn't lost: it waits, and runs the plugin when the time is up, unless the plugin
 * knows by then. With 30 seconds, for a plugin on `charger, unplug`:
 *
 * | What happens, and at which second              | The runs, and at which second                    |
 * |------------------------------------------------|--------------------------------------------------|
 * | charger 0, unplug 1                            | charger 0, unplug 1                              |
 * | charger 0, unplug 1, charger 2                 | charger 0, unplug 1, charger 30                  |
 * | charger 0, unplug 1, charger 2, unplug 3       | charger 0, unplug 1: it knows that it is out     |
 * | in and out each second for a minute            | charger 0, unplug 1, charger 30, unplug 31, …    |
 * | charger 0, unplug 1, charger 2, and it sleeps  | charger 0, unplug 1, charger when the timer comes |
 * | charger 0, unplug 1, charger 2, charger 40     | one charger, at the timer or at 40, not two      |
 * | wifi 0, offline 1, wifi 2, mobile data 3       | wifi 0, offline 1: Wi-Fi is no longer true       |
 *
 * An event whose payload says how the thing is (`power-saver`, on or off) is all its sides in one: each state counts
 * as `charger` and `unplug` do above. `alarm` has no two sides but any time, so there all of them share the limit.
 *
 * A plugin on one side only gets that one at most once in [gapMs], as with any other event.
 *
 * There is no Android and no clock here: the caller passes the time, sets the timer for [next], and
 * calls [due] when it goes off. One thread at a time.
 */
internal class EventLimit<T>(private val gapMs: Long) {
    /** An event of the plugin [id] that waits until [at]. [says] is what the plugin knows by it; [what] is the caller's: what the run gets. */
    class Waiting<T>(val id: Long, val event: String, val says: String, val at: Long, val what: T)

    /** When each event ran each plugin last, by [key]. */
    private val ran = HashMap<String, Long>()

    /** The side each plugin got last, and the one that waits, by the plugin and the thing. */
    private val knows = HashMap<Pair<Long, String>, String>()
    private val waiting = HashMap<Pair<Long, String>, Waiting<T>>()

    /** What has a limit of its own: the event, or each state of its thing. */
    private fun key(id: Long, event: String, says: String, part: String) = "$id:${if (event in ONE_LIMIT) event else says}:$part"

    /** What the plugin knows by [event], when its thing is [state] then. */
    private fun says(event: String, state: String?) = if (state == null) event else "$event=$state"

    /**
     * [event] happened at [now]. Whether it runs the plugin [id] at once, with [what]. [part] tells
     * apart what has a limit of its own: a notification's app, a todo. [state] is how the event's thing is now, for an
     * event that tells it.
     */
    fun happened(id: Long, event: String, what: T, now: Long, part: String = "", state: String? = null): Boolean {
        val says = says(event, state)
        val side = (SIDES[event] ?: event.takeIf { state != null })?.let { id to it }
        // Whatever waits is out of date: this event is what is true now.
        if (side != null) waiting -= side
        val key = key(id, event, says, part)
        val last = ran[key]
        if (last == null || now - last >= gapMs) {
            ran[key] = now
            if (side != null) knows[side] = says
            return true
        }
        if (side != null && knows[side] != says) waiting[side] = Waiting(id, event, says, last + gapMs, what)
        return false
    }

    /** When [happened] lets the [event] of [id] through again. */
    fun free(id: Long, event: String, part: String = "", state: String? = null): Long =
        ran[key(id, event, says(event, state), part)]?.plus(gapMs) ?: 0

    /**
     * The plugin [maker] made [event]'s thing [state] in its own run, so it knows, and gets no run for it. Another of
     * [targets] that gets none either isn't taken to know: the next event tells it. What waits for any of them about the
     * thing is no longer true, and goes.
     */
    fun made(maker: Long, targets: List<Long>, event: String, state: String) {
        for (id in targets) waiting -= id to event
        waiting -= maker to event
        knows[maker to event] = says(event, state)
    }

    /** What [thing] was no longer holds, and no event says so: what waits about it goes. */
    fun changed(thing: String) {
        waiting.keys.removeAll { it.second == thing }
    }

    /** When the next event that waits is due, or null when none waits. */
    fun next(): Long? = waiting.values.minOfOrNull { it.at }

    /** The events whose time is up at [now], the earliest first. They count as run. */
    fun due(now: Long): List<Waiting<T>> {
        val up = waiting.filterValues { it.at <= now }
        for ((side, w) in up) {
            waiting -= side
            knows[side] = w.says
            ran[key(w.id, w.event, w.says, "")] = now
        }
        return up.values.sortedBy { it.at }
    }

    /** Forgets what ran too long ago to matter, once there is a lot. */
    fun trim(now: Long) {
        if (ran.size > KEPT) ran.values.removeAll { now - it > gapMs }
    }

    companion object {
        /** The network, as [changed] names it. */
        const val NETWORK = "network"

        /** The events that say how one thing is, and the thing. */
        private val SIDES = mapOf("charger" to "power", "unplug" to "power", "wifi" to NETWORK, "offline" to NETWORK)

        /** The events whose states are too many for a limit each. */
        private val ONE_LIMIT = setOf("alarm")

        private const val KEPT = 500
    }
}
