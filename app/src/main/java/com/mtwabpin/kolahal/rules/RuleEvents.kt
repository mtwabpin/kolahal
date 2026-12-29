// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.script.EventCauses
import com.mtwabpin.kolahal.script.EventLimit
import com.mtwabpin.kolahal.script.EventTable
import java.time.LocalTime

/**
 * Which rules an event starts, for [com.mtwabpin.kolahal.script.TriggerDispatcher]. In this order:
 * 1. the rule is on, waits for this event ([RuleEvent.fits]) and runs at this time of the day ([Hours]);
 * 2. no rule caused it itself ([mayBeCaused]);
 * 3. it isn't too soon after the last time ([EventLimit], as for a plugin): at most once in [gapMs] for a rule, and for a
 *    notification for each app.
 * So an event that isn't the rule's never uses up its time: a notification of the same app without its words, or a
 * charger in the afternoon for a rule of the night.
 *
 * Rules may be about the two sides of one thing ([THINGS]): `when charger: dnd on` and `when unplugged: dnd off`. The one that
 * runs last must be for what is true, so an event that comes too soon isn't lost when a rule for another side ran last: it
 * waits ([next], [due]) until the time is up or the thing changes again. With rules for both sides and 30 seconds:
 *
 * | What happens, and at which second        | The rules that run, and at which second     |
 * |------------------------------------------|----------------------------------------------|
 * | charger 0, unplug 5, charger 8           | charger 0, unplugged 5, charger 30            |
 * | charger 0, unplug 5, charger 8, unplug 9 | charger 0, unplugged 5: that is still true    |
 *
 * With a rule for one side alone nothing waits: it has run for the charger, and that is still true.
 *
 * Pure: [clock] is the phone's time since it started, which the events' times are in too. [busy] is called on any thread, all
 * the rest on one.
 */
internal class RuleEvents(gapMs: Long, private val clock: () -> Long) {
    private val limit = EventLimit<Unit>(gapMs)

    /** An event of [thing] that came too soon, until [at]. */
    private class Waiting(val event: String, val payload: Map<String, Any?>, val at: Long)

    /** For each thing, the side of it that rules ran for last, and the event that waits. */
    private val ranFor = HashMap<String, RuleKind>()
    private val waiting = HashMap<String, Waiting>()

    /** What the rules' commands do now that causes one event: how many, since when, and when the last one ended. */
    private class Doing {
        var running = 0
        var since = 0L
        var ended: Long? = null

        fun justEnded(now: Long) = ended.let { it != null && now - it <= EventCauses.MADE_MS }
    }

    private val doing = HashMap<String, Doing>()

    /** The rules among [rules] that [event] starts, in their order. [part] is [EventLimit.happened]'s. */
    fun starts(rules: List<Rule>, event: String, payload: Map<String, Any?>, now: Long, time: LocalTime, part: String = ""): List<Rule> {
        happened(event)
        if (rules.isEmpty() || mayBeCaused(event, now)) return emptyList()
        val fit = rules.filter { fits(it, event, payload, time) }
        val kind = fit.firstOrNull()?.on?.kind ?: return emptyList()
        val (run, soon) = fit.partition { limit.happened(it.id, side(it), Unit, now, part) }
        val thing = thingOf(event)
        if (soon.isNotEmpty() && ranFor[thing].let { it != null && it != kind }) {
            waiting[thing] = Waiting(event, payload, soon.maxOf { limit.free(it.id, side(it), part) })
        }
        if (run.isNotEmpty()) ranFor[thing] = kind
        limit.trim(now)
        return run
    }

    /** [event] happened, or its [thing][THINGS] changed with no event: what waits about it is no longer true. */
    fun happened(event: String) {
        waiting -= thingOf(event)
    }

    /** When the next event that waits is due, or null when none waits. */
    fun next(): Long? = waiting.values.minOfOrNull { it.at }

