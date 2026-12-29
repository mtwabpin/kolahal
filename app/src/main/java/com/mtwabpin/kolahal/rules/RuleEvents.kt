// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.script.EventCauses
import com.mtwabpin.kolahal.script.EventLimit
import com.mtwabpin.kolahal.script.EventTable
import java.time.LocalTime

/**
 * Which rules an event starts, for [com.mtwabpin.kolahal.script.TriggerDispatcher]. In this order:
 * 1. the rule is on, waits for this event ([RuleEvent.fits]) and runs at this time of the day ([Hours]);
 * 2. no rule could have caused it itself ([mayBeCaused]);
 * 3. it isn't too soon after the last time ([EventLimit], as for a plugin): at most once in [gapMs] for a rule, and for a
 *    notification for each app.
 * So an event that isn't the rule's never uses up its time: a notification of the same app without its words, or a
 * charger in the afternoon for a rule of the night.
 *
 * An event never waits here, as one may for a plugin. What waits there is the other side of a thing the plugin follows, so
 * that it ends with what is true (`charger, unplug`). A rule is about one side only: with the charger in, out and in
 * again within the time, it has run for the charger, and that is still true.
 *
 * Pure: [clock] is the phone's time since it started, which the events' times are in too. [starts] is called on one thread,
 * [busy] on any.
 */
internal class RuleEvents(gapMs: Long, private val clock: () -> Long) {
    private val limit = EventLimit<Unit>(gapMs)

    /** How many things of rules run now, since when, and when the last one ended. */
    private var running = 0
    private var since = 0L
    private var ended: Long? = null

    /** The rules among [rules] that [event] starts, in their order. [part] is [EventLimit.happened]'s. */
    fun starts(rules: List<Rule>, event: String, payload: Map<String, Any?>, now: Long, time: LocalTime, part: String = ""): List<Rule> {
        if (rules.isEmpty() || mayBeCaused(event, now)) return emptyList()
        val out = rules.filter { r -> waitsFor(r, event) && r.on.fits(payload) && r.hours?.has(time) != false }
            // The side is part of the name, so that each has a limit of its own, also after the rule was changed.
            .filter { r -> limit.happened(r.id, "rule ${r.on.kind.words}", Unit, now, part) }
        limit.trim(now)
        return out
    }

    /**
     * A rule's command starts ([on]) or has ended, or what it left running, such as a plugin. Each start has its end. What it
     * causes meanwhile, or is told of by Android within [EventCauses.MADE_MS] after, starts no rule: `when dnd on: dnd off` and
     * `when dnd off: dnd on` would call each other without end.
     */
    @Synchronized
    fun busy(on: Boolean) {
        val now = clock()
        if (on) {
            if (running == 0 && !justEnded(now)) since = now
            running++
        } else {
            running--
            ended = now
        }
    }

    private fun justEnded(now: Long) = ended.let { it != null && now - it <= EventCauses.MADE_MS }

    /** Whether [event], which happened at [now], is one that a rule's command may have caused. An event from before it isn't. */
    @Synchronized
    private fun mayBeCaused(event: String, now: Long): Boolean =
        event in CAUSED && (running > 0 || justEnded(now)) && now >= since

    companion object {
        /** The events that a command can cause: `dnd`, `ring`, `todo done`, `lock`. A reminder that a rule set is known by itself ([EventCauses.A_RULE]). */
        val CAUSED = setOf(EventTable.DND, EventTable.RINGER, EventTable.TODO, "screen-off")

        /** Whether [rule] is on and waits for an event called [event]. */
        fun waitsFor(rule: Rule, event: String): Boolean = rule.enabled && rule.on.kind.event == event

        /** What the log says happened, for a [rule] that an event with [payload] starts. Of a notification no more than its app. */
        fun said(rule: Rule, payload: Map<String, Any?>): String {
            val app = if (rule.on.kind.hasApp) (payload["app"] as? String)?.ifBlank { null } else null
            return rule.on.kind.said + (app?.let { " from $it" } ?: "")
        }

        /** The events that the rules which are on wait for. */
        fun wanted(rules: List<Rule>): Set<String> = rules.filter { it.enabled }.mapTo(HashSet()) { it.on.kind.event }
    }
}
