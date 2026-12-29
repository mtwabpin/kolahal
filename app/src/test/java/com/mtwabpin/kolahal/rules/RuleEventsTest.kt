// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.script.EventCauses
import com.mtwabpin.kolahal.script.EventTable
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

/** Which rules an event starts ([RuleEvents]). */
class RuleEventsTest {
    private var now = 1_000_000L
    private val events = RuleEvents(GAP) { now }

    private fun rule(id: Long, kind: RuleKind, run: String = "torch on", hours: Hours? = null, app: RuleApp? = null, words: String? = null) =
        Rule(id = id, on = RuleEvent(kind, app, words), run = run, hours = hours)

    private fun starts(vararg rules: Rule, event: String, payload: Map<String, Any?> = emptyMap(), time: LocalTime = LocalTime.NOON, part: String = "") =
        events.starts(rules.toList(), event, payload, now, time, part).map { it.id }

    @Test
    fun onlyTheRulesThatWaitForIt() {
        val headset = rule(1, RuleKind.HEADSET)
        assertEquals(listOf(1L, 4L), starts(headset, rule(2, RuleKind.WIFI), headset.copy(id = 3, enabled = false), headset.copy(id = 4), event = "headset"))
        // The side counts too.
        val low = rule(5, RuleKind.BATTERY_LOW)
        assertEquals(emptyList<Long>(), starts(low, event = "battery", payload = mapOf("low" to false)))
        assertEquals(listOf(5L), starts(low, event = "battery", payload = mapOf("low" to true)))
    }

    @Test
    fun anEventRunsARuleAtMostOnceInTheTime() {
        val r = rule(1, RuleKind.CHARGER)
        assertEquals(listOf(1L), starts(r, event = "charger"))
        now += GAP - 1
        assertEquals(emptyList<Long>(), starts(r, event = "charger"))
        now += 1
        assertEquals(listOf(1L), starts(r, event = "charger"))
        // Another rule has a limit of its own.
        assertEquals(listOf(2L), starts(r, r.copy(id = 2), event = "charger"))
    }

    /** What isn't the rule's doesn't use up its time. */
    @Test
    fun hoursWordsAndSideComeBeforeTheLimit() {
        val night = rule(1, RuleKind.CHARGER, hours = Hours(LocalTime.of(22, 0), LocalTime.of(6, 0)))
        assertEquals(emptyList<Long>(), starts(night, event = "charger", time = LocalTime.of(21, 59, 59)))
        now += 1_000
        assertEquals(listOf(1L), starts(night, event = "charger", time = LocalTime.of(22, 0)))

        val ride = rule(2, RuleKind.NOTIFICATION, app = RuleApp("com.rides", "Rides"), words = "arriving")
        fun told(text: String) = starts(ride, event = "notification", payload = mapOf("pkg" to "com.rides", "text" to text), part = "com.rides")
        assertEquals(emptyList<Long>(), told("Rate your ride"))
        assertEquals(listOf(2L), told("Your ride is arriving"))
        assertEquals(emptyList<Long>(), told("Still arriving"))
    }

    /** A chatty app holds up no other. */
    @Test
    fun eachAppHasALimitOfItsOwn() {
        val any = rule(1, RuleKind.NOTIFICATION)
        assertEquals(listOf(1L), starts(any, event = "notification", part = "com.a"))
        assertEquals(emptyList<Long>(), starts(any, event = "notification", part = "com.a"))
        assertEquals(listOf(1L), starts(any, event = "notification", part = "com.b"))
    }

    /** `when dnd on: dnd off` and `when dnd off: dnd on` would call each other without end. */
    @Test
    fun whatARuleCausesStartsNoRule() {
        val off = rule(1, RuleKind.DND_ON, run = "dnd off")
        val on = rule(2, RuleKind.DND_OFF, run = "dnd on")
        fun went(state: Boolean) = starts(off, on, event = EventTable.DND, payload = mapOf("on" to state))
        assertEquals(listOf(1L), went(true))
        events.busy(true)
        now += 100
        assertEquals("while it runs", emptyList<Long>(), went(false))
        events.busy(false)
        now += EventCauses.MADE_MS
        assertEquals("Android may tell of it later", emptyList<Long>(), went(false))
        now += 1
        assertEquals("then it is yours", listOf(2L), went(false))
    }

    @Test
    fun aRuleHoldsUpOnlyWhatItMayCause() {
        events.busy(true)
        assertEquals(listOf(1L), starts(rule(1, RuleKind.HEADSET), event = "headset"))
        // It happened before the rule's command started.
        now += 50
        val before = events.starts(listOf(rule(2, RuleKind.TODO)), EventTable.TODO, emptyMap(), now - 100, LocalTime.NOON)
        assertEquals(listOf(2L), before.map { it.id })
    }

    /** Two at once: the time after counts from the end of the last. */
    @Test
    fun aSlowCommandIsCountedToItsEnd() {
        events.busy(true)
        events.busy(true)
        events.busy(false)
        now += 10 * EventCauses.MADE_MS
        val r = rule(1, RuleKind.RINGER_SILENT)
        val silent = mapOf("mode" to "silent")
        assertEquals(emptyList<Long>(), starts(r, event = EventTable.RINGER, payload = silent))
        events.busy(false)
        now += EventCauses.MADE_MS + 1
        assertEquals(listOf(1L), starts(r, event = EventTable.RINGER, payload = silent))
    }

    /** The log never gets a notification's text. */
    @Test
    fun whatTheLogSaysHappened() {
        val payload = mapOf("app" to "Rides", "title" to "Secret", "text" to "Your code is 1234")
        assertEquals("Notification from Rides", RuleEvents.said(rule(1, RuleKind.NOTIFICATION, words = "code"), payload))
        assertEquals("Todo done", RuleEvents.said(rule(1, RuleKind.TODO), mapOf("text" to "Buy milk")))
        assertEquals("Headset connected", RuleEvents.said(rule(1, RuleKind.HEADSET), mapOf("device" to "Buds")))
    }

    @Test
    fun itListensForWhatTheRulesThatAreOnUse() {
        val rules = listOf(rule(1, RuleKind.DND_ON), rule(2, RuleKind.DND_OFF), rule(3, RuleKind.AIRPLANE_ON).copy(enabled = false))
        assertEquals(setOf(EventTable.DND), RuleEvents.wanted(rules))
    }

    private companion object {
        const val GAP = 30_000L
    }
}