    /** The rules among [rules] whose event waited until [now], each with that event's payload. */
    fun due(rules: List<Rule>, now: Long, time: LocalTime): List<Pair<Rule, Map<String, Any?>>> {
        val up = waiting.filterValues { it.at <= now }
        waiting -= up.keys
        return up.entries.sortedBy { it.value.at }.flatMap { (thing, w) ->
            rules.filter { waitsFor(it, w.event) && fits(it, w.event, w.payload, time) && limit.happened(it.id, side(it), Unit, now) }
                .onEach { ranFor[thing] = it.on.kind }.map { it to w.payload }
        }
    }

    private fun fits(rule: Rule, event: String, payload: Map<String, Any?>, time: LocalTime) =
        waitsFor(rule, event) && rule.on.fits(payload) && rule.hours?.has(time) != false

    /** The side is part of the limit's name, so that each has a limit of its own, also after the rule was changed. */
    private fun side(rule: Rule) = "rule ${rule.on.kind.words}"

    /**
     * A rule's command that causes the events [causes] ([RuleEvents.causes]) starts ([on]) or has ended. Each start has its end.
     * Those events, meanwhile or when Android tells of them within [EventCauses.MADE_MS] after, start no rule:
     * `when dnd on: dnd off` and `when dnd off: dnd on` would call each other without end.
     */
    @Synchronized
    fun busy(on: Boolean, causes: Set<String>) {
        val now = clock()
        for (event in causes) doing.getOrPut(event, ::Doing).run {
            if (on) {
                if (running == 0 && !justEnded(now)) since = now
                running++
            } else {
                running--
                ended = now
            }
        }
    }

    /** Whether [event], which happened at [now], is one that a rule's command may have caused. An event from before it isn't. */
    @Synchronized
    private fun mayBeCaused(event: String, now: Long): Boolean =
        doing[event]?.run { (running > 0 || justEnded(now)) && now >= since } == true

    companion object {
        /** The events that tell of one thing, and that thing. Every other event is about a thing of its own, with the sides its payload tells. */
        private val THINGS = mapOf(
            "charger" to "power", "unplug" to "power",
            "wifi" to EventLimit.NETWORK, "offline" to EventLimit.NETWORK,
            "unlock" to "screen", "screen-off" to "screen",
        )

        private fun thingOf(event: String) = THINGS[event] ?: event

        /**
         * The events that [command] causes, with its aliases expanded: `dnd`, `ring`, `volume`, `todo done`, `lock`. Not those of a
         * reminder it sets or of a plugin it runs: these are known by themselves ([EventCauses.A_RULE]).
         */
        fun causes(command: String): Set<String> {
            val first = Pipes.split(command).firstOrNull() ?: command
            return when (InstantRun.canonical(CommandParsing.words(first).name)) {
                "dnd", "ring", "volume" -> setOf(EventTable.DND, EventTable.RINGER)
                "todo" -> setOf(EventTable.TODO)
                "lock" -> setOf("screen-off")
                else -> emptySet()
            }
        }

        /** Whether [rule] is on and waits for an event called [event]. */
        fun waitsFor(rule: Rule, event: String): Boolean = rule.enabled && rule.on.kind.event == event

        /** Whether [rule] waits for words that a notification with the payload [before] didn't have. */
        fun gained(rule: Rule, before: Map<String, Any?>): Boolean =
            waitsFor(rule, "notification") && !rule.on.words.isNullOrBlank() && !rule.on.fits(before)

        /** What the log says happened, for a [rule] that an event with [payload] starts. Of a notification no more than its app. */
        fun said(rule: Rule, payload: Map<String, Any?>): String {
            val app = if (rule.on.kind.hasApp) (payload["app"] as? String)?.ifBlank { null } else null
            return rule.on.kind.said + (app?.let { " from $it" } ?: "")
        }

        /** The events that the rules which are on wait for. */
        fun wanted(rules: List<Rule>): Set<String> = rules.filter { it.enabled }.mapTo(HashSet()) { it.on.kind.event }
    }
}
